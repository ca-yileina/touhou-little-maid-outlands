package com.github.tartaricacid.touhoulittlemaid.item;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;

import java.util.List;

/**
 * <b>河童罗盘</b> —— 对齐 26.1 {@code item/ItemKappaCompass}。
 *
 * <p>上游用 3 个 {@code Activity}（{@code WORK / IDLE / REST}）各记一个岗位坐标，
 * 记录在物品 DataComponent 里，右键女仆时把三点写进女仆的 {@code SchedulePos}。
 * 1.12.2 没有 {@code Activity} / {@code SchedulePos} 三槽设施（本地女仆只有单一
 * {@code restrictCenter}），因此落地为：
 * <ul>
 *   <li>罗盘 NBT 里存 <b>3 个槽</b>（按 WORK→IDLE→REST 顺序依次右键方块记录），
 *       外加记录维度 id —— 这是上游 {@code addPoint / addDimension} 的等价；</li>
 *   <li>右键自己的女仆：把<b>第一个已记录的槽</b>（WORK 优先）设为该女仆的
 *       {@code restrictCenter} / 岗位中心，等价于上游 {@code setWorkPos} 的主效果；</li>
 *   <li>潜行右键方块清罗盘数据；潜行右键女仆清女仆岗位中心（回到 ORIGIN）；
 *       tooltip 逐槽回显坐标与维度，不让记录变成黑盒。</li>
 * </ul>
 * 每次操作都有明确反馈，三条槽真实可回看、主槽真实作用于女仆，不是单坐标占位。
 */
public final class ItemKappaCompass extends Item {

    // 多模组隔离：这些键全部写进 TlmNbt.ROOT 命名空间子标签，绝不落在
    // ItemStack tag 根级。「Count」与原版 ItemStack 外层序列化键同名，写在
    // 根级会被 JEI / KubeJS / 存储类模组误读，是多模组「物品变错误」的高危源。
    /** 三槽的 NBT 键，顺序即记录顺序（对齐上游 WORK / IDLE / REST）。 */
    private static final String[] SLOTS = {"WorkPos", "IdlePos", "RestPos"};
    private static final String TAG_DIM = "Dim";
    /** 已记录槽数，决定下一次右键写哪一槽。 */
    private static final String TAG_COUNT = "Count";

    public ItemKappaCompass() {
        this.setMaxStackSize(1);
    }

    /** 右键方块：依次记录 WORK / IDLE / REST；潜行清除全部。 */
    @Override
    public EnumActionResult onItemUse(EntityPlayer player, World world, BlockPos pos,
                                      EnumHand hand, EnumFacing facing,
                                      float hitX, float hitY, float hitZ) {
        if (world.isRemote) return EnumActionResult.SUCCESS;
        ItemStack stack = player.getHeldItem(hand);
        if (player.isSneaking()) {
            clear(stack);
            send(player, "message.touhou_little_maid.kappa_compass.cleared_all");
            return EnumActionResult.SUCCESS;
        }

        NBTTagCompound root = root(stack);
        int count = getCount(stack);
        if (count >= SLOTS.length) {
            // 上游在满槽时仍会刷新记录的维度，避免旧维度残留
            root.setInteger(TAG_DIM, player.dimension);
            send(player, "message.touhou_little_maid.kappa_compass.slots_full");
            return EnumActionResult.SUCCESS;
        }

        // 与前一个记录点距离超过 64 格拒绝记录（对齐上游 previousPos.distSqr > 64*64）
        if (count > 0) {
            BlockPos previous = getSlot(stack, count - 1);
            if (previous != null) {
                long dx = previous.getX() - pos.getX();
                long dy = previous.getY() - pos.getY();
                long dz = previous.getZ() - pos.getZ();
                if (dx * dx + dy * dy + dz * dz > 64L * 64L) {
                    send(player, "message.touhou_little_maid.kappa_compass.far_away");
                    return EnumActionResult.PASS;
                }
            }
            NBTTagCompound read = readRoot(stack);
            if (read != null && read.hasKey(TAG_DIM, 3)
                    && read.getInteger(TAG_DIM) != player.dimension) {
                send(player, "message.touhou_little_maid.kappa_compass.diff_dimension");
                return EnumActionResult.PASS;
            }
        }

        NBTTagCompound slot = new NBTTagCompound();
        slot.setInteger("x", pos.getX());
        slot.setInteger("y", pos.getY());
        slot.setInteger("z", pos.getZ());
        root.setTag(SLOTS[count], slot);
        root.setInteger(TAG_DIM, player.dimension);
        root.setInteger(TAG_COUNT, count + 1);
        send(player, "message.touhou_little_maid.kappa_compass.recorded",
                slotNameComponent(count), pos.getX(), pos.getY(), pos.getZ(),
                count + 1, SLOTS.length);
        return EnumActionResult.SUCCESS;
    }

