package com.github.tartaricacid.touhoulittlemaid.entity;

import com.github.tartaricacid.touhoulittlemaid.inventory.MaidBaubleInventory;
import com.github.tartaricacid.touhoulittlemaid.inventory.MaidEquipmentInventory;
import com.github.tartaricacid.touhoulittlemaid.inventory.MaidInventory;
import com.github.tartaricacid.touhoulittlemaid.registry.MaidItems;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.Style;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;

import java.util.UUID;

/**
 * <b>女仆死亡 → 墓碑</b>（对齐 26.1 {@code MaidDeathManager.dropEquipment} 与
 * {@code MaidItemManager.addItemsToTomb}）。
 *
 * <p>流程与上游一致：
 * <ol>
 *   <li>在女仆脚下创建墓碑（主人 UUID + 女仆显示名）；</li>
 *   <li>先销毁带消失诅咒的物品（除非 keepInventory 或黑名单物品）；</li>
 *   <li>把背包 / 装备 / 饰品全部搬进墓碑（同时清空这些库存，避免与胶片重复）；</li>
 *   <li>把身上背着的背包物品（小 / 中 / 大）也放进墓碑；</li>
 *   <li>最后生成胶片（此时库存已清空，胶片不再复制物品）并放进墓碑。</li>
 * </ol>
 * 物品取回与权限判断见 {@link EntityTombstone#processInitialInteract}。
 */
public final class MaidTombstones {

    private MaidTombstones() {}

    /** 在女仆死亡位置生成墓碑并搬运财产；返回生成的墓碑（失败返回 null）。 */
    public static EntityTombstone build(EntityMaid maid, UUID ownerId) {
        if (maid == null || maid.world == null || maid.world.isRemote || ownerId == null) {
            return null;
        }
        World world = maid.world;
        BlockPos pos = new BlockPos(maid.posX, clampY(world, maid.posY), maid.posZ);
        EntityTombstone tombstone = new EntityTombstone(world, ownerId,
                pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D);
        tombstone.setMaidName(maid.getDisplayName());
        collectInto(tombstone, maid);
        return tombstone;
    }

    private static int clampY(World world, double y) {
        int iy = (int) Math.floor(y);
        // 上游：防止卡在基岩里 / 掉出世界
        if (y < 5.0D) {
            return 5;
        }
        if (iy > 254) {
            return 254;
        }
        return iy;
    }

    /** 把女仆的全部财产搬进墓碑并清空原库存（胶片由调用方在清空后生成）。 */
    public static void collectInto(EntityTombstone tombstone, EntityMaid maid) {
        boolean keep = maid.world.getGameRules().getBoolean("keepInventory");

        // 1) 背包
        MaidInventory inv = maid.getMaidInventory();
        for (int i = 0; i < inv.getSizeInventory(); i++) {
            ItemStack stack = inv.getStackInSlot(i);
            if (stack == null || stack.isEmpty()) continue;
            if (isDestroyedOnDeath(stack, keep)) {
                inv.setInventorySlotContents(i, ItemStack.EMPTY);
                continue;
            }
            inv.setInventorySlotContents(i, ItemStack.EMPTY);
            tombstone.insertItem(stack);
        }
        // 2) 装备（护甲 + 主手 + 副手）
        MaidEquipmentInventory eq = maid.getMaidEquipment();
        for (int i = 0; i < eq.getSizeInventory(); i++) {
            ItemStack stack = eq.getStackInSlot(i);
            if (stack == null || stack.isEmpty()) continue;
            if (isDestroyedOnDeath(stack, keep)) {
                eq.setInventorySlotContents(i, ItemStack.EMPTY);
                continue;
            }
            eq.setInventorySlotContents(i, ItemStack.EMPTY);
            tombstone.insertItem(stack);
        }
        // 3) 饰品
        MaidBaubleInventory bauble = maid.getMaidBauble();
        for (int i = 0; i < bauble.getSizeInventory(); i++) {
            ItemStack stack = bauble.getStackInSlot(i);
            if (stack == null || stack.isEmpty()) continue;
            if (isDestroyedOnDeath(stack, keep)) {
                bauble.setInventorySlotContents(i, ItemStack.EMPTY);
                continue;
            }
            bauble.setInventorySlotContents(i, ItemStack.EMPTY);
            tombstone.insertItem(stack);
        }
        // 4) 身上背着的背包物品（上游 IMaidBackpack.getTakeOffItemStack）
        int level = maid.getBackpackLevel();
        ItemStack backpackItem = switch (level) {
            case 1 -> new ItemStack(MaidItems.MAID_BACKPACK_SMALL);
            case 2 -> new ItemStack(MaidItems.MAID_BACKPACK_MIDDLE);
            case 3 -> new ItemStack(MaidItems.MAID_BACKPACK_BIG);
            default -> ItemStack.EMPTY;
        };
        if (!backpackItem.isEmpty()) {
            tombstone.insertItem(backpackItem);
        }
        maid.getMaidInventory().markDirty();
        maid.getMaidEquipment().markDirty();
        maid.getMaidBauble().markDirty();
    }

