package com.github.tartaricacid.touhoulittlemaid.item;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidStoreSpec;
import com.github.tartaricacid.touhoulittlemaid.registry.MaidItems;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.List;

/**
 * <b>射命丸文的相机</b> —— 对应 26.1 {@code ItemCamera}。
 *
 * <p>主手右键把视线前方 {@value MaidStoreSpec#CAMERA_RANGE} 格内、属于自己的女仆
 * 拍成一张 {@link ItemPhoto} 放进背包，女仆随之消失；相机扣 1 耐久、进 20 tick 冷却。
 * 这是上游「跨维度 / 远距离搬运女仆」的起点，与照片放出形成完整闭环。
 *
 * <p><b>两条互斥的入口</b>（对齐上游 {@code use} + {@code interactLivingEntity}）：
 * <ul>
 *   <li>对着女仆<b>右键到实体</b> → Minecraft 走 {@code EntityMaid.processInteract}
 *       → {@code applyHeldItem} 分派 → 调 {@link #capture}；</li>
 *   <li>对着远处 / 空气<b>右键</b> → {@link #onItemRightClick} 用
 *       {@link MaidStore#rayTraceMaid} 射线找女仆 → 调 {@link #capture}。</li>
 * </ul>
 * 1.12.2 的 {@code processInteract} 链不透传 {@code itemInteractionForEntity}
 * （项目既有实践已确认），所以这里刻意不写那个回调，改走项目验证过的
 * {@code applyHeldItem}，避免两个入口同时触发把女仆拍两次。
 *
 * <p>上游专用音效 {@code InitSounds.CAMERA_USE} 在本版资源里没有，
 * 用原版拉杆「咔哒」声近似；成就 {@code PHOTO_MAID} 系统未移植，跳过触发。
 */
public final class ItemCamera extends Item {

    public ItemCamera() {
        this.setMaxStackSize(1);
        this.setMaxDamage(MaidStoreSpec.CAMERA_MAX_DAMAGE);
    }

    /**
     * 拍照核心：生成照片入背包 + 移除女仆 + 扣耐久 / 冷却 / 音效。仅服务端。
     * 供 {@link #onItemRightClick}（射线）与 {@code EntityMaid#applyHeldItem}（右键实体）共用。
     *
     * @return 是否真的拍到了（女仆已无效时返回 false，防止双入口重复结算）
     */
    public boolean capture(World world, EntityPlayer player, EnumHand hand, EntityMaid maid) {
        if (world.isRemote) return true;                       // 客户端只摆手臂
        if (maid == null || maid.isDead || !maid.isOwnedBy(player)) return false;

        ItemStack camera = player.getHeldItem(hand);
        if (camera.isEmpty() || !(camera.getItem() instanceof ItemCamera)) return false;
        // 右键实体路径不经过 onItemRightClick 的冷却检查，这里补一道，防止刷照片
        if (player.getCooldownTracker().hasCooldown(this)) return false;

        // 生成装着完整女仆数据的照片
        ItemStack photo = MaidStore.create(MaidItems.PHOTO, maid, false);
        if (!player.inventory.addItemStackToInventory(photo)) {
            player.dropItem(photo, false);
        }

        // 移除女仆：清导航再 setDead，避免 AI 在移除当 tick 继续寻路。
        // 注意 setDead 不触发 onDeath，因此不会误掉「死亡胶片」。
        MaidStore.spawnEffect(world, new BlockPos(maid));
        maid.getNavigator().clearPath();
        maid.setDead();

        if (!player.capabilities.isCreativeMode) camera.damageItem(1, player);
        player.getCooldownTracker().setCooldown(this, MaidStoreSpec.STORE_COOLDOWN_TICKS);
        world.playSound(null, player.posX, player.posY, player.posZ,
                SoundEvents.BLOCK_LEVER_CLICK, SoundCategory.PLAYERS, 1.0F, 1.2F);
        player.sendStatusMessage(new TextComponentTranslation(
                "message.touhou_little_maid.camera.captured"), true);
        return true;
    }

    /** 对着远处 / 空气右键：射线找女仆再拍照。只对主手生效（对齐上游 use）。 */
    @Override
    public ActionResult<ItemStack> onItemRightClick(World world, EntityPlayer player, EnumHand hand) {
        ItemStack stack = player.getHeldItem(hand);
        if (hand != EnumHand.MAIN_HAND) return new ActionResult<>(EnumActionResult.PASS, stack);
        if (world.isRemote) return new ActionResult<>(EnumActionResult.SUCCESS, stack);
        if (player.getCooldownTracker().hasCooldown(this)) {
            return new ActionResult<>(EnumActionResult.PASS, stack);
        }

        EntityMaid maid = MaidStore.rayTraceMaid(world, player);
        if (maid == null) {
            player.sendStatusMessage(new TextComponentTranslation(
                    "message.touhou_little_maid.camera.no_target"), true);
            return new ActionResult<>(EnumActionResult.FAIL, stack);
        }
        boolean ok = capture(world, player, hand, maid);
        return new ActionResult<>(ok ? EnumActionResult.SUCCESS : EnumActionResult.FAIL, stack);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack stack, World worldIn, List<String> tooltip,
                               net.minecraft.client.util.ITooltipFlag flagIn) {
        tooltip.add(TextFormatting.DARK_GREEN + net.minecraft.client.resources.I18n.format(
                "tooltips.touhou_little_maid.camera.desc"));
    }
}
