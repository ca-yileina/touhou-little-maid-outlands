package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.CombatMemory;
import com.github.tartaricacid.touhoulittlemaid.ai.CreeperDoctrine;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidReachability;
import com.github.tartaricacid.touhoulittlemaid.playbook.CombatRange26;
import com.github.tartaricacid.touhoulittlemaid.playbook.FavorabilityTiers26;
import com.github.tartaricacid.touhoulittlemaid.playbook.WorkRange26;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.INpc;
import net.minecraft.entity.item.EntityArmorStand;
import net.minecraft.entity.monster.EntityCreeper;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.passive.EntityTameable;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.init.SoundEvents;
import net.minecraft.util.DamageSource;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.AxisAlignedBB;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * <b>战斗目标的选取与近战结算</b> —— 1.12.2 侧对齐 26.1
 * {@code DefaultMonsterType.canAttack} + {@code IAttackTask.findFirstValidAttackTarget}。
 *
 * <p>旧实现的问题不是「打不动」，而是<b>选错了人</b>：
 * <ul>
 *   <li>只认 {@link IMob}，于是「打主人的骷髅」和「主人正在打的僵尸」被漏掉；</li>
 *   <li>不优先 {@code getRevengeTarget()}，谁离得近打谁，被远程偷袭时先跑去追旁边的怪；</li>
 *   <li>不校验视线，隔着一整座山也能锁定，然后对着墙走一整天；</li>
 *   <li>把 {@code Items.ARROW} 当成「能射」的条件，手里攥着箭也想拉弓。</li>
 * </ul>
 *
 * <p><b>v145 再补三处与上游的差距：</b>可达性从「逐个 A* + 6 次预算」换成
 * 一次 BFS（{@link MaidReachability}，对齐 {@code MaidPathFindingBFS}）；
 * 扫描目标必须在家园范围内（对齐 {@code findFirstValidAttackTarget}）；
 * 排除盔甲架与 {@link #MAID_NO_ATTACK_TAG} 命名的生物（对齐 {@code canAttack}）。
 *
 * <p>这里把目标分成三层优先级，与上游一致：
 * <ol>
 *   <li><b>刚打过我的人</b>（{@code lastHurtByMob}，24 格内）—— 立刻反击；</li>
 *   <li><b>打过主人的人</b>（主人的 {@code lastHurtByMob}，16 格内）—— 护主；</li>
 *   <li><b>主人正在打的人</b>（主人的 {@code lastHurtMob}，16 格内）—— 协同；</li>
 *   <li>最后才是「附近可见的敌对/中立生物」扫描。</li>
 * </ol>
 *
 * <p>「中立生物」只在它攻击过主人/女仆、或主人先动手时才允许攻击；
 * 已驯服的宠物、村民、玩家一律不打 —— 上游把 {@code TamableAnimal} / {@code Npc}
 * 归为 FRIENDLY，本类保持同样的边界。
 */
public final class MaidCombatLogic {

    /** 反击半径：被谁打就追谁，但别追出半个世界。 */
    public static final double RETALIATE_RANGE = 24.0D;

    /** 护主半径：主人被打时，只有这个距离内的女仆会介入。 */
    public static final double DEFEND_RANGE = 16.0D;

    /**
     * 近战触及距离基准。上游 26.1.2 在 {@code InitAttribute.java:77} 把女仆的
     * {@code ENTITY_INTERACTION_RANGE} 属性显式设为 <b>2</b>（原版默认 3.0，女仆 mod 覆盖为 2），
     * 近战判定 {@code MaidCombatManager.isWithinMeleeAttackRange} 用 {@code distanceTo(target) < (2 + 好感加成)}。
     * 旧注释误写"对齐上游 = 3.0"（那是原版默认值、非女仆属性），据此恒多 1 格，r15 纠正为 2.0。
     */
    public static final double MELEE_REACH = 2.0D;

    /** 26.1 MaidMeleeAttack.create(20)：近战冷却基准 tick。 */
    public static final int MELEE_COOLDOWN_BASE = 20;

    /**
     * 26.1 {@code IAttackTask.MAID_NO_ATTACK_TAG}：自定义名前缀。
     *
     * <p>上游用它保护「刷怪塔里被命名的怪物」不被女仆顺手打死。1.12.2 的
     * {@code Entity#getCustomNameTag()} 语义一致，直接照抄前缀字符串 ——
     * 玩家在命名牌上打同样的前缀就能获得同一层保护。
     */
    public static final String MAID_NO_ATTACK_TAG = "MaidNoAttack";

    /** 目标扫描的垂直半径，与旧版 AABB 的 {@code grow(range, 6, range)} 一致。 */
    public static final int SCAN_Y_RANGE = 6;

    private MaidCombatLogic() {}

    /**
     * <b>按好感度浮动的近战触及距离</b>（v100）—— 对齐 26.1
     * {@code MaidCombatManager.isWithinMeleeAttackRange}：
     * {@code ENTITY_INTERACTION_RANGE + getAttackDistancePlusByPoint(favorability)}。
     *
     * <p>上游 {@code FavorabilityManager} 按好感度分档给 0/1/3/5 的距离加成，
     * 也就是养得越久、女仆越能隔着稍远一点打到怪。本工程的
     * {@code FavorabilityTiers26.Tier.attackDistancePlus()} 早就照抄了这套数值，
     * 但 v42~v99 一直把 {@link #MELEE_REACH} 写死，那个字段<b>从未被读取</b> ——
     * 好感度对战斗距离毫无影响，是典型的半成品。这里把它接上：
     * 基准 2.0（上游女仆 ENTITY_INTERACTION_RANGE 属性）+ 好感度加成，与上游一致不再额外封顶。
     */
    public static double meleeReach(EntityMaid maid) {
        int plus = FavorabilityTiers26.tierFor(maid.getFavorability()).attackDistancePlus();
        return MELEE_REACH + plus;
    }

    /**
     * 对特定目标的近战触及：苦力怕用至少 {@link CreeperDoctrine#CREEPER_MELEE_REACH}（3 格）。
     * 1.12.2 苦力怕在目标进入 3 格时点燃引信；女仆基础触及 2 格，不延长的话永远慢半拍，
     * 只能看着引信烧完。3 格与原版玩家触及一致，也让铁剑三刀能在 30 tick 引信内打完。
     */
    public static double meleeReach(EntityMaid maid, EntityLivingBase target) {
        double reach = meleeReach(maid);
        if (target instanceof EntityCreeper) return Math.max(reach, CreeperDoctrine.CREEPER_MELEE_REACH);
        return reach;
    }

    /**
     * 战斗与跟随共用的目标活动半径。近战沿用工作半径默认 16 格；
     * 远程按上游 MaidConfig 默认射程（弓 48 / 弩与弹幕 64 / 三叉戟 48）。
     */
    public static double attackLeashRadius(EntityMaid maid) {
        double meleeRange = WorkRange26.effective(maid.getRestrictRadius(), CombatRange26.MELEE_SEARCH);
        return CombatRange26.searchRadius(maid.getTaskId(), maid.getRestrictRadius(), meleeRange);
    }

    /**
     * 目标是否仍在当前攻击任务允许的范围内。
     * 近战看目标到主人（或家模式下的女仆）的距离，对齐 TaskAttack.farAway；
     * 远程看女仆到目标的距离，对齐 IRangedAttackTask.farAway（搜索半径即射程）。
     */
    public static boolean withinAttackLeash(EntityMaid maid, EntityLivingBase target) {
        if (target == null) return false;
        double radius = attackLeashRadius(maid);
        // 远程任务按上游 IRangedAttackTask.farAway：只看女仆到目标是否在武器射程内，
        // 不受家模式/岗位范围限制（否则远程女仆站在家里看不到/打不到远处目标）。
        if (CombatRange26.isRangedTask(maid.getTaskId())) {
            return maid.getDistance(target) <= radius;
        }
        if (!MaidPerception.withinHome(maid, target.getPosition())) return false;
        EntityLivingBase owner = maid.getOwner();
        double distance = maid.isHomeModeEnable() || owner == null
                ? maid.getDistance(target) : owner.getDistance(target);
        return distance <= radius;
    }

    /**
     * 决策前主动刷新战斗目标。实体写入只发生在该感知阶段，
     * Goal.canUse/canContinue 因而只负责查询状态，不会边仲裁边改黑板。
     */
    public static void refreshAttackTarget(EntityMaid maid) {
        if (!isCombatTask(maid)) return;
        EntityLivingBase target = maid.getAttackTarget();
        boolean active = !maid.isSitting() && !maid.isInBed() && MaidGoals.CombatGoal.working(maid);
        // r38：空手 / 主手没有本任务适用武器时不执行攻击任务 —— 对齐上游 TaskAttack
        // 的 StartAttacking / StopAttackingIfTargetInvalid 以 hasAssaultWeapon 为前置。
        // 先从背包尝试补一把武器；补不到就清掉目标，后续 CombatGoal 也就不会启动。
        if (active && !ensureTaskWeapon(maid)) {
            if (target != null) maid.setAttackTarget(null);
            return;
        }
        if (target != null && (!active || !isValidTarget(maid, target) || !withinAttackLeash(maid, target)
                || maid.isAbandonedTarget(target) || !passengerCanEngage(maid, target))) {
            maid.setAttackTarget(null);
            target = null;
        }
        if (!active) return;
        // 反击、护主是事件，不应等下一轮范围扫描。仅丢失普通目标时沿用扫描节流。
        EntityLivingBase urgent = priorityTarget(maid, true);
        if (urgent != null) {
            if (urgent != target) maid.setAttackTarget(urgent);
        } else if (maid.getAttackTarget() == null) {
            maid.tryRefreshAttackTarget();
        }
    }

    /**
     * <b>按攻速浮动的近战冷却</b> —— 严格对齐 26.1
     * {@code MaidMeleeAttack}：{@code attackCoolingDown = (long)(cooldown / ATTACK_SPEED)}。
     *
     * <p>1.12.2 的女仆是 {@code EntityTameable}，属性表里没有注册
     * {@code ATTACK_SPEED}，直接取属性会抛异常。因此从主手武器的
     * {@code ItemAttributeModifiers} 里读攻速 modifier，基础值取原版 4.0。
     *
     * <p><b>修复（多轮"攻击欲望低"的代码级根因）：</b>旧版先把攻速除以 4 换成
     * 「相对倍率」再除到 20 tick 基准上，等于把上游公式多乘了 4 倍 ——
     * 空手算出 20 tick（上游 5）、持剑 1.6 算出 50→被夹到 40 tick（上游 12），
     * 攻击频率只有上游的 1/3~1/4。玩家体感就是"选了攻击却半天不挥刀"。
     * 现在直接用 {@code cooldown / 真实攻速}，与上游逐字一致：
     * 空手 5 tick、铁剑 12 tick、钻石剑 12 tick。
     * 冷却夹在 [3, 30] tick，只兜底极端模组武器，正常武器完全按上游数值。
     */
    public static int meleeCooldown(EntityMaid maid) {
        // 1.12.2 的 ATTACK_SPEED 基础值是 4.0（SharedMonsterAttributes 实证），
        // 武器 modifier 是加在基础值上的绝对值——剑为 -2.4，持剑攻速 = 1.6。
        ItemStack main = maid.getHeldItemMainhand();
        double attackSpeed = 4.0D;
        if (!main.isEmpty()) {
            for (AttributeModifier mod : main.getAttributeModifiers(EntityEquipmentSlot.MAINHAND)
                    .get(SharedMonsterAttributes.ATTACK_SPEED.getName())) {
                attackSpeed += mod.getAmount();
            }
        }
        if (attackSpeed <= 0.0D) attackSpeed = 4.0D;
        // 上游：attackCoolingDown = (long)(cooldownBetweenAttacks / attackSpeed)
        long cooldown = (long) (MELEE_COOLDOWN_BASE / attackSpeed);
        return (int) Math.max(3L, Math.min(30L, cooldown));
    }

    /**
     * 对特定目标的近战冷却：对苦力怕略快（少 2 tick，下限 10 tick）。
     *
     * <p>下限 10 是对齐 1.12.2 原版受击无敌帧（{@code maxHurtResistantTime=20}，前 10 tick
     * 伤害会被忽略）：冷却 8 时第二刀正好落在无敌帧里，白挥并重置冷却；10 tick 时
     * 铁剑 20 血苦力怕三刀落在 t=0/10/20，既刀刀生效又能在 30 tick 引信内打完。
     */
    public static int meleeCooldown(EntityMaid maid, EntityLivingBase target) {
        int cooldown = meleeCooldown(maid);
        if (target instanceof EntityCreeper) return Math.max(10, cooldown - 2);
        return cooldown;
    }

    /** 是否是 5 个攻击任务之一（attack / ranged / crossbow / danmaku / trident）。 */
    public static boolean isCombatTask(EntityMaid maid) {
        String id = maid.getTaskId();
        return id != null && (id.equals("attack") || id.endsWith("_attack"));
    }

    /**
     * 26.1 {@code IMaidTask.enablePanic} 的 1.12.2 等价判定（v71 统一入口）。
     *
     * <p>攻击与灭火任务不做恐慌抖动。旧版这个判定散落在三处：
     * {@code EntityMaid.buildBrainContext}、{@code PanicGoal.panicAllowed}、
     * {@code EntityMaid.attackEntityFrom}。其中「受伤反射」那处压根没判，
     * 导致攻击任务女仆被打到半血仍写入 {@code panicTicks}，随后被
     * {@code PanicGoal.canUse()} 首行的无条件放行抢走，弃战逃跑约 7 秒；
     * 而 Brain 因 {@code panicEnabled=false} 不进 PANIC 活动，模型又不切
     * 慌乱姿态 —— 行为与渲染互相矛盾。现在三处统一读这里。
     */
    public static boolean panicAllowed(EntityMaid maid) {
        String task = maid.getTaskId();
        if (task == null) return true;
        // 上游 IAttackTask 默认 enablePanic=false（攻击/灭火/喂动物都不该被打断逃跑）。
        return !task.contains("attack") && !task.contains("extinguishing")
                && !"feed_animal".equals(task);
    }

    /**
     * 攻击任务的完整目标选择：反击 → 护主 → 协同 → 扫描。
     * 返回 {@code null} 表示这一轮没有值得打的东西。
     */
    public static EntityLivingBase findAttackTarget(EntityMaid maid) {
        // r38：没有适用武器就不索敌（含空手）。
        if (!ensureTaskWeapon(maid)) return null;
        EntityLivingBase priority = priorityTarget(maid, true);
        if (priority != null) return priority;
        // 上游先从 NEAREST_VISIBLE_LIVING_ENTITIES 选敌。没有可见敌人时保留绕墙反击。
        EntityLivingBase visible = scanNearestVisible(maid);
        return visible != null ? visible : priorityTarget(maid, false);
    }

    /** 有目标时只检查三条事件记忆，不重复做全区域 BFS。隔墙的旧仇恨不能抢走可见目标。 */
    private static EntityLivingBase priorityTarget(EntityMaid maid, boolean requireVisible) {
        EntityLivingBase attacker = maid.getRevengeTarget();
        int selfAge = CombatMemory.age(maid.ticksExisted, maid.getRevengeTimer());
        if (selfAge >= CombatMemory.EVENT_TICKS || !withinAttackLeash(maid, attacker)
                || !eligibleEvent(maid, attacker, RETALIATE_RANGE, requireVisible)) attacker = null;

        EntityLivingBase owner = maid.getOwner();
        if (!validOwner(maid, owner)) return attacker;
        EntityLivingBase ownerAttacker = owner.getRevengeTarget();
        int ownerAge = CombatMemory.age(owner.ticksExisted, owner.getRevengeTimer());
        if (ownerAge >= CombatMemory.EVENT_TICKS || !withinAttackLeash(maid, ownerAttacker)
                || !eligibleEvent(maid, ownerAttacker, DEFEND_RANGE, requireVisible)) ownerAttacker = null;
        EntityLivingBase threat = CombatMemory.defend(maid.getAttackTarget(), attacker, selfAge, ownerAttacker, ownerAge);
        if (threat != null) return threat;

        EntityLivingBase ownerTarget = owner.getLastAttackedEntity();
        if (CombatMemory.age(owner.ticksExisted, owner.getLastAttackedEntityTime()) < CombatMemory.EVENT_TICKS
                && withinAttackLeash(maid, ownerTarget)
                && eligibleEvent(maid, ownerTarget, DEFEND_RANGE, requireVisible)) return ownerTarget;
        return null;
    }

    private static boolean validOwner(EntityMaid maid, EntityLivingBase owner) {
        return owner != null && owner.world == maid.world && owner.isEntityAlive()
                && !(owner instanceof EntityPlayer player && player.isSpectator());
    }

    private static boolean eligibleEvent(EntityMaid maid, EntityLivingBase target, double range, boolean visible) {
        return isValidTarget(maid, target) && !maid.isAbandonedTarget(target)
                && maid.getDistance(target) <= range && passengerCanEngage(maid, target)
                && (!visible || maid.canEntityBeSeen(target));
    }

    /** 骑乘时没有走近目标的行为，只接受可直接攻击的目标。 */
    private static boolean passengerCanEngage(EntityMaid maid, EntityLivingBase target) {
        if (!maid.isRiding()) return true;
        return target != maid.getRidingEntity() && maid.canEntityBeSeen(target)
                && (CombatRange26.isRangedTask(maid.getTaskId()) || maid.getDistance(target) < meleeReach(maid));

    }

    /**
     * 附近可见目标扫描：只认「敌对」或「被激怒的中立」，且优先可达的目标。
     *
     * <p><b>v145 对齐上游 {@code MaidPathFindingBFS}：</b>旧版对可见候选逐个跑
     * A*（{@code MaidMovement.canReach}），再用 {@code REACH_PROBE_BUDGET}
     * 砍掉探测次数 —— 预算之外的候选<b>永远得不到评估</b>，于是「最近的 6 个
     * 都在墙后」时本轮直接放弃，哪怕第 7 个就在旁边。现在改成一次 BFS：
     * 从女仆脚下向外扩散，把整片可达区域标进集合，候选只做 O(1) 查询。
     * 候选越多，相对旧版的优势越大，也不再需要截断名单。
     *
     * <p>目标还必须落在家园范围内（{@code MaidPerception.withinHome}）——
     * 与上游 {@code findFirstValidAttackTarget} 的
     * {@code maid.isWithinHome(e.blockPosition())} 一致。旧版只按女仆周围的
     * AABB 取范围，女仆站在家园边缘时会把范围外一倍的怪也锁进来，然后
     * 一路追出工作区。
     *
     * <p>敌对生物（{@link IMob}）在排序时享 -4 的距离加权，与旧版「同距离优先敌对」一致。
     */
    public static EntityLivingBase scanNearestVisible(EntityMaid maid) {
        return scanVisible(maid, null, 0);
    }

    public static EntityLivingBase findClearShot(EntityMaid maid, EntityLivingBase blocked, double reach) {
        return scanVisible(maid, blocked, reach);
    }

    private static EntityLivingBase scanVisible(EntityMaid maid, EntityLivingBase blocked, double shotRange) {
        double range = attackLeashRadius(maid);
        double vertical = Math.min(16.0D, Math.max(SCAN_Y_RANGE, range * 0.5D));
        AxisAlignedBB box = maid.getEntityBoundingBox().grow(range, vertical, range);
        List<EntityLivingBase> candidates =
                maid.world.getEntitiesWithinAABB(EntityLivingBase.class, box);

        // 先收齐「合法 + 在家园内 + 可见」候选并按分数排序（贴脸优先、敌对加权）
        List<Scored> visible = new ArrayList<>();
        for (EntityLivingBase candidate : candidates) {
            if (blocked != null && (candidate == blocked || maid.getDistance(candidate) > shotRange)) continue;
            if (!isValidTarget(maid, candidate)) continue;
            if (!withinAttackLeash(maid, candidate)) continue;
            if (!passengerCanEngage(maid, candidate)) continue;
            // build192：跳过刚被放弃的不可达目标，打破「尝试→放弃→立刻重锁」死循环。
            // 上游无显式放弃动作，传感器独立重选；本地用短期黑名单表达同等语义。
            if (maid.isAbandonedTarget(candidate)) continue;
            // 引信危险由 MaidBrainAi 在目标仲裁前抢占，熄灭后允许重新交战。
            if (!maid.canEntityBeSeen(candidate)) continue;
            double score = maid.getDistanceSq(candidate);
            if (candidate instanceof IMob) score -= 4.0D;
            // r16 护主加权：此刻正把主人 / 同主人女仆当作攻击目标的生物优先于
            // 「恰好离得近」的怪 —— 骷髅正在瞄准主人时，先打骷髅而不是旁边路过的僵尸。
            if (targetingAlly(maid, candidate)) score -= com.github.tartaricacid.touhoulittlemaid.ai.TargetScore.DEFEND_BONUS;
            // r35 苦力怕先手：未点燃且进入先手半径的苦力怕优先清掉，别等它贴脸点引信。
            if (candidate instanceof EntityCreeper creeper
                    && CreeperDoctrine.proactiveThreat(maid.getDistanceSq(creeper), MaidCreeperDefense.armed(creeper))) {
                score -= com.github.tartaricacid.touhoulittlemaid.ai.TargetScore.CREEPER_BONUS;
            }
            visible.add(new Scored(candidate, score));
        }
        if (visible.isEmpty()) return null;
        if (blocked != null) {
            // 只复核评分最高的八个候选，避免怪群中逐个查询整条射线。
            visible.sort(Comparator.comparingDouble(s -> s.score));
            for (int i = 0; i < Math.min(8, visible.size()); i++) {
                EntityLivingBase other = visible.get(i).entity;
                if (!allyInLine(maid, other)) return other;
            }
            return null;
        }
        if (visible.size() == 1) return visible.get(0).entity;
        visible.sort(Comparator.comparingDouble(s -> s.score));

        // 优先挑「可达」的目标，避免锁一个隔着峡谷/深坑的怪然后一路追。
        // build182：但可达性<b>不能</b>当硬过滤 —— 上游 IAttackTask 的
        // findFirstValidAttackTarget 是 findClosest(canAttack && isWithinHome)，
        // 没有 BFS 可达性要求（BFS 是 MaidPathFindingBFS 用于找农活/床位的方块，
        // 从不参与攻击索敌）。旧实现只要 reach.isUsable()==false 或全部不可达就
        // return null，而 getStart() 在女仆跳跃/悬空/与目标碰撞重叠时会返回 null，
        // 于是「僵尸贴脸 0.9 格、可见、在家园内」也会索敌为空 —— 实测日志
        // （build183 melee_damage t=80）正是 found=null / zombieD=0.9。
        // 现在改为「可达优先、不可达则退回最近的可见候选」，让寻路去尝试接近，
        // 实在走不到由 AttackTaskExecutor 的 chaseNoPathTicks 放弃重选。
        if (maid.isRiding()) return visible.get(0).entity;
        if (range <= 24.0D) {
            try (MaidReachability reach = MaidReachability.around(maid, (int) Math.ceil(range), SCAN_Y_RANGE)) {
                if (reach.isUsable()) {
                    for (Scored s : visible) {
                        if (reach.canReach(MaidReachability.probePos(maid, s.entity))) {
                            return s.entity;
                        }
                    }
                }
            }
        }
        // 退化路径：BFS 不可用或本轮没有可达候选 —— 返回最近的可见合法目标。
        return visible.get(0).entity;
    }

    /** 候选目标 + 距离分数（仅扫描期使用，避免额外建 Map）。 */
    private record Scored(EntityLivingBase entity, double score) {}

    /**
     * 护主加权（r16）：候选此刻的攻击目标是主人或同主人的女仆时，从距离平方里
     * 扣掉 {@link com.github.tartaricacid.touhoulittlemaid.ai.TargetScore#DEFEND_BONUS}。
     */
    private static boolean targetingAlly(EntityMaid maid, EntityLivingBase candidate) {
        // getAttackTarget() 在 1.12.2 定义于 EntityLiving（EntityLivingBase 没有攻击目标）。
        if (!(candidate instanceof net.minecraft.entity.EntityLiving living)) return false;
        EntityLivingBase victim = living.getAttackTarget();
        EntityLivingBase owner = maid.getOwner();
        return com.github.tartaricacid.touhoulittlemaid.ai.TargetScore.threatensAlly(
                victim != null && victim == owner,
                victim instanceof EntityMaid other ? other.getOwnerId() : null,
                maid.getOwnerId());
    }

    /**
     * 目标合法性 —— 与 26.1 {@code IAttackTask.canAttack} / {@code DefaultMonsterType} 对齐。
     *
     * <p>注意这里<b>不</b>判断距离、视线与家园范围，那是调用方的事：
     * 反击目标允许隔着墙先记仇，扫描目标才要求可见且在范围内。
     *
     * <p>v145 补上三处上游有、本地没有的排除：
     * <ul>
     *   <li>{@link EntityArmorStand}：1.12.2 的盔甲架是 {@code EntityLivingBase}，
     *       横扫的 AABB 会把它圈进来；上游 {@code canAttack} 明确排除。</li>
     *   <li>{@link #MAID_NO_ATTACK_TAG} 命名前缀：刷怪塔的怪不该被顺手打死，
     *       这是上游给玩家留的「别打」开关。</li>
     *   <li>{@code target == maid} 之外的「同主人女仆」已在下面处理。</li>
     * </ul>
     */
    public static boolean isValidTarget(EntityMaid maid, EntityLivingBase target) {
        if (target == null || target == maid || target.isDead || !target.isEntityAlive()) return false;
        if (target.world != maid.world || target instanceof EntityMaid) return false;
        // 玩家永远不打（即使玩家打了女仆，26.1 也不把玩家列为可攻击目标）
        if (target instanceof EntityPlayer) return false;
        // 盔甲架是 EntityLivingBase，不排除会被横扫误伤
        if (target instanceof EntityArmorStand) return false;
        // 命名牌保护：名称以 MaidNoAttack 开头的生物一律不打
        String customName = target.getCustomNameTag();
        if (customName != null && customName.startsWith(MAID_NO_ATTACK_TAG)) return false;
        // 只把「已驯服」的宠物列为 FRIENDLY。未驯服的狼/豹猫若先攻击女仆，
        // 属于「它先动手」的中立生物，必须允许反击 —— 旧版对 EntityTameable
        // 一刀切 return false，导致被野狼咬时女仆全程不还手。
        if (target instanceof EntityTameable tameable && tameable.isTamed()) return false;
        if (target instanceof INpc) return false;
        // 同记分板队伍的友军一律不打（对齐上游 maid.isAlliedTo 的 1.12.2 等价）。
        // 无队伍时 isOnSameTeam 返回 false，不影响既有行为；队伍里被 IMob 分类的
        // 友方生物只会在 isOnSameTeam 为 true 时被这里挡下，不会误伤队友。
        if (maid.isOnSameTeam(target)) return false;

        Entity owner = maid.getOwner();
        if (owner != null && target == owner) return false;
        if (maid.isOwnedBy(target)) return false;

        // 玩家显式配置的攻击类型（对齐上游 AttackListData.attackGroups / DefaultMonsterType.canAttack）：
        // FRIENDLY 一律不打；HOSTILE 即使非 IMob 也主动打；NEUTRAL 只反击，未配置才看 IMob。
        // 放在所有硬性排除之后，确保玩家/主人/队友/命名保护不会被配置绕过。
        String entityId = net.minecraft.entity.EntityList.getEntityString(target);
        com.github.tartaricacid.touhoulittlemaid.playbook.MonsterType26 configured =
                maid.attackTypeOf(entityId);
        if (configured == com.github.tartaricacid.touhoulittlemaid.playbook.MonsterType26.FRIENDLY) {
            return false;
        }
        if (configured == com.github.tartaricacid.touhoulittlemaid.playbook.MonsterType26.HOSTILE) {
            return true;
        }

        if (configured == com.github.tartaricacid.touhoulittlemaid.playbook.MonsterType26.NEUTRAL) {
            return isProvoked(maid, target);
        }
        if (target instanceof IMob) return true;

        // 中立生物：只有「它先动手」或「主人先动手」才允许
        return isProvoked(maid, target);
    }

    /**
     * r39：当前战斗任务「可以开战」的前置 —— 修复 r38 把战斗做差的回归。
     *
     * <p>r38 要求「主手正拿着本任务最理想武器」（远程必须弓、弹幕必须御币、近战必须带
     * ATTACK_DAMAGE 属性），否则一律停战。这把 r37 的近战退路一起堵死了：拿着剑的远程
     * 女仆、弓/御币用坏的远程女仆全部变成站桩不动 —— 用户反馈「战斗逻辑变差」。
     *
     * <p>用户真正要的是「<b>空手</b>不攻击」。因此这里分三层（对齐上游 StartAttacking 只拦
     * 「手里没东西」，同时保留 r37 的进攻性）：
     * <ol>
     *   <li>主手已有本任务理想武器 → 直接开战（远程走专属弹道）；</li>
     *   <li>否则背包有理想武器 → 自动换装开战（保留旧版「从背包补武器」体验）；</li>
     *   <li>否则主手只要还拿着<b>任意物品</b> → 开战，由 {@code AttackTaskExecutor.tick}
     *       按 {@code canShoot=false} 退回近战结算（伤害走好感度+主手物品属性）；</li>
     *   <li>真正空手（主手空 + 背包也无任何理想武器）→ 返回 false，不索敌、不攻击。</li>
     * </ol>
     */
    public static boolean ensureTaskWeapon(EntityMaid maid) {
        // (1) 主手已是本任务理想武器（远程=弓/弩/三叉戟/法杖，近战=带攻击加值的武器，弹幕=御币）
        if (hasTaskWeapon(maid)) {
            return true;
        }
        String taskId = maid.getTaskId();
        // (2) 背包里有理想武器 → 换到主手，启用专属弹道（保留旧版自动补武器体验）
        if (maid.equipFromBackpack(stack -> com.github.tartaricacid.touhoulittlemaid.entity.task
                .AttackTaskExecutor.isTaskWeapon(taskId, stack))) {
            return com.github.tartaricacid.touhoulittlemaid.entity.task.AttackTaskExecutor
                    .isTaskWeapon(taskId, maid.getHeldItemMainhand());
        }
        // (3) 主手还拿着别的东西 → 允许开战（执行器按 canShoot=false 退回近战）。
        //     若能从背包换上更好的近战武器就顺手升级，否则维持手持物品近战。
        if (!maid.getHeldItemMainhand().isEmpty()) {
            maid.equipFromBackpack(MaidCombatLogic::isAssaultWeapon);
            return true;
        }
        // (4) 主手空。只在背包里还能摸到武器时补一把；摸不到才是真正「空手」→ 不攻击。
        return maid.equipFromBackpack(stack ->
                com.github.tartaricacid.touhoulittlemaid.entity.task.AttackTaskExecutor
                        .isTaskWeapon(taskId, stack) || MaidCombatLogic.isAssaultWeapon(stack));
    }

    /**
     * r39：只读判定 —— 女仆此刻是否「能打」。主手有任意物品，或背包里摸得出武器即为 true，
     * 不要求手里正拿本任务理想武器（否则拿剑的远程女仆、破弓女仆、空手但背包有剑的女仆
     * 都会被误判为不能战，正是 r38 战斗变差的根因）。供苦力怕补刀 / 护主锁定这类
     * <b>不经过执行器自动换装</b>的旁路决策复用，且不产生装备副作用。
     */
    public static boolean canEngage(EntityMaid maid) {
        if (!maid.getHeldItemMainhand().isEmpty()) return true;
        String taskId = maid.getTaskId();
        net.minecraft.inventory.IInventory inv = maid.getMaidInventory();
        if (inv != null) {
            for (int i = 0; i < inv.getSizeInventory(); i++) {
                ItemStack stack = inv.getStackInSlot(i);
                if (!stack.isEmpty() && (com.github.tartaricacid.touhoulittlemaid.entity.task
                        .AttackTaskExecutor.isTaskWeapon(taskId, stack) || isAssaultWeapon(stack))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 只读判定：主手是否正拿着当前战斗任务的理想武器（空手 / 非本任务武器均为 false）。 */
    public static boolean hasTaskWeapon(EntityMaid maid) {
        String taskId = maid.getTaskId();
        return com.github.tartaricacid.touhoulittlemaid.entity.task.AttackTaskExecutor
                .isTaskWeapon(taskId, maid.getHeldItemMainhand());
    }

    /** 主手是否持有带 ATTACK_DAMAGE 属性的攻击性武器（对齐 TaskAttack.isWeapon / hasAssaultWeapon）。 */
    public static boolean isAssaultWeapon(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        return !stack.getAttributeModifiers(EntityEquipmentSlot.MAINHAND)
                .get(SharedMonsterAttributes.ATTACK_DAMAGE.getName()).isEmpty();
    }

    /**
     * 女仆的远程/近战攻击是否应放过该友方目标 —— 对齐 EntityDanmaku.onHitEntity 的友伤规则：
     * 不打任何玩家、同主人/同队的女仆、主人或同队的宠物，以及配对主人自己的宠物。
     */
    public static boolean isFriendlyFire(EntityMaid maid, Entity target) {
        if (target == null || target == maid) return true;
        if (target instanceof EntityPlayer) return true;
        if (target instanceof EntityMaid other) {
            if (maid.getOwnerId() != null && maid.getOwnerId().equals(other.getOwnerId())) return true;
            return maid.isOnSameTeam(other);
        }
        if ((target instanceof EntityLivingBase living && maid.isOwner(living))
                || maid.isOnSameTeam(target)) {
            return true;
        }
        if (target instanceof EntityTameable tame && tame.isTamed()) {
            Entity owner = tame.getOwner();
            if (owner != null) {
                if (owner == maid.getOwner() || maid.isOnSameTeam(owner)) return true;
                if (maid.getOwnerId() != null && maid.getOwnerId().equals(owner.getUniqueID())) return true;
            }
        }
        return false;
    }

    /** 发射前复核直线通道。弹道散布及发射后移动仍由命中事件兜底。 */
    public static boolean allyInLine(EntityMaid maid, EntityLivingBase target) {
        var start = maid.getPositionEyes(1.0F);
        var end = new net.minecraft.util.math.Vec3d(target.posX, target.posY + target.height * 0.5D, target.posZ);
        var bounds = new AxisAlignedBB(start, end).grow(0.35D);
        for (EntityLivingBase other : maid.world.getEntitiesWithinAABB(EntityLivingBase.class, bounds)) {
            if (other == maid || other == target || !other.isEntityAlive() || !other.canBeCollidedWith()) continue;
            if (other instanceof EntityPlayer player && player.isSpectator()) continue;
            if (!(other instanceof EntityMaid) && !isFriendlyFire(maid, other)) continue;
            var box = other.getEntityBoundingBox().grow(0.15D);
            if (box.contains(start) || box.calculateIntercept(start, end) != null) return true;
        }
        return false;
    }

    private static boolean isProvoked(EntityMaid maid, EntityLivingBase target) {
        if (target == maid.getRevengeTarget()
                && CombatMemory.age(maid.ticksExisted, maid.getRevengeTimer()) < CombatMemory.EVENT_TICKS) return true;
        EntityLivingBase owner = maid.getOwner();
        if (!validOwner(maid, owner)) return false;
        return (target == owner.getRevengeTarget()
                && CombatMemory.age(owner.ticksExisted, owner.getRevengeTimer()) < CombatMemory.EVENT_TICKS)
                || (target == owner.getLastAttackedEntity()
                && CombatMemory.age(owner.ticksExisted, owner.getLastAttackedEntityTime()) < CombatMemory.EVENT_TICKS);
    }

    /**
     * 近战一 tick：靠近 → 挥击 → 冷却。
     *
     * <p>r35 苦力怕条令：已点燃且下一刀砍不死的苦力怕不贴近（保持杀伤圈外
     * {@link CreeperDoctrine#STANDOFF_BUFFER} 的缓冲）；能一刀带走才进入正常挥击。
     * 真正的撤离由 {@code MaidBrainAi} 的正交层统一负责（含攻击任务）。
     * <ul>
     *   <li>目标在墙后时继续寻路，但不会隔墙造成伤害；</li>
     *   <li>冷却期间只走位，不空挥（swingArm 会触发手臂动画与音效）。</li>
     * </ul>
     */
    public static boolean meleeTick(EntityMaid maid, EntityLivingBase target) {
        if (target == null || !isValidTarget(maid, target)) return false;

        double dist = maid.getDistance(target);
        // v100：触及距离随好感度浮动（上游 isWithinMeleeAttackRange）；苦力怕取至少 3 格
        double reach = meleeReach(maid, target);
        // r35 苦力怕条令：对已点燃且下一刀砍不死的苦力怕，近战不贴近 —— 已在
        // 缓冲内就后退，已在缓冲外就原地等待（不主动追引信）。能一刀带走才走正常挥击。
        if (target instanceof EntityCreeper creeper && MaidCreeperDefense.armed(creeper)
                && !MaidCreeperDefense.canFinish(maid, creeper)) {
            if (maid.isRiding()) return true;
            double keep = CreeperDoctrine.blastRadius(creeper.getPowered()) + CreeperDoctrine.STANDOFF_BUFFER;
            if (CreeperDoctrine.keepStandoff(dist * dist, true, creeper.getPowered(), false)) {
                MaidMovement.dodgeAwayFrom(maid, creeper, keep);
            } else {
                maid.getNavigator().clearPath();
            }
            maid.getLookHelper().setLookPositionWithEntity(target, 30.0F, 30.0F);
            return true;
        }
        // v154 修「隔墙卡死」：上游把寻路（SetWalkTargetFromAttackTargetIfTargetOutOfReach）
        // 与挥击（MaidMeleeAttack）拆成两个独立 behavior —— 挥击要求目标在
        // NEAREST_VISIBLE_LIVING_ENTITIES（等价 canEntityBeSeen），但寻路不受可见性阻断。
        // 旧版把两者合在一起且顺序写反：dist<=reach 就 clearPath()，再判 !canSee 直接
        // return，于是「目标在触及距离内却隔墙」时既不寻路绕行、也不累加放弃计时
        // （AttackTaskExecutor 的 chaseNoPathTicks 只在 dist>reach 时累加），女仆
        // 每 tick 清路径→看一眼墙→不动，永久卡死。现在把「够不着」与「看不见」
        // 合并进同一个靠近分支：两者任一成立就持续朝目标寻路，只有既够得着又
        // 看得见才 clearPath + 挥击，墙后的目标会被引擎绕行而不是原地发呆。
        if (CombatRange26.needsApproach(dist, reach, false, maid.canEntityBeSeen(target))) {
            if (maid.isRiding()) return false;
            if (maid.getNavigator().noPath() || maid.ticksExisted % 5 == 0) {
                maid.getNavigator().tryMoveToEntityLiving(target, 1.15D);
            }
            maid.getLookHelper().setLookPositionWithEntity(target, 30.0F, 30.0F);
            return true;
        }

        maid.getNavigator().clearPath();
        maid.getLookHelper().setLookPositionWithEntity(target, 30.0F, 30.0F);
        // v100：对齐 26.1 MaidMeleeAttack —— 目标必须在可见实体列表里才挥击。
        // 上面已把不可见并入靠近分支，这里能走到的一定可见，保留一次防御性检查。
        if (!maid.canEntityBeSeen(target)) return true;
        if (maid.isMeleeReady()) {
            // 用挥击时的装备计算冷却，末次命中损坏装备也不能提前出手；苦力怕用连斩冷却。
            maid.setMeleeCooldown(meleeCooldown(maid, target));
            maid.swingArm(EnumHand.MAIN_HAND);
            float dealt = attackDamage(maid, target);
            boolean hit = target.attackEntityFrom(DamageSource.causeMobDamage(maid), dealt);
            if (hit) {
                applyMeleeKnockback(maid, target);
                sweepAttack(maid, target, dealt);
                var weapon = maid.getHeldItemMainhand();
                if (com.github.tartaricacid.touhoulittlemaid.compat.SlashBladeCompat.isBlade(weapon)) {
                    weapon.getItem().hitEntity(weapon, target, maid);
                    maid.getMaidEquipment().markDirty();
                } else {
                    damageWeapon(maid);
                }
            }
        }
        return true;
    }

    /**
     * 近战命中后的击退，强度随主手武器的「冲击」附魔增长。
     *
     * <p>r35：对苦力怕不击退 —— 每刀把苦力怕推出触及会让 30 tick 引信内打不完三刀，
     * 女仆被迫撤退、苦力怕反而炸出来；贴身连斩是女仆对苦力怕的专属处理。
     */
    private static void applyMeleeKnockback(EntityMaid maid, EntityLivingBase target) {
        if (target instanceof EntityCreeper) return;
        int kb = net.minecraft.enchantment.EnchantmentHelper
                .getEnchantmentLevel(net.minecraft.init.Enchantments.KNOCKBACK, maid.getHeldItemMainhand());
        float strength = 0.35F + kb * 0.5F;
        knockAway(maid, target, strength);
    }

    private static void knockAway(EntityMaid maid, EntityLivingBase target, float strength) {
        // 1.12.2 knockBack 从速度中减去传入方向。重叠时不能传入零向量。
        double dx = maid.posX - target.posX;
        double dz = maid.posZ - target.posZ;
        if (dx * dx + dz * dz > 1.0E-8D) target.knockBack(maid, strength, dx, dz);
    }

    /**
     * 横扫攻击（v120）—— 对齐 26.1 {@code MaidCombatManager.doSweepHurt}。
     *
     * <p>上游语义：主手是剑时，命中主目标后对周围一圈<b>其它敌对生物</b>造成
     * 溅射伤害 + 击退，并播横扫音效/粒子。范围取
     * {@code target.boundingBox.inflate(sweepRange, max(sweepRange/4,0.25), sweepRange)}，
     * sweepRange 由好感度分档（1/2/3/4）。1.12.2 无 sweepingDamageRatio 属性，
     * 用固定 50% 主手伤害作为溅射（上游 ratio 默认 0.15 * ATTACK_DAMAGE 再 +1，
     * 这里取更直观的一半主目标伤害），只打非友方、非自己的可见目标。
     */
    private static void sweepAttack(EntityMaid maid, EntityLivingBase mainTarget, float mainDamage) {
        ItemStack main = maid.getHeldItemMainhand();
        if (main.isEmpty() || !(main.getItem() instanceof ItemSword)) return;

        double range = FavorabilityTiers26.sweepRangeFor(maid.getFavorability());
        float sweepDamage = Math.max(1.0F, mainDamage * 0.5F);
        AxisAlignedBB box = mainTarget.getEntityBoundingBox()
                .grow(range, Math.max(range / 4.0D, 0.25D), range);
        List<EntityLivingBase> around = maid.world.getEntitiesWithinAABB(EntityLivingBase.class, box);
        boolean hitAny = false;
        for (EntityLivingBase e : around) {
            if (e == maid || e == mainTarget || !isValidTarget(maid, e)) continue;
            if (!withinAttackLeash(maid, e) || !maid.canEntityBeSeen(e)) continue;
            if (!e.attackEntityFrom(DamageSource.causeMobDamage(maid), sweepDamage)) continue;
            knockAway(maid, e, 0.4F);
            hitAny = true;
        }
        if (hitAny) {
            maid.world.playSound(null, maid.posX, maid.posY, maid.posZ,
                    SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, SoundCategory.PLAYERS, 1.0F, 1.0F);
            // v155：补横扫弧光粒子 —— 对齐上游 doSweepHurt 的
            // spawnSweepAttackParticle()。旧版只播音效没粒子，玩家看到剑挥过去
            // 有声音却没有横扫特效。1.12.2 用 SWEEP_ATTACK 粒子在命中目标处发一道。
            maid.world.spawnParticle(net.minecraft.util.EnumParticleTypes.SWEEP_ATTACK,
                    mainTarget.posX, mainTarget.posY + mainTarget.height * 0.5D, mainTarget.posZ,
                    0.0D, 0.0D, 0.0D);
        }
    }

    /**
     * 近战伤害结算 —— 对齐上游 {@code maid.getAttributeValue(ATTACK_DAMAGE)} 的构成。
     *
     * <p>上游女仆的 {@code ATTACK_DAMAGE} 属性基础值按好感度分档（2/3/4/6），
     * 主手武器的 {@code ItemAttributeModifiers} 会以 modifier 形式叠上去，
     * 所以「换一把更好的剑 → 打得更疼」是属性系统自动完成的。
     *
     * <p>1.12.2 侧不能照抄：{@code ATTACK_DAMAGE} 只由 {@code EntityMob}
     * 在 {@code applyEntityAttributes} 里注册，女仆是 {@code EntityTameable}
     * 的子类，属性表里根本没有这一项 —— 直接 {@code getEntityAttribute} 会抛
     * {@code IllegalArgumentException}，物品 modifier 也就永远没有落点。
     * <b>这就是「给了钻石剑也没用」的根因</b>：旧实现只返回好感度档位，
     * 武器完全不参与运算。
     *
     * <p>因此这里手工复刻属性系统的结算顺序：基础值 → ADDITION →
     * MULTIPLY_BASE → MULTIPLY_TOTAL，最后叠加附魔（锋利/亡灵杀手/节肢杀手
     * 走 {@code getModifierForCreature}，与玩家打怪的算法一致）。
     */
    public static float attackDamage(EntityMaid maid) {
        return attackDamage(maid, null);
    }

    public static float attackDamage(EntityMaid maid, EntityLivingBase target) {
        float base = FavorabilityTiers26.tierFor(maid.getFavorability()).attackDamage();
        ItemStack main = maid.getHeldItemMainhand();
        if (main.isEmpty()) return base;

        // v155 修属性结算顺序 —— 原版 ModifiableAttributeInstance.computeValue
        // 的字节码（javap -c 已核实）是「分三组、按 op0→op1→op2 顺序」结算：
        //   d1 = base + Σ(op0)
        //   d3 = d1; op1: d3 += d1 * amount;  op2: d3 *= (1 + amount)
        // 旧实现用单循环按 multimap 迭代顺序混合处理，且 op1 乘的是裸 base
        // （应乘含 op0 的 d1）、op2 只乘 bonus（漏了 base），两者都不对齐：
        //   - 第三方武器若带 op1/op2 的 ATTACK_DAMAGE modifier，伤害与原版不符；
        //   - op2 排在 op0 之前时 bonus 还是 0，乘完仍是 0，结果更错。
        // 原版原装武器全是 op0，所以日常不易察觉，但这是确凿的数值缺陷。
        // 先收集到列表，再三趟固定顺序结算 —— 与 computeValue 逐字节同构。
        List<AttributeModifier> mods = new ArrayList<>(main
                .getAttributeModifiers(EntityEquipmentSlot.MAINHAND)
                .get(SharedMonsterAttributes.ATTACK_DAMAGE.getName()));

        double d1 = base;
        for (AttributeModifier m : mods) {
            if (m.getOperation() == 0) d1 += m.getAmount();
        }
        double d3 = d1;
        for (AttributeModifier m : mods) {
            if (m.getOperation() == 1) d3 += d1 * m.getAmount();
        }
        for (AttributeModifier m : mods) {
            if (m.getOperation() == 2) d3 *= 1.0D + m.getAmount();
        }

        // 没有具体目标时按 UNDEFINED 结算：锋利对所有生物都生效，
        // 只有亡灵杀手 / 节肢杀手需要目标类型，取不到就自然为 0。
        net.minecraft.entity.EnumCreatureAttribute creature =
                target == null ? net.minecraft.entity.EnumCreatureAttribute.UNDEFINED
                        : target.getCreatureAttribute();
        d3 += net.minecraft.enchantment.EnchantmentHelper.getModifierForCreature(main, creature);
        // 空手时 base 至少 2，武器加成只增不减；下限 1 防负数配置
        return (float) Math.max(1.0D, d3);
    }

    /**
     * 主手武器损耗 1 点耐久（上游每次攻击都会 {@code hurtAndBreak}）。
     * 1.12.2 的 {@code EntityLivingBase#attackEntityAsMob} 里有这段，
     * 但我们的伤害是手写结算，得自己补 —— 否则剑永远不会坏。
     */
    /** 供喂动物等非 Combat 任务的近战分支复用主手耐久损耗。 */
    public static void damageMainHand(EntityMaid maid) {
        damageWeapon(maid);
    }

    private static void damageWeapon(EntityMaid maid) {
        ItemStack main = maid.getHeldItemMainhand();
        if (main.isEmpty() || !main.isItemStackDamageable()) return;
        main.damageItem(1, maid);
        // 损坏后可能变成空堆，写回装备栏才能同步到客户端
        maid.setItemStackToSlot(EntityEquipmentSlot.MAINHAND,
                main.isEmpty() ? ItemStack.EMPTY : main);
    }

    /** 逃生传感器只在可见范围内选最近的苦力怕，旧受伤记忆不能遮住眼前的危险。 */
    public static EntityLivingBase nearestThreat(EntityMaid maid) {
        double nearestSq = 8.0D * 8.0D;
        EntityLivingBase nearest = null;
        AxisAlignedBB box = maid.getEntityBoundingBox().grow(8.0D);
        for (EntityCreeper creeper : maid.world.getEntitiesWithinAABB(EntityCreeper.class, box)) {
            double distanceSq = maid.getDistanceSq(creeper);
            if (distanceSq <= nearestSq && creeper.isEntityAlive() && maid.canEntityBeSeen(creeper)) {
                nearest = creeper;
                nearestSq = distanceSq;
            }
        }
        if (nearest != null) return nearest;
        EntityLivingBase attacker = maid.getRevengeTarget();
        if (CombatMemory.age(maid.ticksExisted, maid.getRevengeTimer()) >= CombatMemory.EVENT_TICKS) return null;
        if (attacker == null || attacker == maid || attacker == maid.getOwner()
                || attacker.world != maid.world || !attacker.isEntityAlive()
                || maid.isOnSameTeam(attacker) || maid.getDistance(attacker) > RETALIATE_RANGE) return null;
        return attacker;
    }
}
