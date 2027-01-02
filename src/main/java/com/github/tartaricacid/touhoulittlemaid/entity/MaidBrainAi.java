package com.github.tartaricacid.touhoulittlemaid.entity;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidBreathAir;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidBreathPolicy;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidCreeperDefense;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidDoors;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidGoalScheduler;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidGoals;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidStuckRecovery;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidWater;
import com.github.tartaricacid.touhoulittlemaid.playbook.BreathSearchPolicy;
import com.github.tartaricacid.touhoulittlemaid.playbook.UnderwaterNavPolicy;
import com.github.tartaricacid.touhoulittlemaid.inventory.MaidInventory;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidMovement;
import com.github.tartaricacid.touhoulittlemaid.entity.task.MaidItemPickup;
import com.github.tartaricacid.touhoulittlemaid.inventory.MaidBaubleInventory;
import com.github.tartaricacid.touhoulittlemaid.registry.MaidItems;
import com.github.tartaricacid.touhoulittlemaid.entity.task.FishingTaskExecutor;
import com.github.tartaricacid.touhoulittlemaid.entity.task.AttackTaskExecutor;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidCombatLogic;
import com.github.tartaricacid.touhoulittlemaid.ai.MaidActivity;
import net.minecraft.entity.ai.EntityAIBase;
import net.minecraft.item.ItemStack;
import net.minecraft.init.Items;
import net.minecraft.util.EnumHand;
import net.minecraft.potion.Potion;
import net.minecraft.util.math.BlockPos;

import java.util.List;

/**
 * <b>女仆 AI 的唯一驱动</b>（v49）。
 *
 * <p>统一驱动三层决策，骑乘和换气时挂起常规导航。
 * <pre>
 *   感知 MaidPerception     ← 每 tick，实体扫描 5 tick 一次
 *   活动 MaidBrainEngine    ← 日程 / 恐慌 / 骑乘 → WORK / REST / IDLE / PANIC
 *   目标 MaidGoalScheduler  ← 14 个可执行目标按 26.1 优先级抢占
 * </pre>
 *
 * <p>v48 及以前这里有 313 行 if/else，把「跟随 / 逃跑 / 工作 / 休息 / 漫游」
 * 全写在一个方法里，状态（卡住计时、漫游冷却、恐慌来源）散落在字段上，
 * 而上面那层「26.1 Brain」只负责生成一份没人读的类名列表。现在职责分开：
 * 每个目标自己持有状态、自己动手，调度器只做优先级仲裁。
 *
 * <p><b>为什么仍然只有一个 EntityAIBase</b>：1.12.2 的 {@code EntityAITasks}
 * 是按 {@code mutexBits} 抢锁的扁平列表，多个 AI 同时改导航会互相打断。
 * 上游 Brain 也是「一个 brain 内多行为」，所以单入口是正确的对应关系，
 * 而不是偷懒。
 */
public final class MaidBrainAi extends EntityAIBase {

    private final EntityMaid maid;
    private final MaidGoalScheduler scheduler;
    private final com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidScheduleHome scheduleHome =
            new com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidScheduleHome();
    private boolean rideBegging;
    private final MaidDoors doors = new MaidDoors();
    /** 全局寻路卡住自救（正交层，覆盖跟随/战斗/工作/回家/漫游所有导航场景）。 */
    private final MaidStuckRecovery stuck = new MaidStuckRecovery();

    private BlockPos failedBreathTarget;
    private List<BlockPos> breathRoute = List.of();
    private int breathWaypoint;
    private int breathWaypointTicks;
    private boolean seekingAir;
    private int breathScanCooldown;
    private boolean breathDrinking;
    private int potionDrinkTicks;
    private int potionSlot = -1;
    private ItemStack savedMainHand = ItemStack.EMPTY;

    private static final int POTION_DRINK_TIMEOUT = 45;

    public MaidBrainAi(EntityMaid maid) {
        this.maid = maid;
        this.scheduler = new MaidGoalScheduler(maid);
        this.setMutexBits(com.github.tartaricacid.touhoulittlemaid.bridge.BrainToAiTasks.MUTEX_ALL);
    }

    /** 当前目标名（自检/日志用）。 */
    public String state() {
        return seekingAir ? "BREATH" : evadingBlast ? "DODGE" : scheduler.state();
    }

    /** 是否正在执行苦力怕撤离（自检 / 门禁读取）。 */
    public boolean evadingBlast() { return evadingBlast; }

    /** 是否正在执行缺氧换气（含饮水肺药水），此期间禁止跟随传送打断逃生。 */
    public boolean isSeekingAir() { return seekingAir; }

