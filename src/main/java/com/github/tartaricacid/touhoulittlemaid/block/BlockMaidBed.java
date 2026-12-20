package com.github.tartaricacid.touhoulittlemaid.block;

import com.github.tartaricacid.touhoulittlemaid.entity.EntitySit;
import net.minecraft.block.Block;
import net.minecraft.block.properties.PropertyBool;
import net.minecraft.block.properties.PropertyEnum;
import net.minecraft.block.material.EnumPushReaction;
import net.minecraft.entity.Entity;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.IStringSerializable;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3i;
import net.minecraft.world.World;

/**
 * <b>女仆床（双格）</b> —— 对照 26.1 {@code BlockMaidBed} 重写。
 *
 * <p><b>v94 的错误</b>：这里曾是一个继承 {@link BlockJoy} 的 <b>单格</b>可坐方块，
 * 用 4 个长方体近似上游整张跨两格的 Bedrock 床模型，并在报告里把「单格」
 * 写成「已知边界」。用户明确指出「女仆床是两格的」—— 单格几何物理上就不是床，
 * 那不是移植，是绕开问题。v95 按上游契约重做。
 *
 * <p><b>上游 {@code BlockMaidBed} 的双格契约</b>（已逐行核对 26.1.2 源码）：
 * <ul>
 *   <li>{@code PART = BlockStateProperties.BED_PART}（FOOT / HEAD）、
 *       {@code OCCUPIED}、{@code FACING} 三个属性；</li>
 *   <li>{@code getStateForPlacement} 用玩家水平朝向，检查 FACING 相邻格可替换；</li>
 *   <li>{@code setPlacedBy} 在 {@code pos.relative(FACING)} 生成 HEAD；</li>
 *   <li>{@code playerWillDestroy} 破坏 FOOT 时联动清掉 HEAD 且不掉落；</li>
 *   <li>{@code updateShape} 另一半消失时把自己变成 AIR；</li>
 *   <li>{@code newBlockEntity} 只在 HEAD 返回 {@code BlockEntityMaidBed}；</li>
 *   <li>渲染由 {@code MaidBedRenderer} 在 HEAD 的 BE 上画整张跨两格模型。</li>
 * </ul>
 *
 * <p><b>1.12.2 移植取舍</b>：
 * <ul>
 *   <li>属性用自定义 {@link Part} 枚举 + {@code OCCUPIED} + 继承来的
 *       {@code FACING}，meta 编码 4 bit（facing 2 + part 1 + occupied 1）。
 *       {@code OCCUPIED} 保留上游属性名；本项目的女仆睡眠由
 *       {@link TileEntityJoy} 的坐垫状态管理，不依赖该位，恒为 false。</li>
 *   <li>渲染不用 TESR 画 Bedrock 模型，而是 <b>FOOT / HEAD 各一个 1.12.2
 *       block model</b>：两格拼成一张有床头板、枕头、被褥、床尾板的完整床。
 *       贴图从上游 128×128 atlas 逐像素裁出（见
 *       {@code tools/gen_v95_double_bed.py}）。</li>
 *   <li><b>只有 FOOT 有 {@link TileEntityJoy}</b>：对齐上游「只有 HEAD 有 BE」
 *       的单一承载点语义，也让 {@code MaidSleeping.findBed} 一张床只找到一个
 *       座位，不会出现两个女仆睡同一张床。HEAD 右键转发到 FOOT。</li>
 *   <li>坐垫沿 FACING 偏移半格，落在两格交界处，视觉上躺在床中央。</li>
 * </ul>
 */
public class BlockMaidBed extends BlockJoy {

    /** 上游 BED_PART 的 1.12.2 等价枚举（不依赖 MCP 映射名）。 */
    public enum Part implements IStringSerializable {
        FOOT("foot"), HEAD("head");

        private final String name;

        Part(String name) {
            this.name = name;
        }

        @Override
        public String getName() {
            return this.name;
        }

        @Override
        public String toString() {
            return this.name;
        }
    }

    public static final PropertyEnum<Part> PART = PropertyEnum.create("part", Part.class);
    public static final PropertyBool OCCUPIED = PropertyBool.create("occupied");

