package com.github.tartaricacid.touhoulittlemaid.block;

import com.github.tartaricacid.touhoulittlemaid.crafting.AltarRecipes;
import net.minecraft.block.state.IBlockState;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;

import javax.annotation.Nullable;

/**
 * <b>祭坛核心方块实体</b>—— 对齐 26.1 {@code blockentity/BlockEntityAltar}。
 *
 * <p>结构模型与替身关系（r49 起与上游一致）：上游把 38 格全部换成不可见的 {@code altar}
 * 方块并在其上画 220-cube Bedrock 模型。本项目同样把 38 格换成不可见的
 * {@link BlockMaidAltar} 替身，但只在核心位置放一个 {@link TileEntityMaidAltar}
 * （集中存 6 槽物品与原方块快照 {@code originalStates}，其余 37 格为无 TE 的轻量替身），
 * 外观由 {@link com.github.tartaricacid.touhoulittlemaid.client.RenderMaidAltar}
 * 用上游原版网格与贴图绘制；散架时按快照把 38 格精确还原为玩家原来的方块。
 */
public class TileEntityMaidAltar extends TileEntity implements net.minecraft.util.ITickable {

    /** 6 个可放置位（对齐上游「六个橡木柱子的顶端」）。 */
    public static final int SLOTS = 6;

    private static final String TAG_ITEMS = "Items";
    private static final String TAG_FACING = "Facing";
    private static final String TAG_SLOT = "Slot";
    private static final String TAG_ORIGINALS = "Originals";
    private static final String TAG_BID = "BlockId";
    private static final String TAG_BMETA = "Meta";

    private final ItemStack[] items = new ItemStack[SLOTS];

    /**
     * r49：建造时被替换掉的 38 格原方块状态（键为相对 origin 的偏移坐标）。
     *
     * <p>保存完整 {@code IBlockState}（原木种类/轴向、红羊毛或红混凝土等），
     * 拆坛还原时不改变玩家搭的原素材。
     */
    private final java.util.Map<BlockPos, IBlockState> originalStates = new java.util.HashMap<>();

    /** r49：正在执行散架还原，用于幂等防重入（不写入 NBT）。 */
    private transient boolean tearingDown;

    /** 结构原点（8×6×8 包围盒的最小角），绝对坐标。 */
    private BlockPos origin = BlockPos.ORIGIN;

    /** 水平朝向索引，对齐 {@code EnumFacing.getHorizontalIndex()}。 */
    private int horizontalIndex;

    /** r48：服务端周期结构校验的节流计数（每 20 tick 一次）。 */
    private int validateTimer;

    /** r48：已向主线程调度一次散架任务，避免重复排队。 */
    private boolean pendingTeardown;

    public TileEntityMaidAltar() {
        java.util.Arrays.fill(this.items, ItemStack.EMPTY);
    }

    public void configure(BlockPos origin, int horizontalIndex) {
        this.origin = origin;
        this.horizontalIndex = horizontalIndex;
        // 放置时方块刚被 setBlockState 建出来，客户端此刻还没有这个 TE 的数据。
        // 不发这一包，客户端 origin 会一直是 (0,0,0)，TESR 算出的物品坐标
        // 会偏移到世界原点附近（远离本体 → 被区块剔除 → 看起来「什么都没放」）。
        syncToClient();
    }

    /**
     * 标脏 + 立刻把 TE 数据推给客户端。
     *
     * <p>{@code markDirty()} 只保证「存档会写盘」，<b>不</b>触发网络同步；
     * 1.12.2 的 {@link TileEntity#getUpdatePacket()} 默认返回 {@code null}，
     * 所以只标脏的话客户端永远收不到变化 —— 祭坛上的物品、朝向、原点
     * 都只存在于服务端内存里。
     *
     * <p>flags = 3 = {@code BLOCK_UPDATE | NOTIFY_CLIENTS}。
     */
    private void syncToClient() {
        this.markDirty();
        if (this.world == null || this.world.isRemote) return;
        IBlockState state = this.world.getBlockState(this.pos);
        this.world.notifyBlockUpdate(this.pos, state, state, 3);
    }

    public BlockPos getOrigin() {
        return this.origin;
    }

    public int getHorizontalIndex() {
        return this.horizontalIndex;
    }

