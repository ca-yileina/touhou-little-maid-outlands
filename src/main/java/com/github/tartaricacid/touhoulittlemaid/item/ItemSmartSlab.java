package com.github.tartaricacid.touhoulittlemaid.item;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.List;
import java.util.UUID;

/**
 * <b>魂符 / 智慧石板</b> —— 对应 26.1 的 {@code smart_slab_init} /
 * {@code smart_slab_empty} / {@code smart_slab_has_maid}。
 *
 * <p>上游 26.1 的语义是「<b>可重复使用的工具，右击释放/捕捉女仆</b>」，
 * 三态由物品 id 本身表达（三个独立注册项，各自一个 {@code Type}）：
 * <table border="1">
 *   <tr><th>状态</th><th>右键方块</th><th>右键女仆</th></tr>
 *   <tr><td>{@code INIT}（开局赠送）</td>
 *       <td><b>生成一只新女仆并绑定玩家</b>，随后变 {@code EMPTY}</td>
 *       <td>无反应（还没装人）</td></tr>
 *   <tr><td>{@code EMPTY}</td><td>无反应（空的，放不出东西）</td>
 *       <td><b>把女仆收进来</b>，变 {@code HAS_MAID}</td></tr>
 *   <tr><td>{@code HAS_MAID}</td><td><b>把女仆放出来</b>，随后变 {@code EMPTY}</td>
 *       <td>无反应（已经装了人）</td></tr>
 * </table>
 *
 * <p><b>这一版修掉的关键缺口</b>：上一版只实现了 {@code HAS_MAID → 地面}，
 * 而开局赠送的恰恰是 {@code INIT}，右键地面毫无反应 —— 等于新玩家拿到的
 * 第一个道具是块砖。现在 {@code INIT} 能真正放出第一只女仆。
 *
 * <p>收纳时把实体完整 NBT（含背包、好感度、任务、外观）塞进物品，
 * 释放时用同一份 NBT 重建，因此<b>不丢数据</b>。1.20+ 上游用
 * {@code DataComponent} 存，1.12.2 的等价物就是 {@link NBTTagCompound}。
 */
public final class ItemSmartSlab extends Item {

    public enum Type {
        INIT("smart_slab_init"),
        EMPTY("smart_slab_empty"),
        HAS_MAID("smart_slab_has_maid");

        private final String id;

        Type(String id) { this.id = id; }

        public String id() { return this.id; }
    }

    /** 物品里存放女仆实体 NBT 的键（命名空间子标签内）。旧根键 StoredMaid 仅兼容读。 */
    public static final String TAG_MAID = "MaidInfo";
    /** 迁移读：v21 老石板把实体 NBT 写在根级的旧键。 */
    private static final String TAG_MAID_LEGACY = "StoredMaid";
    /** 物品里存放女仆名字（tooltip 用，省得为了显示名字去反序列化实体）。 */
    public static final String TAG_MAID_NAME = "MaidName";
    /** INIT 石板绑定的主人 UUID，对齐上游 {@code InitDataComponent.INIT_MAID_OWNER_TAG}。 */
    public static final String TAG_INIT_OWNER = "InitOwner";

    /** 放出女仆后的冷却，对齐上游 {@code addCooldown(..., 20)}。 */
    private static final int COOLDOWN_TICKS = 20;

    private final Type type;

    public ItemSmartSlab(Type type) {
        this.type = type;
        this.setMaxStackSize(1);
    }

    public Type type() { return this.type; }

    // ------------------------------------------------------------------
    // 状态读写
    // ------------------------------------------------------------------

    public static boolean hasMaid(ItemStack stack) {
        // 类型守卫：只有 HAS_MAID 石板才可能装着女仆（对齐上游 stack.is 守卫）。
        // 读取走命名空间子标签优先 + 旧根键兼容，老石板不破坏。
        if (!TlmNbt.isStoreItem(stack)) return false;
        return TlmNbt.readMigrated(stack, TAG_MAID, TAG_MAID_LEGACY) != null;
    }

