package com.github.tartaricacid.touhoulittlemaid.entity.task;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.inventory.MaidInventory;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.EnumHand;

/**
 * <b>喂主人执行器</b>（{@code feed} / 26.1 {@code TaskFeedOwner}）。
 *
 * <p>v29 之前 {@code feed} 错挂到 {@link FeedAnimalTaskExecutor}，玩家切到
 * 「喂主人」时女仆跑去喂牛，主人饿着也不会被理 —— 任务名与行为完全对不上。
 * v30 拆成独立实现：主人饥饿值没满、女仆背包里有任意食物、且走到主人
 * 2.2 格内时，消耗一份食物并按该食物的饱食度/饱和度喂给主人。
 *
 * <p>与上游的差异如实说明：26.1 走 {@code MaidFeedOwnerTask} 的完整 Brain
 * 任务链（含找食物、递到手上、播放吃东西动画），1.12.2 这里用一次
 * {@code FoodStats#addStats} / 原版进食结算，没有递交动画；牛奶桶与金苹果特殊
 * 优先级/排除有害食物已对齐上游。
 */
public final class FeedOwnerTaskExecutor implements MaidTaskExecutor {

    private static final double REACH = 2.2D;
    /** build169：喂食冷却（tick）。上游 MaidFeedOwnerTask.setMaxCheckRate(20) + 喂后 nextCheck=5。 */
    private static final int FEED_COOLDOWN = 20;
    private int nextFeedTick;
    /** r42：锁定的主人目标（对齐 r41 工作探针锁目标契约，避免走去喂食途中被打断）。 */
    private EntityPlayer target;

    @Override
    public String taskId() { return "feed"; }

    @Override public boolean hasWorkTarget() { return this.target != null; }

    @Override public long nextIdleWorkTick(long now) {
        return Math.max(this.nextFeedTick, now + idleRetryTicks());
    }

    @Override
    public boolean tick(EntityMaid maid) {
        if (maid.world == null || maid.world.isRemote) return false;
        if (!(maid.getOwner() instanceof EntityPlayer)) return abort(maid);
        EntityPlayer player = (EntityPlayer) maid.getOwner();
        if (!player.isEntityAlive() || player.isSpectator() || player.world != maid.world) return abort(maid);
        // 对齐 26.1 MaidFeedOwnerTask.checkExtraStartConditions：主人必须在家园范围内，
        // 否则家模式女仆不会追出去喂。
        if (!com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception
                .withinHome(maid, player.getPosition())) return abort(maid);
        // build169：加冷却。旧版每 tick 喂一份，玩家饿时一秒吃光整组食物并连发成就。
        if (maid.ticksExisted < this.nextFeedTick) return abort(maid);

        MaidInventory inv = maid.getMaidInventory();
        int slot = findFeedSlot(inv, player);
        if (slot < 0) return abort(maid);

        if (this.target == null || this.target != player) {
            if (!com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidTargets.take(maid, player)) {
                return abort(maid);
            }
            this.target = player;
        }
        if (maid.getDistance(player) > REACH) {
            boolean moving = maid.getNavigator().tryMoveToEntityLiving(player, 1.0D);
            if (!moving) abort(maid);
            return moving;
        }

        if (!maid.canEntityBeSeen(player)) return abort(maid);
        maid.getNavigator().clearPath();
        ItemStack food = inv.getStackInSlot(slot);
        Item item = food.getItem();
        if (item == Items.MILK_BUCKET) {
            player.clearActivePotions();
            inv.decrStackSize(slot, 1);
            ItemStack bucket = new ItemStack(Items.BUCKET);
            int rest = inv.absorb(bucket);
            if (rest > 0) {
                bucket.setCount(rest);
                maid.entityDropItem(bucket, 0.0F);
            }
        } else {
            // 走原版 finishUsingItem：饱食度、金苹果效果、汤类碗返还等一次结算
            ItemStack copy = food.copy();
            ItemStack result = copy.getItem().onItemUseFinish(copy, maid.world, player);
            inv.decrStackSize(slot, 1);
            if (!result.isEmpty() && result.getItem() != item) {
                int rest = inv.absorb(result);
                if (rest > 0) {
                    result.setCount(rest);
                    maid.entityDropItem(result, 0.0F);
                }
            }
        }
        this.nextFeedTick = maid.ticksExisted + FEED_COOLDOWN;
        this.target = null;
        com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidTargets.release(maid);
        maid.swingArm(EnumHand.MAIN_HAND);
        com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.trigger(
                player, com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.MAID_FEED_PLAYER);
        return true;
    }

    /**
     * r47：所有早退分支都要释放已锁定的目标与寻路。
     *
     * <p>旧版只清成功分支，主人走出家园、食物耗尽、冷却中或视线被挡时 {@code this.target}
     * 一直留着，{@code hasWorkTarget()} 恒真 → {@code WorkGoal.canContinue} 与
     * {@code holdingTarget=true} 把 PICKUP/BEG/STEAL/JOY/HOME_MEAL/WANDER 全部饿死。
     */
    private boolean abort(EntityMaid maid) {
        if (this.target == null) return false;
        this.target = null;
        com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidTargets.release(maid);
        maid.getNavigator().clearPath();
        return false;
    }

    /**
     * 选食物，对齐上游 TaskFeedOwner 优先级：
     * 1. 有剩余时间 > 60 tick 的负面效果 → 牛奶桶；
     * 2. 主人血量低于 50% → 金苹果；
     * 3. 主人饥饿 → 普通安全食物（排除会施加负面效果的腐肉/蜘蛛眼等）。
     */
    private static int findFeedSlot(MaidInventory inv, EntityPlayer player) {
        boolean needsMilk = false;
        for (PotionEffect effect : player.getActivePotionEffects()) {
            if (effect.getPotion().isBadEffect() && effect.getDuration() > 60) {
                needsMilk = true;
                break;
            }
        }
        if (needsMilk) {
            for (int i = 0; i < inv.getSizeInventory(); i++) {
                if (inv.getStackInSlot(i).getItem() == Items.MILK_BUCKET) return i;
            }
        }
        if (player.getHealth() / player.getMaxHealth() < 0.5F) {
            for (int i = 0; i < inv.getSizeInventory(); i++) {
                if (inv.getStackInSlot(i).getItem() == Items.GOLDEN_APPLE) return i;
            }
        }
        if (player.getFoodStats().needFood()) {
            for (int i = 0; i < inv.getSizeInventory(); i++) {
                ItemStack stack = inv.getStackInSlot(i);
                if (!stack.isEmpty() && stack.getItem() instanceof ItemFood
                        && !isHarmfulFood(stack)) return i;
            }
        }
        return -1;
    }

    private static boolean isHarmfulFood(ItemStack stack) {
        Item item = stack.getItem();
        if (item == Items.ROTTEN_FLESH || item == Items.SPIDER_EYE
                || item == Items.CHICKEN || item == Items.POISONOUS_POTATO) {
            return true;
        }
        return item == Items.FISH && stack.getMetadata() == 3;
    }

    @Override
    public void reset() {
        this.nextFeedTick = 0;
        this.target = null;
    }
}