    /** 正在撤离的苦力怕（自检读取）；没在撤离时为 null。 */
    public net.minecraft.entity.monster.EntityCreeper blastSource() { return evadingBlast ? blastSource : null; }

    public MaidGoalScheduler scheduler() { return scheduler; }

    /** 开门系统（自检读取打开计数）。 */
    public MaidDoors doors() { return doors; }

    /** 卡住自救（自检读取连续自救次数）。 */
    public MaidStuckRecovery stuck() { return stuck; }

    @Override
    public boolean shouldExecute() { return true; }

    @Override
    public boolean shouldContinueExecuting() { return true; }

    /**
     * 上游 MaidBreathAirTask 的两道「不慌」判定（1.12.2 等价实现）：
     * <ol>
     *   <li>{@code MobEffectUtil.hasWaterBreathing} —— 水肺药水。用资源名取 Potion，
     *       避开 searge/MCP 字段名映射差异。</li>
     *   <li>{@code hasDrownBauble} —— 饰品栏里有防溺护符。</li>
     * </ol>
     * 两者任一成立就不触发强制上浮，与上游语义一致。
     */
    static boolean hasWaterBreathing(EntityMaid maid) {
        Potion waterBreathing = Potion.getPotionFromResourceLocation("water_breathing");
        if (waterBreathing != null && maid.isPotionActive(waterBreathing)) return true;
        MaidBaubleInventory baubles = maid.getMaidBauble();
        if (baubles != null) {
            for (int i = 0; i < baubles.getSizeInventory(); i++) {
                ItemStack stack = baubles.getStackInSlot(i);
                if (!stack.isEmpty() && stack.getItem() == MaidItems.DROWN_PROTECT_BAUBLE) return true;
            }
        }
        return false;
    }

    /**
     * 缺氧求生每 tick 逻辑（对齐上游 {@code MaidBreathAirTask#findAirPosition}）。
     *
     * <p>直通空气时只上浮；有顶盖时独占移动控制，按水路节点横移或升降。
     * 路线受阻或节点超时则释放，冷却后改探其他出口。
     */
    private void breathTick(EntityMaid maid) {
        if (!maid.getNavigator().noPath()) {
            maid.getNavigator().clearPath();
            MaidMovement.stopDirectMove(maid);
        }
        if (breathDrinking) {
            tickPotionDrinking(maid);
            return;
        }
        if (breathScanCooldown > 0) breathScanCooldown--;
        if (MaidBreathAir.canSurface(maid)) {
            if (!breathRoute.isEmpty()) {
                clearBreathMovement();
                maid.motionX = maid.motionZ = 0.0D;
            }
        } else {
            if (breathRoute.isEmpty() && breathScanCooldown == 0) {
                breathScanCooldown = MaidBreathAir.RESCAN_INTERVAL;
                breathRoute = MaidBreathAir.findRoute(maid, failedBreathTarget);
                if (breathRoute.isEmpty()) failedBreathTarget = null;
            }
            int remaining = breathRoute.isEmpty() ? 0 : Math.max(0, breathRoute.size() - breathWaypoint);
            if (UnderwaterNavPolicy.shouldDrinkPotion(maid.getAir(), hasWaterBreathing(maid),
                    !breathRoute.isEmpty(), remaining, false)
                    && MaidBreathPolicy.findPotionSlot(maid.getMaidInventory()) >= 0) {
                startPotionDrinking(maid);
                tickPotionDrinking(maid);
                return;
            }
            if (!breathRoute.isEmpty()) {
                if (followBreathWaypoint(maid)) return;
                failedBreathTarget = breathRoute.getLast();
                breathScanCooldown = MaidBreathAir.RESCAN_INTERVAL;
                clearBreathMovement();
            }
        }
        maid.motionY = Math.max(maid.motionY, 0.12D);
    }

    /** 开始饮水肺药水：把原主手暂存进背包药水所在格，避免叠放合并或覆盖原物品。 */
    private void startPotionDrinking(EntityMaid maid) {
        MaidInventory inventory = maid.getMaidInventory();
        int slot = MaidBreathPolicy.findPotionSlot(inventory);
        if (slot < 0) return;
        ItemStack potion = inventory.getStackInSlot(slot);
        if (!MaidBreathPolicy.isWaterBreathingPotion(potion)) return;
        if (maid.isHandActive()) maid.resetActiveHand();
        ItemStack main = maid.getHeldItemMainhand();
        potionSlot = slot;
        savedMainHand = main;
        potionDrinkTicks = 0;
        clearBreathMovement();
        inventory.setInventorySlotContents(slot, main);
        maid.setHeldItem(EnumHand.MAIN_HAND, potion);
        maid.setActiveHand(EnumHand.MAIN_HAND);
        breathDrinking = maid.isHandActive() && maid.getActiveHand() == EnumHand.MAIN_HAND;
        if (!breathDrinking) restorePotionSwap(maid);
    }

