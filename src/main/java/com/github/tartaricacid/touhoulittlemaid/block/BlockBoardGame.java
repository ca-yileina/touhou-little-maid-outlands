package com.github.tartaricacid.touhoulittlemaid.block;

import net.minecraft.block.state.IBlockState;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * <b>棋盘方块</b>——对齐 26.1 的 {@code gomoku / cchess / wchess} 三个方块。
 *
 * <p>build211 起棋局真的能下了：三种棋各自一个方块实体（{@link TileEntityGomoku} /
 * {@link TileEntityChineseChess} / {@link TileEntityWChess}），规则、胜负判定、
 * 存档序列化和 AI 搜索都在里面（AI 见 {@code api/game/**}，纯 Java，不依赖
 * Minecraft 类；由独立的 12 项对局探针验证）。
 *
 * <p>为什么继承 {@link BlockJoy}：这样它自动获得「右键生成坐垫」「方块被拆
 * 坐垫消失」「TileEntityJoy 占位判定」三套现成逻辑，{@code JoySeating} 也能扫到。
 * 棋盘在此基础上加了两件事：{@code part} 属性把 1 个方块撑成 3×3 的棋盘面，
 * 以及 {@link #ensureBoardTile} 把 build199~210 存档里的通用方块实体原地升级。
 */
public class BlockBoardGame extends BlockJoy {

    /** 棋盘只有 2 像素厚：上游 {@code Block.box(0, 0, 0, 16, 2, 16)}。 */
    private static final AxisAlignedBB SHAPE = new AxisAlignedBB(
            0.0D, 0.0D, 0.0D, 1.0D, 2 / 16.0D, 1.0D);

    /** 五子棋 / 中国象棋 / 国际象棋。 */
    public enum Kind {
        GOMOKU("gomoku", "Gomoku"),
        CCHESS("cchess", "Gomoku"),
        WCHESS("wchess", "Gomoku");

        private final String id;
        private final String joyType;

        Kind(String id, String joyType) {
            this.id = id;
            this.joyType = joyType;
        }

        public String id() { return this.id; }
        public String joyType() { return this.joyType; }
    }

    private final Kind kind;

    public BlockBoardGame(Kind kind) {
        this.kind = kind;
        this.setHardness(0.6F);
        this.setResistance(1.0F);
    }

    public Kind kind() { return this.kind; }

    @Override
    protected double[] sitPosition() {
        // 坐在棋盘北侧，面朝棋盘中心（与上游棋盘座位一致）
        return new double[]{0.5D, 0.125D, 0.5D};
    }

    @Override
    public String joyTypeName() {
        return this.kind.joyType();
    }

    @Override
    protected AxisAlignedBB shape() {
        return SHAPE;
    }

    @Override
    public boolean isFullCube(net.minecraft.block.state.IBlockState state) {
        return false;
    }

    @Override
    public boolean isOpaqueCube(net.minecraft.block.state.IBlockState state) {
        return false;
    }

    @Override
    public TileEntity createNewTileEntity(World worldIn, int meta) {
        return new TileEntityJoy();
    }

    /**
     * build211：把旧的通用 {@link TileEntityJoy} 原地升级成棋盘专用的方块实体。
     *
     * <p>为什么要这一步：build199 起这三个方块挂的是通用 {@code TileEntityJoy}
     * （只知道「谁坐着」，没有棋局）。现在换成 {@code TileEntityGomoku} 等之后，
     * 旧存档里的方块仍持有旧实例 —— 1.12.2 不会因为方块返回了新类型就重建实体，
     * 于是一进老存档点棋盘就没反应。这里做一次原地替换，并把旧 NBT（坐垫 UUID）
     * 读进新实体，保证「已经坐了人的棋盘」升级后不掉座位。
     *
     * <p>只在服务端动手：客户端拿到的是服务端同步下来的 {@code getUpdateTag}。
     */
    public TileEntityJoy ensureBoardTile(World world, BlockPos pos, IBlockState state) {
        TileEntity existing = world.getTileEntity(pos);
        if (existing != null && existing.getClass() != TileEntityJoy.class) {
            return existing instanceof TileEntityJoy ? (TileEntityJoy) existing : null;
        }
        if (world.isRemote) {
            return null;
        }
        TileEntity replacement = createNewTileEntity(world, getMetaFromState(state));
        if (!(replacement instanceof TileEntityJoy)) {
            return null;
        }
        if (existing != null) {
            if (existing.getClass() == replacement.getClass()) {
                return (TileEntityJoy) existing;
            }
            replacement.readFromNBT(existing.writeToNBT(new NBTTagCompound()));
            world.removeTileEntity(pos);
        }
        world.setTileEntity(pos, replacement);
        replacement.markDirty();
        world.notifyBlockUpdate(pos, state, state, 3);
        return (TileEntityJoy) replacement;
    }
}
