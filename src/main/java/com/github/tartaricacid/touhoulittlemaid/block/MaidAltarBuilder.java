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
 * <p>r49 起与上游一致：建造时把 38 格<b>全部替换为不可见的 {@code BlockMaidAltar} 替身</b>
 * 并把每格原 {@code IBlockState} 快照保存在核心 TE 的 NBT 中，视觉由核心 TESR 绘制上游
 * 220-cube Bedrock 祭坛模型；拆坛（手动挖任意一块 / 爆炸 / 非玩家破坏）时把 38 格按快照
 * 精确还原，不留隐形方块。
 */
public final class MaidAltarBuilder {

    /** 还原期间的全局重入保护：replace 原方块时回调的 breakBlock 不再触发二次散架。 */
    private static boolean restoring;

    public static boolean isRestoring() {
        return restoring;
    }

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
     * 已建好的祭坛是否仍然完整。
     *
     * <p>r49 起 38 格已被替换为 {@link BlockMaidAltar} 替身（原方块保存在核心 TE 里），
     * 所以建成后的完整性判据是「38 格替身 + 核心载体都在位」，而不是原版原木/羊毛的 {@link #matches}。
     */
    public static boolean validate(World world, TileEntityMaidAltar altar) {
        if (altar == null || altar.isInvalid() || altar.isTearingDown()) {
            return false;
        }
        BlockPos origin = altar.getOrigin();
        for (MaidAltarStructure.Cell cell : altar.getLayout().cells()) {
            BlockPos pos = origin.add(cell.x(), cell.y(), cell.z());
            if (world.getBlockState(pos).getBlock() != MaidBlocks.ALTAR) {
                return false;
            }
        }
        BlockPos corePos = origin.add(
                MaidAltarStructure.CENTRE_DX, MaidAltarStructure.CORE_DY, MaidAltarStructure.CENTRE_DZ);
        return world.getBlockState(corePos).getBlock() == MaidBlocks.ALTAR
                && world.getTileEntity(corePos) == altar;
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

        // 38 格必须还是玩家搭的原木 / 红羊毛、红混凝土（已被占用或已建成的不是原结构）
        if (!matches(world, origin, layout)) {
            return false;
        }

        BlockPos corePos = origin.add(
                MaidAltarStructure.CENTRE_DX, MaidAltarStructure.CORE_DY, MaidAltarStructure.CENTRE_DZ);
        if (!world.isAirBlock(corePos)) {
            TileEntity existing = world.getTileEntity(corePos);
            if (!(existing instanceof TileEntityMaidAltar stale)) {
                // 核心格被玩家方块占用 —— 不覆盖别人的东西
                return false;
            }
            // 残留核心：上一轮非玩家拆除留下的核心，先把它散架还原再重新建。
            teardown(world, stale, true);
            if (!world.isAirBlock(corePos)) {
                return false;
            }
        }

        if (world.isRemote) {
            return true;
        }

        // r49：先快照 38 格原方块状态，再把 38 格全部替换为隐形 altar 替身 —— 与上游一致。
        java.util.Map<BlockPos, net.minecraft.block.state.IBlockState> originals =
                new java.util.HashMap<>();
        for (MaidAltarStructure.Cell cell : layout.cells()) {
            BlockPos rel = new BlockPos(cell.x(), cell.y(), cell.z());
            originals.put(rel, world.getBlockState(origin.add(rel)));
        }

        restoring = true;
        try {
            world.setBlockState(corePos, BlockMaidAltar.coreState(), 3);
            TileEntity te = world.getTileEntity(corePos);
            if (!(te instanceof TileEntityMaidAltar altar)) {
                world.setBlockToAir(corePos);
                return false;
            }
            altar.configure(origin, horizontal);
            altar.setOriginalStates(originals);
            for (MaidAltarStructure.Cell cell : layout.cells()) {
                BlockPos pos = origin.add(cell.x(), cell.y(), cell.z());
                if (!pos.equals(corePos)) {
                    world.setBlockState(pos, BlockMaidAltar.partState(), 3);
                }
            }
            if (!validate(world, altar)) {
                altar.setTearingDown(true);
                restoreOriginalBlocks(world, altar, originals);
                world.setBlockToAir(corePos);
                return false;
            }
        } finally {
            restoring = false;
        }

        // 建造成功：信标激活音 + 少量法阵光尘 + BUILD_ALTAR 成就（对齐上游 MAID_EVENT(BUILD_ALTAR)）
        world.playSound(null, click, beaconActivateSound(),
                SoundCategory.BLOCKS, 1.5F, 1.0F);
        BlockPos centre = origin.add(MaidAltarStructure.CENTRE_DX, MaidAltarStructure.CENTRE_DY,
                MaidAltarStructure.CENTRE_DZ);
        for (int i = 0; i < 32; i++) {
            double px = origin.getX() + 0.5D + world.rand.nextDouble() * 7.0D;
            double pz = origin.getZ() + 0.5D + world.rand.nextDouble() * 7.0D;
            world.spawnParticle(net.minecraft.util.EnumParticleTypes.PORTAL,
                    px, centre.getY() + world.rand.nextDouble() * 2.0D, pz,
                    0.0D, 0.05D, 0.0D);
        }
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
    // 拆除 / 还原
    // ------------------------------------------------------------------

    /**
     * 拆掉祭坛：把 38 格全部还原为各自原来的方块状态，移除核心块，按需吐出 6 槽材料。
     *
     * <p>对齐上游 {@code restoreStorageBlock}：不会把原木/红羊毛变成掉落物重复刷，
     * 只有被玩家亲手破坏的那一格由原方块自身的掉落逻辑处理；6 槽放上去的祭品则全部退还。
     */
    public static void teardown(World world, TileEntityMaidAltar altar, boolean dropItems) {
        if (world == null || world.isRemote || altar == null || restoring || altar.isTearingDown()) {
            return;
        }
        BlockPos origin = altar.getOrigin();
        BlockPos corePos = altar.getPos();
        BlockPos centre = origin.add(MaidAltarStructure.CENTRE_DX, MaidAltarStructure.CENTRE_DY,
                MaidAltarStructure.CENTRE_DZ);

        java.util.List<ItemStack> drops = new java.util.ArrayList<>();
        if (dropItems) {
            for (int i = 0; i < TileEntityMaidAltar.SLOTS; i++) {
                ItemStack stack = altar.getItem(i);
                if (stack != null && !stack.isEmpty()) {
                    drops.add(stack.copy());
                }
            }
        }
        altar.clearItemsForTeardown();

        restoring = true;
        altar.setTearingDown(true);
        try {
            restoreOriginalBlocks(world, altar, null);
            if (world.getBlockState(corePos).getBlock() == MaidBlocks.ALTAR) {
                world.setBlockToAir(corePos);
            }
        } finally {
            restoring = false;
        }

        for (ItemStack stack : drops) {
            EntityItem drop = new EntityItem(world,
                    centre.getX() + 0.5D, centre.getY() + 0.6D, centre.getZ() + 0.5D, stack);
            drop.setDefaultPickupDelay();
            world.spawnEntity(drop);
        }

        // 对齐上游 BEACON_DEACTIVATE（注册名 block.beacon.deactivate）
        net.minecraft.util.SoundEvent deactivate = net.minecraft.util.SoundEvent.REGISTRY.getObject(
                new net.minecraft.util.ResourceLocation("block.beacon.deactivate"));
        world.playSound(null, centre,
                deactivate != null ? deactivate : net.minecraft.init.SoundEvents.BLOCK_END_PORTAL_SPAWN,
                SoundCategory.BLOCKS, 1.5F, 1.0F);
        altar.setTearingDown(false);
    }

    /**
     * 由 {@link BlockMaidAltar#breakBlock} 回调：非玩家原因（爆炸、活塞、/setblock、模组工具）
     * 把任意一块替身替换掉时立即散架还原其余 37 格（当前格由外层新方块覆盖）。
     */
    public static void onAltarBlockRemoved(World world, BlockPos pos,
                                           net.minecraft.block.state.IBlockState oldState) {
        if (world == null || world.isRemote || restoring || oldState.getBlock() != MaidBlocks.ALTAR) {
            return;
        }
        TileEntityMaidAltar altar = null;
        if (oldState.getValue(BlockMaidAltar.CORE)) {
            TileEntity te = world.getTileEntity(pos);
            if (te instanceof TileEntityMaidAltar found && found.getPos().equals(pos)) {
                altar = found;
            }
        }
        if (altar == null) {
            altar = findByStructurePos(world, pos);
        }
        if (altar != null) {
            teardown(world, altar, true);
        }
    }

    /**
     * 把 38 格还原为原方块状态。若快照缺失（例如老存档升级前建的祭坛），
     * 按结构格的 PILLAR / TORII 类型回退到默认原木 / 红羊毛，绝不留下隐形方块。
     */
    private static void restoreOriginalBlocks(World world, TileEntityMaidAltar altar,
                                               java.util.Map<BlockPos, net.minecraft.block.state.IBlockState> fallback) {
        BlockPos origin = altar.getOrigin();
        for (MaidAltarStructure.Cell cell : altar.getLayout().cells()) {
            BlockPos rel = new BlockPos(cell.x(), cell.y(), cell.z());
            net.minecraft.block.state.IBlockState state =
                    fallback != null ? fallback.get(rel) : altar.originalStateAt(rel);
            if (state == null || state.getBlock() == MaidBlocks.ALTAR) {
                if (cell.kind() == MaidAltarStructure.Kind.PILLAR) {
                    state = net.minecraft.init.Blocks.LOG.getDefaultState();
                } else {
                    state = net.minecraft.init.Blocks.WOOL.getDefaultState()
                            .withProperty(net.minecraft.block.BlockColored.COLOR, net.minecraft.item.EnumDyeColor.RED);
                }
            }
            BlockPos pos = origin.add(rel);
            if (world.getBlockState(pos) != state) {
                world.setBlockState(pos, state, 3);
            }
        }
    }
}
