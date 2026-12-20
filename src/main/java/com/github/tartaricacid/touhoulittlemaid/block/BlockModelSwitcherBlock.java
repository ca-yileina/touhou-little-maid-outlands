package com.github.tartaricacid.touhoulittlemaid.block;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.network.MaidGuiOpenPacket;

import net.minecraft.block.Block;
import net.minecraft.block.BlockHorizontal;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.PropertyDirection;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.EnumBlockRenderType;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

/**
 * <b>模型切换器方块</b> —— 对齐 26.1 {@code block/BlockModelSwitcher}。
 *
 * <p>上游这个方块有三个职责：绑定某只女仆、保存一串 {@code ModeInfo}（皮肤/语音包组合）、
 * 收到红石信号时轮换。1.12.2 侧先落地<b>玩家最常用的那一条</b>：
 * 右键找到 8 格内最近一只自己的女仆，发 {@link MaidGuiOpenPacket} 打开主界面
 * —— 与空手右键女仆、{@code /tlm skin gui} 走的是<b>同一个包、同一套校验</b>。
 *
 * <p>红石轮换与 ModeInfo 列表依赖上游 {@code BlockEntityModelSwitcher} 的
 * {@code List<ModeInfo>} + {@code EntityUuid}，属于「同一方块的多状态编排」，
 * 本轮没有伪造：右击只做「打开界面」，没有假装支持红石序列。
 */
public final class BlockModelSwitcherBlock extends Block {

    public static final PropertyDirection FACING = BlockHorizontal.FACING;

    /** 8 格内找女仆，与上游 {@code MODEL_SWITCHER_RANGE} 量级一致。 */
    private static final double SEARCH_RADIUS = 8.0D;

    public BlockModelSwitcherBlock() {
        super(Material.WOOD);
        this.setSoundType(net.minecraft.block.SoundType.WOOD);
        this.setHardness(2.0F);
        this.setResistance(3.0F);
        this.setLightLevel(0.3F);
        this.setDefaultState(this.blockState.getBaseState().withProperty(FACING, EnumFacing.NORTH));
    }

    @Override
    public boolean isFullCube(IBlockState state) { return false; }

    @Override
    public boolean isOpaqueCube(IBlockState state) { return false; }

    @Override
    public EnumBlockRenderType getRenderType(IBlockState state) { return EnumBlockRenderType.MODEL; }

    @Override
    public AxisAlignedBB getBoundingBox(IBlockState state, IBlockAccess source, BlockPos pos) {
        return new AxisAlignedBB(0.0625D, 0.0D, 0.0625D, 0.9375D, 0.9375D, 0.9375D);
    }

    @Override
    public boolean onBlockActivated(World world, BlockPos pos, IBlockState state,
                                    EntityPlayer player, EnumHand hand, EnumFacing facing,
                                    float hitX, float hitY, float hitZ) {
        if (world.isRemote) {
            return true;
        }
        if (!(player instanceof EntityPlayerMP serverPlayer)) {
            return true;
        }
        EntityMaid maid = findNearestOwnMaid(world, pos, player);
        if (maid == null) {
            serverPlayer.sendMessage(new TextComponentTranslation(
                    "message.touhou_little_maid.model_switcher.no_maid_block"));
            return true;
        }
        // 统一走 MaidGuiOpener（实体同步校验 + 容量兜底），见 v92 说明
        com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiOpener.open(
                serverPlayer,
                com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiHandler.GUI_MAID_MAIN,
                maid);
        TouhouLittleMaid.LOGGER.debug("[TLM] 模型切换器 {} 打开女仆 #{}",
                pos, maid.getEntityId());
        return true;
    }

    private static EntityMaid findNearestOwnMaid(World world, BlockPos pos, EntityPlayer player) {
        AxisAlignedBB box = new AxisAlignedBB(pos).grow(SEARCH_RADIUS);
        EntityMaid best = null;
        double bestDist = Double.MAX_VALUE;
        for (EntityMaid maid : world.getEntitiesWithinAABB(EntityMaid.class, box)) {
            if (!maid.isTamed() || !maid.isOwner(player) || maid.isDead) continue;
            double d = maid.getDistanceSq(pos);
            if (d < bestDist) { bestDist = d; best = maid; }
        }
        return best;
    }

    // ---- 朝向（与上游 getStateForPlacement 一致：玩家朝向的反方向）----

    @Override
    public IBlockState getStateForPlacement(World world, BlockPos pos, EnumFacing facing,
                                            float hitX, float hitY, float hitZ, int meta,
                                            EntityLivingBase placer) {
        return this.getDefaultState()
                .withProperty(FACING, placer.getHorizontalFacing().getOpposite());
    }

    @Override
    public void onBlockPlacedBy(World world, BlockPos pos, IBlockState state,
                                EntityLivingBase placer, net.minecraft.item.ItemStack stack) {
        world.setBlockState(pos, state.withProperty(FACING,
                placer.getHorizontalFacing().getOpposite()), 2);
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
    protected BlockStateContainer createBlockState() {
        return new BlockStateContainer(this, FACING);
    }
}