    private void tickPotionDrinking(EntityMaid maid) {
        if (!maid.getNavigator().noPath()) maid.getNavigator().clearPath();
        MaidMovement.stopDirectMove(maid);
        maid.setMoveForward(0.0F);
        maid.setMoveStrafing(0.0F);
        maid.motionX = 0.0D;
        maid.motionZ = 0.0D;
        maid.fallDistance = 0.0F;
        if (MaidBreathAir.canSurface(maid)) {
            maid.motionY = Math.max(maid.motionY, 0.08D);
        } else {
            maid.motionY = 0.0D;
            maid.setWaterSwimming(true);
        }
        potionDrinkTicks++;

        ItemStack held = maid.getHeldItemMainhand();
        boolean consumed = hasWaterBreathing(maid) || held.isEmpty() || held.getItem() == Items.GLASS_BOTTLE;
        if (consumed) {
            finishPotionDrinking(maid, held);
            maid.motionY = Math.max(maid.motionY, 0.12D);
            return;
        }
        if (potionDrinkTicks > POTION_DRINK_TIMEOUT || !maid.isInWater()
                || (!maid.isHandActive() && !hasWaterBreathing(maid))) {
            abortPotionDrinking(maid);
        }
    }

    /** 饮用完成：玻璃瓶放回背包空槽（满包才丢出），原主手归还主手。 */
    private void finishPotionDrinking(EntityMaid maid, ItemStack held) {
        if (maid.isHandActive()) maid.resetActiveHand();
        MaidInventory inventory = maid.getMaidInventory();
        if (!held.isEmpty() && held.getItem() == Items.GLASS_BOTTLE) {
            int emptySlot = firstEmptySlot(inventory);
            maid.setHeldItem(EnumHand.MAIN_HAND, ItemStack.EMPTY);
            if (emptySlot >= 0) inventory.setInventorySlotContents(emptySlot, held.copy());
            else maid.entityDropItem(held.copy(), 0.0F);
        } else if (!held.isEmpty() && held.getItem() == Items.POTIONITEM) {
            returnLeftoverPotion(maid, inventory, held);
        }
        restoreSavedMainHand(maid, inventory);
        resetPotionDrinkFields();
    }

    /** 超时、离水或主动手状态异常中止：不丢药水，也不吞原主手物品。 */
    private void abortPotionDrinking(EntityMaid maid) {
        if (maid.isHandActive()) maid.resetActiveHand();
        MaidInventory inventory = maid.getMaidInventory();
        ItemStack held = maid.getHeldItemMainhand();
        maid.setHeldItem(EnumHand.MAIN_HAND, ItemStack.EMPTY);
        if (!held.isEmpty() && held.getItem() == Items.GLASS_BOTTLE) {
            int emptySlot = firstEmptySlot(inventory);
            if (emptySlot >= 0) inventory.setInventorySlotContents(emptySlot, held.copy());
            else maid.entityDropItem(held.copy(), 0.0F);
        } else if (!held.isEmpty()) {
            returnLeftoverPotion(maid, inventory, held);
        }
        restoreSavedMainHand(maid, inventory);
        resetPotionDrinkFields();
    }

    private void returnLeftoverPotion(EntityMaid maid, MaidInventory inventory, ItemStack potion) {
        if (potionSlot >= 0 && potionSlot < inventory.getSizeInventory()
                && inventory.getStackInSlot(potionSlot).isEmpty()) {
            inventory.setInventorySlotContents(potionSlot, potion.copy());
            return;
        }
        int emptySlot = firstEmptySlot(inventory);
        if (emptySlot >= 0) inventory.setInventorySlotContents(emptySlot, potion.copy());
        else maid.entityDropItem(potion.copy(), 0.0F);
    }

    private void restoreSavedMainHand(EntityMaid maid, MaidInventory inventory) {
        ItemStack current = maid.getHeldItemMainhand();
        ItemStack restored = ItemStack.EMPTY;
        if (potionSlot >= 0 && potionSlot < inventory.getSizeInventory()) {
            ItemStack inSlot = inventory.getStackInSlot(potionSlot);
            if (inSlot == savedMainHand || (savedMainHand.isEmpty() && inSlot.isEmpty())) {
                inventory.setInventorySlotContents(potionSlot, ItemStack.EMPTY);
                restored = savedMainHand;
            }
        }
        maid.setHeldItem(EnumHand.MAIN_HAND, restored);
        if (!current.isEmpty()) {
            int emptySlot = firstEmptySlot(inventory);
            if (emptySlot >= 0) inventory.setInventorySlotContents(emptySlot, current);
            else maid.entityDropItem(current, 0.0F);
        }
    }

