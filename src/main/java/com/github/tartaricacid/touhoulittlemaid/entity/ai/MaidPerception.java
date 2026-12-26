package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.BrainMemory;
import com.github.tartaricacid.touhoulittlemaid.ai.ApproachMemory;
import com.github.tartaricacid.touhoulittlemaid.ai.BehaviorScope;
import com.github.tartaricacid.touhoulittlemaid.ai.MaidActivity;
import com.github.tartaricacid.touhoulittlemaid.ai.MaidFoodPolicy;
import com.github.tartaricacid.touhoulittlemaid.ai.ReachabilityPolicy;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.JoySeating;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidReachability;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.oredict.OreDictionary;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * <b>合并后的感知层</b>（v49）：26.1 四个 {@code SensorType} 的等价实现。
 *
 * <p>v48 的「传感器」只是往一个没人读的黑板里写字符串（{@code "owner"}、
 * {@code "creeper"}），真正做判断的仍是实体里的 {@code if}。这里改成
 * <b>缓存真实实体引用</b>，由目标直接消费：
 * <ul>
 *   <li>威胁（{@code HURT_BY} / {@code MAID_HOSTILES_SENSOR}）→ 恐慌与战斗</li>
 *   <li>掉落物（{@code MAID_PICKUP_ENTITIES_SENSOR}）→ 拾取</li>
 *   <li>主人与距离（{@code MAID_NEAREST_LIVING_ENTITY_SENSOR}）→ 跟随</li>
 *   <li>脚下危险方块 → 自救</li>
 * </ul>
 *
 * <p><b>为什么必须缓存</b>：v48 每 tick 至少做 3 次 {@code getEntitiesWithinAABB}
 * （主人距离一次、苦力怕一次、掉落物一次），战斗目标还要再扫一次。
 * 一群女仆同屏时这是实打实的卡顿来源。现在威胁与掉落物每 {@value #INTERVAL} tick 独立刷新，主人距离与脚下方块仍然每 tick 读（都是 O(1)）。
 */
public final class MaidPerception {

    /** 实体扫描间隔（tick）。5 tick = 0.25 秒，对 1.12.2 的怪物速度足够。 */
    public static final int INTERVAL = 5;

    private long now;
    private final ApproachMemory<java.util.UUID> pickupProgress = new ApproachMemory<>();
    private final ApproachMemory<BlockPos> edibleProgress = new ApproachMemory<>();
    /** r42：跨 Goal 共享的方块可达性短时缓存（位置格/家模式变化时自动失效）。 */
    private final ReachabilityPolicy.Cache reachCache = new ReachabilityPolicy.Cache();
    private boolean threatNearNow;
    private net.minecraft.world.World observedWorld;
    private final BrainMemory<EntityLivingBase> hostile = new BrainMemory<>();
    private final BrainMemory<net.minecraft.entity.Entity> wantedItem = new BrainMemory<>();
    private final BrainMemory<BlockPos> cake = new BrainMemory<>();
    private BlockPos seat;

    private EntityLivingBase owner;
    private double ownerDistance = Double.MAX_VALUE;

    private EntityLivingBase threat;
    private double currentDistanceToThreat = Double.MAX_VALUE;


    /** 主人主手是否持有 26.1 {@code #maid_temptation_item} 的等价物（原版蛋糕）。每 tick O(1) 刷新。 */
    private boolean ownerHoldsTemptation;

    private boolean inWater;
    private boolean onHazard;

    private void begin(EntityMaid maid) {
        now = maid.ticksExisted;
        if (observedWorld != maid.world) {
            invalidate();
            threat = null;
            observedWorld = maid.world;
        }
    }

    /** 骑乘只需要威胁信息。调度器挂起时清除地面记忆。 */
    public void refreshRiding(EntityMaid maid) {
        begin(maid);
        owner = maid.getOwner();
        refreshThreat(maid);
    }

    private void refreshThreat(EntityMaid maid) {
        threat = hostile.read(now);
        if (threat != null && (!threat.isEntityAlive() || threat.world != maid.world
                || threat == owner)) hostile.forget();
        if (hostile.due(now)) {
            threat = MaidCombatLogic.nearestThreat(maid);
            hostile.remember(threat, now, INTERVAL);
        }
        currentDistanceToThreat = threat == null ? Double.MAX_VALUE : maid.getDistance(threat);
        // r41：统一威胁快照（含存活/世界/距离与每 tick 视线复核），消除 5 tick 缓存期隔墙残留。
        threatNearNow = threat != null && threat.isEntityAlive() && !threat.isDead
                && threat.world == maid.world && threat != owner
                && currentDistanceToThreat <= 8.0D && maid.canEntityBeSeen(threat);
    }

    /** 每个 tick 调用；只有实体扫描受 {@link #INTERVAL} 限制。 */
    public void refresh(EntityMaid maid) {
        if (maid.world == null) return;

        // O(1)：每 tick 都读，跟随/自救要用最新值
        this.owner = maid.getOwner();
        begin(maid);
        // build192：补 isSpectator() 过滤，对齐上游 MaidFollowOwnerTask.ownerStateConditions
        // （owner != null && !isSpectator && !isDead && level 相同）。
        // 旁观者模式下主人 isDead=false 且 world 正常，旧版会把 owner 保留下来 →
        // FollowGoal 追着旁观者到处飞的坐标反复寻路/传送，画面上疯狂瞬移。
        // MaidVehicleFollow 早已做同样判定，这里补齐地面跟随的一致性。
        if (this.owner != null && (!this.owner.isEntityAlive()
                || (this.owner instanceof net.minecraft.entity.player.EntityPlayer player && player.isSpectator())
                || this.owner.world != maid.world)) {
            this.owner = null;
        }
        this.ownerDistance = owner == null ? Double.MAX_VALUE : maid.getDistance(owner);
        this.ownerHoldsTemptation = owner != null && isTemptation(owner.getHeldItemMainhand());
        this.inWater = maid.isInWater();
        this.onHazard = checkHazard(maid);

        refreshThreat(maid);
    }

    /** 使用本帧日程和脚边吸收后的世界状态，按需运行地面传感器。 */
    public void refreshActivities(EntityMaid maid) {
        MaidActivity activity = maid.brain().activity();
        if (!MaidGoals.canBrainMoving(maid) || activity == MaidActivity.PANIC || onHazard) {
            forgetGround();
            return;
        }
        if (!maid.isPickup()) {
            pickupProgress.clear();
            forgetPickup();
        } else if (maid.getAttackTarget() != null && maid.getAttackTarget().isEntityAlive()
                && com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidCombatLogic
                        .isCombatTask(maid)) {
            // r44：正在交战时不做拾取寻路 BFS（PickupGoal 优先级低于 COMBAT 也不会启动），
            // 战斗结束下一 tick 照常恢复拾取感知。
            forgetPickup();
        } else {
            var item = pickup();
            if (item != null && (item.isDead || item.world != maid.world || !MaidTargets.available(maid, item))) forgetPickup();
            if (wantedItem.due(now)) {
                var candidate = findPickup(maid);
                if (candidate == null) pickupProgress.resetProgress();
                wantedItem.remember(candidate, now, INTERVAL);
            }
        }
        if (!BehaviorScope.MEAL.allows(activity)) cake.forget();
        else if (cake.due(now)) cake.remember(findEdible(maid), now, 20);
        seat = activity == MaidActivity.IDLE ? JoySeating.findFreeSeat(maid) : null;
    }

    /**
     * 脚下/身位是否踩在危险方块上。每 tick 跑，成本仅 3 次 {@code getBlockState}。
     *
     * <p><b>build163：补 {@code feet.down()} —— 与执行层 {@code MaidMovement.escapeHazard}
     * 的判据对齐。</b>此前这里只查 {@code feet} 与 {@code feet.up}，而执行层（build158 起）
     * 还补查了正下方一格。危险恰在脚下实体格时（女仆被推落 / 寻路带到岩浆块、仙人掌
     * 顶端，站上去的瞬间危险方块就在 {@code feet.down()}），本门控返回 false →
     * {@link MaidGoals.HazardGoal} 不启动 → 执行层的 {@code feet.down()} 补检成了永远
     * 走不到的死代码，女仆站在岩浆块上持续掉血却不自救。两侧判据必须一致才有意义。
     */
    private static boolean checkHazard(EntityMaid maid) {
        if (maid.isBurning() || maid.isInLava()) return true;
        BlockPos feet = new BlockPos(maid.posX, maid.posY + 0.1D, maid.posZ);
        return isHazardBlock(maid, feet) || isHazardBlock(maid, feet.up())
                || isHazardBlock(maid, feet.down());
    }

    private static boolean isHazardBlock(EntityMaid maid, BlockPos pos) {
        IBlockState state = maid.world.getBlockState(pos);
        Block block = state.getBlock();
        return block == net.minecraft.init.Blocks.FIRE
                || block == net.minecraft.init.Blocks.FLOWING_LAVA
                || block == net.minecraft.init.Blocks.LAVA
                || block == net.minecraft.init.Blocks.CACTUS
                || block == net.minecraft.init.Blocks.MAGMA;
    }

    /**
     * <b>家园范围判定</b>（v100）—— 26.1 {@code EntityMaid.isWithinHome(BlockPos)}
     * 的 1.12.2 等价实现，供拾取 / 乞食 / 偷吃 / 睡眠共用同一份规则。
     *
     * <p>上游：{@code hasHome() ? distSqr(home, pos) < radius² : true}。
     * 本工程没设过家园中心（ORIGIN）或半径 ≤ 0 时视为<b>不限制</b>——
     * 否则半径 0 会让「除了脚下这一格，全世界都在家园外」，
     * 乞食 / 拾取会被静默全禁。这条与 {@code MaidSleeping} 里原有的
     * 私有实现完全一致，v100 抽到这里做单一真源。
     */
    /**
     * 对齐 26.1 {@code MaidMoveToBlockTask.getWorkSearchPos} / {@code EntityMaid.getBrainSearchPos}：
     * 家模式下工作目标以岗位中心为搜索原点；非家模式以女仆当前位置为原点。
     */
    public static BlockPos searchCenter(EntityMaid maid) {
        if (maid == null) return BlockPos.ORIGIN;
        BlockPos center = maid.getRestrictCenter();
        if (maid.isHomeModeEnable() && center != null && !BlockPos.ORIGIN.equals(center)) {
            return center;
        }
        return new BlockPos(maid.posX, maid.posY, maid.posZ);
    }

    public static boolean withinHome(EntityMaid maid, BlockPos pos) {
        // build182 根因修复：必须先判「家模式是否开启」，对齐上游
        // EntityMaid.isWithinHome → hasHome() = isHomeModeEnable()。
        //
        // 上游语义：只有开了家模式（女仆被要求不离开岗位）才用家园半径约束行为；
        // 没开家模式时 isWithinHome 恒 true，女仆可以跟着主人去任何地方战斗/干活。
        //
        // 旧实现只判 restrictCenter != ORIGIN，而刷怪蛋/魂符/号角在生成或安置时
        // 就会写入 restrictCenter —— 于是「默认家模式关闭」的女仆依然被出生点
        // 周围 restrictRadius(默认 8) 格锁死：一旦跟主人走出 8 格，所有怪物都
        // 不算「在家园内」，战斗索敌 findAttackTarget/scanNearestVisible 恒返回
        // null，表现为「选了攻击任务、工作状态、就在旁边也完全不攻击」。
        // 这是本轮用户实机反馈的直接根因。
        //
        // 注意 MaidWalkNodeProcessor.init 早已先判 isHomeModeEnable 再设寻路边界，
        // 只有本方法漏了这一步，导致「寻路不限、索敌却限」的双标。
        if (!maid.isHomeModeEnable()) return true;
        BlockPos center = maid.getRestrictCenter();
        if (center == null || BlockPos.ORIGIN.equals(center)) return true;
        double r = maid.getRestrictRadius();
        if (r <= 0.0D) return true;
        // 对齐上游 EntityMaid.java:647「distSqr(home, pos) < radius²」严格小于；旧版用 <= 把恰在边界格算进家里。
        return center.distanceSq(pos) < r * r;
    }

    /**
     * 26.1 {@code TagItem.MAID_TEMPTATION_ITEM} 的 1.12.2 等价判定。
     *
     * <p>上游 tag 里 {@code minecraft:cake} 是唯一的原版项，其余都是
     * {@code #forge:cakes} / {@code kawaiidishes:*} 等模组蛋糕；1.12.2 侧
     * 既没有物品 tag 也没有这些模组，因此退化为「原版蛋糕 + 手边常见的
     * 甜味食物」，保证玩家拿着蛋糕就能触发乞食，而不用等 tag 系统。
     */
    public static boolean isTemptation(ItemStack stack) {
        if (stack.isEmpty()) return false;
        Item item = stack.getItem();
        ResourceLocation name = Item.REGISTRY.getNameForObject(item);
        return MaidFoodPolicy.isTemptation(name == null ? null : name.toString());
    }

    /**
     * 最近的可偷吃方块，对齐 26.1 {@code MaidStealEdibleMoveBlockTask}。
     *
     * <p>上游用 POI 查询、水平 {@code min(homeRadius, 5)}、竖向 2，且
     * <b>非家模式时目标必须距主人 &lt; 8 格</b>（防止女仆为了偷吃跑到天涯海角）。
     * 1.12.2 没有 {@code PoiManager}，退化为小范围立方扫描；半径取
     * {@code min(getWorkRange(), 5)} 而不是写死的 6，让任务配置面板真正生效。
     *
     * <p>可偷吃方块：上游 {@code IMaidEdibleBlock} 注册表涵盖蛋糕/野餐垫等
     * 一族模组方块。1.12.2 用 OreDictionary 的 {@code cake} 标签等价覆盖 –
     * – 所有注册进矿物词典的蛋糕类方块都可偷吃，而非只认原版蛋糕。
     */
    /**
     * 可偷吃方块判定 —— 对齐上游 {@code IMaidEdibleBlock} 注册表。
     * 1.12.2 用 OreDictionary 的 {@code cake} 标签等价：原版蛋糕直接认，
     * 其余注册进 {@code cake} 的模组蛋糕按物品实例匹配（含 wildcard metadata）。
     */
    public static boolean isEdibleCake(IBlockState state) {
        if (state == null) return false;
        Block block = state.getBlock();
        if (block == Blocks.CAKE) return true;
        Item item = Item.getItemFromBlock(block);
        if (item == null || item == Items.AIR) return false;
        // 上游 OreDictionary 的 cake 等价（保留原版/矿物词典蛋糕快速通道）。
        ItemStack blockStack = new ItemStack(block);
        if (OreDictionary.containsMatch(false, OreDictionary.getOres("cake"), blockStack)) return true;
        // r42：额外可偷吃标签由 MaidFoodPolicy 数据化驱动（默认 maid_edible，可注册扩展）。
        // containsMatch 以方块 ItemStack 匹配，兼容按 block 或 ItemBlock 注册的模组方框。
        for (String tag : MaidFoodPolicy.edibleOres()) {
            if ("cake".equals(tag)) continue;
            if (OreDictionary.containsMatch(false, OreDictionary.getOres(tag), blockStack)) return true;
        }
        return false;
    }

    /** r42：可偷吃 / 可当在家餐的方块（同 {@link #isEdibleCake}，为语义清晰保留别名）。 */
    public static boolean isEdibleBlock(IBlockState state) { return isEdibleCake(state); }

    /** 该蛋糕方块是否支持逐口 BITES（只有原版 BlockCake 有此属性）。 */
    public static boolean isBiteCake(IBlockState state) {
        return state != null && state.getBlock() == Blocks.CAKE;
    }

    private BlockPos findEdible(EntityMaid maid) {
        int radius = Math.min(5, maid.getWorkRange());
        EntityLivingBase owner = maid.getOwner();
        boolean homeMode = maid.isHomeModeEnable();
        BlockPos center = new BlockPos(maid.posX, maid.posY, maid.posZ);
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.getAllInBox(
                center.add(-radius, -2, -radius), center.add(radius, 2, radius))) {
            if (!maid.world.isBlockLoaded(pos) || !isEdibleCake(maid.world.getBlockState(pos))) continue;
            if (edibleProgress.blocked(pos, now)) continue;
            // 对齐 26.1 MaidMoveToBlockTask.searchForDestination() 的
            // maid.isWithinHome(pos)：设了家园中心+半径时，偷吃目标必须在家园内。
            // 与拾取(findPickup)/睡眠(MaidSleeping)/在家餐(findMealBlock)共用同一份
            // withinHome 规则——此前唯独偷吃漏掉这一判定，女仆会为了家园外的蛋糕
            // 越界跑走。未设家园时 withinHome 恒 true，行为不变。
            if (!withinHome(maid, pos)) continue;
            // r42：已知不可达的目标直接跳过，不把同一墙后方块反复交给 Goal 探测。
            int cx = ReachabilityPolicy.cellOf(maid.posX);
            int cz = ReachabilityPolicy.cellOf(maid.posZ);
            Boolean known = reachCache.get(pos.toLong(), now, cx, cz, homeMode);
            if (Boolean.FALSE.equals(known)) continue;
            // 26.1：非家模式时，可偷吃的目标必须在主人 8 格内
            if (!homeMode && owner != null
                    && pos.distanceSqToCenter(owner.posX, owner.posY, owner.posZ) > 64.0D) continue;
            double d = pos.distanceSqToCenter(maid.posX, maid.posY, maid.posZ);
            if (d < bestDist) {
                bestDist = d;
                best = pos.toImmutable();
            }
        }
        return best;
    }

    /**
     * 最近的掉落物，对齐 26.1 {@code MaidPickupEntitiesSensor}：
     * {@code isTame} + {@code closerThan(radius+1)} + {@code isWithinHome}
     * + {@code hasLineOfSight} 四重过滤，且半径取任务工作范围而非写死 8。
     *
     * <p>v99 只按距离挑最近的，结果女仆会隔着一堵墙、或者跑出岗位半径
     * 去捡物品 —— 玩家看到的正是「AI 傻」。上游传感器本来就有这些过滤，
     * 这里补回。视线检测用 1.12.2 的 {@code canEntityBeSeen}，成本可控
     * （只在 5 tick 一次的扫描里对候选跑）。
     */
    private net.minecraft.entity.Entity findPickup(EntityMaid maid) {
        if (!maid.isTamed()) return null;
        int radius = Math.max(2, maid.getWorkRange());
        double maxDistSq = (radius + 1.0D) * (radius + 1.0D);
        AxisAlignedBB box = maid.getEntityBoundingBox().grow(radius, 4.0D, radius);

        // 与上游 MaidPickupEntitiesSensor 一致：候选是 Entity，而不只是 EntityItem。
        // 经验球 / 落地箭 / P 点也应当成为「走过去」的目标，否则开启拾取后
        // 女仆只吸脚边 2 格，3~8 格外的经验球视而不见。
        List<net.minecraft.entity.Entity> candidates = new ArrayList<>();
        for (net.minecraft.entity.Entity entity
                : maid.world.getEntitiesWithinAABB(net.minecraft.entity.Entity.class, box)) {
            if (!com.github.tartaricacid.touhoulittlemaid.entity.task.MaidItemPickup
                    .isPickupTarget(maid, entity)) continue;
            if (!MaidTargets.available(maid, entity)) continue;
            if (maid.getDistanceSq(entity) > maxDistSq) continue;
            if (!withinHome(maid, new BlockPos(entity))) continue;
            // 上游只为可见、未落水的实体安排路径，脚边吸收单独处理。
            if (entity.isInWater() || !maid.canEntityBeSeen(entity)) continue;
            if (pickupProgress.blocked(entity.getUniqueID(), now)) continue;
            candidates.add(entity);
        }
        if (candidates.isEmpty()) return null;

        // v145：可达性过滤 —— 对齐上游 MaidPickupEntitiesTask 的
        // MaidPathFindingBFS。目标卡在栅栏外/矿洞下一层时，旧版会一直锁着它，
        // PickupGoal 每轮都朝它走、每轮都失败，玩家看到的是「女仆对着墙发呆」。
        candidates.sort(Comparator.comparingDouble(maid::getDistanceSq));
        net.minecraft.entity.Entity nearest = candidates.get(0);
        // 脚边 1.5 格内不需要寻路：正交层 absorbNearby(2.0) 会直接吸收。
        if (maid.getDistanceSq(nearest) <= 2.25D) return nearest;
        // 客户端感知只用于渲染同步，不跑 BFS（省一次扩散）。
        if (maid.world.isRemote) return nearest;
        return MaidReachability.nearestEntity(maid, candidates, radius, 4);
    }

    public EntityLivingBase owner() { return owner; }

    public double ownerDistance() { return ownerDistance; }

    /** 当前最该躲/最该打的威胁；没有则 null。 */
    public EntityLivingBase threat() { return threat; }

    public net.minecraft.entity.Entity pickup() { return wantedItem.read(now); }

    public boolean inWater() { return inWater; }

    /** 踩在火/岩浆/仙人掌上，或正在燃烧。 */
    public boolean onHazard() { return onHazard; }

    /** 主人主手是否拿着蛋糕类诱惑物（26.1 {@code MaidBegTask} 的判定输入）。 */
    public boolean ownerHoldsTemptation() { return ownerHoldsTemptation; }

    /** 附近最近的蛋糕方块，可能为 null（26.1 {@code MaidStealEdible*} 的目标）。 */
    public BlockPos edibleBlock() { return cake.read(now); }

    /** v101：附近可坐的空闲娱乐方块，可能为 null（26.1 IDLE 层 {@code MaidJoyTask} 的目标）。 */
    public BlockPos joySeat() { return seat; }

    /**
     * 是否有「近身威胁」。
     *
     * <p>半径取 8 格，对齐 26.1 {@code MaidHostilesSensor}（只把 8 格内的苦力怕
     * 列为敌对）。v48 的上下文只有 {@code boolean hostileNear}，扫描半径也是 8，
     * 但那股扫描每 tick 跑一次；现在改成 5 tick 一次并保留真实实体引用。
     */
    public boolean threatNear() {
        return threatNearNow;
    }

    /** 强制下一 tick 重新扫描（例如目标刚死、刚被攻击）。 */
    public void invalidate() {
        forgetThreat();
        forgetGround();
    }

    public boolean trackPickup(EntityMaid maid, net.minecraft.entity.Entity target) {
        if (pickupProgress.observe(target.getUniqueID(), maid.getDistance(target), now)) return true;
        rejectPickup(target);
        return false;
    }

    /** r41：抢预约失败或接近无进展时把目标 UUID 写入短期黑名单再清缓存，重扫不会立刻选回同一物品。 */
    public void rejectPickup(net.minecraft.entity.Entity target) {
        if (target != null) pickupProgress.reject(target.getUniqueID(), now);
        forgetPickup();
    }

    /**
     * r42：带共享缓存的方块可达性查询。
     *
     * <p>只在 {@code start}/{@code tick}/感知刷新中调用（{@code canUse} 保持纯读）；
     * 近距离取食点（≤1.5 格）免探测，避免 1.12.2 {@code findPath} 在「起点即最近节点」
     * 时返回 null 误判。探测结果同时供 Work/Steal/HomeMeal/Wander 复用。
     */
    public boolean reachable(EntityMaid maid, BlockPos pos) {
        if (pos == null || maid == null) return false;
        BlockPos key = pos.toImmutable();
        boolean homeMode = maid.isHomeModeEnable();
        int cx = ReachabilityPolicy.cellOf(maid.posX);
        int cz = ReachabilityPolicy.cellOf(maid.posZ);
        if (!withinHome(maid, pos)) {
            reachCache.reject(key.toLong(), now, cx, cz, homeMode);
            return false;
        }
        Boolean cached = reachCache.get(key.toLong(), now, cx, cz, homeMode);
        if (cached != null) return cached;
        boolean ok = key.distanceSqToCenter(maid.posX, maid.posY, maid.posZ) <= 2.25D
                || MaidMovement.canReach(maid, key);
        reachCache.record(key.toLong(), ok, now, cx, cz, homeMode);
        return ok;
    }

    /** r42：目标被拒或移动停滞时写一条短期「不可达」结论，供其它 Goal 共用。 */
    public void rejectReachable(EntityMaid maid, BlockPos pos) {
        if (maid == null || pos == null) return;
        reachCache.reject(pos.toImmutable().toLong(), now,
                ReachabilityPolicy.cellOf(maid.posX), ReachabilityPolicy.cellOf(maid.posZ),
                maid.isHomeModeEnable());
    }

    /** r41：不可达蛋糕写入短期位置黑名单并清缓存，下一次重扫直接给第二块可达蛋糕。 */
    public void rejectEdible(BlockPos pos) {
        if (pos != null) edibleProgress.reject(pos.toImmutable(), now);
        forgetEdible();
    }

    /** r42：供 HomeMealGoal 查询目标是否已被 r41 偷吃黑名单拒绝。 */
    public boolean edibleBlocked(BlockPos pos, long tick) {
        return pos != null && edibleProgress.blocked(pos, tick);
    }

    /** r42：把外部 canReach 探测结果写入共享缓存。 */
    public void recordReachable(EntityMaid maid, BlockPos pos, boolean reachable) {
        if (maid == null || pos == null) return;
        reachCache.record(pos.toImmutable().toLong(), reachable, now,
                ReachabilityPolicy.cellOf(maid.posX), ReachabilityPolicy.cellOf(maid.posZ),
                maid.isHomeModeEnable());
    }

    public int reachableCacheSize() { return reachCache.size(); }

    public void forgetGround() {
        pickupProgress.clear();
        edibleProgress.clear();
        reachCache.clear();
        forgetPickup();
        forgetEdible();
        seat = null;
    }

    public void forgetThreat() { hostile.forget(); }
    public void forgetPickup() { wantedItem.forget(); }
    public void forgetEdible() { cake.forget(); }
}
