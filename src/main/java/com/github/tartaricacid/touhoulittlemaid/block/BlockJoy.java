package com.github.tartaricacid.touhoulittlemaid.block;

import com.github.tartaricacid.touhoulittlemaid.entity.EntitySit;
import net.minecraft.block.Block;
import net.minecraft.block.BlockHorizontal;
import net.minecraft.block.ITileEntityProvider;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.PropertyDirection;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumBlockRenderType;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

/**
 * <b>「可坐」方块基类</b>——对齐 26.1 {@code block/BlockJoy}。
 *
 * <p>书架 / 键盘 / 电脑 / 女仆床都继承它。共同点是：方块本身只是装饰，
 * 右键时在方块上方生成一个 {@link EntitySit}，让人骑上去。
 *
 * <p>与上游的差异：
 * <ul>
 *   <li>上游用 {@code useWithoutItem} + {@code InteractionResult}；1.12.2 是
 *       {@link #onBlockActivated}，返回 {@code boolean}。</li>
 *   <li>上游用 {@code getStateForPlacement} 决定朝向；1.12.2 在
 *       {@link #onBlockPlacedBy} 里改状态（放置时才有 placer 信息）。</li>
 * </ul>
 */
public abstract class BlockJoy extends Block implements ITileEntityProvider {

    public static final PropertyDirection FACING = BlockHorizontal.FACING;

    protected BlockJoy() {
        super(Material.WOOD);
        this.setSoundType(net.minecraft.block.SoundType.WOOD);
        this.setHardness(2.0F);
        this.setResistance(3.0F);
        this.setDefaultState(this.blockState.getBaseState().withProperty(FACING, EnumFacing.NORTH));
    }

    /** 坐垫在方块内的相对坐标（0~1）。对齐上游 {@code sitPosition()}。 */
    protected abstract double[] sitPosition();

    /** 存档里记录的 type 名（{@code BookShelf} / {@code Computer} / ...）。 */
    public abstract String joyTypeName();

    /** 额外偏航角；上游 {@code sitYRot()}。 */
    protected int sitYawOffset() {
        return 0;
    }

    /** 方块碰撞箱；默认整格，子类按上游 {@code VoxelShape} 收窄。 */
    protected AxisAlignedBB shape() {
        return FULL_BLOCK_AABB;
    }

    @Override
    public AxisAlignedBB getBoundingBox(IBlockState state, IBlockAccess source, BlockPos pos) {
        return this.shape();
    }

    @Override
    public AxisAlignedBB getCollisionBoundingBox(IBlockState blockState, IBlockAccess worldIn, BlockPos pos) {
        return this.shape();
    }

    @Override
    public boolean isFullCube(IBlockState state) {
        return false;
    }

    @Override
    public boolean isOpaqueCube(IBlockState state) {
        return false;
    }

    @Override
    public EnumBlockRenderType getRenderType(IBlockState state) {
        return EnumBlockRenderType.MODEL;
    }

    @Override
    public boolean onBlockActivated(World worldIn, BlockPos pos, IBlockState state,
                                    EntityPlayer playerIn, EnumHand hand, EnumFacing facing,
                                    float hitX, float hitY, float hitZ) {
        // 客户端必须返回 true：否则 1.12.2 会继续走「空手」分支，出现手臂挥动
        if (worldIn.isRemote) {
            return true;
        }
        TileEntity te = worldIn.getTileEntity(pos);
        if (!(te instanceof TileEntityJoy joy)) {
            return false;
        }
        // 已经有人坐着 → 不重复生成坐垫（否则玩家点两下会叠两个实体）
        if (joy.isOccupied(worldIn)) {
            return true;
        }

        EntitySit sit = this.createSit(worldIn, pos, state);
        worldIn.spawnEntity(sit);
        joy.setSitId(sit.getUniqueID());

        playerIn.startRiding(sit, true);
        worldIn.playSound(null, pos, net.minecraft.init.SoundEvents.BLOCK_WOOD_PLACE,
                SoundCategory.BLOCKS, 0.6F, 1.2F);
        return true;
    }

    /** 生成坐垫实体（供玩家右键与女仆 AI 共用）。 */
    public EntitySit createSit(World world, BlockPos pos, IBlockState state) {
        double[] sit = this.sitPosition();
        EntitySit entity = new EntitySit(world,
                pos.getX() + sit[0], pos.getY() + sit[1], pos.getZ() + sit[2],
                this.joyTypeName(), pos);
        EnumFacing facing = state.getValue(FACING);
        entity.rotationYaw = facing.getOpposite().getHorizontalAngle() + this.sitYawOffset();
        return entity;
    }

    // ------------------------------------------------------------------
    // 朝向
    // ------------------------------------------------------------------

    @Override
    public void onBlockPlacedBy(World worldIn, BlockPos pos, IBlockState state,
                                EntityLivingBase placer, net.minecraft.item.ItemStack stack) {
        // 上游 getStateForPlacement 用 getHorizontalDirection().getOpposite()
        EnumFacing facing = placer.getHorizontalFacing().getOpposite();
        worldIn.setBlockState(pos, state.withProperty(FACING, facing), 2);
    }

    @Override
    public IBlockState getStateFromMeta(int meta) {
        return this.getDefaultState().withProperty(FACING, EnumFacing.byHorizontalIndex(meta & 3));
    }

    @Override
    public int getMetaFromState(IBlockState state) {
        return state.getValue(FACING).getHorizontalIndex();
    }

    // 1.12.2 叫 createBlockState()（1.13+ 才改名 createBlockStateContainer）
    @Override
    protected BlockStateContainer createBlockState() {
        return new BlockStateContainer(this, FACING);
    }

    @Override
    public IBlockState getStateForPlacement(World world, BlockPos pos, EnumFacing facing,
                                            float hitX, float hitY, float hitZ, int meta,
                                            EntityLivingBase placer) {
        return this.getDefaultState().withProperty(FACING, placer.getHorizontalFacing().getOpposite());
    }
}
