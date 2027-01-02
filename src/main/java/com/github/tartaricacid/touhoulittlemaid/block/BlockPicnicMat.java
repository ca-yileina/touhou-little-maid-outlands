package com.github.tartaricacid.touhoulittlemaid.block;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntitySit;
import com.github.tartaricacid.touhoulittlemaid.entity.JoyType;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiHandler;
import com.github.tartaricacid.touhoulittlemaid.item.ItemPicnicBasket;
import com.github.tartaricacid.touhoulittlemaid.playbook.PicnicSeatPolicy;
import net.minecraft.block.Block;
import net.minecraft.block.BlockHorizontal;
import net.minecraft.block.SoundType;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.PropertyBool;
import net.minecraft.block.properties.PropertyDirection;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumBlockRenderType;
import net.minecraft.util.NonNullList;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.Mirror;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.Explosion;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 5×5 野餐垫（对齐 26.1.2 {@code BlockPicnicMat}）。
 *
 * <p>25 格共享中心格的 {@link TileEntityPicnicMat}，非中心格的方块本身不能取食；
 * 食物放取与右键打开 3×3 食物容器都转发到中心 TE。拆任意一格清整组 25 格、
 * 清掉关联 {@link EntitySit} 座位实体，并在非创造模式下掉回装着剩余食物的野餐篮。
 */
public class BlockPicnicMat extends Block {

    public static final PropertyDirection FACING = BlockHorizontal.FACING;
    public static final PropertyBool CENTER = PropertyBool.create("center");

    private static final AxisAlignedBB SHAPE = new AxisAlignedBB(0.0D, 0.0D, 0.0D, 1.0D, 0.0625D, 1.0D);

    public BlockPicnicMat() {
        super(Material.WOOD);
        this.setSoundType(SoundType.WOOD);
        this.setHardness(2.0F);
        this.setResistance(3.0F);
        this.setDefaultState(this.blockState.getBaseState()
                .withProperty(FACING, EnumFacing.NORTH).withProperty(CENTER, true));
    }

    public static BlockPos resolveCenter(World world, BlockPos pos) {
        TileEntity te = world.getTileEntity(pos);
        if (te instanceof TileEntityPicnicMat mat) return mat.getCenterPos();
        return pos;
    }

    public static TileEntityPicnicMat centerTile(World world, BlockPos pos) {
        BlockPos center = resolveCenter(world, pos);
        TileEntity te = world.getTileEntity(center);
        return te instanceof TileEntityPicnicMat mat ? mat : null;
    }

    /** 5×5 区域是否可铺（全部可替换且下方结实、未被液体/实体挡住）。 */
    public static boolean canPlace(World world, BlockPos center) {
        if (center == null || world == null) return false;
        for (int[] offset : PicnicSeatPolicy.cellOffsets()) {
            BlockPos p = center.add(offset[0], 0, offset[1]);
            IBlockState state = world.getBlockState(p);
            Block block = state.getBlock();
            if (!(block.isReplaceable(world, p) || block.isAir(state, world, p))) {
                return false;
            }
            if (!world.getBlockState(p.down()).isSideSolid(world, p.down(), EnumFacing.UP)) {
                return false;
            }
        }
        return true;
    }

    /** 在 center 处铺 25 格并把 stacks 放入中心格；调用方负责扣物品。 */
    public static boolean placeMat(World world, BlockPos center, EnumFacing facing,
                                   net.minecraft.util.NonNullList<ItemStack> initialStacks) {
        if (!canPlace(world, center)) return false;
        EnumFacing dir = facing == null || !facing.getAxis().isHorizontal() ? EnumFacing.NORTH : facing;
        for (int[] offset : PicnicSeatPolicy.cellOffsets()) {
            BlockPos p = center.add(offset[0], 0, offset[1]);
            boolean isCenter = offset[0] == 0 && offset[1] == 0;
            world.setBlockState(p, MaidBlocks.PICNIC_MAT.getDefaultState()
                    .withProperty(FACING, dir)
                    .withProperty(CENTER, isCenter), 2);
            TileEntity te = world.getTileEntity(p);
            if (te instanceof TileEntityPicnicMat mat) {
                mat.setCenterPos(center);
                if (isCenter) {
                    mat.setStacks(initialStacks);
                    mat.setSeatId(0, null);
                }
            }
        }
        return true;
    }