    /** 判断物品是否属于石板家族（三个 id 任一）。 */
    public static boolean isSlab(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof ItemSmartSlab;
    }

    /**
     * 上游 {@code getInitMaidOwner}：INIT 石板绑定的主人。
     * 未绑定（老存档 / 直接给物品）返回 {@code null}，此时任何人都能用 ——
     * 这比上游返回 {@code NIL_UUID} 再比较更宽松，但不会把玩家锁在自己的石板外。
     */
    public static UUID getInitOwner(ItemStack stack) {
        // 类型守卫 + 命名空间迁移读，避免别的模组物品的 InitOwner 键被误读。
        if (!TlmNbt.isTlmItem(stack, com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.SMART_SLAB_INIT)) {
            return null;
        }
        String raw = TlmNbt.readStringMigrated(stack, TAG_INIT_OWNER, TAG_INIT_OWNER);
        if (raw.isEmpty()) return null;
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * 上游 {@code setInitMaidOwner}：只对 INIT 生效。
     *
     * @return 是否写入成功
     */
    public static boolean setInitOwner(ItemStack stack, UUID owner) {
        if (!(stack.getItem() instanceof ItemSmartSlab slab) || slab.type != Type.INIT) {
            return false;
        }
        // 写入命名空间子标签；rootForWrite 在现有 tag 上挂子标签，不整体覆盖，
        // 保住 ForgeCaps 与别的模组写入的键。
        TlmNbt.rootForWrite(stack).setString(TAG_INIT_OWNER, owner.toString());
        return true;
    }

    // ------------------------------------------------------------------
    // 放进 / 放出
    // ------------------------------------------------------------------

    /**
     * 把女仆装进石板。返回装好的石板。
     * 由 {@code EntityMaid#applyHeldItem} 调用。
     */
    public static ItemStack capture(EntityMaid maid, ItemStack slab, Item targetItem) {
        NBTTagCompound entityTag = new NBTTagCompound();
        maid.writeToNBT(entityTag);
        // 记住原实体 id，释放时清掉，避免世界里出现两个同 UUID 的实体
        entityTag.removeTag("UUIDMost");
        entityTag.removeTag("UUIDLeast");

        ItemStack result = new ItemStack(targetItem);
        // 剔除能力数据，避免跨模组反序列化失败（对齐上游 ToItem 事件裁剪）。
        entityTag.removeTag(TlmNbt.FORGE_CAPS);
        NBTTagCompound ns = TlmNbt.rootForWrite(result);
        ns.setTag(TAG_MAID, entityTag);
        ns.setString(TAG_MAID_NAME, maid.getName());
        return result;
    }

    /**
     * 上游 {@code AbstractStoreMaidItem#spawnFromStore}：把存储的女仆放出来。
     * 仅服务端调用。
     *
     * @return 是否成功
     */
    private boolean spawnStored(World world, BlockPos pos, ItemStack slab,
                                EntityPlayer player, EnumHand hand) {
        if (!hasMaid(slab)) {
            message(player, "message.touhou_little_maid.photo.have_no_nbt_data");
            return false;
        }
        NBTTagCompound entityTag = TlmNbt.readMigrated(slab, TAG_MAID, TAG_MAID_LEGACY);
        if (entityTag == null) {
            message(player, "message.touhou_little_maid.photo.have_no_nbt_data");
            return false;
        }

        EntityMaid maid = new EntityMaid(world);
        // 多模组容错：脏/跨版本 NBT 可能缺字段，捕获后温和失败而非崩溃。
        try {
            maid.readEntityFromNBT(entityTag);
        } catch (RuntimeException e) {
            com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid.LOGGER.warn(
                    "Failed to read stored maid NBT in slab: {}", e.getMessage());
            message(player, "message.touhou_little_maid.photo.have_no_nbt_data");
            return false;
        }

        // 上游语义：石板可能被交易/捡走，只有原主人能放。1.12.2 里主人 UUID 在实体 NBT 中
        UUID storedOwner = maid.getOwnerId();
        if (storedOwner != null && !storedOwner.equals(player.getUniqueID())) {
            message(player, "tooltips.touhou_little_maid.smart_slab.not_your_maid");
            return false;
        }

        maid.setPositionAndRotation(pos.getX() + 0.5D, pos.getY() + 1.0D, pos.getZ() + 0.5D, 0.0F, 0.0F);
        maid.setRestrictCenter(new BlockPos(pos.getX(), pos.getY() + 1, pos.getZ()));
        // 防御：读出来的实体可能带着"死亡中"状态（1.12.2 的 setDead 无参，直接复位字段）
        maid.isDead = false;
        maid.setHealth(Math.max(1.0F, maid.getHealth()));
        world.spawnEntity(maid);
        spawnEffect(world, pos);
        replaceWithEmpty(player, hand);
        return true;
    }

    /**
     * 上游 {@code spawnNewMaid}：INIT 石板放出<b>一只全新的女仆</b>，
     * 并归属使用它的玩家。这是新玩家获得第一只女仆的唯一途径。
     */
    private boolean spawnNew(World world, BlockPos pos, ItemStack slab,
                             EntityPlayer player, EnumHand hand) {
        UUID bound = getInitOwner(slab);
        if (bound != null && !bound.equals(player.getUniqueID())) {
            message(player, "tooltips.touhou_little_maid.smart_slab.not_your_maid");
            return false;
        }

        EntityMaid maid = new EntityMaid(world);
        maid.setOwnerId(player.getUniqueID());
        maid.setTamed(true);
        maid.setPositionAndRotation(pos.getX() + 0.5D, pos.getY() + 1.0D, pos.getZ() + 0.5D, 0.0F, 0.0F);
        // 岗位中心 = 脚下：不然开「家模式」她会往 (0,0,0) 跑
        maid.setRestrictCenter(new BlockPos(pos.getX(), pos.getY() + 1, pos.getZ()));
        // 1.12.2 的 onInitialSpawn 承担上游 finalizeSpawn 的职责（属性/装备/初始数据）
        maid.onInitialSpawn(world.getDifficultyForLocation(pos), null);
        world.spawnEntity(maid);
        // 魂符放出女仆时播一声「被唤醒」的语音（对齐 26.1 MaidSoundManager 的 tamed）
        maid.playTamedSound();
        com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.trigger(
                player, com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.TAMED_MAID);
        spawnEffect(world, pos);
        replaceWithEmpty(player, hand);
        return true;
    }

    /** 放出后的爆炸粒子 + 水花音效，对齐上游 {@code spawnExplosionParticle + PLAYER_SPLASH}。 */
    private static void spawnEffect(World world, BlockPos pos) {
        // 1.12.2 的 spawnParticle 没有「数量」形参，循环逐颗发
        for (int i = 0; i < 12; i++) {
            double ox = (world.rand.nextDouble() - 0.5D) * 0.7D;
            double oy = world.rand.nextDouble() * 0.7D;
            double oz = (world.rand.nextDouble() - 0.5D) * 0.7D;
            world.spawnParticle(EnumParticleTypes.EXPLOSION_NORMAL,
                    pos.getX() + 0.5D + ox, pos.getY() + 1.0D + oy, pos.getZ() + 0.5D + oz,
                    0.0D, 0.02D, 0.0D);
        }
        world.playSound(null, pos, net.minecraft.init.SoundEvents.ENTITY_PLAYER_SPLASH,
                SoundCategory.NEUTRAL, 1.0F, 0.9F + world.rand.nextFloat() * 0.1F);
    }

    /**
     * 放出后把手里的石板换成「空」，并上 20 tick 冷却。
     * 上游对创造模式同样替换 —— 石板本来就是一次性载体，不是消耗品。
     */
    private static void replaceWithEmpty(EntityPlayer player, EnumHand hand) {
        ItemStack empty = new ItemStack(
                com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.SMART_SLAB_EMPTY);
        player.setHeldItem(hand, empty);
        player.getCooldownTracker().setCooldown(empty.getItem(), COOLDOWN_TICKS);
    }

    /**
     * 服务端提示。用 {@code TextComponentTranslation}（双端可用）承载键，
     * 由客户端按自身语言解析；不能用客户端专用 {@code I18n}，
     * 后者在专用服务器加载到会直接 NoClassDefFoundError。
     */
    private static void message(EntityPlayer player, String key) {
        if (player.world.isRemote) return;
        player.sendStatusMessage(new TextComponentTranslation(key), true);
    }

    // ------------------------------------------------------------------
    // 放置判定
    // ------------------------------------------------------------------

    /**
     * 上游 {@code PlaceHelper.notSuitableForPlaceMaid}：脚上方两格都不能有碰撞体积。
     * 1.12.2 的等价判据是 {@code getCollisionBoundingBox != NULL_AABB}。
     */
    private static boolean notSuitableForPlace(World world, BlockPos pos) {
        return hasCollision(world, pos.up()) || hasCollision(world, pos.up(2));
    }

    private static boolean hasCollision(World world, BlockPos pos) {
        IBlockState state = world.getBlockState(pos);
        return state.getCollisionBoundingBox(world, pos) != Block.NULL_AABB;
    }

    // ------------------------------------------------------------------
    // 物品回调
    // ------------------------------------------------------------------

    @Override
    public EnumActionResult onItemUse(EntityPlayer player, World worldIn, BlockPos pos,
                                      EnumHand hand, EnumFacing facing,
                                      float hitX, float hitY, float hitZ) {
        ItemStack stack = player.getHeldItem(hand);
        // 空石板：上游 InteractionResult.PASS，什么都别做
        if (this.type == Type.EMPTY) return EnumActionResult.PASS;

        // 上游只认方块上表面（Direction.UP）
        if (facing != EnumFacing.UP || notSuitableForPlace(worldIn, pos)) {
            if (!worldIn.isRemote) message(player, "message.touhou_little_maid.photo.not_suitable_for_place_maid");
            return EnumActionResult.PASS;
        }

        // 客户端只负责摆手臂/播动画，真正的生成与物品替换都在服务端
        if (worldIn.isRemote) return EnumActionResult.SUCCESS;

        boolean ok = this.type == Type.INIT
                ? spawnNew(worldIn, pos, stack, player, hand)
                : spawnStored(worldIn, pos, stack, player, hand);
        return ok ? EnumActionResult.SUCCESS : EnumActionResult.FAIL;
    }

    /** 上游 {@code isFoil}：非空石板带附魔光效。 */
    @Override
    public boolean hasEffect(ItemStack stack) {
        return this.type != Type.EMPTY;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack stack, World worldIn, List<String> tooltip,
                               net.minecraft.client.util.ITooltipFlag flagIn) {
        // 对齐上游 1.12.2 ItemSmartSlab#addInformation：
        //   if (metadata == 0)  → 「女仆名称：未知」
        //   if (metadata == 2)  → 「女仆名称：<名字>」
        // 也就是**没有收录女仆的魂符 тоже**要打一行「未知」。本地旧实现只在
        // INIT 上打，空魂符（EMPTY）只剩一行说明文字，比上游少一行。
        boolean stored = this.type != Type.EMPTY && hasMaid(stack);
        String unknown = net.minecraft.client.resources.I18n.format(
                "tooltips.touhou_little_maid.smart_slab.maid_name.unknown");
        String name = unknown;
        if (stored) {
            String saved = TlmNbt.readStringMigrated(stack, TAG_MAID_NAME, TAG_MAID_NAME);
            if (!saved.isEmpty()) name = saved;
        }
        tooltip.add(TextFormatting.GRAY + net.minecraft.client.resources.I18n.format(
                "tooltips.touhou_little_maid.smart_slab.maid_name", name));
        tooltip.add(TextFormatting.GRAY + net.minecraft.client.resources.I18n.format(
                "tooltips.touhou_little_maid.smart_slab.desc"));
    }
}
