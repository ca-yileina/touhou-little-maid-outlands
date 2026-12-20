package com.github.tartaricacid.touhoulittlemaid.item;

import com.github.tartaricacid.touhoulittlemaid.enchantment.TLMEnchantments;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.EnumAction;
import net.minecraft.item.ItemSword;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.world.World;

/**
 * <b>御币</b> —— 对应 26.1 的 {@code hakurei_gohei} / {@code sanae_gohei}。
 *
 * <p>上游继承 {@code ProjectileWeaponItem}，但它的 {@code shootProjectile()}
 * 是<b>空体</b>（源码原注释：「御币不能发射弹幕的」），{@code getUseAnimation}
 * 返回 {@code BOW}、{@code getUseDuration} 返回 500 —— 也就是说玩家右键御币
 * 只是进入<b>拉弓/祈祷姿态</b>，松手后不会射出任何东西。真正发射符弹的是
 * <b>女仆</b>：主手持有御币时由 {@code TaskDanmakuAttack.performRangedAttack}
 * 发射分档弹幕（见本工程 {@code AttackTaskExecutor} 的 DANMAKU 分支）。
 *
 * <p>本类在 1.12.2 的等价落地：
 * <ul>
 *   <li>近战：{@link ItemSword} + {@code ToolMaterial.IRON} = 5 点基础伤害，
 *       与上游 {@code ATTACK_DAMAGE +4} 的结果一致；耐久取上游 1200。</li>
 *   <li>右键：{@link EnumAction#BOW} 拉弓姿态 + 500 tick 蓄力，
 *       不覆写 {@code onPlayerStoppedUsing}，松手什么都不发生（= 空体 shootProjectile）。</li>
 *   <li>右键方块：{@link #onItemUse} 搭祭坛，对齐上游 {@code useOn}。</li>
 * </ul>
 */
public final class ItemGohei extends ItemSword {

    /** 耐久，对齐上游 {@code .durability(1200)}。 */
    private static final int DURABILITY = 1200;

    public ItemGohei() {
        super(ToolMaterial.IRON);
        this.setMaxDamage(DURABILITY);
    }

    /**
     * 上游 {@code ItemGohei#isGohei} 的静态判定，供女仆弹幕任务与附魔共同使用。
     */
    public static boolean isGohei(ItemStack stack) {
        return !stack.isEmpty() && TLMEnchantments.isGohei(stack.getItem());
    }

    /** 对齐上游 {@code getUseAnimation = BOW}：拉弓/祈祷姿态，不是发射。 */
    @Override
    public EnumAction getItemUseAction(ItemStack stack) {
        return EnumAction.BOW;
    }

    /** 对齐上游 {@code getUseDuration = 500}。 */
    @Override
    public int getMaxItemUseDuration(ItemStack stack) {
        return 500;
    }

    /**
     * <b>右键进入拉弓姿态</b>，对齐上游 {@code ProjectileWeaponItem} 的默认行为。
     *
     * <p>上游 {@code shootProjectile()} 是空体，所以这里只 {@code setActiveHand}
     * 启动蓄力动画，不生成任何弹丸。不覆写 {@code onPlayerStoppedUsing} 意味着
     * 松手也是空操作 —— 符弹由女仆发射，而不是玩家。
     */
    @Override
    public ActionResult<ItemStack> onItemRightClick(World worldIn, EntityPlayer playerIn, EnumHand handIn) {
        ItemStack stack = playerIn.getHeldItem(handIn);
        playerIn.setActiveHand(handIn);
        return new ActionResult<>(EnumActionResult.SUCCESS, stack);
    }

    /**
     * 命中扣 2 点耐久，对齐上游 {@code hurtEnemy: stack.hurtAndBreak(2, ...)}。
     */
    @Override
    public boolean hitEntity(ItemStack stack, EntityLivingBase target, EntityLivingBase attacker) {
        stack.damageItem(2, attacker);
        return true;
    }

    /**
     * <b>右键方块：尝试建造祭坛</b>（对齐 26.1 {@code ItemGohei#useOn}）。
     *
     * <p>上游在 {@code useOn} 里遍历 4 个水平方向找多方块结构，命中就把整座结构
     * 换成祭坛方块。这里语义相同，只是祭坛只放一个核心方块。
     *
     * <p>返回 {@code PASS} 而不是 {@code FAIL}：没建成祭坛时让 1.12.2 继续走
     * 「右键拉弓姿态」那条路（上游同样在 useOn 未命中时保持弓的使用状态）。
     */
    @Override
    public EnumActionResult onItemUse(EntityPlayer player, World world,
                                      net.minecraft.util.math.BlockPos pos, EnumHand hand,
                                      EnumFacing facing,
                                      float hitX, float hitY, float hitZ) {
        if (hand != EnumHand.MAIN_HAND) {
            return EnumActionResult.PASS;
        }
        if (com.github.tartaricacid.touhoulittlemaid.block.MaidAltarBuilder.tryBuild(world, pos, player)) {
            return EnumActionResult.SUCCESS;
        }
        return EnumActionResult.PASS;
    }
}
