package com.github.tartaricacid.touhoulittlemaid.block;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiHandler;
import net.minecraft.block.Block;
import net.minecraft.block.BlockHorizontal;
import net.minecraft.block.SoundType;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.Mirror;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * <b>三件家具的共用储物方块</b> —— 对齐 26.1 的
 * {@code picnic_mat} + {@code ItemPicnicBasket}（野餐篮）
 * / {@code snack_cabinet}（零食柜）。
 *
 * <p>v77 之前这三个物品是 {@code ItemBlockPlaceholder}：右键只弹一句
 * 「方块版本尚未移植」，正是用户说的「只有贴图没有实际作用」。
 * v78 起它们是<b>真 ItemBlock</b>：能放置、右键打开储物容器、能存能取、
 * 破坏时把内容物全部掉出来、随存档持久化。
 *
 * <p><b>为什么共用一个类</b>：三者的 1.12.2 语义差别只有容量（9 / 9 / 27 格）
 * 和本地化名，方块逻辑完全一致。共用一个类 + 一个 TileEntity + 一个容器，
 * 追随上游时改一处即可，不会三份代码各自腐烂。
 *
 * @upstream 26.1 block/BlockGarageKit + block/BlockPicnicMat + block/BlockSnackCabinet
 * @parity DEGRADED —— 真实可放置储物；GeckoLib 手办模型 / 女仆自动取食未移植
 */
public class BlockMaidStorage extends BlockHorizontal {

    private final int capacity;
    /** build174：野餐篮 / 零食柜只收食物（对齐上游 PicnicBasketItemHandler.isValid）。 */
    private final boolean onlyFood;

    public BlockMaidStorage(int capacity) {
        this(capacity, false);
    }

    public BlockMaidStorage(int capacity, boolean onlyFood) {
        super(Material.WOOD);
        this.capacity = Math.max(1, capacity);
        this.onlyFood = onlyFood;
        this.setSoundType(SoundType.WOOD);
        this.setHardness(1.2F);
        this.setResistance(3.0F);
        // 朝向对齐上游 BlockGarageKit / BlockPicnicMat / BlockSnackCabinet 的
        // HORIZONTAL_FACING：默认 north，放置取玩家朝向的 opposite（正面朝玩家）。
        this.setDefaultState(this.blockState.getBaseState().withProperty(FACING, EnumFacing.NORTH));
    }

    // ------------------------------------------------------------------
    // 朝向（r36：此前无 FACING 状态，TESR 只能固定按南向画，柜子/垫子朝向错位）
    // ------------------------------------------------------------------

    @Override
    protected BlockStateContainer createBlockState() {
        return new BlockStateContainer(this, FACING);
    }

    @Override
    public IBlockState getStateFromMeta(int meta) {
        return this.getDefaultState().withProperty(FACING, EnumFacing.byHorizontalIndex(meta & 3));
    }

    @Override
    public int getMetaFromState(IBlockState state) {
        return state.getValue(FACING).getHorizontalIndex();
    }

    @Override
    public IBlockState getStateForPlacement(World world, BlockPos pos, EnumFacing facing,
                                            float hitX, float hitY, float hitZ, int meta,
                                            EntityLivingBase placer) {
        return this.getDefaultState()
                .withProperty(FACING, placer.getHorizontalFacing().getOpposite());
    }

    @Override
    public IBlockState getStateForPlacement(World world, BlockPos pos, EnumFacing facing,
                                            float hitX, float hitY, float hitZ, int meta,
                                            EntityLivingBase placer, EnumHand hand) {
        return this.getStateForPlacement(world, pos, facing, hitX, hitY, hitZ, meta, placer);
    }

    @Override
    public void onBlockPlacedBy(World worldIn, BlockPos pos, IBlockState state,
                                EntityLivingBase placer, ItemStack stack) {
        worldIn.setBlockState(pos,
                state.withProperty(FACING, placer.getHorizontalFacing().getOpposite()), 2);
    }

    @Override
    public IBlockState withRotation(IBlockState state, Rotation rot) {
        return state.withProperty(FACING, rot.rotate(state.getValue(FACING)));
    }

    @Override
    public IBlockState withMirror(IBlockState state, Mirror mirror) {
        return state.withRotation(mirror.toRotation(state.getValue(FACING)));
    }

    public int capacity() { return this.capacity; }

    public boolean acceptsOnlyFood() { return this.onlyFood; }

    @Override
    public boolean onBlockActivated(World world, BlockPos pos, IBlockState state,
                                    EntityPlayer player, EnumHand hand, EnumFacing facing,
                                    float hitX, float hitY, float hitZ) {
        if (hand != EnumHand.MAIN_HAND) return false;
        if (!(world.getTileEntity(pos) instanceof TileEntityMaidStorage)) return false;
        if (world.isRemote) return true;
        // openGui 只能带 3 个 int，直接用 (x,y,z) 传方块坐标
        player.openGui(TouhouLittleMaid.INSTANCE, MaidGuiHandler.GUI_MAID_STORAGE,
                world, pos.getX(), pos.getY(), pos.getZ());
        return true;
    }

    @Override
    public void breakBlock(World world, BlockPos pos, IBlockState state) {
        TileEntity te = world.getTileEntity(pos);
        if (te instanceof TileEntityMaidStorage storage && !world.isRemote) {
            for (int i = 0; i < storage.getSizeInventory(); i++) {
                net.minecraft.item.ItemStack stack = storage.getStackInSlot(i);
                if (!stack.isEmpty()) Block.spawnAsEntity(world, pos, stack);
            }
            storage.clear();
        }
        super.breakBlock(world, pos, state);
    }

    @Override
    public boolean hasTileEntity(IBlockState state) { return true; }

    @Override
    public TileEntity createTileEntity(World world, IBlockState state) {
        return new TileEntityMaidStorage(this.capacity, this.onlyFood);
    }

    @Override
    public boolean isOpaqueCube(IBlockState state) { return false; }

    @Override
    public boolean isFullCube(IBlockState state) { return false; }
}