    /** 每格一个 16×9×16 形状（上游 {@code Block.box(0,0,0,16,9,16)}）。 */
    private static final AxisAlignedBB SHAPE = new AxisAlignedBB(
            0.0D, 0.0D, 0.0D,
            1.0D, 9 / 16.0D, 1.0D);

    /** 颜色 id（{@code pink} / {@code white} / ...），用于资源与本地化键。 */
    private final String color;

    public BlockMaidBed(String color) {
        super();
        this.color = color;
        this.setDefaultState(this.getDefaultState()
                .withProperty(PART, Part.FOOT)
                .withProperty(OCCUPIED, Boolean.FALSE));
    }

    public String color() {
        return this.color;
    }

    // ------------------------------------------------------------------
    // 方块状态 / meta
    // ------------------------------------------------------------------

    @Override
    protected BlockStateContainer createBlockState() {
        return new BlockStateContainer(this, FACING, PART, OCCUPIED);
    }

    @Override
    public IBlockState getStateFromMeta(int meta) {
        return this.getDefaultState()
                .withProperty(FACING, EnumFacing.byHorizontalIndex(meta & 3))
                .withProperty(PART, (meta & 4) != 0 ? Part.HEAD : Part.FOOT)
                .withProperty(OCCUPIED, (meta & 8) != 0);
    }

    @Override
    public int getMetaFromState(IBlockState state) {
        int value = state.getValue(FACING).getHorizontalIndex();
        if (state.getValue(PART) == Part.HEAD) {
            value |= 4;
        }
        if (state.getValue(OCCUPIED)) {
            value |= 8;
        }
        return value;
    }

    // ------------------------------------------------------------------
    // 放置：FOOT 在 pos，HEAD 在 FACING 方向（上游 setPlacedBy）
    // ------------------------------------------------------------------

    @Override
    public IBlockState getStateForPlacement(World world, BlockPos pos, EnumFacing facing,
                                            float hitX, float hitY, float hitZ, int meta,
                                            net.minecraft.entity.EntityLivingBase placer) {
        // 上游 BlockPlaceContext.getHorizontalDirection()：玩家朝向，不取反。
        // 不调 super（BlockJoy 会取 opposite，那是单格家具的语义）。
        return this.getDefaultState()
                .withProperty(FACING, placer.getHorizontalFacing())
                .withProperty(PART, Part.FOOT)
                .withProperty(OCCUPIED, Boolean.FALSE);
    }

    @Override
    public void onBlockPlacedBy(World worldIn, BlockPos pos, IBlockState state,
                                net.minecraft.entity.EntityLivingBase placer, ItemStack stack) {
        EnumFacing facing = state.getValue(FACING);
        BlockPos headPos = pos.offset(facing);
        IBlockState atHead = worldIn.getBlockState(headPos);
        boolean free = worldIn.isAirBlock(headPos)
                || atHead.getBlock().isReplaceable(worldIn, headPos);
        if (!free) {
            // 空间不足：绝不留半张床。回退刚放下的 FOOT，把物品掉在脚下
            // （创造模式不掉落，避免刷物品）。
            if (!worldIn.isRemote) {
                worldIn.setBlockToAir(pos);
                if (!(placer instanceof EntityPlayer)
                        || !((EntityPlayer) placer).capabilities.isCreativeMode) {
                    Item item = Item.getItemFromBlock(this);
                    if (item != null) {
                        EntityItem drop = new EntityItem(worldIn,
                                pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D,
                                new ItemStack(item));
                        worldIn.spawnEntity(drop);
                    }
                }
            }
            return;
        }
        worldIn.setBlockState(headPos,
                state.withProperty(PART, Part.HEAD), 2);
        // 不调 super：BlockJoy.onBlockPlacedBy 会把 FACING 重算成 opposite，
        // 与上游 getHorizontalDirection() 语义不符，且会覆盖刚放好的状态。
    }

    // ------------------------------------------------------------------
    // 破坏：任一半被拆，另一半一并清除且只掉一个物品
    // ------------------------------------------------------------------

