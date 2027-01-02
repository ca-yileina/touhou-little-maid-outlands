package com.github.tartaricacid.touhoulittlemaid.item;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidStoreSpec;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;

import java.util.List;
import java.util.UUID;

/**
 * <b>女仆「收纳 / 放出」统一助手</b> —— 1.12.2 等价物对齐 26.1 的
 * {@code MaidItemStorageHelper.saveMaid} + {@code AbstractStoreMaidItem.spawnFromStore}。
 *
 * <p>26.1 用 {@code DataComponent MAID_INFO} 把女仆完整 NBT 挂在物品上；
 * 1.12.2 用 {@link NBTTagCompound}。键名与数值约定全部收敛在零依赖的
 * {@link MaidStoreSpec}，本类只负责「NBT ↔ 实体 ↔ 世界」的实际操作。
 *
 * <p><b>为什么要有这一层</b>：v21 的 {@link ItemSmartSlab} 已经写了一套能用的
 * 收纳（{@code StoredMaid} 键），但键名与祭坛 {@code MaidAltarEvents#spawnMaid}
 * 硬编码读的 {@code MaidInfo} 不一致，导致「胶片永远没数据、复活永远退化成新女仆」。
 * 本类统一<strong>写新键 {@value MaidStoreSpec#TAG_MAID_INFO}、读新旧两键</strong>，
 * 让相机 / 照片 / 胶片 / 祭坛 / 死亡掉落共用一份逻辑，同时不破坏老石板存档。
 *
 * <p><b>收纳的是完整数据</b>：{@link EntityMaid#writeEntityToNBT} 会写 TLMData
 * （好感度 / 经验 / 任务 / 模型 / 语音包）、背包、装备、v32 子配置；
 * {@code writeToNBT} 再补基础字段与 OwnerUUID。放出时用同一份 NBT 重建，不丢数据。
 */
public final class MaidStore {

    private MaidStore() {}

    // ------------------------------------------------------------------
    // 收纳（实体 → 物品 NBT）
    // ------------------------------------------------------------------

    /**
     * 把女仆序列化成可存储 NBT。
     *
     * @param film true = 胶片化：剔除位置 / 血量中间态 / UUID 等临时字段
     *             （对齐上游 {@code sanitizeFilmMaidData}）；照片用 false 保留完整状态。
     */
    public static NBTTagCompound capture(EntityMaid maid, boolean film) {
        // 上游 saveMaid 第一件事就是关 home 模式：否则放出后女仆会被 AI 传送回旧岗位
        if (MaidStoreSpec.DISABLE_HOME_ON_STORE && maid.isHomeModeEnable()) {
            maid.setHomeModeEnable(false);
        }
        return captureEntityData(maid, film);
    }

    /**
     * r61：自动备份的实体快照。它不能产生 {@link #capture(EntityMaid, boolean)} 的
     * “收纳”副作用（关闭家模式），否则玩家每次备份都会悄悄改掉女仆行为。
     */
    public static NBTTagCompound captureForBackup(EntityMaid maid) {
        return captureEntityData(maid, false);
    }

    private static NBTTagCompound captureEntityData(EntityMaid maid, boolean film) {
        NBTTagCompound tag = new NBTTagCompound();
        maid.writeToNBT(tag);
        // 多模组隔离：Entity.writeToNBT 会把 Forge 挂在该实体上的 ForgeCaps
        // （其它模组注册的 Capability 数据）一并带出。把这份 NBT 塞进物品后，
        // 若目标世界/存档没注册对应能力，反序列化会报错或产生错乱的「假女仆」。
        // 上游用 MaidAndItemTransformEvent.ToItem 让第三方自行裁剪；1.12.2 直接
        // 剔除 ForgeCaps —— 女仆的 TLM 自有数据（TLMData/背包/装备）都在根级，不受影响。
        tag.removeTag(TlmNbt.FORGE_CAPS);
        // v75：1.12.2 的 Entity.writeToNBT 不会带出 CustomName / CustomNameVisible
        // （真机验收发现胶片复活后自定义名变回默认「女仆」）。胶片必须保留
        // 女仆身份，这里显式补写，且只对真正有自定义名的女仆写，避免给所有
        // 女仆强加一个常显名字标签。
        if (maid.hasCustomName()) {
            tag.setString("CustomName", maid.getCustomNameTag());
            tag.setBoolean("CustomNameVisible", maid.getAlwaysRenderNameTag());
        }
        // 移除 UUID：放出时是「新实体」，不能和已不存在的旧实体撞 UUID
        tag.removeTag("UUIDMost");
        tag.removeTag("UUIDLeast");
        if (film) {
            for (String key : MaidStoreSpec.STRIP_ON_FILM) tag.removeTag(key);
        }
        return tag;
    }

