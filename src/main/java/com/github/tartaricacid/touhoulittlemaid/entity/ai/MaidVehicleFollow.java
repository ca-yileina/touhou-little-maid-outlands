package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntitySit;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;

import java.util.WeakHashMap;

/**
 * <b>载具跟随</b> —— 对齐 26.1 {@code MaidFollowOwnerVehicleTask}。
 *
 * <p>上游行为：主人上载具（船/马/矿车）且在 3 格内时，女仆主动坐上<b>同一辆</b>
 * 载具同行；主人下载具后，附近的女仆也跟着下来。要求载具还有空座位
 * （上游 {@code tlmCanAddPassenger}）、跟随模式、可移动、非坐/睡/栓绳状态。
 *
 * <p><b>平台差异与等价实现</b>：
 * <ul>
 *   <li>1.12.2 玩家「控制的载具」就是 {@code player.getRidingEntity()}，
 *       没有 1.21 的 {@code getControlledVehicle}；</li>
 *   <li>座位容量：直接 {@code maid.startRiding(vehicle)}，由原生的
 *       {@code canFitPassenger} 拒绝满座（返回 false），无需 mixin 暴露；</li>
 *   <li>玩家下船有约 60 tick 冷却，上游据此限定「只有冷却期内才主动下船」。
 *       1.12.2 无此 mixin 钩子，这里用一段短冷却 + 距离框定，避免女仆在主人
 *       只是换座位时被反复上下载具。</li>
 * </ul>
 *
 * <p><b>与本地现有骑乘的边界</b>：女仆骑玩家肩膀（Saddle，载体是
 * {@link EntityPlayer}）和坐娱乐方块（{@link EntitySit}）都<b>不</b>由本类管理，
 * 交由原来的 {@code processInteract} / {@code keepTickingWhileRiding} 处理，
 * 防止「主人站着时把肩上的女仆 dismount 掉」这类误伤。
 *
 * <p>本类是正交反射，由 {@code MaidBrainAi.updateTask()} 在骑乘挂起判断之前
 * 每 tick 调用：先决定上/下载具，随后已有的 suspend 逻辑会让骑乘中的女仆暂停
 * 大脑仲裁，避免导航把乘客从载具上拽下来。
 *
 * @upstream 26.1 entity/ai/brain/task/MaidFollowOwnerVehicleTask.java
 */
public final class MaidVehicleFollow {

    /** 上游 {@code RANGE = 3}：主人载具/主人本人在 3 格内才上/下。 */
    private static final double RANGE = 3.0D;
    /** 玩家下船冷却的近似：给一小段防抖，避免换座瞬间反复上下。 */
    private static final int DISMOUNT_COOLDOWN = 20;

    /** 每只女仆的私有状态：记录的载具 + 卸载冷却。WeakHashMap 随实体回收。 */
    private static final WeakHashMap<EntityMaid, State> STATES = new WeakHashMap<>();

    private MaidVehicleFollow() {}

    private static final class State {
        /** 上一次跟随的载具（用于确认「这是主人让上的载具」）。 */
        Entity followedVehicle;
        /** 卸载防抖计时。 */
        int cooldown;
    }

    private static State state(EntityMaid maid) {
        return STATES.computeIfAbsent(maid, k -> new State());
    }

