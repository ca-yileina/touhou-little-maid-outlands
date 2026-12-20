package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.TemptFollow;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.entity.EntityCreature;
import net.minecraft.entity.ai.EntityAIBase;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import java.util.List;
import java.util.Set;

/**
 * <b>动物跟随拿着诱饵的女仆</b> —— 对齐 26.1 {@code MaidTemptGoal}。
 *
 * <p>上游 {@code EntityJoinWorldEvent.onAnimalJoinWorld} 会给有
 * {@code TemptGoal} 的动物补挂 {@code MaidTemptGoal}：原版动物跟着拿食物的玩家走，
 * 换过之后也会跟着拿着同样食物的女仆走（牛跟小麦、鸡跟种子、兔子跟胡萝卜……）。
 * 本工程 r17 用 {@code event/MaidAnimalEvents} 在动物加入世界时挂上本目标，
 * 原版 {@code EntityAITempt} 保留（玩家仍可正常引诱）。
 *
 * <p>行为逐条照 1.12.2 原版 {@code EntityAITempt} 的字节码改写，只把「最近的玩家」
 * 换成「10 格内最近的手持诱饵女仆」：
 * <ul>
 *   <li>冷却 100 tick（{@code delayTemptCounter}）；</li>
 *   <li>跟到 2.5 格内停下；</li>
 *   <li>目标在 6 格内突然移动 &gt; 0.1 格或转头 &gt; 5° 时放弃（{@code scared} 为真时）；</li>
 *   <li>MOVE | LOOK 互斥位（{@code setMutexBits(3)}），与原版一致。</li>
 * </ul>
 * 纯数值判定在 {@link TemptFollow}，可离线单测。
 */
public final class MaidTemptGoal extends EntityAIBase {
    /** 与原版 {@code EntityAITempt} 相同的互斥位：MOVE(1) | LOOK(2)。 */
    private static final int MUTEX = 3;

    private final EntityCreature mob;
    private final double speed;
    private final Set<Item> items;
    private final boolean scared;

    private EntityMaid maid;
    private int delayTemptCounter;
    private boolean isRunning;
    private double recordedX;
    private double recordedY;
    private double recordedZ;
    private double recordedPitch;
    private double recordedYaw;

    public MaidTemptGoal(EntityCreature mob, double speed, Set<Item> items, boolean scared) {
        this.mob = mob;
        this.speed = speed;
        this.items = items;
        this.scared = scared;
        this.setMutexBits(MUTEX);
    }

    /** 该物品是否是这只动物会被引诱的东西（原版 {@code EntityAITempt#isTempting}）。 */
    public boolean isTempting(ItemStack stack) {
        return stack != null && !stack.isEmpty() && this.items.contains(stack.getItem());
    }

    private boolean holdsTemptingItem(EntityMaid candidate) {
        return isTempting(candidate.getHeldItemMainhand()) || isTempting(candidate.getHeldItemOffhand());
    }

    @Override
    public boolean shouldExecute() {
        if (this.delayTemptCounter > 0) {
            --this.delayTemptCounter;
            return false;
        }
        this.maid = findNearestTemptingMaid();
        return this.maid != null;
    }

    private EntityMaid findNearestTemptingMaid() {
        if (this.mob.world == null || this.mob.world.isRemote) return null;
        List<EntityMaid> candidates = this.mob.world.getEntitiesWithinAABB(EntityMaid.class,
                this.mob.getEntityBoundingBox().grow(TemptFollow.FOLLOW_RANGE, TemptFollow.FOLLOW_RANGE,
                        TemptFollow.FOLLOW_RANGE));
        if (candidates.isEmpty()) return null;
        double[] distanceSq = new double[candidates.size()];
        boolean[] tempting = new boolean[candidates.size()];
        for (int i = 0; i < candidates.size(); i++) {
            EntityMaid candidate = candidates.get(i);
            distanceSq[i] = this.mob.getDistanceSq(candidate);
            tempting[i] = candidate.isEntityAlive() && holdsTemptingItem(candidate);
        }
        int pick = TemptFollow.nearest(distanceSq, tempting, TemptFollow.FOLLOW_RANGE_SQ);
        return pick < 0 ? null : candidates.get(pick);
    }

    @Override
    public boolean shouldContinueExecuting() {
        EntityMaid previous = this.maid;
        if (!this.shouldExecute()) return false;
        if (this.maid != previous) {
            // 换人时不能把两位女仆之间的距离和朝向差当成同一目标的突然移动。
            rememberTarget();
            return true;
        }
        if (this.scared) {
            double distanceSq = this.mob.getDistanceSq(this.maid);
            double movedSq = this.maid.getDistanceSq(this.recordedX, this.recordedY, this.recordedZ);
            double pitchDelta = (double) this.maid.rotationPitch - this.recordedPitch;
            double yawDelta = (double) this.maid.rotationYaw - this.recordedYaw;
            if (TemptFollow.scaredAway(distanceSq, movedSq, pitchDelta, yawDelta)) return false;
            if (distanceSq >= TemptFollow.SCARE_DISTANCE_SQ) {
                this.recordedX = this.maid.posX;
                this.recordedY = this.maid.posY;
                this.recordedZ = this.maid.posZ;
            }
            this.recordedPitch = this.maid.rotationPitch;
            this.recordedYaw = this.maid.rotationYaw;
        }
        return true;
    }

    private void rememberTarget() {
        this.recordedX = this.maid.posX;
        this.recordedY = this.maid.posY;
        this.recordedZ = this.maid.posZ;
        this.recordedPitch = this.maid.rotationPitch;
        this.recordedYaw = this.maid.rotationYaw;
    }

    @Override
    public void startExecuting() {
        if (this.maid != null) rememberTarget();
        this.isRunning = true;
    }

    @Override
    public void resetTask() {
        this.maid = null;
        this.mob.getNavigator().clearPath();
        this.delayTemptCounter = 100;
        this.isRunning = false;
    }

    @Override
    public void updateTask() {
        if (this.maid == null) return;
        this.mob.getLookHelper().setLookPositionWithEntity(this.maid,
                (float) (this.mob.getHorizontalFaceSpeed() + 20), (float) this.mob.getVerticalFaceSpeed());
        if (this.mob.getDistanceSq(this.maid) < TemptFollow.STOP_DISTANCE_SQ) {
            this.mob.getNavigator().clearPath();
        } else {
            this.mob.getNavigator().tryMoveToEntityLiving(this.maid, this.speed);
        }
    }

    /** 与原版 {@code EntityAITempt#isRunning} 对应（调试/自检用）。 */
    public boolean isRunning() {
        return this.isRunning;
    }
}
