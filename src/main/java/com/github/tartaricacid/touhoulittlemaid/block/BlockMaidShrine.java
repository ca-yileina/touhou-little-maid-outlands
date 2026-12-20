package com.github.tartaricacid.touhoulittlemaid.block;

import com.github.tartaricacid.touhoulittlemaid.item.ItemFilm;
import com.github.tartaricacid.touhoulittlemaid.item.MaidStore;
import net.minecraft.block.Block;
import net.minecraft.block.SoundType;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.PropertyDirection;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.Mirror;
import net.minecraft.util.Rotation;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;

/**
 * <b>地灵龛 / 神龛</b> —— 对齐 26.1 {@code block/BlockShrine}。
 *
 * <p>这是胶片复活的<b>正确</b>入口。上游 {@code ItemFilm} 本身没有任何右键放置
 * 逻辑，只有 {@code maidToFilm} / {@code filmToMaid} 两个静态方法；复活发生在
 * 神龛里：把胶片放进去，再空手右键，消耗玩家生命值把原女仆复活到神龛上方。
 *
 * <p>完整对齐上游四条交互：
 * <ol>
 *   <li><b>潜行右键</b>：取出里面存的胶片还给玩家（{@code ITEM_FRAME_REMOVE_ITEM}）。</li>
 *   <li><b>龛空 + 手持胶片</b>：放入 1 张（{@code itemStack.split(1)}）。</li>
 *   <li><b>龛空 + 手持其它东西</b>：提示「只有胶片可以放入神龛中」。</li>
 *   <li><b>龛内有胶片 + 空手右键</b>：非创造模式要求玩家血量高于
 *       {@code maxHealth/2 + 1}，然后把血量降到 0.25，取出胶片并调用
 *       {@link ItemFilm#filmToMaid} 复活女仆；创造模式免代价。</li>
 * </ol>
 *
 * <p>上游 lang 文案写「把生命值降低到 1」，但代码是 {@code setHealth(0.25f)}；
 * 这里忠实按代码取 0.25，并在注释里标注这处上游自身的不一致。
 * 方块被破坏时把里面的胶片掉出来（等价上游 {@code getDrops} 追加 storageItem）。
 */
public final class BlockMaidShrine extends Block {

    /**
     * 朝向 —— 对齐上游 {@code BlockShrine.FACING}（水平四向）。
     *
     * <p>上游 {@code getStateForPlacement} 取 {@code context.getHorizontalDirection().getOpposite()}，
     * 也就是「正面朝玩家」。1.12.2 同样在 {@link #getStateForPlacement} 里取反。
     * 没有朝向时，3D 神龛永远朝南，玩家从正面绕过去只能看到背面。
     */
    public static final PropertyDirection FACING =
            PropertyDirection.create("facing", EnumFacing.Plane.HORIZONTAL);

    public BlockMaidShrine() {
        super(Material.WOOD);
        this.setSoundType(SoundType.WOOD);
        this.setHardness(2.0F);
        this.setResistance(3.0F);
        this.setDefaultState(this.blockState.getBaseState()
                .withProperty(FACING, EnumFacing.NORTH));
    }

    // ------------------------------------------------------------------
    // 朝向状态
    // ------------------------------------------------------------------

    @Override
    protected BlockStateContainer createBlockState() {
        return new BlockStateContainer(this, FACING);
    }

    @Override
    public IBlockState getStateForPlacement(World world, BlockPos pos, EnumFacing facing,
                                            float hitX, float hitY, float hitZ, int meta,
                                            EntityLivingBase placer, EnumHand hand) {
        return this.getDefaultState()
                .withProperty(FACING, placer.getHorizontalFacing().getOpposite());
    }

    @Override
    public IBlockState getStateFromMeta(int meta) {
        return this.getDefaultState()
                .withProperty(FACING, EnumFacing.byHorizontalIndex(meta & 3));
    }

    @Override
    public int getMetaFromState(IBlockState state) {
        return state.getValue(FACING).getHorizontalIndex();
    }

    @Override
    public IBlockState withRotation(IBlockState state, Rotation rot) {
        return state.withProperty(FACING, rot.rotate(state.getValue(FACING)));
    }

    @Override
    public IBlockState withMirror(IBlockState state, Mirror mirror) {
        return state.withRotation(mirror.toRotation(state.getValue(FACING)));
    }

