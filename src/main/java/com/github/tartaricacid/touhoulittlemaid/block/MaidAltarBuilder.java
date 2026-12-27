package com.github.tartaricacid.touhoulittlemaid.block;

import net.minecraft.block.Block;
import net.minecraft.block.BlockColored;
import net.minecraft.block.BlockLog;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.oredict.OreDictionary;

/**
 * <b>祭坛多方块的匹配 / 建造 / 拆除</b>—— 对齐 26.1
 * {@code block/multiblock/MultiBlockAltar} + {@code BlockAltar}。
 *
 * <p>上游用 {@code StructureTemplate} 逐格比对（原木位置要满足 tag
 * {@code altar_pillar}，羊毛位置要满足 tag {@code altar_torii}），
 * 然后把这 38 个方块全部换成 {@code altar} 方块。
 *
 * <p>1.12.2 没有 tag 系统，等价物是 OreDictionary + 方块判断：
 * <ul>
 *   <li>原木：{@code Blocks.LOG} / {@code Blocks.LOG2}，或任何 {@code logWood} 条目
 *       （等价于 {@code #minecraft:logs}，能认其它模组的原木）</li>
 *   <li>鸟居：红色羊毛 / 红色混凝土（上游的第三个选项是红杉木板，
 *       依赖 BiomesO' Plenty，本项目不引入该依赖，故不支持）</li>
 * </ul>
 *
 * <p>本项目<b>不吞掉 38 个方块</b>，只放一个核心方块（见
 * {@link TileEntityMaidAltar} 的类注释），所以拆除时不需要「还原原方块」，
 * 也就没有那一步出错的可能。
 */
public final class MaidAltarBuilder {

    private MaidAltarBuilder() {}

    /**
     * 上游 {@code SoundEvents.BEACON_ACTIVATE} 的 1.12.2 等价物。
     * 该 Outlands 1.12.2 MCP 映射未暴露 {@code BLOCK_BEACON_ACTIVATE} 静态字段，
     * 但原版注册名 {@code block.beacon.activate} 一定在 {@code SoundEvent.REGISTRY} 里。
     * 按注册名取，取不到时退回信标充能音（同族，均为「激活完成」语义），绝不静默。
     */
    private static net.minecraft.util.SoundEvent beaconActivateSound() {
        net.minecraft.util.SoundEvent sound = net.minecraft.util.SoundEvent.REGISTRY.getObject(
                new net.minecraft.util.ResourceLocation("block.beacon.activate"));
        return sound != null ? sound : net.minecraft.init.SoundEvents.BLOCK_PORTAL_TRIGGER;
    }

    // ------------------------------------------------------------------
    // 方块判定
    // ------------------------------------------------------------------

    public static boolean isPillar(IBlockState state) {
        Block block = state.getBlock();
        if (block == Blocks.LOG || block == Blocks.LOG2 || block instanceof BlockLog) {
            return true;
        }
        // 其它模组的原木：走 OreDictionary，和上游 tag #minecraft:logs 等价
        ItemStack stack = new ItemStack(block, 1, block.getMetaFromState(state));
        return !stack.isEmpty() && OreDictionary.containsMatch(false, OreDictionary.getOres("logWood"), stack);
    }

    public static boolean isTorii(IBlockState state) {
        Block block = state.getBlock();
        // 只认红羊毛 / 红混凝土：上游 tag altar_torii 的第三个选项是红杉木板，
        // 依赖 BiomesO' Plenty，本项目不引入这个依赖
        if (block != Blocks.WOOL && block != Blocks.CONCRETE) {
            return false;
        }
        // 1.12.2 的颜色不是 BlockColored 的方法，而是方块状态的 COLOR 属性
        return state.getValue(BlockColored.COLOR) == EnumDyeColor.RED;
    }

    // ------------------------------------------------------------------
    // 匹配 / 建造
    // ------------------------------------------------------------------