    /**
     * 上游 destroyVanishingCursedItems：消失诅咒物品在墓碑生成前销毁，
     * 除非 keepInventory 或属于黑名单（超蓝宝珠药水）。
     */
    private static boolean isDestroyedOnDeath(ItemStack stack, boolean keepInventory) {
        if (keepInventory) {
            return false;
        }
        if (stack.getItem() == MaidItems.ULTRAMARINE_ORB_ELIXIR) {
            return false;
        }
        return EnchantmentHelper.hasVanishingCurse(stack);
    }

    /**
     * 对齐上游 MaidDeathManager.sendMaidPos：女仆死亡时把坐标发给在线主人，
     * 格式兼容旅行地图 {@code [name:"<modelId path>", x:.., y:.., z:.., dim:<dimId>]}。
     *
     * <p>r37 修正两处与上游不一致的显示问题：
     * <ol>
     *   <li>{@code dim} 此前打印的是数字维度号（如 {@code dim:0}），上游是
     *       {@code minecraft:overworld} 这样的维度 ID —— 旅行地图只认后者；</li>
     *   <li>上游这条是**系统消息**（不带尖括号标题、不进聊天历史回弹），
     *       这里用带前缀的翻译键包裹：没有语言键时至少显示可读文本而不是
     *       裸的 {@code [name:...]} 调试串。</li>
     * </ol>
     */
    public static void sendDeathPosition(EntityMaid maid, EntityPlayer owner) {
        if (maid == null || owner == null || !(owner instanceof EntityPlayerMP)) {
            return;
        }
        if (!maid.world.getGameRules().getBoolean("showDeathMessages")) {
            return;
        }
        BlockPos p = maid.getPosition();
        String modelId = maid.getModelId();
        String name = modelId == null ? "maid" : modelId;
        int slash = name.indexOf(':');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        String dimId = dimensionId(maid);
        // r51：可读的死亡提示（女仆名 + 坐标 + 中文维度名），并保留旅行地图可解析的
        // [name:..., dim:...] 片段；两者都作为参数交给客户端语言表渲染，服务端不固定语言。
        String msg = String.format("[name:\"%s\", x:%d, y:%d, z:%d, dim:%s]",
                name, p.getX(), p.getY(), p.getZ(), dimId);
        ITextComponent displayName = maidDisplayName(maid);
        ITextComponent dimension = dimensionText(maid, dimId);
        ITextComponent line = new TextComponentTranslation(
                "message.touhou_little_maid.tombstone.death_position",
                displayName, p.getX(), p.getY(), p.getZ(), dimension, msg)
                .setStyle(new Style().setColor(TextFormatting.GRAY));
        owner.sendMessage(line);
    }

    /** 死亡提示里的女仆称呼：有自定义名显示「女仆「名字」」，否则用本地化的实体名「女仆」。 */
    static ITextComponent maidDisplayName(EntityMaid maid) {
        if (maid.hasCustomName()) {
            String custom = maid.getCustomNameTag();
            if (custom != null && !custom.isEmpty()) {
                return new TextComponentTranslation(
                        "message.touhou_little_maid.tombstone.death_maid_custom", custom);
            }
        }
        return maid.getDisplayName();
    }

    /** 维度显示名（主世界/下界/末地；模组维度退回 dimensionId 的 mod:slug 原文）。 */
    static ITextComponent dimensionText(EntityMaid maid, String dimId) {
        if ("minecraft:overworld".equals(dimId)) {
            return new TextComponentTranslation(
                    "message.touhou_little_maid.tombstone.dimension.overworld");
        }
        if ("minecraft:the_nether".equals(dimId)) {
            return new TextComponentTranslation(
                    "message.touhou_little_maid.tombstone.dimension.the_nether");
        }
        if ("minecraft:the_end".equals(dimId)) {
            return new TextComponentTranslation(
                    "message.touhou_little_maid.tombstone.dimension.the_end");
        }
        return new TextComponentString(dimId);
    }

    /** 1.12.2 维度号 → 上游风格 {@code namespace:name} 维度 ID。 */
    static String dimensionId(EntityMaid maid) {
        World world = maid.world;
        int dim = maid.dimension;
        if (dim == 0) {
            return "minecraft:overworld";
        }
        if (dim == -1) {
            return "minecraft:the_nether";
        }
        if (dim == 1) {
            return "minecraft:the_end";
        }
        // 模组维度：1.12 没有 26.1 的 ResourceKey，只能取维度类型名（如 Twilight Forest）。
        // 以前缀 minecraft: 会得到带空格的伪 ID，这里规范成小写下划线并标为 mod: 命名空间。
        try {
            String typeName = world.provider.getDimensionType().getName();
            if (typeName != null && !typeName.isEmpty()) {
                if (typeName.indexOf(':') >= 0) {
                    return typeName;
                }
                String slug = typeName.toLowerCase(java.util.Locale.ROOT)
                        .replaceAll("[^a-z0-9_]+", "_")
                        .replaceAll("^_+|_+$", "");
                if (!slug.isEmpty()) {
                    return "mod:" + slug;
                }
            }
        } catch (RuntimeException ignored) {
            // 取不到就退化为数字，保证坐标消息不丢
        }
        return "dim:" + dim;
    }
}