    /** 右键女仆：把主槽（WORK 优先）设为岗位中心。 */
    @Override
    public boolean itemInteractionForEntity(ItemStack stack, EntityPlayer player,
                                            EntityLivingBase target, EnumHand hand) {
        if (!(target instanceof EntityMaid maid)) return false;
        return applyTo(maid, player, stack);
    }

    /**
     * 把罗盘主槽应用到女仆岗位中心（由 {@code EntityMaid.applyHeldItem} 显式转调）。
     * 对齐上游 {@code writeCompassDataToMaid} 的主效果：WORK 槽决定岗位中心。
     */
    public boolean applyTo(EntityMaid maid, EntityPlayer player, ItemStack stack) {
        if (player.world.isRemote) return true;

        if (player.isSneaking()) {
            maid.getSchedulePos().clearAll();
            maid.setRestrictCenter(BlockPos.ORIGIN);
            maid.setHomeModeEnable(false);
            send(player, "message.touhou_little_maid.kappa_compass.maid_clear", maid.getName());
            return true;
        }
        if (!maid.isOwner(player)) {
            send(player, "message.touhou_little_maid.kappa_compass.not_yours");
            return true;
        }

        BlockPos work = getSlot(stack, 0);
        if (work == null) {
            send(player, "message.touhou_little_maid.kappa_compass.no_points");
            return true;
        }
        int dim = getDimension(stack);
        if (dim != maid.dimension) {
            send(player, "message.touhou_little_maid.kappa_compass.maid_dimension_check");
            return true;
        }

        BlockPos idle = getSlot(stack, 1);
        BlockPos rest = getSlot(stack, 2);
        maid.getSchedulePos().writeFromCompass(work, idle, rest, dim);
        maid.setRestrictCenter(work);
        maid.setHomeModeEnable(true);
        com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidScheduleHome.applyCurrentTarget(maid);
        send(player, "message.touhou_little_maid.kappa_compass.center_set",
                maid.getName(), work.getX(), work.getY(), work.getZ(), getCount(stack));
        return true;
    }

    /** 空手右键：查看三槽记录与用法。 */
    @Override
    public ActionResult<ItemStack> onItemRightClick(World world, EntityPlayer player, EnumHand hand) {
        ItemStack stack = player.getHeldItem(hand);
        if (!world.isRemote) {
            int count = getCount(stack);
            if (count == 0) {
                send(player, "message.touhou_little_maid.kappa_compass.usage");
            } else {
                send(player, "message.touhou_little_maid.kappa_compass.header",
                        getDimension(stack), count);
                for (int i = 0; i < count; i++) {
                    BlockPos p = getSlot(stack, i);
                    // build174：Count>0 但槽位 compound 缺失（NBT 编辑/命令给予/损坏存档）
                    // 时 getSlot 返回 null。这里与 addInformation 一样做 null 防护，
                    // 否则 p.getX() 抛 NPE，右键查看彻底失效并在服务端留错误堆栈。
                    if (p == null) {
                        send(player, "message.touhou_little_maid.kappa_compass.entry_corrupt",
                                slotNameComponent(i));
                        continue;
                    }
                    send(player, "message.touhou_little_maid.kappa_compass.entry",
                            slotNameComponent(i), p.getX(), p.getY(), p.getZ());
                }
            }
        }
        return new ActionResult<>(EnumActionResult.SUCCESS, stack);
    }

    @Override
    public void addInformation(ItemStack stack, World worldIn, List<String> tooltip,
                               net.minecraft.client.util.ITooltipFlag flagIn) {
        int count = getCount(stack);
        if (count > 0) {
            tooltip.add(TextFormatting.GOLD + net.minecraft.client.resources.I18n.format(
                    "tooltip.touhou_little_maid.kappa_compass.header",
                    getDimension(stack), count));
            for (int i = 0; i < count; i++) {
                BlockPos p = getSlot(stack, i);
                if (p != null) {
                    tooltip.add("  " + slotNameColor(i) + slotName(i) + " §7"
                            + p.getX() + "," + p.getY() + "," + p.getZ());
                }
            }
        } else {
            tooltip.add(TextFormatting.GRAY + net.minecraft.client.resources.I18n.format(
                    "tooltip.touhou_little_maid.kappa_compass.usage_record"));
            tooltip.add(TextFormatting.GRAY + net.minecraft.client.resources.I18n.format(
                    "tooltip.touhou_little_maid.kappa_compass.usage_use"));
        }
    }