    private void restorePotionSwap(EntityMaid maid) {
        MaidInventory inventory = maid.getMaidInventory();
        ItemStack potion = maid.getHeldItemMainhand();
        maid.setHeldItem(EnumHand.MAIN_HAND, ItemStack.EMPTY);
        returnLeftoverPotion(maid, inventory, potion);
        restoreSavedMainHand(maid, inventory);
        resetPotionDrinkFields();
    }

    private static int firstEmptySlot(MaidInventory inventory) {
        for (int i = 0; i < inventory.getSizeInventory(); i++) {
            if (inventory.getStackInSlot(i).isEmpty()) return i;
        }
        return -1;
    }

    private void resetPotionDrinkFields() {
        breathDrinking = false;
        potionDrinkTicks = 0;
        potionSlot = -1;
        savedMainHand = ItemStack.EMPTY;
    }

    private boolean followBreathWaypoint(EntityMaid maid) {
        while (breathWaypoint < breathRoute.size()) {
            BlockPos next = breathRoute.get(breathWaypoint);
            double x = next.getX() + 0.5D;
            double y = next.getY();
            double z = next.getZ() + 0.5D;
            if (BreathSearchPolicy.reachedWaypoint(x - maid.posX, y - maid.posY, z - maid.posZ)) {
                breathWaypoint++;
                breathWaypointTicks = 0;
                continue;
            }
            if (++breathWaypointTicks > MaidBreathAir.WAYPOINT_TIMEOUT || !MaidBreathAir.canSwimTo(maid, next)) return false;
            maid.motionX = BreathSearchPolicy.swimHorizontalSpeed(x - maid.posX);
            maid.motionZ = BreathSearchPolicy.swimHorizontalSpeed(z - maid.posZ);
            maid.motionY = BreathSearchPolicy.swimVerticalSpeed(y - maid.posY);
            maid.getLookHelper().setLookPosition(x, y + maid.getEyeHeight(), z, 30.0F, 30.0F);
            maid.setWaterSwimming(true);
            return true;
        }
        return false;
    }

    private void clearBreathMovement() {
        breathRoute = List.of();
        breathWaypoint = 0;
        breathWaypointTicks = 0;
        maid.setWaterSwimming(false);
        maid.getNavigator().clearPath();
        MaidMovement.stopDirectMove(maid);
    }

    /** 恢复正常调度前释放换气路径。 */
    private void releaseAirPath() {
        if (!seekingAir) return;
        seekingAir = false;
        failedBreathTarget = null;
        breathScanCooldown = 0;
        if (breathDrinking) abortPotionDrinking(maid);
        clearBreathMovement();
        scheduler.perception().invalidate();
    }

    /**
     * 苦力怕条令（r35 正交层）：正在撤离的苦力怕与「本 tick 是否在撤离」。
     * 纯判定见 {@link com.github.tartaricacid.touhoulittlemaid.ai.CreeperDoctrine}，
     * 实体动作见 {@link MaidCreeperDefense}；这里只负责接线与调度器挂起/恢复。
     */
    private net.minecraft.entity.monster.EntityCreeper blastSource;
    private boolean evadingBlast;
    private boolean startedEvadeSprint;