    @Override
    public boolean onBlockActivated(World world, BlockPos pos, IBlockState state,
                                    EntityPlayer player, EnumHand hand, EnumFacing facing,
                                    float hitX, float hitY, float hitZ) {
        if (hand != EnumHand.MAIN_HAND) return false;
        TileEntity te = world.getTileEntity(pos);
        if (!(te instanceof TileEntityMaidShrine shrine)) return false;
        if (world.isRemote) return true;

        ItemStack held = player.getHeldItem(hand);

        // 1) 潜行：取出胶片还给玩家
        //    音效对齐上游 {@code SoundEvents.ITEM_FRAME_REMOVE_ITEM}（物品展示框取出）。
        if (player.isSneaking()) {
            if (!shrine.isEmpty()) {
                ItemStack taken = shrine.extractStorageItem();
                giveOrDrop(world, pos, player, taken);
                world.playSound(null, pos, SoundEvents.ENTITY_ITEMFRAME_REMOVE_ITEM,
                        SoundCategory.PLAYERS, 1.0F, 1.0F);
                if (!taken.isEmpty()) {
                    player.sendStatusMessage(new TextComponentTranslation(
                            "message.touhou_little_maid.shrine.took_film"), true);
                }
            } else {
                // 上游对空龛潜行点也返回 SUCCESS 但什么都不做；这里补一句提示，
                // 否则玩家会以为「潜行取不出来 = 方块坏了」。属于本项目增强。
                player.sendStatusMessage(new TextComponentTranslation(
                        "message.touhou_little_maid.shrine.empty"), true);
            }
            return true;
        }

        // 2) 龛空：只收胶片
        if (shrine.isEmpty()) {
            if (shrine.canInsert(held)) {
                // 1.12.2 的 ItemStack 没有 split(int)（1.13+ 才有），
                // 用 copy + shrink 等价上游的 itemStack.split(1)。
                ItemStack one = held.copy();
                one.setCount(1);
                held.shrink(1);
                shrine.insertStorageItem(one);
                // 音效对齐上游 {@code SoundEvents.ITEM_FRAME_ADD_ITEM}
                world.playSound(null, pos, SoundEvents.ENTITY_ITEMFRAME_ADD_ITEM,
                        SoundCategory.PLAYERS, 1.0F, 1.0F);
                player.sendStatusMessage(new TextComponentTranslation(
                        "message.touhou_little_maid.shrine.put_film"), true);
            } else {
                player.sendMessage(new TextComponentTranslation(
                        "message.touhou_little_maid.shrine.not_film"));
            }
            return true;
        }

        // 4) 龛内有胶片 + 空手：付出生命代价复活
        if (held.isEmpty()) {
            float healthBefore = player.getHealth();
            if (!player.capabilities.isCreativeMode) {
                if (healthBefore < (player.getMaxHealth() / 2.0F) + 1.0F) {
                    player.sendMessage(new TextComponentTranslation(
                            "message.touhou_little_maid.shrine.health_low"));
                    return true;
                }
                // 上游 BlockShrine#useItemOn 就是 setHealth(0.25f)
                player.setHealth(0.25F);
            }
            ItemStack film = shrine.extractStorageItem();
            if (MaidStore.hasMaid(film)) {
                // build221：只有真正复活成功才发「人回来了」与成就。此前无论成败
                // 都报成功——别人捡到自己的胶片复活失败（owner 不符）时，玩家
                // 白扣半颗血却收到成功提示和成就，反馈与事实完全相反。
                boolean reborn = ItemFilm.filmToMaid(film, world, pos, player);
                if (reborn) {
                    // 上游复活本身没有额外音效（粒子与 ALTAR_CRAFT 音效在
                    // MaidItemStorageHelper.loadMaid / SpawnParticlePackage 里）。
                    // 这里补一条状态栏提示，让「龛空了、人回来了」有明确反馈。
                    player.sendStatusMessage(new TextComponentTranslation(
                            "message.touhou_little_maid.shrine.reborn"), true);
                    com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.trigger(
                            player, com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.SHRINE_REBORN_MAID);
                } else if (!player.capabilities.isCreativeMode) {
                    // 复活失败（owner 不符 / 数据损坏）：退还血量代价，避免白扣血。
                    // 失败原因已由 MaidStore.spawn / filmToMaid 发出，胶片也已退回玩家。
                    player.setHealth(healthBefore);
                }
            } else {
                // 没有女仆数据的空胶片不凭空消失，退回玩家
                giveOrDrop(world, pos, player, film);
                player.sendMessage(new TextComponentTranslation(
                        "tooltips.touhou_little_maid.film.no_data.desc"));
                if (!player.capabilities.isCreativeMode) {
                    player.setHealth(healthBefore); // build221：空胶片也未复活，退还血量
                }
            }
            return true;
        }

        return true;
    }

    private static void giveOrDrop(World world, BlockPos pos, EntityPlayer player, ItemStack stack) {
        if (stack.isEmpty()) return;
        if (!player.inventory.addItemStackToInventory(stack)) {
            world.spawnEntity(new EntityItem(world,
                    pos.getX() + 0.5D, pos.getY() + 1.0D, pos.getZ() + 0.5D, stack));
        }
    }

    @Override
    public void breakBlock(World world, BlockPos pos, IBlockState state) {
        TileEntity te = world.getTileEntity(pos);
        if (te instanceof TileEntityMaidShrine shrine && !shrine.isEmpty()) {
            Block.spawnAsEntity(world, pos, shrine.extractStorageItem());
        }
        super.breakBlock(world, pos, state);
    }

    @Override
    public boolean hasTileEntity(IBlockState state) {
        return true;
    }

    @Override
    public TileEntity createTileEntity(World world, IBlockState state) {
        return new TileEntityMaidShrine();
    }

    @Override
    public boolean isOpaqueCube(IBlockState state) {
        return false;
    }

    @Override
    public boolean isFullCube(IBlockState state) {
        return false;
    }

    /**
     * 神龛必须在 <b>CUTOUT</b> 层渲染（v90 修复「中间一大块死黑」）。
     *
     * <p>{@code shrine.png} 是 128×128 的 RGBA 图集，76.8% 是透明像素，上游
     * Bedrock 渲染器靠「uv 指向图集空白处」表达楼空 / 隐藏面，并由 alpha test
     * 丢弃透明片元。1.12.2 的 {@code Block} 默认在 {@code SOLID} 层渲染，
     * 不做 alpha test，透明像素会以不透明的黑色画出来 —— 实机截图里神龛
     * 中间那块纯黑就是这么来的。
     *
     * <p>声明 {@code canRenderInLayer(CUTOUT)} 后，方块模型会在 cutout 批次里
     * 渲染，透明像素像上游一样被真正镂空；配合
     * {@code tools/gen_v90_block_fix.py} 保留全部面的精确 uv、并对透明像素做
     * 边缘扩展，黑块与楼空边缘的黑晕一并消除。
     */
    @Override
    public boolean canRenderInLayer(IBlockState state,
                                    net.minecraft.util.BlockRenderLayer layer) {
        return layer == net.minecraft.util.BlockRenderLayer.CUTOUT;
    }
}