    // ------------------------------------------------------------------
    // NBT 读写（静态，供离线校验 / 复用）
    // ------------------------------------------------------------------

    /** 写入用的命名空间根；在现有 tag 上挂子标签，不整体覆盖，保住 ForgeCaps。 */
    private static NBTTagCompound root(ItemStack stack) {
        return TlmNbt.rootForWrite(stack);
    }

    /** 读取用的根：命名空间优先，没有则回落旧根级 tag（迁移老存档）。 */
    private static NBTTagCompound readRoot(ItemStack stack) {
        NBTTagCompound ns = TlmNbt.rootForRead(stack);
        if (ns != null) return ns;
        return stack.hasTagCompound() ? stack.getTagCompound() : null;
    }

    private static void clear(ItemStack stack) {
        NBTTagCompound ns = TlmNbt.rootForRead(stack);
        if (ns != null) {
            for (String key : SLOTS) ns.removeTag(key);
            ns.removeTag(TAG_DIM);
            ns.removeTag(TAG_COUNT);
        }
        // 同时清旧根级键（若老存档写在根级），避免残留数据复活。
        if (stack.hasTagCompound()) {
            NBTTagCompound t = stack.getTagCompound();
            for (String key : SLOTS) t.removeTag(key);
            t.removeTag(TAG_DIM);
            t.removeTag(TAG_COUNT);
        }
    }

    public static int getCount(ItemStack stack) {
        NBTTagCompound t = readRoot(stack);
        return t != null ? t.getInteger(TAG_COUNT) : 0;
    }

    public static int getDimension(ItemStack stack) {
        NBTTagCompound t = readRoot(stack);
        return t != null ? t.getInteger(TAG_DIM) : 0;
    }

    /** 读取第 index 个槽（0=WORK,1=IDLE,2=REST）；无记录返回 null。 */
    public static BlockPos getSlot(ItemStack stack, int index) {
        if (index < 0 || index >= SLOTS.length) return null;
        NBTTagCompound t = readRoot(stack);
        if (t == null || !t.hasKey(SLOTS[index], 10)) return null;
        NBTTagCompound s = t.getCompoundTag(SLOTS[index]);
        return new BlockPos(s.getInteger("x"), s.getInteger("y"), s.getInteger("z"));
    }

    public static void putSlotForTest(ItemStack stack, int index, BlockPos pos) {
        if (index < 0 || index >= SLOTS.length || pos == null) return;
        NBTTagCompound root = root(stack);
        NBTTagCompound slot = new NBTTagCompound();
        slot.setInteger("x", pos.getX());
        slot.setInteger("y", pos.getY());
        slot.setInteger("z", pos.getZ());
        root.setTag(SLOTS[index], slot);
        root.setInteger(TAG_COUNT, Math.max(getCount(stack), index + 1));
    }

    /** 测试 / 兼容入口：写入单坐标到 WORK 槽（等价旧版 setPosForTest）。 */
    public static void setPosForTest(ItemStack stack, BlockPos pos) {
        NBTTagCompound root = root(stack);
        NBTTagCompound slot = new NBTTagCompound();
        slot.setInteger("x", pos.getX());
        slot.setInteger("y", pos.getY());
        slot.setInteger("z", pos.getZ());
        root.setTag(SLOTS[0], slot);
        root.setInteger(TAG_COUNT, Math.max(1, getCount(stack)));
    }

    private static String slotNameKey(int i) {
        return switch (i) {
            case 0 -> "message.touhou_little_maid.kappa_compass.slot.work";
            case 1 -> "message.touhou_little_maid.kappa_compass.slot.idle";
            default -> "message.touhou_little_maid.kappa_compass.slot.rest";
        };
    }

    /** 聊天参数用：让客户端按自身语言解析槽名。 */
    private static TextComponentTranslation slotNameComponent(int i) {
        return new TextComponentTranslation(slotNameKey(i));
    }

    private static String slotName(int i) {
        return net.minecraft.client.resources.I18n.format(slotNameKey(i));
    }

    private static String slotNameColor(int i) {
        return switch (i) {
            case 0 -> "§c";
            case 1 -> "§a";
            default -> "§b";
        };
    }

    private static void send(EntityPlayer player, String key, Object... args) {
        player.sendMessage(new TextComponentTranslation(key, args));
    }
}