    /**
     * 每 tick 调用。返回是否发生了上/下载具（供调用方决定是否跳过本 tick 的导航）。
     */
    public static boolean tick(EntityMaid maid) {
        if (maid.world == null || maid.world.isRemote) return false;

        State st = state(maid);
        if (st.cooldown > 0) st.cooldown--;

        // 门控：对齐上游 maidStateConditions / ownerStateConditions。
        // 注意：骑乘中的女仆也要能处理「下载具」，所以 isRiding 不能在总门控里排除。
        // 1.12.2 的 isLeashed 在 MCP stable_39 无公开访问器，且被栓住的女仆本就不
        // 会跟随，故省略该判定（行为等价，避免依赖不存在的 API）。
        // 对齐上游 MaidFollowOwnerVehicleTask.maidStateConditions：家模式、坐下、睡眠、
        // 或「不可骑乘」配置都不得跟随上/下载具。
        if (maid.isSitting() || maid.isInBed() || maid.isHomeModeEnable() || !maid.isRideable()) {
            return false;
        }
        EntityLivingBase owner = maid.getOwner();
        if (owner == null || !owner.isEntityAlive()) return false;
        if (!(owner instanceof EntityPlayer player) || player.isSpectator()) return false;

        Entity ownerVehicle = player.getRidingEntity();
        Entity maidVehicle = maid.getRidingEntity();
        boolean onManagedVehicle = isManagedVehicle(maidVehicle);

        // 危险（苦力怕贴近/处于恐慌）时对齐 26.1 MaidRunAwayTask：
        // 先按 shouldLeaveMountOrSitForDanger 决定是否下车（与玩家同乘玩家控制
        // 的载具时不下车）；EntitySit 由 keepTickingWhileRiding 交给 PanicGoal 处理。
        if ((maidVehicle != null || ownerVehicle != null) && dangerNear(maid)) {
            if (maidVehicle != null && !(maidVehicle instanceof EntitySit)
                    && maid.shouldLeaveMountOrSitForDanger()) {
                maid.dismountRidingEntity();
                maid.getNavigator().clearPath();
                st.followedVehicle = null;
                st.cooldown = DISMOUNT_COOLDOWN;
                return true;
            }
            return false;
        }

        if (ownerVehicle == null) {
            // 主人不在载具上：若女仆正骑着「我们跟随上去的载具」就跟着下来。
            // build194（对齐上游 MaidFollowOwnerVehicleTask 的停止条件）：旧版额外要求
            // maid.getDistance(owner) < RANGE(3)，主人一下车就走远时该条件永久不成立，
            // 女仆会一直留在船上随船漂移。下车主判据应是「主人已下车」这一事实本身；
            // DISMOUNT_COOLDOWN(20 tick) 已足够防换座位抖动，不必再叠距离门槛。
            // 肩膀(EntityPlayer)/娱乐方块(EntitySit)由 onManagedVehicle 排除。
            if (onManagedVehicle && st.followedVehicle == maidVehicle && st.cooldown <= 0) {
                maid.dismountRidingEntity();
                maid.getNavigator().clearPath();
                st.followedVehicle = null;
                st.cooldown = DISMOUNT_COOLDOWN;
                return true;
            }
            return false;
        }

        // 女仆已经和主人同乘一辆：无需动作，记下引用以便之后同步下车。
        if (maidVehicle == ownerVehicle) {
            st.followedVehicle = ownerVehicle;
            return false;
        }

        // 女仆已经骑着「任何」别的实体（肩膀 EntityPlayer / 娱乐坐垫 EntitySit /
        // 别人的船）：一律不抢占。此前只判 onManagedVehicle，而肩膀与坐垫恰被
        // isManagedVehicle 排除，于是会漏过这里、在下方 startRiding 把女仆从
        // 主人肩膀或坐垫上强行拽到载具上。
        if (maidVehicle != null && maidVehicle != ownerVehicle) {
            // r19：主人换乘另一辆车时，若女仆还坐在「上一辆跟随上去的车」里，先下车；
            // 旧实现直接 return false，会让她一直漂在旧载具里。
            if (onManagedVehicle && st.followedVehicle == maidVehicle && st.cooldown <= 0) {
                maid.dismountRidingEntity();
                maid.getNavigator().clearPath();
                st.followedVehicle = null;
                st.cooldown = DISMOUNT_COOLDOWN;
                return true;
            }
            return false;
        }

        // 不在跟随范围：交给 FollowGoal 的水平导航靠近，这里不硬拽（避免抢路径）。
        if (maid.getDistance(ownerVehicle) > RANGE) {
            return false;
        }

        // 在范围内：尝试同乘。必须用无参重载（内部 force=false），
        // 让原版 canBeRidden + canFitPassenger 真正拒绝满座。
        // v155 修：旧代码传 force=true，而 Entity.startRiding 字节码在 force 为真时
        // 直接跳过 canFitPassenger（第 38~55 行的检查被 ifne 绕过），与上面的注释
        // 和上游 tlmCanAddPassenger 语义矛盾——女仆会被强行塞进已经有玩家+1 人的
        // 满座船，乘客模型重叠。去掉 force 恢复原生座位检查。
        if (st.cooldown <= 0 && maid.startRiding(ownerVehicle)) {
            st.followedVehicle = ownerVehicle;
            st.cooldown = DISMOUNT_COOLDOWN;
            maid.getNavigator().clearPath();
            return true;
        }
        return false;
    }

    /** 非攻击任务在苦力怕 / 伤害恐慌来临时应优先离座逃跑，而不是继续同乘。 */
    private static boolean dangerNear(EntityMaid maid) {
        if (!MaidCombatLogic.panicAllowed(maid)) return false;
        if (maid.panicTicks() > 0) return true;
        return MaidCombatLogic.nearestThreat(maid) != null;
    }

    /** 是否属于本类管理的载具：排除肩膀(玩家)与娱乐坐垫(EntitySit)。 */
    private static boolean isManagedVehicle(Entity vehicle) {
        return vehicle != null && !(vehicle instanceof EntityPlayer) && !(vehicle instanceof EntitySit);
    }

    /** 供自检/测试：清空某只女仆的状态。 */
    public static void reset(EntityMaid maid) {
        STATES.remove(maid);
    }
}
