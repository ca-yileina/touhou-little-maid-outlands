package com.github.tartaricacid.touhoulittlemaid.event;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements;
import com.github.tartaricacid.touhoulittlemaid.block.MaidAltarBuilder;
import com.github.tartaricacid.touhoulittlemaid.block.TileEntityMaidAltar;
import com.github.tartaricacid.touhoulittlemaid.crafting.AltarCrafting;
import com.github.tartaricacid.touhoulittlemaid.crafting.AltarRecipes;
import com.github.tartaricacid.touhoulittlemaid.data.MaidPower;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityPowerPoint;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.common.eventhandler.Event;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * <b>祭坛的玩家侧交互 + P 点掉落</b>。
 *
 * <p>上游把这些散在 {@code BlockAltar#useItemOn} 里，因为它的柱顶本身就是祭坛方块。
 * 本项目柱顶仍是玩家搭的原木，所以只能挂在 {@link PlayerInteractEvent.RightClickBlock}
 * 上。代价是多一个事件入口，好处是不用「吃掉」38 个方块。
 *
 * <p>三条链：
 * <ol>
 *   <li>右键柱顶 → 放入 / 取出（对齐上游 {@code takeInOrCraft} / {@code takeOutItem}）</li>
 *   <li>放入后凑齐 6 件 → 匹配配方 → 扣 P 点 → 产出（对齐 {@code altarCraft}）</li>
 *   <li>结构中任意一块被拆 → 整个祭坛散架，物品吐出（对齐 {@code playerWillDestroy}）</li>
 * </ol>
 */
public final class MaidAltarEvents {

    /** 一次合成之后给玩家的粒子数量。 */
    private static final int CRAFT_PARTICLES = 20;

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        World world = event.getWorld();
        if (event.getHand() != EnumHand.MAIN_HAND) {
            return;
        }
        EntityPlayer player = event.getEntityPlayer();
        BlockPos pos = event.getPos();

        TileEntityMaidAltar altar = MaidAltarBuilder.findByTop(world, pos);
        if (altar == null) {
            return;
        }

        int slot = altar.slotAt(pos);
        if (slot < 0) {
            return;
        }

        // 不管放入还是取出，都要拦下这次右键，否则会顺手在原木柱顶放一个方块。
        //
        // v149：<b>两端都要拦</b>。以前这里先判 isRemote 再 return，客户端没有
        // cancel，于是客户端照常跑原版 onBlockActivated / onItemUse，在本地预测
        // 出一个方块，等服务端拒绝后再回滚 —— 玩家看到的是柱顶闪一下方块。
        // 现在客户端只做「拦截」，数据改动一律留给服务端，靠 TE 同步包回填。
        event.setUseBlock(Event.Result.DENY);
        event.setUseItem(Event.Result.DENY);
        event.setCanceled(true);
        if (world.isRemote) {
            return;
        }

        // 结构被拆过一半（比如玩家拆了一根柱子）——先校验，失效就地散架。
        // 必须在服务端做：teardown 会改方块。
        if (!MaidAltarBuilder.validate(world, altar)) {
            MaidAltarBuilder.teardown(world, altar, true);
            return;
        }

        ItemStack held = player.getHeldItem(EnumHand.MAIN_HAND);
        boolean takeOut = player.isSneaking() || held.isEmpty();

        if (takeOut) {
            takeOutItem(world, altar, slot, player);
        } else {
            putInItem(world, altar, slot, player, held);
        }
    }

    // ------------------------------------------------------------------
    // 放入 / 取出
    // ------------------------------------------------------------------

    private static void takeOutItem(World world, TileEntityMaidAltar altar, int slot, EntityPlayer player) {
        ItemStack stack = altar.getItem(slot);
        if (stack.isEmpty()) {
            return;
        }
        altar.setItem(slot, ItemStack.EMPTY);
        if (!player.inventory.addItemStackToInventory(stack)) {
            // 背包满就丢在脚边，别让物品凭空消失
            player.dropItem(stack, false);
        }
        world.playSound(null, altar.getPos(), net.minecraft.init.SoundEvents.ENTITY_ITEM_PICKUP,
                SoundCategory.PLAYERS, 1.0F, 1.0F);
    }

    private static void putInItem(World world, TileEntityMaidAltar altar, int slot,
                                  EntityPlayer player, ItemStack held) {
        if (!altar.getItem(slot).isEmpty()) {
            // 6 件已放齐、只因 P 点不足而卡住时，补足 P 后直接再右键柱顶即可重试，
            // 不必把最后一件取下来再放回去（上游那套绕法很容易让人以为祭坛坏了）。
            if (altar.itemCount() == TileEntityMaidAltar.SLOTS) {
                tryCraft(world, altar, player);
            }
            return;
        }
        // 每种材料只收 1 个（上游 copyWithCount(1) + shrink(1)）
        ItemStack one = held.copy();
        one.setCount(1);
        altar.setItem(slot, one);
        if (!player.capabilities.isCreativeMode) {
            held.shrink(1);
        }
        world.playSound(null, altar.getPos(), net.minecraft.init.SoundEvents.ENTITY_ITEMFRAME_ADD_ITEM,
                SoundCategory.PLAYERS, 1.0F, 1.0F);

        tryCraft(world, altar, player);
    }

    // ------------------------------------------------------------------
    // 合成
    // ------------------------------------------------------------------

    private static void tryCraft(World world, TileEntityMaidAltar altar, EntityPlayer player) {
        ItemStack[] slots = new ItemStack[TileEntityMaidAltar.SLOTS];
        for (int i = 0; i < slots.length; i++) {
            slots[i] = altar.getItem(i);
        }

        AltarRecipes.Entry recipe = AltarCrafting.match(slots);
        if (recipe == null) {
            // 6 件放齐仍不匹配时给一行明确反馈，避免玩家对着满槽柱子反复右键却毫无反应
            if (altar.itemCount() == TileEntityMaidAltar.SLOTS) {
                player.sendStatusMessage(new net.minecraft.util.text.TextComponentTranslation(
                        "message.touhou_little_maid.altar.recipe_mismatch"), true);
            }
            return;
        }

        if (!MaidPower.consume(player, recipe.power())) {
            // TextComponentTranslation 由客户端按本地语言渲染，专用服上不会露出原始键；
            // 同时给出需要的 P 点与当前 P 点，玩家知道该去刷多少妖精。
            player.sendStatusMessage(new net.minecraft.util.text.TextComponentTranslation(
                    "message.touhou_little_maid.altar.not_enough_power",
                    String.format("%.2f", recipe.power()),
                    String.format("%.2f", MaidPower.get(player))), true);
            return;
        }

        BlockPos resultPos = altar.resultPos();

        // 先把材料收掉，再产出 —— 顺序反了会出现「产物生成时材料还在，
        // 触发第二次匹配」的双重合成
        ItemStack[] consumed = slots.clone();
        altar.clearItems();

        spawnResult(world, resultPos, recipe, consumed, player);
        spawnCraftParticles(world, resultPos);
        MaidAchievements.trigger(player, MaidAchievements.BUILD_ALTAR);
        world.playSound(null, resultPos, net.minecraft.init.SoundEvents.BLOCK_PORTAL_TRIGGER,
                SoundCategory.PLAYERS, 1.0F, 1.0F);
    }

    private static void spawnResult(World world, BlockPos pos, AltarRecipes.Entry recipe,
                                    ItemStack[] consumed, EntityPlayer player) {
        String entity = recipe.entity();

        if ("touhou_little_maid:maid".equals(entity)) {
            spawnMaid(world, pos, consumed, player);
            return;
        }
        // 上游 spawn_lightning_bolt：产物是实体而非物品
        if ("minecraft:lightning_bolt".equals(entity)) {
            net.minecraft.entity.effect.EntityLightningBolt bolt =
                    new net.minecraft.entity.effect.EntityLightningBolt(world,
                            pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D, false);
            world.addWeatherEffect(bolt);
            MaidAchievements.trigger(player, MaidAchievements.LIGHTNING_BOLT);
            return;
        }

        // 默认按物品产出（上游 entity 为 minecraft:item）
        ItemStack result = resultStack(recipe);
        if (result.isEmpty()) {
            TouhouLittleMaid.LOGGER.warn("[TLM/altar] 配方 {} 的产物 {} 解析为空，已跳过",
                    recipe.id(), recipe.resultId());
            return;
        }
        EntityItem item = new EntityItem(world,
                pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D, result);
        item.setDefaultPickupDelay();
        world.spawnEntity(item);
    }

    private static ItemStack resultStack(AltarRecipes.Entry recipe) {
        net.minecraft.item.Item item = net.minecraft.item.Item.getByNameOrId(
                TouhouLittleMaid.MOD_ID + ":" + recipe.resultId());
        return item == null ? ItemStack.EMPTY : new ItemStack(item);
    }

    /**
     * {@code reborn_maid}：从胶片里复活女仆。
     *
     * <p>上游把女仆数据存在 {@code ItemFilm} 的 {@code MaidInfo} 组件里。v33 之前
     * 本项目的 {@code film} 没接相机、NBT 里不会有数据，只能退化成「新女仆」。
     * 现在 {@code EntityMaid#onDeath} 会掉含完整数据的胶片、相机拍照也写同一键，
     * 因此改用统一的 {@link com.github.tartaricacid.touhoulittlemaid.item.MaidStore}
     * 读取（新键 {@code MaidInfo} + 兼容老石板 {@code StoredMaid}），
     * 由 {@code MaidStore.spawn} 完成 owner 校验、清死、血量兜底、岗位中心与粒子音效。
     *
     * <p>保留降级：若胶片没有数据（例如创造模式直接拿的空胶片），仍召唤一只
     * 归属施法者的新女仆，不会生成属性全 0 的残次品。
     */
    private static void spawnMaid(World world, BlockPos pos, ItemStack[] consumed, EntityPlayer player) {
        // 找一张真正装着女仆数据的胶片 / 照片 / 石板
        for (ItemStack stack : consumed) {
            if (stack.isEmpty() || !com.github.tartaricacid.touhoulittlemaid.item.MaidStore.hasMaid(stack)) {
                continue;
            }
            if (com.github.tartaricacid.touhoulittlemaid.item.MaidStore.spawn(world, pos, stack, player)) {
                return;
            }
            // owner 不符 / 数据异常：MaidStore.spawn 已发提示，落到降级路径
        }

        // 降级：无数据的胶片 → 召唤一只归属施法者的新女仆
        EntityMaid maid = new EntityMaid(world);
        maid.setTamedBy(player);
        maid.setOwnerId(player.getUniqueID());
        maid.setPosition(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D);
        maid.setRestrictCenter(pos);
        world.spawnEntity(maid);
    }

    private static void spawnCraftParticles(World world, BlockPos pos) {
        for (int i = 0; i < CRAFT_PARTICLES; i++) {
            double ox = (world.rand.nextDouble() - 0.5D) * 2.0D;
            double oy = world.rand.nextDouble() * 1.5D;
            double oz = (world.rand.nextDouble() - 0.5D) * 2.0D;
            world.spawnParticle(EnumParticleTypes.CLOUD,
                    pos.getX() + 0.5D + ox, pos.getY() + oy, pos.getZ() + 0.5D + oz,
                    0.0D, 0.02D, 0.0D);
            world.spawnParticle(EnumParticleTypes.SMOKE_NORMAL,
                    pos.getX() + 0.5D + ox, pos.getY() + oy, pos.getZ() + 0.5D + oz,
                    0.0D, 0.02D, 0.0D);
        }
    }

    // ------------------------------------------------------------------
    // 结构被破坏
    // ------------------------------------------------------------------

    @SubscribeEvent
    public void onBlockBreak(BlockEvent.BreakEvent event) {
        World world = event.getWorld();
        if (world.isRemote) {
            return;
        }
        TileEntityMaidAltar altar = MaidAltarBuilder.findByStructurePos(world, event.getPos());
        if (altar == null) {
            return;
        }
        // 方块还没真正被移除，先让祭坛散架：吐物品 + 拆核心
        MaidAltarBuilder.teardown(world, altar, true);
    }

    // ------------------------------------------------------------------
    // P 点掉落
    // ------------------------------------------------------------------

    /**
     * 敌对生物死亡掉 P 点。
     *
     * <p>对齐上游：只有 {@code EntityFairy} 实现 {@code IHasPowerPoint}，掉固定值
     * {@code (int)(MaidFairyPowerPoint × 100)}（默认 16），幼体 ×2，且受
     * {@code doMobLoot} 游戏规则控制（对应上游 {@code GameRules.MOB_DROPS}）。
     * 上游妖精在 {@code deathTime==20} 才掉；1.12.2 的 LivingDeathEvent 在死亡瞬间
     * 触发，这里保持同帧掉落（视觉差别极小），数值与规则语义精确对齐。
     *
     * <p>原版 {@link IMob} 概率掉落是本地兼容项（默认关闭），想更快攒能量的玩家可开启；
     * 它不影响妖精分支。
     */
    @SubscribeEvent
    public void onLivingDeath(LivingDeathEvent event) {
        EntityLivingBase entity = event.getEntityLiving();
        if (entity == null || entity.world.isRemote) {
            return;
        }
        // 对齐上游 IHasPowerPoint：doMobLoot 关闭时不掉（对应上游 GameRules.MOB_DROPS）
        boolean mobLoot = entity.world.getGameRules().getBoolean("doMobLoot");
        if (!mobLoot) {
            return;
        }
        // 妖精：对齐上游 getPowerPoint() = (int)(MaidFairyPowerPoint × 100)，幼体 ×2，
        // 与生物最大生命无关（旧实现用血量×配置是错的）。
        boolean fairy = entity instanceof com.github.tartaricacid.touhoulittlemaid.entity.EntityFairy;
        if (fairy) {
            int fairyTotal = Math.max(1, (int) (TouhouLittleMaid.FAIRY_POWER_POINT * 100)
                    * (((com.github.tartaricacid.touhoulittlemaid.entity.EntityFairy) entity).isBaby() ? 2 : 1));
            spawnPowerPoints(entity, fairyTotal);
            return;
        }
        if (!(entity instanceof IMob)) {
            return;
        }
        if (!TouhouLittleMaid.POWER_FROM_VANILLA_MOBS) {
            return;
        }
        if (entity.getRNG().nextFloat() > TouhouLittleMaid.POWER_MOB_CHANCE) {
            return;
        }

        int total = Math.max(1, (int) (entity.getMaxHealth() * TouhouLittleMaid.POWER_PER_MOB_HEALTH));
        spawnPowerPoints(entity, total);
    }

    /** 把 total 拆成若干 P 点实体弹出（10 tick 内不许吸，让玩家看到它弹出来）。 */
    private static void spawnPowerPoints(EntityLivingBase entity, int total) {
        World world = entity.world;
        while (total > 0) {
            int part = EntityPowerPoint.splitValue(total);
            if (part <= 0) break;
            total -= part;
            EntityPowerPoint point = new EntityPowerPoint(world,
                    entity.posX, entity.posY + 0.25D, entity.posZ, part);
            point.throwTime = 10;
            world.spawnEntity(point);
        }
    }
}