    @Override
    public void breakBlock(World worldIn, BlockPos pos, IBlockState state) {
        super.breakBlock(worldIn, pos, state);
        if (worldIn.isRemote) {
            return;
        }
        boolean foot = state.getValue(PART) == Part.FOOT;
        EnumFacing facing = state.getValue(FACING);
        BlockPos other = foot ? pos.offset(facing) : pos.offset(facing.getOpposite());
        IBlockState otherState = worldIn.getBlockState(other);
        Part expected = foot ? Part.HEAD : Part.FOOT;
        if (otherState.getBlock() == this && otherState.getValue(PART) == expected) {
            // setBlockToAir 不走 harvestBlock，不会再掉一次物品：
            // 玩家拆 FOOT -> FOOT 掉 1 个 + HEAD 静默消失；
            // 玩家拆 HEAD -> HEAD 掉 1 个 + FOOT 静默消失；总数恒为 1。
            worldIn.setBlockToAir(other);
        }
    }

    // ------------------------------------------------------------------
    // 双格结构一致性：另一半消失时自己也消失（对齐上游 updateShape）
    // ------------------------------------------------------------------

    /**
     * 上游 {@code BlockMaidBed.updateShape}：当另一半所在方向的方块变化时，
     * 若那格不再是「本方块且 PART 相反」，自己就变 AIR。
     *
     * <p>没有这个覆盖时，活塞推动 / 爆炸 / 其它 mod 直接 setBlockState 掉一半，
     * 另一半会残留成「幽灵半床」——渲染出半张床、占位、无法交互。玩家手动
     * 破坏走 {@link #breakBlock} 没问题，但非玩家途径必须靠邻居回调兜底。
     */
    @Override
    public void neighborChanged(IBlockState state, World worldIn, BlockPos pos,
                                Block blockIn, BlockPos fromPos) {
        Part part = state.getValue(PART);
        EnumFacing facing = state.getValue(FACING);
        // FOOT 的另一半在 +facing；HEAD 的另一半在 -facing
        BlockPos other = part == Part.FOOT ? pos.offset(facing) : pos.offset(facing.getOpposite());
        if (fromPos != null && !fromPos.equals(other)) {
            return;  // 只关心另一半方向的变化
        }
        IBlockState otherState = worldIn.getBlockState(other);
        if (!(otherState.getBlock() == this && otherState.getValue(PART) != part)) {
            worldIn.setBlockToAir(pos);  // 另一半没了，自己也不能留
        }
    }

    /**
     * 上游 {@code getPistonPushReaction = DESTROY}：活塞推床时整块按破坏处理
     * （经 {@link #breakBlock} 两半一起清、只掉一个物品），而不是把两格推散。
     */
    @Override
    public EnumPushReaction getPushReaction(IBlockState state) {
        return EnumPushReaction.DESTROY;
    }

    // ------------------------------------------------------------------
    // TileEntity 只放在 FOOT；HEAD 右键转发过去
    // ------------------------------------------------------------------

    @Override
    public TileEntity createNewTileEntity(World worldIn, int meta) {
        return this.getStateFromMeta(meta).getValue(PART) == Part.HEAD
                ? null : new TileEntityJoy();
    }

    @Override
    public boolean onBlockActivated(World worldIn, BlockPos pos, IBlockState state,
                                    EntityPlayer playerIn, EnumHand hand, EnumFacing facing,
                                    float hitX, float hitY, float hitZ) {
        BlockPos target = pos;
        if (state.getValue(PART) == Part.HEAD) {
            BlockPos foot = pos.offset(state.getValue(FACING).getOpposite());
            IBlockState footState = worldIn.getBlockState(foot);
            if (footState.getBlock() == this && footState.getValue(PART) == Part.FOOT) {
                target = foot;
            }
        }
        return super.onBlockActivated(worldIn, target, worldIn.getBlockState(target),
                playerIn, hand, facing, hitX, hitY, hitZ);
    }

    // ------------------------------------------------------------------
    // 可坐：坐垫落在两格交界
    // ------------------------------------------------------------------

    @Override
    protected double[] sitPosition() {
        return new double[]{0.5D, 0.5625D, 0.5D};
    }

    @Override
    public EntitySit createSit(World world, BlockPos pos, IBlockState state) {
        EntitySit sit = super.createSit(world, pos, state);
        Vec3i dir = state.getValue(FACING).getDirectionVec();
        sit.setPosition(sit.posX + dir.getX() * 0.5D,
                sit.posY,
                sit.posZ + dir.getZ() * 0.5D);
        return sit;
    }

    @Override
    public String joyTypeName() {
        return "Sleep";
    }