    /**
     * 为女仆在指定座位（0..3）创建 {@code ON_HOME_MEAL} 坐垫并让她骑上去。
     * 座位坐标采用上游的四角相对偏移（在 5×5 垫面四角外侧），朝向面向垫子中心。
     */
    public static boolean startMaidSit(EntityMaid maid, BlockPos centerPos, int requestedSeat) {
        if (maid == null || maid.world == null || maid.world.isRemote) return false;
        World world = maid.world;
        TileEntityPicnicMat center = centerTile(world, centerPos);
        if (center == null) return false;
        BlockPos realCenter = center.getCenterPos();
        if (!center.hasFood()) return false;

        center.clearDeadSeats();
        int seatIndex = -1;
        if (requestedSeat >= 0 && requestedSeat < PicnicSeatPolicy.SEAT_COUNT) {
            seatIndex = findAvailableIndex(center, requestedSeat);
        } else {
            for (int i = 0; i < PicnicSeatPolicy.SEAT_COUNT; i++) {
                if (findAvailableIndex(center, i) == i) {
                    seatIndex = i;
                    break;
                }
            }
        }
        if (seatIndex < 0) return false;

        double sx = realCenter.getX() + 0.5D + PicnicSeatPolicy.seatOffsetX(seatIndex);
        double sy = realCenter.getY() + 0.0625D;
        double sz = realCenter.getZ() + 0.5D + PicnicSeatPolicy.seatOffsetZ(seatIndex);
        EntitySit sit = new EntitySit(world, sx, sy, sz,
                JoyType.ON_HOME_MEAL.typeName(), realCenter);
        float yaw = PicnicSeatPolicy.yawFacingCenter(seatIndex);
        sit.rotationYaw = yaw;
        world.spawnEntity(sit);
        center.setSeatId(seatIndex, sit.getUniqueID());
        maid.getNavigator().clearPath();
        maid.startRiding(sit);
        maid.rotationYaw = yaw;
        maid.rotationYawHead = yaw;
        // 上游 startMaidSit：坐下这一刻结算 ON_HOME_MEAL（+1 好感，20 分钟冷却）
        maid.applyJoy(JoyType.ON_HOME_MEAL.typeName());
        return true;
    }

    private static int findAvailableIndex(TileEntityPicnicMat center, int index) {
        UUID id = center.getSeatIds()[index];
        if (id == null) return index;
        Entity e = null;
        for (Entity entity : center.getWorld().loadedEntityList) {
            if (id.equals(entity.getUniqueID())) { e = entity; break; }
        }
        return e == null || e.isDead ? index : -1;
    }

    @Override
    public boolean onBlockActivated(World world, BlockPos pos, IBlockState state,
                                    EntityPlayer player, EnumHand hand, EnumFacing facing,
                                    float hitX, float hitY, float hitZ) {
        if (hand != EnumHand.MAIN_HAND) return false;
        TileEntityPicnicMat center = centerTile(world, pos);
        if (center == null) return false;
        BlockPos centerPos = center.getCenterPos();
        ItemStack held = player.getHeldItem(hand);
        if (world.isRemote) return true;

        if (!held.isEmpty() && held.getItem() instanceof net.minecraft.item.ItemFood) {
            for (int i = 0; i < center.getSizeInventory(); i++) {
                if (!center.isItemValidForSlot(i, held)) continue;
                ItemStack cur = center.getStackInSlot(i);
                if (cur.isEmpty()) {
                    int insert = Math.min(held.getCount(), center.getInventoryStackLimit());
                    ItemStack copy = held.copy();
                    copy.setCount(insert);
                    center.setInventorySlotContents(i, copy);
                    held.shrink(insert);
                    center.markDirtyAndSync();
                    return true;
                }
                if (ItemStack.areItemsEqual(cur, held) && ItemStack.areItemStackTagsEqual(cur, held)
                        && cur.getCount() < cur.getMaxStackSize()) {
                    int move = Math.min(Math.min(held.getCount(), cur.getMaxStackSize() - cur.getCount()), 64);
                    cur.grow(move);
                    held.shrink(move);
                    center.markDirtyAndSync();
                    return true;
                }
            }
            player.sendMessage(new TextComponentTranslation(
                    "message.touhou_little_maid.picnic.full"));
            return true;
        }
        if (held.isEmpty() && player.isSneaking()) {
            for (int i = center.getSizeInventory() - 1; i >= 0; i--) {
                ItemStack stack = center.getStackInSlot(i);
                if (stack.isEmpty()) continue;
                ItemStack taken = stack.copy();
                center.setInventorySlotContents(i, ItemStack.EMPTY);
                if (!player.inventory.addItemStackToInventory(taken)) {
                    Block.spawnAsEntity(world, centerPos, taken);
                }
                center.markDirtyAndSync();
                return true;
            }
            return true;
        }
        // 非食物右键或空手普通右键：打开中心 TE 的 9 格食物栏
        player.openGui(TouhouLittleMaid.INSTANCE, MaidGuiHandler.GUI_PICNIC_BASKET,
                world, centerPos.getX(), centerPos.getY(), centerPos.getZ());
        return true;
    }

    @Override
    public boolean removedByPlayer(IBlockState state, World world, BlockPos pos, EntityPlayer player, boolean willHarvest) {
        if (!world.isRemote) {
            handleRemove(world, pos, player);
        }
        return true;
    }

    @Override
    public void breakBlock(World world, BlockPos pos, IBlockState state) {
        if (!world.isRemote) {
            handleRemove(world, pos, null);
        }
        super.breakBlock(world, pos, state);
    }

    @Override
    public void onBlockExploded(World world, BlockPos pos, Explosion explosion) {
        handleRemove(world, pos, null);
    }

