package com.github.tartaricacid.touhoulittlemaid.block;

import net.minecraft.block.Block;
import net.minecraft.block.ITileEntityProvider;
import net.minecraft.block.SoundType;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.PropertyBool;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumBlockRenderType;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.util.List;

/**
 * <b>祭坛载体方块</b>（对齐上游 26.1.2 {@code BlockAltar}）。
 *
 * <p>与 r48 及之前「只放 1 个核心方块、保留 38 格原木/红羊毛不动」不同，
 * 现在按上游方式把结构的 <b>38 格全部替换为本方块</b>：
 * 38 格本体都<b>不渲染方块模型</b>，视觉完全由核心方块上的 TESR
 * （{@link com.github.tartaricacid.touhoulittlemaid.client.RenderMaidAltar}）
 * 绘制上游 220 立方体的祭坛 Bedrock 模型（鸟居、金带木柱、法阵）与 6 件漂浮物品。
 *
 * <p>每格原方块（原木种类/朝向、红羊毛或红混凝土）在建造时保存在核心
 * {@link TileEntityMaidAltar} 的 NBT 里。拆掉任意一块、爆炸或非玩家破坏导致散架时，
 * 全部 38 格<b>还原为各自原来的方块状态</b>（不会留下隐形方块，也不会白吞玩家的材料）。
 *
 * <p>两种 meta：
 * <ul>
 *   <li>{@code CORE=true}（meta 0）：核心载体，带唯一一个 {@link TileEntityMaidAltar}，
 *       放在结构空中 {@code origin + (3,4,3)}（不在 38 格之内）。</li>
 *   <li>{@code CORE=false}（meta 1）：38 格结构替身，无 TE、更轻量。</li>
 * </ul>
 * 无 ItemBlock：不能手摆，只能由御币点击 38 格原结构生成。
 */
public class BlockMaidAltar extends Block implements ITileEntityProvider {

    /** 是否为承载 {@link TileEntityMaidAltar} 的核心块（meta 0）；否则为 38 格替身（meta 1）。 */
    public static final PropertyBool CORE = PropertyBool.create("core");

    public BlockMaidAltar() {
        super(Material.WOOD);
        // 对齐上游 BlockAltar strength(2, 2)：可破坏，破坏即触发散架还原，而不是挖不掉的残留块
        this.setHardness(2.0F);
        this.setResistance(2.0F);
        this.setLightOpacity(0);
        this.setTickRandomly(false);
        this.setDefaultState(this.blockState.getBaseState().withProperty(CORE, false));
        // 不传 null 给非空契约；本方块不提供创造栏物品
        this.setCreativeTab(null);
    }

    // ------------------------------------------------------------------
    // 状态 / meta
    // ------------------------------------------------------------------

    public static IBlockState coreState() {
        return MaidBlocks.ALTAR.getDefaultState().withProperty(CORE, true);
    }

    public static IBlockState partState() {
        return MaidBlocks.ALTAR.getDefaultState().withProperty(CORE, false);
    }

    @Override
    protected BlockStateContainer createBlockState() {
        return new BlockStateContainer(this, CORE);
    }

    @Override
    public IBlockState getStateFromMeta(int meta) {
        return this.getDefaultState().withProperty(CORE, meta == 0);
    }

    @Override
    public int getMetaFromState(IBlockState state) {
        return state.getValue(CORE) ? 0 : 1;
    }

    // ------------------------------------------------------------------
    // 渲染：方块自身不可见，模型与物品全交给核心 TESR
    // ------------------------------------------------------------------

    @Override
    public EnumBlockRenderType getRenderType(IBlockState state) {
        return EnumBlockRenderType.INVISIBLE;
    }

    @Override
    public boolean isOpaqueCube(IBlockState state) {
        return false;
    }

    @Override
    public boolean isFullCube(IBlockState state) {
        return false;
    }

    @Override
    public boolean isNormalCube(IBlockState state, IBlockAccess world, BlockPos pos) {
        return false;
    }

    @Override
    public boolean canRenderInLayer(IBlockState state, BlockRenderLayer layer) {
        return false;
    }

