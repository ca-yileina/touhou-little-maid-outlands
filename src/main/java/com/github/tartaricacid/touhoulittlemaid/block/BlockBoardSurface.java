package com.github.tartaricacid.touhoulittlemaid.block;

import com.github.tartaricacid.touhoulittlemaid.entity.EntitySit;
import net.minecraft.block.material.EnumPushReaction;
import net.minecraft.block.properties.PropertyInteger;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumBlockRenderType;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;

/** The four old centre orientations retain metas 0–3. Eight edge parts use metas 4–11. */
public abstract class BlockBoardSurface extends BlockBoardGame {
    public static final PropertyInteger PART = PropertyInteger.create("part", 0, 8);
    private static final int[] DX = {0,-1,0,1,-1,1,-1,0,1};
    private static final int[] DZ = {0,-1,-1,-1,0,0,1,1,1};

    protected BlockBoardSurface(Kind kind) {
        super(kind);
        setDefaultState(getDefaultState().withProperty(PART, 0));
    }

    /**
     * 谁能和这只女仆下棋：默认<b>只有主人</b>（对齐上游 {@code MaidGomokuOwnerLimit} 的默认值）。
     *
     * <p>build244：从写死主人限定改为读取全局配置
     * {@link com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid#MAID_GOMOKU_OWNER_LIMIT}；
     * 关闭后任何人都能对弈，与大佬版 canPlayWith 语义一致。
     */
    public static boolean canPlayWith(EntityMaid maid, EntityPlayer player) {
        if (maid == null) return false;
        if (!com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid.MAID_GOMOKU_OWNER_LIMIT) return true;
        return player != null && maid.isOwnedBy(player);
    }

    public static BlockPos centerOf(BlockPos pos, IBlockState state) {
        int part = state.getValue(PART);
        return pos.add(-DX[part], 0, -DZ[part]);
    }

    @Override
    protected BlockStateContainer createBlockState() { return new BlockStateContainer(this, FACING, PART); }

    @Override
    public IBlockState getStateFromMeta(int meta) {
        if (meta >= 4 && meta <= 11) return getDefaultState().withProperty(PART, meta - 3);
        return getDefaultState().withProperty(FACING, EnumFacing.byHorizontalIndex(meta & 3));
    }

    @Override
    public int getMetaFromState(IBlockState state) {
        int part = state.getValue(PART);
        return part == 0 ? state.getValue(FACING).getHorizontalIndex() : part + 3;
    }

    /** 只有中心那一格（part=0）持有棋局实体；周围的 8 格只是棋盘装饰。 */
    @Override
    public boolean hasTileEntity(IBlockState state) { return state.getValue(PART) == 0; }

    @Override
    public EnumPushReaction getPushReaction(IBlockState state) { return EnumPushReaction.BLOCK; }

    @Override
    public EnumBlockRenderType getRenderType(IBlockState state) { return EnumBlockRenderType.INVISIBLE; }

    private boolean canComplete(World world, BlockPos center) {
        for (int i = 1; i < DX.length; i++) {
            BlockPos pos = center.add(DX[i], 0, DZ[i]);
            if (!world.isBlockLoaded(pos) || !world.getWorldBorder().contains(pos)) return false;
            IBlockState existing = world.getBlockState(pos);
            if (existing.getBlock() == this && existing.getValue(PART) == i) continue;
            if (!existing.getBlock().isReplaceable(world, pos)) return false;
        }
        return true;
    }

    @Override
    public boolean canPlaceBlockAt(World world, BlockPos pos) {
        return super.canPlaceBlockAt(world, pos) && canComplete(world, pos);
    }

    private void buildParts(World world, BlockPos center) {
        for (int i = 1; i < DX.length; i++) {
            BlockPos pos = center.add(DX[i], 0, DZ[i]);
            IBlockState state = getDefaultState().withProperty(PART, i);
            if (world.getBlockState(pos) != state) world.setBlockState(pos, state, 3);
        }
    }

    @Override
    public void onBlockPlacedBy(World world, BlockPos pos, IBlockState state, EntityLivingBase placer, ItemStack stack) {
        super.onBlockPlacedBy(world, pos, state, placer, stack);
        if (!world.isRemote && canComplete(world, pos)) buildParts(world, pos);
    }

    @Override
    public void breakBlock(World world, BlockPos pos, IBlockState state) {
        super.breakBlock(world, pos, state);
        if (world.isRemote) return;
        BlockPos center = centerOf(pos, state);
        // Each neighbour must identify this exact centre. Touching boards remain independent.
        for (int i = 0; i < DX.length; i++) {
            BlockPos other = center.add(DX[i], 0, DZ[i]);
            if (pos.equals(other) || !world.isBlockLoaded(other)) continue;
            IBlockState existing = world.getBlockState(other);
            if (existing.getBlock() == this && existing.getValue(PART) == i) world.setBlockToAir(other);
        }
    }

    @Override
    public boolean onBlockActivated(World world, BlockPos pos, IBlockState state, EntityPlayer player,
                                     EnumHand hand, EnumFacing face, float x, float y, float z) {
        if (hand != EnumHand.MAIN_HAND) return false;
        if (world.isRemote) return true;
        BlockPos center = centerOf(pos, state);
        IBlockState mid = world.getBlockState(center);
        if (mid.getBlock() != this || mid.getValue(PART) != 0) return false;
        // Old saves contain a single centre block. Expand only into free space.
        if (!canComplete(world, center)) {
            player.sendStatusMessage(new TextComponentTranslation("message.touhou_little_maid.board_space"), true);
            return true;
        }
        buildParts(world, center);
        if (ensureBoardTile(world, center, mid) == null) return false;
        return useBoard(world, center, mid, player, hand, x + pos.getX() - center.getX(), z + pos.getZ() - center.getZ());
    }

    protected abstract boolean useBoard(World world, BlockPos center, IBlockState centerState,
                                         EntityPlayer player, EnumHand hand, double boardX, double boardZ);

    @Override
    public EntitySit createSit(World world, BlockPos pos, IBlockState state) {
        EnumFacing front = state.getValue(FACING);
        boolean gomoku = kind() == Kind.GOMOKU;
        EnumFacing side = gomoku ? front.rotateY() : front.getOpposite();
        double distance = gomoku ? 1.5 : 2.0;
        EntitySit sit = new EntitySit(world, pos.getX() + 0.5 + side.getXOffset() * distance,
                pos.getY() + 0.1, pos.getZ() + 0.5 + side.getZOffset() * distance, joyTypeName(), pos);
        sit.rotationYaw = side.getOpposite().getHorizontalAngle();
        return sit;
    }
}