    @Override
    public void getDrops(net.minecraft.util.NonNullList<ItemStack> drops, IBlockAccess world, BlockPos pos,
                         IBlockState state, int fortune) {
        // 掉落统一在 handleRemove 里只发一个装回剩余食物的野餐篮，避免默认 ItemBlock 再掉一份
    }

    private static final java.util.Set<Long> REMOVING =
            java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    private boolean handleRemove(World world, BlockPos pos, EntityPlayer player) {
        if (world.isRemote) return false;
        if (!REMOVING.add(pos.toLong())) return false;
        try {
            doRemove(world, pos, player);
            return true;
        } finally {
            REMOVING.remove(pos.toLong());
        }
    }

    private void doRemove(World world, BlockPos pos, EntityPlayer player) {
        TileEntityPicnicMat center = centerTile(world, pos);
        BlockPos centerPos = center != null ? center.getCenterPos() : pos;
        ItemStack drop = ItemStack.EMPTY;
        if (center != null) {
            NonNullList<ItemStack> items = PicnicMatNbt.createStacks();
            for (int i = 0; i < 9; i++) {
                ItemStack st = center.getStackInSlot(i);
                items.set(i, st.isEmpty() ? ItemStack.EMPTY : st.copy());
            }
            if (player == null || !player.isCreative()) {
                drop = new ItemStack(com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.PICNIC_BASKET);
                ItemPicnicBasket.setItems(drop, items);
            }
            for (UUID uuid : center.getSeatIds()) {
                if (uuid == null) continue;
                for (Entity entity : new ArrayList<>(world.loadedEntityList)) {
                    if (uuid.equals(entity.getUniqueID())) {
                        if (entity instanceof EntitySit sit) {
                            for (Entity passenger : new ArrayList<>(sit.getPassengers())) {
                                passenger.dismountRidingEntity();
                            }
                        }
                        entity.setDead();
                    }
                }
            }
        } else if (player == null || !player.isCreative()) {
            drop = new ItemStack(com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.PICNIC_BASKET);
        }

        List<Long> added = new ArrayList<>();
        try {
            for (int[] offset : PicnicSeatPolicy.cellOffsets()) {
                BlockPos p = centerPos.add(offset[0], 0, offset[1]);
                if (REMOVING.add(p.toLong())) added.add(p.toLong());
            }
            for (int[] offset : PicnicSeatPolicy.cellOffsets()) {
                BlockPos p = centerPos.add(offset[0], 0, offset[1]);
                if (world.getBlockState(p).getBlock() == this) {
                    world.removeTileEntity(p);
                    world.setBlockState(p, net.minecraft.init.Blocks.AIR.getDefaultState(), 2);
                }
            }
        } finally {
            for (Long key : added) REMOVING.remove(key);
        }
        if (!drop.isEmpty()) {
            spawnDropOnce(world, centerPos, drop);
        }
    }

    private static void spawnDropOnce(World world, BlockPos pos, ItemStack stack) {
        EntityItem item = new EntityItem(world, pos.getX() + 0.5D, pos.getY() + 0.25D, pos.getZ() + 0.5D, stack);
        item.setDefaultPickupDelay();
        world.spawnEntity(item);
    }

    @Override public boolean isOpaqueCube(IBlockState state) { return false; }
    @Override public boolean isFullCube(IBlockState state) { return false; }
    @Override public AxisAlignedBB getBoundingBox(IBlockState state, IBlockAccess source, BlockPos pos) { return SHAPE; }
    @Override public AxisAlignedBB getCollisionBoundingBox(IBlockState blockState, IBlockAccess worldIn, BlockPos pos) { return NULL_AABB; }
    @Override public boolean canPlaceBlockAt(World worldIn, BlockPos pos) { return true; }
    @Override public boolean isPassable(IBlockAccess worldIn, BlockPos pos) { return true; }
    @Override public EnumBlockRenderType getRenderType(IBlockState state) { return EnumBlockRenderType.INVISIBLE; }

    @Override
    public boolean hasTileEntity(IBlockState state) { return true; }

    @Override
    public TileEntity createTileEntity(World world, IBlockState state) { return new TileEntityPicnicMat(); }

    @Override
    protected BlockStateContainer createBlockState() {
        return new BlockStateContainer(this, FACING, CENTER);
    }

    @Override
    public IBlockState getStateFromMeta(int meta) {
        return this.getDefaultState()
                .withProperty(FACING, EnumFacing.byHorizontalIndex(meta & 3))
                .withProperty(CENTER, (meta & 4) != 0);
    }

    @Override
    public int getMetaFromState(IBlockState state) {
        return state.getValue(FACING).getHorizontalIndex() | (state.getValue(CENTER) ? 4 : 0);
    }

    @Override public IBlockState withRotation(IBlockState state, Rotation rot) { return state.withProperty(FACING, rot.rotate(state.getValue(FACING))); }
    @Override public IBlockState withMirror(IBlockState state, Mirror mirror) { return state.withRotation(mirror.toRotation(state.getValue(FACING))); }
    @Override public BlockRenderLayer getRenderLayer() { return BlockRenderLayer.CUTOUT; }
}