    /**
     * 苦力怕条令每 tick 裁决：
     * <ul>
     *   <li>自己在已点燃苦力怕的杀伤圈内：近战按剩余血量/伤害/冷却/移动时间算得完
     *       → 不撤，锁定目标连续砍死；否则（含攻击任务、远程任务、非攻击女仆）
     *       一律挂起调度、全速撤离；</li>
     *   <li>自己安全但主人在杀伤圈内：战斗女仆可锁定该苦力怕（远程在圈外射杀，
     *       近战受 {@code meleeTick} 的 standoff 约束，只在算得完时才贴近）；</li>
     *   <li>已撤出圈外但引信还在烧：原地保持距离，等它炸完/熄灭再恢复调度。</li>
     * </ul>
     *
     * <p>不再对苦力怕施加任何速度冲量（踹飞会瞬移）；主人保护靠「优先击杀」完成。
     */
    private void tickCreeperDefense() {
        net.minecraft.entity.EntityLivingBase owner = maid.getOwner();
        net.minecraft.entity.monster.EntityCreeper danger = MaidCreeperDefense.selfThreat(maid);
        if (danger != null) {
            // r47：多苦力怕时，只有爆炸圈内每一只已点燃苦力怕都算得完才站桩补刀；
            // 否则继续撤离，避免「第二只炸到正在补第一只的女仆」。
            if (MaidCreeperDefense.canFinish(maid, danger)
                    && MaidCreeperDefense.allBlastThreatsFinishable(maid)) {
                // 算得完（可能多刀）：不撤，钉住这只苦力怕交给正常近战结算（不被同 tick 其它仇恨改写）。
                endBlastEvade();
                maid.pinCreeperTarget(danger);
                return;
            }
            if (!evadingBlast) beginBlastEvade(danger);
            if (!maid.isSprinting()) {
                maid.setSprinting(true);
                startedEvadeSprint = true;
            }
            blastSource = danger;
            MaidCreeperDefense.evade(maid, danger);
            return;
        }

        // 自己不在杀伤圈内：主人在圈内时，战斗女仆把该苦力怕纳入目标（远程在安全距离射杀）。
        if (owner != null) {
            net.minecraft.entity.monster.EntityCreeper threat = MaidCreeperDefense.ownerThreat(maid);
            if (threat != null && MaidCombatLogic.isCombatTask(maid) && MaidCombatLogic.isValidTarget(maid, threat)
                    && MaidCombatLogic.canEngage(maid)
                    && MaidCombatLogic.withinAttackLeash(maid, threat) && maid.canEntityBeSeen(threat)) {
                endBlastEvade();
                maid.pinCreeperTarget(threat);
                return;
            }
        }

        if (evadingBlast && MaidCreeperDefense.stillArmed(maid, blastSource)) {
            // r40：远程战斗女仆一旦已撤出杀伤圈且引信还在烧，不再原地站桩等它炸完，
            // 而是交还调度器，由 ranged() 在圈外缓冲线边退边射（尤其苦力怕走向主人时不能干看）。
            boolean clearNow = com.github.tartaricacid.touhoulittlemaid.ai.CreeperDoctrine
                    .clear(maid.getDistanceSq(blastSource), blastSource.getPowered());
            if (clearNow
                    && com.github.tartaricacid.touhoulittlemaid.playbook.CombatRange26.isRangedTask(maid.getTaskId())
                    && MaidCombatLogic.canEngage(maid) && MaidCombatLogic.isValidTarget(maid, blastSource)
                    && !maid.isAbandonedTarget(blastSource)
                    && MaidCombatLogic.withinAttackLeash(maid, blastSource)
                    && maid.canEntityBeSeen(blastSource)) {
                endBlastEvade();
                maid.setAttackTarget(blastSource);
                return;
            }
            // 未出圈者/近战与非战斗：刚跨过安全边界时保持距离，防止追击或跟随把女仆拉回爆心。
            stopEvadeSprint();
            maid.setMoveStrafing(0);
            maid.getNavigator().clearPath();
            MaidMovement.stopDirectMove(maid);
        } else {
            endBlastEvade();
        }
    }

    /**
     * 开始撤离：挂起调度器（正在跑的目标统一 stop），离开坐姿 / 坐垫，
     * 放下会拖慢移动的手部动作，并给一个背离冲量。
     */
    private void beginBlastEvade(net.minecraft.entity.monster.EntityCreeper creeper) {
        scheduler.suspend();
        stuck.reset();
        evadingBlast = true;
        blastSource = creeper;
        // 与 PanicGoal.start 同一规则（对齐 26.1 MaidRunAwayTask.start）：
        // 危险时先离开坐姿 / 坐垫，但与玩家同乘的载具不强行解散。
        if (maid.shouldLeaveMountOrSitForDanger()) {
            if (maid.isSitting()) maid.setSitting(false);
            if (maid.isRiding()) maid.dismountRidingEntity();
        }
        // EntityLivingBase 在 isHandActive 时把移动输入压到 20%：举盾 / 拉弓都必须先放下。
        if (maid.isHandActive() && maid.getActiveHand() == net.minecraft.util.EnumHand.OFF_HAND) {
            maid.resetActiveHand();
        }
        AttackTaskExecutor.cancelDraw(maid);
        maid.setMoveStrafing(0);
        maid.getNavigator().clearPath();
        MaidMovement.stopDirectMove(maid);
        MaidCreeperDefense.kick(maid, creeper);
        if (maid.hasCustomName() && maid.getName().startsWith("AI-")) {
            TouhouLittleMaid.LOGGER.info("[TLM/ai] {} state=DODGE powered={} d={}",
                    maid.getName(), creeper.getPowered(),
                    String.format("%.1f", maid.getDistance(creeper)));
        }
    }

    /** 威胁解除（已炸 / 引信熄灭 / 已远离威胁）：清掉撤离路径，让调度器从干净状态接手。 */
    private void endBlastEvade() {
        if (!evadingBlast) return;
        stopEvadeSprint();
        evadingBlast = false;
        blastSource = null;
        maid.getNavigator().clearPath();
        MaidMovement.stopDirectMove(maid);
        scheduler.perception().invalidate();
    }

