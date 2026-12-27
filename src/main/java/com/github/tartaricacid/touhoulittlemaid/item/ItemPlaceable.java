package com.github.tartaricacid.touhoulittlemaid.item;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityBroom;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityChair;
import com.github.tartaricacid.touhoulittlemaid.entity.ChairVariant;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;

/**
 * <b>椅子 / 扫帚</b> —— 对齐 26.1 {@code ItemChair} / {@code ItemBroom}。
 *
 * <p>上游两者都是「右键地面放下一个可骑乘实体」，1.12.2 本版按同一形状实现：
 * <ul>
 *   <li><b>椅子</b>：生成 {@link EntityChair} 并<b>消耗物品</b>（上游
 *       {@code stack.shrink(1)}），朝向按 45° 对齐到玩家正面；放下后谁都能右键坐，
 *       女仆会自己坐空椅子，破坏掉落本体。</li>
 *   <li><b>扫帚</b>：生成 {@link EntityBroom} 载具实体。右键骑乘，
 *       同主人的女仆会自动坐上后座；<b>玩家 + 女仆都在上面才能飞</b>
 *       （对齐上游 {@code EntityBroom#travel} 的双人前置）。</li>
 * </ul>
 *
 * <p>v142 之前椅子走的是「右键立刻原地坐下、生成不可见坐垫、不消耗物品」的降级路径，
 * 与上游的「放置物」语义不符（那段实现还留着硬编码中文提示），本轮已替换，
 * 详见 {@link EntityChair} 的类注释。
 */
public final class ItemPlaceable extends Item {

    /** 1.12.2 创造页签上限（GuiContainerCreative.basicInventory = 45）。 */
    public static final int CHAIR_PAGE_CAPACITY = 45;

    public enum Kind { CHAIR, BROOM }

    private final Kind kind;

    public ItemPlaceable(Kind kind) {
        this.kind = kind;
        this.setMaxStackSize(1);
    }

    @Override
    public EnumActionResult onItemUse(EntityPlayer player, World world, BlockPos pos,
                                      EnumHand hand, EnumFacing facing,
                                      float hitX, float hitY, float hitZ) {
        if (facing != EnumFacing.UP) return EnumActionResult.PASS;
        if (world.isRemote) return EnumActionResult.SUCCESS;

        // 两者都是「放在点击方块的上表面」，所以目标格统一是 pos.up()
        BlockPos spawnPos = pos.up();

        if (this.kind == Kind.CHAIR) {
            return this.placeChair(player, world, hand, spawnPos);
        }
        return this.placeBroom(player, world, hand, spawnPos);
    }

    /**
     * 放置椅子（对齐上游 {@code ItemChair#useOn}）。
     *
     * <p>上游先做 {@code world.noCollision(boundingBox)} + 同区域无实体，再生成实体、
     * 播 {@code WOOL_PLACE}、{@code shrink(1)}。这里顺序相同，只是 1.12.2 用
     * {@link World#checkNoEntityCollision} 表达「这块地方没被别的实体占了」。
     */
    private EnumActionResult placeChair(EntityPlayer player, World world, EnumHand hand, BlockPos spawnPos) {
        double cx = spawnPos.getX() + 0.5D;
        double cy = spawnPos.getY();
        double cz = spawnPos.getZ() + 0.5D;

        AxisAlignedBB box = new AxisAlignedBB(
                cx - EntityChair.WIDTH / 2.0D, cy, cz - EntityChair.WIDTH / 2.0D,
                cx + EntityChair.WIDTH / 2.0D, cy + EntityChair.HEIGHT, cz + EntityChair.WIDTH / 2.0D);

        if (!world.isAirBlock(spawnPos) || !world.checkNoEntityCollision(box, player)) {
            player.sendStatusMessage(
                    new TextComponentTranslation("message.touhou_little_maid.chair.no_space"), true);
            return EnumActionResult.PASS;
        }

        // 上游 wrapDegrees(rotation - 180) 再按 45° 取整：椅子正面朝着玩家
        float yaw = MathHelper.wrapDegrees(player.rotationYaw - 180.0F);
        yaw = MathHelper.floor(yaw / 45.0F + 0.5F) * 45.0F;

        EntityChair chair = new EntityChair(world, cx, cy, cz, yaw);
        chair.setOwner(player);
        chair.setVariant(ChairVariant.fromStack(player.getHeldItem(hand)));
        if (!world.spawnEntity(chair)) return EnumActionResult.FAIL;
        world.playSound(null, cx, cy, cz,
                SoundEvents.BLOCK_CLOTH_PLACE, SoundCategory.BLOCKS, 0.75F, 0.8F);

        if (!player.capabilities.isCreativeMode) player.getHeldItem(hand).shrink(1);
        player.sendStatusMessage(
                new TextComponentTranslation("message.touhou_little_maid.chair.place"), true);
        return EnumActionResult.SUCCESS;
    }