    public static boolean matches(World world, BlockPos origin, MaidAltarStructure.Layout layout) {
        for (MaidAltarStructure.Cell cell : layout.cells()) {
            BlockPos pos = origin.add(cell.x(), cell.y(), cell.z());
            IBlockState state = world.getBlockState(pos);
            boolean ok = switch (cell.kind()) {
                case PILLAR -> isPillar(state);
                case TORII -> isTorii(state);
            };
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    /**
     * 结构是否仍然完整（祭坛建好之后、每次交互前调用）。
     *
     * <p>注意核心方块本身不在结构表里 —— 它在 (3,4,3) 的空中，所以这里
     * 只校验 38 个原方块，不会因为核心的存在而误判。
     */
    public static boolean validate(World world, TileEntityMaidAltar altar) {
        if (altar.isInvalid()) {
            return false;
        }
        return matches(world, altar.getOrigin(), altar.getLayout());
    }

    /**
     * 御币右键触发的建造入口。
     *
     * <p>上游 {@code ItemGohei#useOn} 会把 4 个水平方向各试一遍
     * （{@code for (Direction direction : Direction.Plane.HORIZONTAL)}），
     * 第一个匹配的方向就是「玩家面朝的那个方向」，所以不需要玩家朝向参数 ——
     * 结构本身会告诉我们它是朝哪建的。这里照搬这个策略，并补一层容错：
     *
     * <ul>
     *   <li>快路径：按 4 个朝向的标准点击格反推原点（上游要求「第四层中间偏左」）；</li>
     *   <li>容错扫描：把点击的方块当作 38 格中的任意一格，反推 4 朝向 × 38 个候选原点。
     *       这样玩家点到鸟居另一根立柱或另一层原木也能建成，不再因为「没点中那一格」
     *       而毫无反应；{@code matches} 校验全部 38 格，不会误认半搭的结构。</li>
     * </ul>
     *
     * @param click 玩家点击的方块（属于祭坛结构 38 格之一）
     * @return 建好了返回 {@code true}
     */
    public static boolean tryBuild(World world, BlockPos click, EntityPlayer player) {
        for (EnumFacing facing : EnumFacing.Plane.HORIZONTAL) {
            if (buildOne(world, click, facing.getHorizontalIndex(), player)) {
                return true;
            }
        }
        // 容错：点击的是结构里其它格时，以该格为锚点反推原点
        for (EnumFacing facing : EnumFacing.Plane.HORIZONTAL) {
            int horizontal = facing.getHorizontalIndex();
            for (MaidAltarStructure.Cell cell : MaidAltarStructure.of(horizontal).cells()) {
                BlockPos origin = click.subtract(new BlockPos(cell.x(), cell.y(), cell.z()));
                if (buildAt(world, click, origin, horizontal, player)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean buildOne(World world, BlockPos click, int horizontal, EntityPlayer player) {
        MaidAltarStructure.Layout layout = MaidAltarStructure.of(horizontal);
        BlockPos origin = new BlockPos(
                layout.originX(click.getX()),
                layout.originY(click.getY()),
                layout.originZ(click.getZ()));
        return buildAt(world, click, origin, horizontal, player);
    }

    private static boolean buildAt(World world, BlockPos click, BlockPos origin,
                                   int horizontal, EntityPlayer player) {
        MaidAltarStructure.Layout layout = MaidAltarStructure.of(horizontal);

        // 点击的方块必须真的属于这个结构，否则「站在别处点空气」也能建出祭坛
        boolean clickInside = false;
        for (MaidAltarStructure.Cell cell : layout.cells()) {
            if (origin.add(cell.x(), cell.y(), cell.z()).equals(click)) {
                clickInside = true;
                break;
            }
        }
        if (!clickInside) {
            return false;
        }

        if (!matches(world, origin, layout)) {
            return false;
        }

        BlockPos corePos = origin.add(
                MaidAltarStructure.CENTRE_DX, MaidAltarStructure.CORE_DY, MaidAltarStructure.CENTRE_DZ);
        if (!world.isAirBlock(corePos)) {
            TileEntity existing = world.getTileEntity(corePos);
            if (!(existing instanceof TileEntityMaidAltar stale)) {
                // 真被玩家放的方块占了 —— 不覆盖别人的东西
                return false;
            }
            // 残留核心：上一次建好之后结构被拆了，却没有再右键柱顶触发 validate，
            // 于是这个不可见、hardness=-1（挖不掉）的方块就永久占位。
            // 不在这里清掉的话，下面的 setBlockState 永远走不到，
            // 玩家会看到「结构摆对了但御币怎么点都没反应」，且无法自救。
            // 物品照常吐出来，与结构被拆时的处理一致。
            teardown(world, stale, true);
        }

        if (world.isRemote) {
            return true;
        }

        world.setBlockState(corePos, MaidBlocks.ALTAR.getDefaultState(), 3);
        TileEntity te = world.getTileEntity(corePos);
        if (!(te instanceof TileEntityMaidAltar altar)) {
            // 理论上不可能：setBlockState 之后 TE 一定已创建。
            // 真出现了就回滚，避免留下一个没有数据的神秘方块。
            world.setBlockToAir(corePos);
            return false;
        }
        altar.configure(origin, horizontal);
        altar.markDirty();

        // 对齐上游 ItemGohei.checkAndBuild：build 成功后 BEACON_ACTIVATE 音效 +
        // MAID_EVENT(BUILD_ALTAR) 成就触发。原用 PORTAL_TRIGGER 属占位符音效。
        world.playSound(null, click, beaconActivateSound(),
                SoundCategory.BLOCKS, 1.5F, 1.0F);
        if (player != null) {
            player.sendStatusMessage(new net.minecraft.util.text.TextComponentTranslation(
                    "message.touhou_little_maid.altar.built"), true);
            com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.trigger(
                    player, com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.BUILD_ALTAR);
        }
        return true;
    }

    // ------------------------------------------------------------------
    // 查找
    // ------------------------------------------------------------------

    /**
     * 该方块是否是某个祭坛的可放置位（柱顶）。
     *
     * <p><b>为什么不用遍历 {@code loadedTileEntityList}</b>：祭坛 8×8 会跨 chunk，
     * 玩家站在结构边缘点柱顶时，核心方块所在的 chunk 可能没加载，列表里就没有它。
     * 这里改成「按 4 个朝向反推核心坐标 + getTileEntity」，即使核心 chunk 未加载，
     * {@code World.getTileEntity} 也会把 chunk 取出来。
     *
     * <p>成本：4 朝向 × 6 柱顶 = 24 次坐标运算 + 最多 24 次 getTileEntity，
     * 只在右键柱顶时发生，可忽略。
     */
    public static TileEntityMaidAltar findByTop(World world, BlockPos pos) {
        for (EnumFacing facing : EnumFacing.Plane.HORIZONTAL) {
            MaidAltarStructure.Layout layout = MaidAltarStructure.of(facing.getHorizontalIndex());
            for (MaidAltarStructure.Cell top : layout.itemTops()) {
                BlockPos origin = pos.subtract(new BlockPos(top.x(), top.y(), top.z()));
                TileEntityMaidAltar altar = altarAt(world, origin);
                if (altar != null && altar.slotAt(pos) >= 0) {
                    return altar;
                }
            }
        }
        return null;
    }

    /** 该方块是否属于某个祭坛的结构（用于破坏联动）。 */
    public static TileEntityMaidAltar findByStructurePos(World world, BlockPos pos) {
        for (EnumFacing facing : EnumFacing.Plane.HORIZONTAL) {
            MaidAltarStructure.Layout layout = MaidAltarStructure.of(facing.getHorizontalIndex());
            for (MaidAltarStructure.Cell cell : layout.cells()) {
                BlockPos origin = pos.subtract(new BlockPos(cell.x(), cell.y(), cell.z()));
                TileEntityMaidAltar altar = altarAt(world, origin);
                if (altar != null && altar.containsStructurePos(pos)) {
                    return altar;
                }
            }
        }
        return null;
    }

    /**
     * 由结构原点找核心方块上的 TE，并核对原点确实是它记的那个。
     *
     * <p>r48：不再用 {@code isBlockLoaded(core)} 提前 return —— 8×8 结构跨 chunk 时
     * 玩家站在边缘点击柱顶/拆柱，核心 chunk 可能尚未加载，但 {@code getTileEntity}
     * 本身会按需加载该 chunk（与 {@link #findByTop} 上方注释一致）。提前 return 会让
     * 边缘交互表现为「右键没反应、拆柱子不散架」。
     */
    private static TileEntityMaidAltar altarAt(World world, BlockPos origin) {
        BlockPos core = origin.add(
                MaidAltarStructure.CENTRE_DX, MaidAltarStructure.CORE_DY, MaidAltarStructure.CENTRE_DZ);
        TileEntity te = world.getTileEntity(core);
        if (!(te instanceof TileEntityMaidAltar altar) || altar.isInvalid()) {
            return null;
        }
        return altar.getOrigin().equals(origin) ? altar : null;
    }

    // ------------------------------------------------------------------
    // 拆除
    // ------------------------------------------------------------------

    /**
     * 拆掉祭坛：掉落 6 个槽里的物品，然后移除核心方块。
     *
     * @param dropItems 结构被破坏时 true（物品要还给玩家）；
     *                  合成成功时 false（物品已经被消耗）
     */
    public static void teardown(World world, TileEntityMaidAltar altar, boolean dropItems) {
        if (world.isRemote || altar.isInvalid()) {
            return;
        }
        BlockPos corePos = altar.getPos();

        if (dropItems) {
            for (int i = 0; i < TileEntityMaidAltar.SLOTS; i++) {
                ItemStack stack = altar.getItem(i);
                if (stack.isEmpty()) continue;
                EntityItem drop = new EntityItem(world,
                        corePos.getX() + 0.5D, corePos.getY() + 0.2D, corePos.getZ() + 0.5D, stack);
                drop.setDefaultPickupDelay();
                world.spawnEntity(drop);
            }
        }
        altar.clearItems();

        // 对齐上游 BlockAltar#restoreStorageBlock 的 BEACON_DEACTIVATE
        net.minecraft.util.SoundEvent deactivate = net.minecraft.util.SoundEvent.REGISTRY.getObject(
                new net.minecraft.util.ResourceLocation("block.beacon.deactivate"));
        world.playSound(null, corePos,
                deactivate != null ? deactivate : net.minecraft.init.SoundEvents.BLOCK_END_PORTAL_SPAWN,
                SoundCategory.BLOCKS, 1.5F, 1.0F);
        world.setBlockToAir(corePos);
    }
}