    public MaidAltarStructure.Layout getLayout() {
        return MaidAltarStructure.of(this.horizontalIndex);
    }

    public void setOriginalStates(java.util.Map<BlockPos, IBlockState> states) {
        this.originalStates.clear();
        if (states != null) {
            this.originalStates.putAll(states);
        }
        this.markDirty();
    }

    /** 取某格（相对 origin 的偏移坐标）原来保存的方块状态；没有快照返回 null。 */
    public IBlockState originalStateAt(BlockPos relPos) {
        if (relPos == null) return null;
        return this.originalStates.get(relPos);
    }

    public boolean isTearingDown() {
        return this.tearingDown;
    }

    public void setTearingDown(boolean tearingDown) {
        this.tearingDown = tearingDown;
    }

    /** 散架专用：内部清空槽位但不再向已移除的核心方块发同步包。 */
    public void clearItemsForTeardown() {
        java.util.Arrays.fill(this.items, ItemStack.EMPTY);
        this.markDirty();
    }

    // ------------------------------------------------------------------
    // 物品槽
    // ------------------------------------------------------------------

    public ItemStack getItem(int slot) {
        return slot >= 0 && slot < SLOTS ? this.items[slot] : ItemStack.EMPTY;
    }

    public ItemStack setItem(int slot, ItemStack stack) {
        if (slot < 0 || slot >= SLOTS) {
            return stack;
        }
        ItemStack old = this.items[slot];
        this.items[slot] = stack;
        syncToClient();
        return old;
    }

    /** 已放置的物品数量。 */
    public int itemCount() {
        int n = 0;
        for (ItemStack stack : this.items) {
            if (!stack.isEmpty()) n++;
        }
        return n;
    }

    public boolean isEmpty() {
        return itemCount() == 0;
    }

    /** 第一个空槽，满了返回 -1。 */
    public int firstEmptySlot() {
        for (int i = 0; i < SLOTS; i++) {
            if (this.items[i].isEmpty()) return i;
        }
        return -1;
    }

    /** 缓存最近一次匹配到的配方，供合成用。 */
    public AltarRecipes.Entry currentRecipe() {
        return com.github.tartaricacid.touhoulittlemaid.crafting.AltarCrafting.match(this.items);
    }

    /** 清空所有槽（合成成功后调用）。 */
    public void clearItems() {
        java.util.Arrays.fill(this.items, ItemStack.EMPTY);
        // 必须同步：否则合成成功后客户端仍显示 6 件材料挂在柱子上，
        // 而服务端已经清空 —— 玩家会看到「材料还在但点不动」。
        syncToClient();
    }

    // ------------------------------------------------------------------
    // 结构坐标
    // ------------------------------------------------------------------

    /** 6 个可放置位的绝对坐标，顺序与 {@link #items} 一一对应。 */
    /**
     * 服务端周期校验结构（每 20 tick 一次）。
     *
     * <p>破坏大多数方块会被 {@link BlockMaidAltar#breakBlock} 立即拦截并散架还原；
     * 这里再兜一层周期看门狗，覆盖绕过 {@code breakBlock} 的外部替换。
     *
     * <p>散架必须延迟到主线程任务里做：{@code update()} 正在遍历
     * {@code tickableTileEntities}，当场 {@code setBlockToAir} 会修改该列表。
     */
    @Override
    public void update() {
        if (this.world == null || this.world.isRemote || this.pendingTeardown
                || this.tearingDown || MaidAltarBuilder.isRestoring()) {
            return;
        }
        if (++this.validateTimer < 20) {
            return;
        }
        this.validateTimer = 0;
        if (MaidAltarBuilder.validate(this.world, this)) {
            return;
        }
        net.minecraft.server.MinecraftServer server = this.world.getMinecraftServer();
        if (server == null) {
            return;
        }
        this.pendingTeardown = true;
        server.addScheduledTask(() -> {
            this.pendingTeardown = false;
            if (this.isInvalid() || this.world == null || this.world.isRemote) {
                return;
            }
            if (this.world.getTileEntity(this.pos) != this) {
                return;
            }
            if (!MaidAltarBuilder.validate(this.world, this)) {
                MaidAltarBuilder.teardown(this.world, this, true);
            }
        });
    }