    /** 放置扫帚：上方必须是空气，否则实体一生成就卡在方块里。 */
    private EnumActionResult placeBroom(EntityPlayer player, World world, EnumHand hand, BlockPos spawnPos) {
        if (!world.isAirBlock(spawnPos)) {
            player.sendStatusMessage(
                    new TextComponentTranslation("message.touhou_little_maid.broom.no_space"), true);
            return EnumActionResult.PASS;
        }
        EntityBroom broom = new EntityBroom(world,
                spawnPos.getX() + 0.5D, spawnPos.getY() + 0.05D, spawnPos.getZ() + 0.5D);
        broom.setOwner(player);
        world.spawnEntity(broom);
        world.playSound(null, broom.posX, broom.posY, broom.posZ,
                SoundEvents.BLOCK_CLOTH_PLACE, SoundCategory.BLOCKS, 0.75F, 0.8F);

        ItemStack held = player.getHeldItem(hand);
        // 与 placeChair 一致：创造模式不消耗物品（1.12.2 通用契约）。
        if (!player.capabilities.isCreativeMode) held.shrink(1);
        player.sendStatusMessage(
                new TextComponentTranslation("message.touhou_little_maid.broom.place"), true);
        return EnumActionResult.SUCCESS;
    }

    @Override
    public void getSubItems(net.minecraft.creativetab.CreativeTabs tab,
                            net.minecraft.util.NonNullList<ItemStack> stacks) {
        if (kind != Kind.CHAIR) {
            super.getSubItems(tab, stacks);
        } else if (isInCreativeTab(tab)) {
            // r52：坐垫页签对齐上游单独成页；1.12.2 每页签仅 45 格，
            // 56 个变体放不下，尾部溢出到扩展页签（见 MaidsCreativeTabExtra）。
            ChairVariant[] all = ChairVariant.values();
            for (int i = 0; i < Math.min(CHAIR_PAGE_CAPACITY, all.length); i++) {
                ItemStack stack = new ItemStack(this);
                all[i].apply(stack);
                stacks.add(stack);
            }
        }
    }

    @Override
    public String getItemStackDisplayName(ItemStack stack) {
        if (kind != Kind.CHAIR) return super.getItemStackDisplayName(stack);
        return net.minecraft.util.text.translation.I18n.translateToLocal("item.touhou_little_maid.chair.prefix")
                + net.minecraft.util.text.translation.I18n.translateToLocal(ChairVariant.fromStack(stack).translationKey);
    }

    /**
     * 悬停说明。
     *
     * <p>lang 里本来就带着上游的 {@code tooltips.touhou_little_maid.chair.*} 三条，
     * 但 v141 及以前本类没有 {@code addInformation}，这四条 key 是死的（玩家看不到）。
     * 现在按实际能力挂上：能放置、能安全回收、能潜行右键选择款式。
     */
    @Override
    @net.minecraftforge.fml.relauncher.SideOnly(net.minecraftforge.fml.relauncher.Side.CLIENT)
    public void addInformation(ItemStack stack, World worldIn, java.util.List<String> tooltip,
                               net.minecraft.client.util.ITooltipFlag flagIn) {
        // 键名写全而不是「前缀 + 后缀」拼接：拼接在改前缀时会静默失效，
        // 而且没法用 grep 从 lang 里对上号。
        if (this.kind == Kind.CHAIR) {
            tooltip.add(net.minecraft.util.text.TextFormatting.GRAY
                    + net.minecraft.client.resources.I18n.format(
                            "tooltips.touhou_little_maid.chair.place.desc"));
            tooltip.add(net.minecraft.util.text.TextFormatting.GRAY
                    + net.minecraft.client.resources.I18n.format(
                            "tooltips.touhou_little_maid.chair.destroy.desc"));
            tooltip.add(net.minecraft.util.text.TextFormatting.DARK_GRAY
                    + net.minecraft.client.resources.I18n.format(
                            "tooltips.touhou_little_maid.chair.gui.desc"));
        } else {
            tooltip.add(net.minecraft.util.text.TextFormatting.GRAY
                    + net.minecraft.client.resources.I18n.format(
                            "tooltips.touhou_little_maid.broom.desc"));
        }
    }
}