    private void stopEvadeSprint() {
        if (startedEvadeSprint) maid.setSprinting(false);
        startedEvadeSprint = false;
    }

    private AttackTaskExecutor rideCombat;
    private FishingTaskExecutor rideFishing;
    private final MaidGoals.LookGoal rideLook = new MaidGoals.LookGoal();

    private void stopRideFishing() {
        if (rideFishing != null) {
            rideFishing.stopRiding();
            rideFishing = null;
        }
    }

    private void stopRideCombat() {
        if (rideCombat == null) return;
        rideCombat.stopPursuit(maid);
        rideCombat = null;
        maid.setAttackTarget(null);
        maid.setWorking(false);
    }

    private void tickPassenger() {
        if (!maid.isRiding()) {
            endPassenger();
            return;
        }
        var perception = scheduler.perception();
        perception.refreshRiding(maid);
        maid.brain().tick(maid.buildBrainContext(perception));
        maid.applyBrainDecision(maid.brain().lastDecision());
        MaidActivity activity = maid.brain().activity();
        // r42：骑乘时调度器挂起，补上 RIDE_IDLE / RIDE_REST 的近身威胁注视与表情反应
        // （不解散玩家载具、不新增导航，保持骑乘状态机不变）。
        // 近身威胁会把活动压成 PANIC（优先于 RIDE_*），两种状态都要给出骑乘注视/受惊反应。
        if (activity == MaidActivity.RIDE_IDLE || activity == MaidActivity.RIDE_REST
                || activity == MaidActivity.PANIC) {
            rideThreatReaction(maid, perception);
        }
        var task = maid.taskExecutor();
        boolean working = false;
        maid.tickMeleeCooldown();
        if (activity != MaidActivity.RIDE_WORK && maid.getAttackTarget() != null) maid.setAttackTarget(null);
        if (rideCombat != null && (activity != MaidActivity.RIDE_WORK || rideCombat != task
                || maid.isInBed() || maid.isSitting())) {
            stopRideCombat();
        }
        if (activity == MaidActivity.RIDE_WORK && task instanceof AttackTaskExecutor attack
                && !maid.isInBed() && !maid.isSitting()) {
            stopRideFishing();
            MaidCombatLogic.refreshAttackTarget(maid);
            if (maid.getAttackTarget() != null) {
                rideCombat = attack;
                working = attack.tick(maid);
            } else {
                stopRideCombat();
            }
        } else if (activity == MaidActivity.RIDE_WORK && task instanceof FishingTaskExecutor fishing) {
            rideFishing = fishing;
            working = fishing.tickRiding(maid);
        } else {
            stopRideFishing();
        }
        maid.updateShieldBlock();
        maid.setWorking(working);
        if (working || (activity != MaidActivity.RIDE_IDLE && activity != MaidActivity.RIDE_WORK)) {
            clearRideBegging();
            rideLook.stop(maid, perception);
            return;
        }
        MaidGoals.BegGoal.tickRiding(maid);
        rideBegging = maid.isBegging();
        if (rideBegging || !rideLook.canUse(maid, perception)) {
            rideLook.stop(maid, perception);
            return;
        }
        if (!rideLook.canContinue(maid, perception)) rideLook.start(maid, perception);
        rideLook.tick(maid, perception);
    }

    /** r42：骑乘休息/待机期间对 8 格内威胁的注视与受惊表情，不打断载具跟随。 */
    private void rideThreatReaction(EntityMaid maid,
                                    com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception p) {
        net.minecraft.entity.EntityLivingBase threat = p.threat();
        if (threat == null || !threat.isEntityAlive() || !p.threatNear()) return;
        maid.getLookHelper().setLookPositionWithEntity(threat, 30.0F, 30.0F);
        com.github.tartaricacid.touhoulittlemaid.emote.MaidEmote.onHurt(maid,
                com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid.ENABLE_EMOTE);
    }

    private void endPassenger() {
        stopRideCombat();
        stopRideFishing();
        clearRideBegging();
        rideLook.stop(maid, scheduler.perception());
    }

    private void clearRideBegging() {
        if (rideBegging) maid.setBegging(false);
        rideBegging = false;
    }

    @Override
    public boolean isInterruptible() { return false; }