    public BlockPos[] topPositions() {
        MaidAltarStructure.Cell[] tops = getLayout().itemTops();
        BlockPos[] out = new BlockPos[tops.length];
        for (int i = 0; i < tops.length; i++) {
            MaidAltarStructure.Cell cell = tops[i];
            out[i] = this.origin.add(cell.x(), cell.y(), cell.z());
        }
        return out;
    }

    /** 合成产物生成点：结构原点 + (3, 2, 3)，与上游 {@code getCentrePos(...).above(2)} 一致。 */
    public BlockPos resultPos() {
        return this.origin.add(
                MaidAltarStructure.CENTRE_DX,
                MaidAltarStructure.CENTRE_DY,
                MaidAltarStructure.CENTRE_DZ);
    }

    /** 该绝对坐标是否是本祭坛的某个可放置位；是则返回槽位下标，否则 -1。 */
    public int slotAt(BlockPos pos) {
        BlockPos[] tops = topPositions();
        for (int i = 0; i < tops.length; i++) {
            if (tops[i].equals(pos)) return i;
        }
        return -1;
    }

    /** 该绝对坐标是否落在本祭坛的结构内（用于拆除判定）。 */
    public boolean containsStructurePos(BlockPos pos) {
        MaidAltarStructure.Layout layout = getLayout();
        if (pos.getY() < this.origin.getY() || pos.getY() > this.origin.getY() + 5) {
            return false;
        }
        for (MaidAltarStructure.Cell cell : layout.cells()) {
            if (this.origin.add(cell.x(), cell.y(), cell.z()).equals(pos)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------
    // NBT
    // ------------------------------------------------------------------

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound compound) {
        super.writeToNBT(compound);
        compound.setInteger("OriginX", this.origin.getX());
        compound.setInteger("OriginY", this.origin.getY());
        compound.setInteger("OriginZ", this.origin.getZ());
        compound.setInteger(TAG_FACING, this.horizontalIndex);

        NBTTagList list = new NBTTagList();
        for (int i = 0; i < SLOTS; i++) {
            if (this.items[i].isEmpty()) continue;
            NBTTagCompound entry = new NBTTagCompound();
            entry.setByte(TAG_SLOT, (byte) i);
            this.items[i].writeToNBT(entry);
            list.appendTag(entry);
        }
        compound.setTag(TAG_ITEMS, list);

        NBTTagList origList = new NBTTagList();
        for (java.util.Map.Entry<BlockPos, IBlockState> e : this.originalStates.entrySet()) {
            BlockPos rel = e.getKey();
            IBlockState st = e.getValue();
            net.minecraft.block.Block blk = st.getBlock();
            net.minecraft.util.ResourceLocation rl = blk.getRegistryName();
            if (rl == null || rel == null) continue;
            NBTTagCompound entry = new NBTTagCompound();
            entry.setByte("x", (byte) rel.getX());
            entry.setByte("y", (byte) rel.getY());
            entry.setByte("z", (byte) rel.getZ());
            entry.setString(TAG_BID, rl.toString());
            entry.setInteger(TAG_BMETA, blk.getMetaFromState(st));
            origList.appendTag(entry);
        }
        compound.setTag(TAG_ORIGINALS, origList);
        return compound;
    }

    @Override
    public void readFromNBT(NBTTagCompound compound) {
        super.readFromNBT(compound);
        if (compound.hasKey("OriginX") && compound.hasKey("OriginY") && compound.hasKey("OriginZ")) {
            this.origin = new BlockPos(
                    compound.getInteger("OriginX"),
                    compound.getInteger("OriginY"),
                    compound.getInteger("OriginZ"));
        } else {
            // 兜底：核心方块恒在 origin + (CENTRE_DX, CORE_DY, CENTRE_DZ)，
            // 缺 origin 时按这个关系反推，而不是留在 (0,0,0) —— 后者会让
            // TESR 把物品画到世界原点附近，比不画更糟。
            this.origin = this.pos.add(
                    -MaidAltarStructure.CENTRE_DX, -MaidAltarStructure.CORE_DY,
                    -MaidAltarStructure.CENTRE_DZ);
        }
        this.horizontalIndex = compound.getInteger(TAG_FACING);

        java.util.Arrays.fill(this.items, ItemStack.EMPTY);
        NBTTagList list = compound.getTagList(TAG_ITEMS, 10);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound entry = list.getCompoundTagAt(i);
            int slot = entry.getByte(TAG_SLOT) & 0xFF;
            if (slot < SLOTS) {
                this.items[slot] = new ItemStack(entry);
            }
        }

        this.originalStates.clear();
        NBTTagList origList = compound.getTagList(TAG_ORIGINALS, 10);
        for (int i = 0; i < origList.tagCount(); i++) {
            NBTTagCompound entry = origList.getCompoundTagAt(i);
            net.minecraft.block.Block blk = net.minecraft.block.Block.getBlockFromName(
                    entry.getString(TAG_BID));
            if (blk != null) {
                BlockPos rel = new BlockPos(entry.getByte("x"), entry.getByte("y"), entry.getByte("z"));
                this.originalStates.put(rel, blk.getStateFromMeta(entry.getInteger(TAG_BMETA)));
            }
        }
    }

    // ------------------------------------------------------------------
    // 客户端同步
    // ------------------------------------------------------------------

    /** 区块加载 / 首次进入视野时发给客户端。缺了它，客户端 TE 连 origin 都没有。 */
    @Override
    public NBTTagCompound getUpdateTag() {
        return this.writeToNBT(new NBTTagCompound());
    }

    /**
     * 单个 TE 的增量同步包。基类默认返回 {@code null}（= 不同步），
     * 必须覆写；否则 {@link #syncToClient()} 里的 notifyBlockUpdate 发不出任何东西。
     *
     * <p>第二个参数不是「随便一个序号」：客户端
     * {@code NetHandlerPlayClient#handleUpdateTileEntity} 拿它当<b>原版 TE 类型 ID</b>
     * 做分支（1=刷怪笼 2=命令方块 3=信标 4=头颅 5=花盆 6=旗帜 7=结构方块
     * 8=末地网关 9=告示牌 10=潜影盒 11=床）。命中且类型相符时客户端直接
     * {@code readFromNBT}；都不命中才走 {@code onDataPacket}。
     * 自定义 TE 传 {@code 0}：既不冒用原版类型的语义，也稳定落到
     * {@code onDataPacket} 分支。
     */
    @Nullable
    @Override
    public SPacketUpdateTileEntity getUpdatePacket() {
        return new SPacketUpdateTileEntity(this.pos, 0, this.getUpdateTag());
    }

    @Override
    public void onDataPacket(NetworkManager net, SPacketUpdateTileEntity packet) {
        this.readFromNBT(packet.getNbtCompound());
    }

    /** r48：默认 64 格距离剔除会让 8×6×8 祭坛上的漂浮物品在远处消失，放宽到 128 格（对齐神龛）。 */
    @Override
    public double getMaxRenderDistanceSquared() {
        return 128.0D * 128.0D;
    }

    /**
     * 渲染包围盒必须覆盖整座结构。
     *
     * <p>{@code TileEntity#getRenderBoundingBox()} 的默认实现<b>不是</b>无限大：
     * 它取方块的碰撞盒（对满方块就是 1×1×1），只有信标/结构方块等少数例外。
     * 而祭坛的物品悬在原点 + (0..7, 0..6, 0..7) 的柱顶上方 1.15 格 ——
     * 站在祭坛外看时，本体那个 1×1×1 的盒子早就不在视锥里，TESR 整个被剔除，
     * 表现为「物品时隐时现」。
     */
    @Override
    public AxisAlignedBB getRenderBoundingBox() {
        return new AxisAlignedBB(
                this.origin.getX() - 1.0D, this.origin.getY() - 0.5D, this.origin.getZ() - 1.0D,
                this.origin.getX() + 8.0D, this.origin.getY() + 7.0D, this.origin.getZ() + 8.0D);
    }

    /**
     * 1.12.2 的默认实现会在任何方块状态变化时重建 TE，这里只关心「方块类型换了」。
     * 不覆写会导致祭坛在邻居更新时丢失物品。
     */
    @Override
    public boolean shouldRefresh(net.minecraft.world.World world, BlockPos pos,
                                 net.minecraft.block.state.IBlockState oldState,
                                 net.minecraft.block.state.IBlockState newState) {
        return oldState.getBlock() != newState.getBlock();
    }
}