    /**
     * 生成一张「装着某只女仆」的物品（相机拍照 / 死亡掉胶片都走这里）。
     *
     * <p>数据时写入命名空间子标签 {@value TlmNbt#ROOT}，而非 ItemStack tag 根级，
     * 从物理上杜绝与其它模组的通用键冲突。
     */
    public static ItemStack create(Item targetItem, EntityMaid maid, boolean film) {
        ItemStack stack = new ItemStack(targetItem);
        NBTTagCompound ns = TlmNbt.rootForWrite(stack);
        ns.setTag(MaidStoreSpec.TAG_MAID_INFO, capture(maid, film));
        ns.setString(MaidStoreSpec.TAG_MAID_NAME, maid.getName());
        return stack;
    }

    /**
     * r61：用磁盘备份里的实体快照生成普通照片。快照会再剔除一次会话态，且原 UUID 已在
     * 备份时移除；放出时实体链会分配新 UUID，因此恢复个体可与原女仆并存。
     */
    public static ItemStack createFromBackupSnapshot(Item targetItem, NBTTagCompound backupEntityTag,
                                                     String maidName) {
        NBTTagCompound clean = backupEntityTag.copy();
        clean.removeTag(TlmNbt.FORGE_CAPS);
        for (String key : MaidStoreSpec.STRIP_ON_BACKUP_RESTORE) clean.removeTag(key);
        ItemStack stack = new ItemStack(targetItem);
        NBTTagCompound ns = TlmNbt.rootForWrite(stack);
        ns.setTag(MaidStoreSpec.TAG_MAID_INFO, clean);
        ns.setString(MaidStoreSpec.TAG_MAID_NAME, maidName == null ? "" : maidName);
        return stack;
    }

    // ------------------------------------------------------------------
    // 读取（物品 NBT，兼容老石板 StoredMaid 键）
    // ------------------------------------------------------------------

    /**
     * 物品里是否装着女仆。
     *
     * <p><b>多模组隔离</b>：先做物品类型守卫 —— 只有本模组的收纳类物品才可能被认定
     * 装女仆。这样别的模组物品即使根级恰好有 {@code MaidInfo}/{@code StoredMaid} 键，
     * 也不会被祭坛消耗 / 卷轴列举 / 凿子雕刻（「物品变错误」的直接来源）。
     * 对齐上游每个 setter/getter 的 {@code stack.is(...)} 守卫。
     *
     * <p>数据读取「命名空间子标签优先、旧根键兼容」，老存档不破坏。
     */
    public static boolean hasMaid(ItemStack stack) {
        if (!TlmNbt.isStoreItem(stack)) return false;
        return readStored(stack) != null;
    }

    /** 取存储的实体 NBT；没有数据返回 {@code null}。带类型守卫 + 命名空间迁移读。 */
    public static NBTTagCompound readStored(ItemStack stack) {
        if (!TlmNbt.isStoreItem(stack)) return null;
        return TlmNbt.readMigrated(stack, MaidStoreSpec.TAG_MAID_INFO,
                MaidStoreSpec.TAG_LEGACY_STORED);
    }