    /**
     * 上游 {@code fallOn}：落在床上的实体获得弹跳且伤害减半
     * （{@code super.fallOn(..., fallDistance * 0.5f)}）。1.12.2 的等价入口是
     * {@code onFallenUpon}：把落距减半传给父类，父类据此计算并减免摔落伤害；
     * 再给一个向上的反弹速度，复现床的弹性。
     */
    @Override
    public void onFallenUpon(World worldIn, BlockPos pos, Entity entityIn, float fallDistance) {
        super.onFallenUpon(worldIn, pos, entityIn, fallDistance * 0.5F);
        if (fallDistance > 0.5F) {
            entityIn.motionY = -entityIn.motionY * 0.66D;
            if (entityIn.motionY > 0.0D) {
                entityIn.fallDistance = 0.0F;
            }
        }
    }

    @Override
    protected AxisAlignedBB shape() {
        return SHAPE;
    }

    // ------------------------------------------------------------------
    // 渲染类型：完全不参与 block model
    // ------------------------------------------------------------------

    /**
     * <b>床 100% 由 {@code RenderMaidBed}（TESR）绘制，方块模型层必须完全不参与。</b>
     *
     * <p>v96 起 7 色 blockstate 全部指向 {@code block/maid_bed_tesr_empty}
     * （一个 {@code elements: []} 的空模型），目的是让 1.12.2 的方块渲染器
     * 什么都不画。但这层依赖本身是脆的：<b>只要模型层出任何问题</b>——
     * 空模型没打进去、variant 键与方块属性不匹配、资源包覆盖了 blockstate、
     * 模型解析失败——1.12.2 就会退回 {@code builtin/missing}，也就是一个
     * <b>黑紫棋盘格立方体</b>，正好把 TESR 画好的床整个盖住。
     *
     * <p>玩家截图里的「紫黑格子 + 键名」就是这条降级路径的产物。修法不是再去
     * 修 blockstate（那是在赌模型层永远不出错），而是让方块渲染器<b>根本不查询
     * 模型</b>：{@code INVISIBLE} 在 {@code BlockRendererDispatcher.renderBlock}
     * 的第一行就返回 false，TESR 照常绘制。
     *
     * <p>代价：{@code BlockModelShapes.getTexture(state)} 取不到粒子贴图，
     * 破坏粒子会退化成 missingno，因此见 {@link #addDestroyEffects}。
     */
    @Override
    public net.minecraft.util.EnumBlockRenderType getRenderType(IBlockState state) {
        return net.minecraft.util.EnumBlockRenderType.INVISIBLE;
    }

    /**
     * 破坏粒子：不能走默认路径。
     *
     * <p>默认实现是 {@code manager.addBlockDestroyEffects(pos, 本方块状态)}，
     * 粒子贴图取自 {@code BlockModelShapes.getTexture(state)}。床是
     * {@code INVISIBLE}，取不到模型 → 退化成 missingno → 破坏时冒紫黑方块。
     * 这里改用<b>同色羊毛</b>的状态生成粒子：视觉上仍是织物碎屑，也与床的
     * 材质一致。
     */
    @Override
    public boolean addDestroyEffects(World world, BlockPos pos,
                                     net.minecraft.client.particle.ParticleManager manager) {
        manager.addBlockDestroyEffects(pos, this.woolState());
        return true;
    }

    /** 与床配色对应的羊毛状态，仅用于粒子。 */
    private IBlockState woolState() {
        net.minecraft.item.EnumDyeColor dye = switch (this.color) {
            case "white" -> net.minecraft.item.EnumDyeColor.WHITE;
            case "black" -> net.minecraft.item.EnumDyeColor.BLACK;
            case "yellow" -> net.minecraft.item.EnumDyeColor.YELLOW;
            case "green" -> net.minecraft.item.EnumDyeColor.GREEN;
            case "blue" -> net.minecraft.item.EnumDyeColor.BLUE;
            case "pink" -> net.minecraft.item.EnumDyeColor.PINK;
            default -> net.minecraft.item.EnumDyeColor.PURPLE;
        };
        return net.minecraft.init.Blocks.WOOL.getDefaultState()
                .withProperty(net.minecraft.block.BlockColored.COLOR, dye);
    }
}