    @Override
    public void updateTask() {
        // 水中行为正交层：浮水蹬水、出水与主动游泳同步标志。
        // 放在载具跟随之前，这样骑船/坐姿时旧标志也能在每 tick 开头被清掉。
        if (breathRoute.isEmpty() && !breathDrinking) MaidWater.tick(maid);

        // 载具跟随（26.1 MaidFollowOwnerVehicleTask）：主人上船/马/矿车时女仆同乘，
        // 主人下来时跟着下。放在骑乘挂起判断之前——这样上/下载具的反射每 tick 都能
        // 执行，而一旦上了载具，下面的 suspend 会暂停大脑仲裁，避免导航把乘客拽下来。
        // 肩膀(EntityPlayer)/娱乐坐垫(EntitySit)由原逻辑管理，此处内部已排除。
        if (com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidVehicleFollow.tick(maid)) {
            scheduler.suspend();
            releaseAirPath();
            endBlastEvade();
            stuck.reset();
            tickPassenger();
            return;
        }

        // 骑乘（被主人扛着 / 坐船）时位置由载具决定，跑导航会把人拽下来。
        // 唯一例外是坐在娱乐方块（EntitySit）上：那时仍要跑大脑，
        // 否则 EntitySit 里「不再休息就站起来」永远不成立。
        if (maid.isRiding() && !MaidGoals.keepTickingWhileRiding(maid)) {
            // v71：不能直接 return。旧版在这里跳过整个调度器，正在跑的目标
            // 既不会 stop 也不会清感知/路径，乞食姿态、慌乱位、导航路径会
            // 原样带到下车之后。统一交给调度器收尾。
            scheduler.suspend();
            releaseAirPath();
            endBlastEvade();
            stuck.reset();
            tickPassenger();
            return;
        }

        endPassenger();
        maid.tickMeleeCooldown();

        // 0) 环境交互：沿导航路径开关门。
        //    放在仲裁之前，因为它是正交行为 —— 不参与「谁优先」，
        //    也不会像目标那样抢占并重置正在跑的动作。
        doors.tick(maid);

        // 1) 感知：威胁 / 掉落物 / 主人距离 / 脚下危险
        scheduler.refreshPerception();
        // 1.5) CORE 层记忆擦除（v100）：26.1 MaidClearHurtTask 在 CORE 层每 tick
        //      清掉不该残留的 HURT_BY 并按日程复位活动。放在感知之后、Brain.tick
        //      之前，顺序与上游一致；活动复位由 MaidBrainEngine 每 tick 重算完成。
        //      详见 MaidGoals.clearStaleHurt 的平台差异说明。
        MaidGoals.clearStaleHurt(maid, scheduler.perception());

        // 2) 入水上浮已收敛到正交层 MaidWater.tick(maid)（见方法开头）。
        //    旧版在浅水/水面每 tick 直接给 motionY 加固定上浮量会把女仆顶得上下弹跳，
        //    且没有眼睛入水/上岸蹬水区分；现在由 MaidWater 按上游 Swim 语义处理。
        // 2.5) 缺氧求生 —— 对齐 26.1 MaidBreathAirTask。
        //      两道 early-return（水肺药水 / 防溺护符）见 hasWaterBreathing；
        //      满足求生条件时主动找最近的可呼吸格并游过去（breathTick），
        //      找不到才退化为强制上浮。详见 MaidBreathAir 的契约说明。
        // 只有真正缺氧且可移动时才接管导航，避免普通跟随、工作覆盖逃生路径。
        boolean inWater = scheduler.perception().inWater();
        boolean canMove = MaidGoals.canBrainMoving(maid);
        boolean exempt = hasWaterBreathing(maid);
        boolean enterBreath = inWater && maid.getAir() < 100 && !exempt && canMove;
        if (seekingAir ? !UnderwaterNavPolicy.shouldReleaseBreath(maid.getAir(), exempt, inWater, canMove)
                : enterBreath) {
            if (!seekingAir) {
                endBlastEvade();
                scheduler.suspend();
                stuck.reset();
                MaidMovement.stopDirectMove(maid);
                seekingAir = true;
            }
            breathTick(maid);
        } else {
            releaseAirPath();
        }

        // 2.55) 苦力怕条令（正交层，r35）—— 不再移植「苦力怕怕女仆」，也不让攻击女仆
        //       无脑死磕：引信点燃且女仆在杀伤圈内时，能一刀砍死就砍死，否则所有女仆
        //       都先撤出杀伤圈（主人也在圈内且够得着时先踹开苦力怕）。
        //       放在缺氧之后（憋气保命优先级更高），举盾之前（举盾会拖慢撤离）。
        if (!seekingAir) tickCreeperDefense();

        // 2.6) 举盾格挡（v116）—— 对齐 26.1 MaidUseShieldTask。
        //      正交行为：副手是盾且 8 格内有攻击目标时举盾，与 Goal 仲裁并存。
        //      放在感知之后，读的是本 tick 刚刷新的 getAttackTarget()。
        //      撤离期间跳过：此刻 8 格内几乎必然有目标，举起盾反而跑不快。
        if (!evadingBlast && !seekingAir) maid.updateShieldBlock();

        // 2.7) 脚边拾取（正交层）—— 对齐 26.1「拾取是 CORE 常驻行为，可与跟随并行」。
        //      此前近身吸收只写在 PickupGoal.tick 里，而调度器 acquire() 遇到正在
        //      running 的 FOLLOW(3)/WORK(7) 就短路返回，优先级更低的 PICKUP(10)
        //      canUse 根本不被调用 —— 开着我拾取开关的女仆跟着主人走一路，脚边的
        //      掉落物一个都不捡。这与举盾/开门一样是「边走边做」的正交反射，不该
        //      参与「谁优先」的互斥仲裁，因此提到这里每 tick 无条件执行。
        //      PickupGoal 仍保留：负责空闲时主动走向稍远的掉落物（那段走过去的行为
        //      确实需要独占导航），两者分工 = 上游 CORE 拾取的完整语义。
        //      注意：跟随主人骑乘时上面已 suspend+return，不会到这里，避免把坐在
        //      船/马上的女仆脚下物品吸走（那种场景本就没有地面拾取的意义）。
        if (maid.isPickup() && !maid.isSitting() && !maid.isInBed()) {
            MaidItemPickup.absorbNearby(maid, 2.0D);
        }

        // 3) 活动：日程 + 恐慌 + 骑乘变体
        maid.brain().tick(maid.buildBrainContext(scheduler.perception()));
        maid.applyBrainDecision(maid.brain().lastDecision());
        this.scheduleHome.tick(maid);

        if (seekingAir || evadingBlast) return;

        // 4) 目标仲裁与执行
        // 使用本 tick 的日程。缺氧期间已提前返回，坐下、休息时不做主动扫描。
        com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidCombatLogic
                .refreshAttackTarget(maid);
        scheduler.tickGoals();
        // 4.5) MaidAwaitTask：家模式下目标越出家园立即清路径（含直走兜底）；
        //      r41 恐慌逃生期间豁免——逃跑本就需允许越过家园逻辑边界，恐慌退出后自动恢复约束。
        if (!maid.brain().lastDecision().panicking()) MaidMovement.enforceHomeBoundary(maid);

        // 5) 全局寻路卡住自救（正交层）—— 对齐 26.1 MaidTeleportManager。
        //    放在仲裁之后：读到的是本 tick 目标刚设下的导航意图。
        //    build159：此前 FOLLOW 场景被 stuck.reset() 整个排除、交给 FollowGoal
        //    那份 40 tick 的私有计时器，但两者判据不同、互有盲区，且全局层的二级传送
        //    又只认 FOLLOW —— 造成「跟随卡住没人管、全局层又永远等不到 FOLLOW」的
        //    双向落空。现在统一到本正交层：所有导航场景共用同一套自救。
        //    ── 关键修复（根因：越卡越不救）─────────────────────────────
        //    旧判据 hasIntent = 有路径 || MoveHelper 在跑，是自我否定的：
        //    女仆真正卡死时恰恰 tryMoveTo 算不出路、noPath()==true、MoveHelper 空闲，
        //    于是 hasIntent=false → canMonitor=false → reset()，自救在最需要时关闭。
        //    改用 scheduler.wantsMovement()（目标层「她本该在动」）为主判据，
        //    导航器状态降为补充；clearPath() 后 Goal 仍在 running，意图不丢失，
        //    recoveries 得以跨 tick 累积，二级兜底才可能生效。
        String goalState = scheduler.state();
        // build160：COMBAT 场景改用专用判据 —— 站桩挥击每 tick 故意 clearPath()
        // 且位移为零、追击不可达目标由 AttackTaskExecutor 的 60 tick 放弃机制接管，
        // 这两种都不该被通用「有意图无位移」判据误判为卡住而强制跳跃；只有导航器
        // 握着路径却走不动（卡台阶/栅栏）时才需要 jump 重算。其余场景维持 build159 判据。
        boolean hasIntent = MaidStuckRecovery.hasIntent(goalState, scheduler.wantsMovement(),
                !maid.getNavigator().noPath(), maid.getMoveHelper().isUpdating());
        // 水下三维路线接管期间由 MaidWaterNav.Runner 自管节点超时与重算；到停距原地悬停不算地面卡死。
        if (maid.getNavigator() instanceof com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidPathNavigate nav
                && nav.isWaterFollowMode()) hasIntent = false;
        stuck.tick(maid, hasIntent, maid.isSitting(), maid.isRiding(), maid.isInBed(), goalState);
    }
}