    /** r52：破坏/挖掘粒子必须用还原前保存的原方块（原木/羊毛），否则显示紫黑缺失粒子。 */
    @Nullable
    private IBlockState originalStateFor(World world, BlockPos pos) {
        TileEntityMaidAltar altar = MaidAltarBuilder.findByStructurePos(world, pos);
        if (altar != null) {
            return altar.originalStateAt(pos.subtract(altar.getOrigin()));
        }
        return null;
    }

    @Override
    public boolean addHitEffects(IBlockState state, World world, net.minecraft.util.math.RayTraceResult target,
                                 net.minecraft.client.particle.ParticleManager manager) {
        IBlockState orig = world != null ? originalStateFor(world, target.getBlockPos()) : null;
        if (orig != null) {
            return orig.getBlock().addHitEffects(orig, world, target, manager);
        }
        return super.addHitEffects(state, world, target, manager);
    }

    @Override
    public boolean addDestroyEffects(World world, BlockPos pos, net.minecraft.client.particle.ParticleManager manager) {
        IBlockState orig = originalStateFor(world, pos);
        if (orig != null) {
            // 用参数里的 ParticleManager（签名已有，不引客户端类 Minecraft）按原方块生成破坏粒子
            manager.addBlockDestroyEffects(pos, orig);
            return true;
        }
        return super.addDestroyEffects(world, pos, manager);
    }

    // ------------------------------------------------------------------
    // 交互 / 破坏 / 拆除
    // ------------------------------------------------------------------

    @Override
    public boolean onBlockActivated(World world, BlockPos pos, IBlockState state, EntityPlayer player,
                                    EnumHand hand, EnumFacing facing, float hitX, float hitY, float hitZ) {
        // 柱顶放料/取料由 MaidAltarEvents#onRightClickBlock 接管并取消事件；
        // 其余 38 格也吞掉右键，避免玩家在隐形结构外壳上插方块。
        return true;
    }

    @Override
    public void breakBlock(World world, BlockPos pos, IBlockState state) {
        // Chunk.setBlockState 在替换方块时先调 breakBlock、后写新方块状态：
        // 非玩家破坏（爆炸、活塞、/setblock、模组工具）时在这里立即散架并还原其余 37 格，
        // 随后外层写入的新方块覆盖当前格 pos（等价上游 onBlockExploded 的行为）。
        MaidAltarBuilder.onAltarBlockRemoved(world, pos, state);
        super.breakBlock(world, pos, state);
    }

    @Override
    public List<ItemStack> getDrops(IBlockAccess world, BlockPos pos, IBlockState state, int fortune) {
        return List.of();
    }

    @Override
    public ItemStack getPickBlock(IBlockState state, net.minecraft.util.math.RayTraceResult target,
                                  World world, BlockPos pos, EntityPlayer player) {
        // 对齐上游 getCloneItemStack：中键返回原存储方块的物品
        TileEntityMaidAltar altar = MaidAltarBuilder.findByStructurePos(world, pos);
        if (altar != null) {
            IBlockState orig = altar.originalStateAt(pos.subtract(altar.getOrigin()));
            if (orig != null) {
                Block b = orig.getBlock();
                return new ItemStack(b, 1, b.damageDropped(orig));
            }
        }
        return ItemStack.EMPTY;
    }

    @Override
    public SoundType getSoundType(IBlockState state, World world, BlockPos pos, @Nullable Entity entity) {
        // 对齐上游 BlockAltar#getSoundType：用原方块的音效（原木是木头声，羊毛是布料声）
        if (!world.isRemote) {
            TileEntityMaidAltar altar = MaidAltarBuilder.findByStructurePos(world, pos);
            if (altar != null) {
                IBlockState orig = altar.originalStateAt(pos.subtract(altar.getOrigin()));
                if (orig != null) {
                    return orig.getBlock().getSoundType(orig, world, pos, entity);
                }
            }
        }
        return SoundType.STONE;
    }

    // ------------------------------------------------------------------
    // TileEntity（仅 CORE=true 的核心块有 TE）
    // ------------------------------------------------------------------

    @Override
    public boolean hasTileEntity(IBlockState state) {
        return state.getValue(CORE);
    }

    @Nullable
    @Override
    public TileEntity createNewTileEntity(World world, int meta) {
        return meta == 0 ? new TileEntityMaidAltar() : null;
    }

    @Nullable
    @Override
    public TileEntity createTileEntity(World world, IBlockState state) {
        return state.getValue(CORE) ? new TileEntityMaidAltar() : null;
    }
}