    /**
     * r48：只读校验 —— 取物品里记录的 owner UUID，没有则 {@code null}。
     *
     * <p>祭坛 {@code reborn_maid} 在扣 P 点、清材料之前先用它确认「这张胶片是
     * 你的」，避免他人胶片被吞、还会凭空多出一只不属于任何人的新女仆。
     */
    public static UUID storedOwner(ItemStack stack) {
        NBTTagCompound tag = readStored(stack);
        if (tag == null) {
            return null;
        }
        String raw = tag.getString("OwnerUUID");
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** tooltip 用的女仆名，没有则空串。带类型守卫 + 命名空间迁移读。 */
    public static String maidName(ItemStack stack) {
        if (!TlmNbt.isStoreItem(stack)) return "";
        return TlmNbt.readStringMigrated(stack, MaidStoreSpec.TAG_MAID_NAME);
    }

    // ------------------------------------------------------------------
    // 放出（物品 NBT → 世界里的实体）
    // ------------------------------------------------------------------

    /**
     * 从物品 NBT 重建女仆并放进世界。仅服务端调用。
     *
     * <p>对齐 {@link ItemSmartSlab} 的 {@code spawnStored}：owner 校验、清 isDead、
     * 血量兜底、岗位中心、爆炸粒子 + 水花音效。物品消耗由调用方决定
     * （照片 {@code shrink(1)}、祭坛材料本来就被消耗、石板换成空石板）。
     *
     * @return 是否成功生成
     */
    public static boolean spawn(World world, BlockPos pos, ItemStack stack, EntityPlayer player) {
        NBTTagCompound entityTag = readStored(stack);
        if (entityTag == null) {
            message(player, "message.touhou_little_maid.photo.have_no_nbt_data");
            return false;
        }

        EntityMaid maid = new EntityMaid(world);
        // 多模组容错：来自别的模组或老版本的脏 NBT 可能缺字段/类型不符，
        // readEntityFromNBT 会抛异常。捕获后降级为「无数据」，而不是让右键
        // 直接崩溃（崩溃才是玩家最不能接受的「物品变错误」）。
        try {
            maid.readEntityFromNBT(entityTag);
        } catch (RuntimeException e) {
            com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid.LOGGER.warn(
                    "Failed to read stored maid NBT, treating as empty: {}", e.getMessage());
            message(player, "message.touhou_little_maid.photo.have_no_nbt_data");
            return false;
        }
        // v75：1.12.2 的 readEntityFromNBT 未必把 CustomName 回填到实体字段
        // （真机验收里胶片复活后自定义名变回默认「女仆」）。既然胶片 NBT 里
        // 已经带了 CustomName，这里显式恢复，保证「复活的是同一只女仆」。
        // 只补非空且尚未生效的情况，不会给普通女仆强加常显名字标签。
        if (entityTag.hasKey("CustomName") && !maid.hasCustomName()) {
            String name = entityTag.getString("CustomName");
            if (!name.isEmpty()) maid.setCustomNameTag(name);
        }

        // 上游 spawnFromStore 严格校验 owner；石板是「owner 非空且不符才拒绝」。
        // 沿用石板策略：老存档 / 无主胶片仍能放出，但不会把别人的女仆据为己有。
        UUID storedOwner = maid.getOwnerId();
        if (storedOwner != null && !storedOwner.equals(player.getUniqueID())) {
            message(player, "tooltips.touhou_little_maid.smart_slab.not_your_maid");
            return false;
        }

        maid.setPositionAndRotation(pos.getX() + 0.5D, pos.getY() + 1.0D, pos.getZ() + 0.5D, 0.0F, 0.0F);
        // 岗位中心 = 脚下，否则开家模式会往 (0,0,0) 跑
        maid.setRestrictCenter(new BlockPos(pos.getX(), pos.getY() + 1, pos.getZ()));
        // 1.12.2 setDead 无参，读档可能是「死亡中」状态，直接复位字段
        maid.isDead = false;
        // 胶片化时 Health 可能留在 0：兜底成满血，避免刚放出就当场倒地
        if (maid.getHealth() <= 0.0F) maid.setHealth(maid.getMaxHealth());
        world.spawnEntity(maid);
        spawnEffect(world, pos);
        return true;
    }

    /**
     * 上游 {@code PlaceHelper.notSuitableForPlaceMaid}：脚上方两格都不能有碰撞体积。
     * 1.12.2 等价判据是 {@code getCollisionBoundingBox != NULL_AABB}。
     */
    public static boolean notSuitableForPlace(World world, BlockPos pos) {
        return hasCollision(world, pos.up()) || hasCollision(world, pos.up(2));
    }

    private static boolean hasCollision(World world, BlockPos pos) {
        IBlockState state = world.getBlockState(pos);
        return state.getCollisionBoundingBox(world, pos) != Block.NULL_AABB;
    }

    /** 放出 / 拍照时的爆炸粒子 + 水花音效（与 ItemSmartSlab.spawnEffect 一致）。 */
    public static void spawnEffect(World world, BlockPos pos) {
        for (int i = 0; i < MaidStoreSpec.SPAWN_PARTICLE_COUNT; i++) {
            double ox = (world.rand.nextDouble() - 0.5D) * 0.7D;
            double oy = world.rand.nextDouble() * 0.7D;
            double oz = (world.rand.nextDouble() - 0.5D) * 0.7D;
            world.spawnParticle(EnumParticleTypes.EXPLOSION_NORMAL,
                    pos.getX() + 0.5D + ox, pos.getY() + 1.0D + oy, pos.getZ() + 0.5D + oz,
                    0.0D, 0.02D, 0.0D);
        }
        world.playSound(null, pos, SoundEvents.ENTITY_PLAYER_SPLASH,
                SoundCategory.NEUTRAL, 1.0F, 0.9F + world.rand.nextFloat() * 0.1F);
    }

    /**
     * 上游 {@code AbstractStoreMaidItem.onEntityItemUpdate}：装着女仆的掉落物
     * 永不消失、发光、免疫火焰/岩浆、掉进虚空会被顶回来。
     * 1.12.2 用 {@code setNoDespawn()} 代替 {@code setUnlimitedLifetime()}。
     */
    public static void guardDroppedItem(EntityItem entity) {
        entity.setNoDespawn();
        entity.setGlowing(true);
        entity.setEntityInvulnerable(true);
        if (entity.posY < 0) {
            entity.setNoGravity(true);
            entity.motionX = 0.0D;
            entity.motionY = 0.0D;
            entity.motionZ = 0.0D;
            entity.setPosition(entity.posX, 0.0D, entity.posZ);
        }
    }

    // ------------------------------------------------------------------
    // 相机射线：找视线前方最近的、属于自己的女仆
    // ------------------------------------------------------------------

    /**
     * 对齐上游 {@code MaidRayTraceHelper.rayTraceMaid}：从玩家眼睛沿视线做
     * AABB 拦截，返回最近一只「存活 + 归属自己 + 非坐下」的女仆。
     * 1.12.2 没有上游的实体射线工具，这里用 {@link AxisAlignedBB#calculateIntercept} 自算。
     */
    public static EntityMaid rayTraceMaid(World world, EntityPlayer player) {
        double range = MaidStoreSpec.CAMERA_RANGE;
        Vec3d eye = player.getPositionEyes(1.0F);
        Vec3d look = player.getLook(1.0F);
        Vec3d end = new Vec3d(eye.x + look.x * range, eye.y + look.y * range, eye.z + look.z * range);
        AxisAlignedBB search = new AxisAlignedBB(eye, end).grow(1.0D);

        double best = Double.MAX_VALUE;
        EntityMaid target = null;
        List<EntityMaid> candidates = world.getEntitiesWithinAABB(EntityMaid.class, search);
        for (EntityMaid maid : candidates) {
            if (maid.isDead || !maid.isOwnedBy(player) || maid.isSitting()) continue;
            AxisAlignedBB bb = maid.getEntityBoundingBox().grow(0.3D);
            net.minecraft.util.math.RayTraceResult hit = bb.calculateIntercept(eye, end);
            if (hit == null) continue;
            double dist = eye.squareDistanceTo(hit.hitVec);
            if (dist < best) { best = dist; target = maid; }
        }
        return target;
    }

    /**
     * 服务端提示。用 {@code TextComponentTranslation}（双端可用）承载键，
     * 由客户端按自身语言解析；不能用客户端专用 {@code I18n}，
     * 后者在专用服务器加载到会直接 NoClassDefFoundError。
     */
    public static void message(EntityPlayer player, String key) {
        if (player == null || player.world.isRemote) return;
        player.sendStatusMessage(new TextComponentTranslation(key), true);
    }
}
