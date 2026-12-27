package com.github.tartaricacid.touhoulittlemaid.event;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements;
import com.github.tartaricacid.touhoulittlemaid.block.MaidAltarBuilder;
import com.github.tartaricacid.touhoulittlemaid.block.TileEntityMaidAltar;
import com.github.tartaricacid.touhoulittlemaid.crafting.AltarCrafting;
import com.github.tartaricacid.touhoulittlemaid.crafting.AltarRecipeHelp;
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
 * <p>上游把这些写在 {@code BlockAltar#useItemOn} 里。本项目 r49 起同样把 38 格替换为
 * {@code BlockMaidAltar}，但为了统一处理客户端右键预测与 6 槽集中存储在核心 TE 上，
 * 交互仍挂在 {@link PlayerInteractEvent.RightClickBlock} 入口。
 *
 * <p>三条链：
 * <ol>
 *   <li>右键柱顶 → 放入 / 取出（对齐上游 {@code takeInOrCraft} / {@code takeOutItem}）</li>
 *   <li>放入后凑齐 6 件 → 匹配配方 → 扣 P 点 → 产出（对齐 {@code altarCraft}）</li>
 *   <li>结构中任意一块被拆 → 整个祭坛散架，物品吐出（对齐 {@code playerWillDestroy}）</li>
 * </ol>
 */
public final class MaidAltarEvents {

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
            // r49：非柱顶的其余 38 格现在是隐形 altar 替身方块，吞掉右键避免往祭坛外壳上放方块
            if (world.getBlockState(pos).getBlock() == com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.ALTAR) {
                event.setUseBlock(Event.Result.DENY);
                event.setUseItem(Event.Result.DENY);
                event.setCanceled(true);
            }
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
        // r48：对齐上游 BlockAltar#takeOutItem 的 ITEM_FRAME_REMOVE_ITEM（此前误用拾取音）
        world.playSound(null, altar.getPos(), net.minecraft.init.SoundEvents.ENTITY_ITEMFRAME_REMOVE_ITEM,
                SoundCategory.PLAYERS, 1.0F, 1.0F);
    }

    private static void putInItem(World world, TileEntityMaidAltar altar, int slot,
                                  EntityPlayer player, ItemStack held) {
        if (!altar.getItem(slot).isEmpty()) {
            // 任何已占用槽位再次右键都尝试合成（含不足 6 件的床/耳塞/布料与 3 件无线 IO；
            // 上游也是 takeOutItem 之后再 altarCraft）。此前只在 6 槽全满时才重试，短配方
            // 放错一件就毫无反馈。
            tryCraft(world, altar, player);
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

    private static boolean tryCraft(World world, TileEntityMaidAltar altar, EntityPlayer player) {
        ItemStack[] slots = new ItemStack[TileEntityMaidAltar.SLOTS];
        for (int i = 0; i < slots.length; i++) {
            slots[i] = altar.getItem(i);
        }

        AltarRecipes.Entry recipe = AltarCrafting.match(slots);
        if (recipe == null) {
            // r48：不再要求「满 6 件」才提示。只要现有材料已经不可能再凑成任何
            // 配方（或 6 槽已满），就立刻反馈实际件数，避免短配方/错料静默卡住。
            if (altar.itemCount() == TileEntityMaidAltar.SLOTS
                    || !AltarCrafting.canStillComplete(slots)) {
                player.sendStatusMessage(new net.minecraft.util.text.TextComponentTranslation(
                        "message.touhou_little_maid.altar.recipe_mismatch",
                        String.valueOf(altar.itemCount()),
                        String.valueOf(AltarRecipeHelp.maxIngredients(AltarRecipes.ALL))), true);
            }
            return false;
        }

        // r48：特殊产物先做只读预校验，再扣 P 点/清材料。
        // 此前空胶片或他人胶片会先被吞掉 5 件材料与 P 点，再静默降级成「新女仆」。
        if ("touhou_little_maid:maid".equals(recipe.entity())
                && "reborn_maid".equals(recipe.id())) {
            ItemStack film = findStoredFilm(slots);
            if (film == null || !com.github.tartaricacid.touhoulittlemaid.item.MaidStore.hasMaid(film)) {
                player.sendStatusMessage(new net.minecraft.util.text.TextComponentTranslation(
                        "tooltips.touhou_little_maid.film.no_data.desc"), true);
                return false;
            }
            java.util.UUID owner = com.github.tartaricacid.touhoulittlemaid.item.MaidStore.storedOwner(film);
            if (owner != null && !owner.equals(player.getUniqueID())) {
                player.sendStatusMessage(new net.minecraft.util.text.TextComponentTranslation(
                        "tooltips.touhou_little_maid.smart_slab.not_your_maid"), true);
                return false;
            }
        }

        if (!MaidPower.consume(player, recipe.power())) {
            // TextComponentTranslation 由客户端按本地语言渲染，专用服上不会露出原始键；
            // 同时给出需要的 P 点与当前 P 点，玩家知道该去刷多少妖精。
            player.sendStatusMessage(new net.minecraft.util.text.TextComponentTranslation(
                    "message.touhou_little_maid.altar.not_enough_power",
                    String.format("%.2f", recipe.power()),
                    String.format("%.2f", MaidPower.get(player))), true);
            return false;
        }

        BlockPos resultPos = altar.resultPos();

        // 先把材料收掉，再产出 —— 顺序反了会出现「产物生成时材料还在，
        // 触发第二次匹配」的双重合成
        ItemStack[] consumed = slots.clone();
        altar.clearItems();

        if (!spawnResult(world, resultPos, recipe, consumed, player)) {
            // 极端情况（例如胶片 NBT 在预校验后损坏读不出来）：把材料退回原地并退还 P 点，
            // 不让玩家凭空损失。
            dropConsumed(world, resultPos, consumed);
            MaidPower.add(player, recipe.power());
            return false;
        }
        spawnCraftParticles(world, resultPos);
        // 建造成就已在 MaidAltarBuilder.buildAt 触发；这里不再重复触发 BUILD_ALTAR
        if ("touhou_little_maid:maid".equals(recipe.entity())
                && "reborn_maid".equals(recipe.id())) {
            MaidAchievements.trigger(player, MaidAchievements.REBORN_MAID);
        }
        world.playSound(null, resultPos, altarCraftSound(),
                SoundCategory.PLAYERS, 1.0F, 1.0F);
        return true;
    }

    private static ItemStack findStoredFilm(ItemStack[] slots) {
        for (ItemStack stack : slots) {
            if (!stack.isEmpty() && com.github.tartaricacid.touhoulittlemaid.item.MaidStore.hasMaid(stack)) {
                return stack;
            }
        }
        return null;
    }

    private static void dropConsumed(World world, BlockPos pos, ItemStack[] consumed) {
        for (ItemStack stack : consumed) {
            if (stack.isEmpty()) {
                continue;
            }
            EntityItem item = new EntityItem(world,
                    pos.getX() + 0.5D, pos.getY() + 1.0D, pos.getZ() + 0.5D, stack.copy());
            item.setDefaultPickupDelay();
            world.spawnEntity(item);
        }
    }

    /** r48：取上游专用 {@code block.altar_craft} 播放音（sounds.json + 2 个 ogg）；取不到时原版兜底。 */
    private static net.minecraft.util.SoundEvent altarCraftSound() {
        net.minecraft.util.SoundEvent sound = net.minecraftforge.fml.common.registry.ForgeRegistries
                .SOUND_EVENTS.getValue(new net.minecraft.util.ResourceLocation(
                        TouhouLittleMaid.MOD_ID, "block.altar_craft"));
        if (sound == null) {
            sound = com.github.tartaricacid.touhoulittlemaid.registry.MaidRegistries.ALTAR_CRAFT;
        }
        return sound != null ? sound : net.minecraft.init.SoundEvents.BLOCK_PORTAL_TRIGGER;
    }

    /** @return 是否真正生成了产物 */
    private static boolean spawnResult(World world, BlockPos pos, AltarRecipes.Entry recipe,
                                       ItemStack[] consumed, EntityPlayer player) {
        String entity = recipe.entity();

        if ("touhou_little_maid:maid".equals(entity)) {
            return spawnMaid(world, pos, recipe, consumed, player);
        }
        // 上游 spawn_lightning_bolt：产物是实体而非物品
        if ("minecraft:lightning_bolt".equals(entity)) {
            net.minecraft.entity.effect.EntityLightningBolt bolt =
                    new net.minecraft.entity.effect.EntityLightningBolt(world,
                            pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D, false);
            world.addWeatherEffect(bolt);
            MaidAchievements.trigger(player, MaidAchievements.LIGHTNING_BOLT);
            return true;
        }

        // 默认按物品产出（上游 entity 为 minecraft:item）
        ItemStack result = resultStack(recipe);
        if (result.isEmpty()) {
            TouhouLittleMaid.LOGGER.warn("[TLM/altar] 配方 {} 的产物 {} 解析为空，已跳过",
                    recipe.id(), recipe.resultId());
            return true;
        }
        EntityItem item = new EntityItem(world,
                pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D, result);
        item.setDefaultPickupDelay();
        world.spawnEntity(item);
        return true;
    }

    private static ItemStack resultStack(AltarRecipes.Entry recipe) {
        net.minecraft.item.Item item = net.minecraft.item.Item.getByNameOrId(
                TouhouLittleMaid.MOD_ID + ":" + recipe.resultId());
        return item == null ? ItemStack.EMPTY : new ItemStack(item);
    }

    /**
     * {@code reborn_maid} 与 {@code spawn_box}。
     *
     * <p>{@code reborn_maid}：只允许用<b>有女仆数据</b>的胶片复活（调用前已在
     * {@link #tryCraft} 预校验 owner 与数据），走 {@code MaidStore.spawn}。
     * {@code spawn_box}：上游产出女仆箱，1.12.2 没有该方块，直接召唤一只归属
     * 施法者的新女仆。
     */
    private static boolean spawnMaid(World world, BlockPos pos, AltarRecipes.Entry recipe,
                                     ItemStack[] consumed, EntityPlayer player) {
        if ("reborn_maid".equals(recipe.id())) {
            for (ItemStack stack : consumed) {
                if (stack.isEmpty() || !com.github.tartaricacid.touhoulittlemaid.item.MaidStore.hasMaid(stack)) {
                    continue;
                }
                return com.github.tartaricacid.touhoulittlemaid.item.MaidStore.spawn(world, pos, stack, player);
            }
            return false;
        }

        // spawn_box：召唤归属施法者的新女仆
        EntityMaid maid = new EntityMaid(world);
        maid.setTamedBy(player);
        maid.setOwnerId(player.getUniqueID());
        maid.setPosition(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D);
        maid.setRestrictCenter(pos);
        world.spawnEntity(maid);
        return true;
    }

    /** 对齐上游 spawnParticleInCentre：5 轮高斯速度的 CLOUD + SMOKE。 */
    private static void spawnCraftParticles(World world, BlockPos pos) {
        for (int i = 0; i < 5; i++) {
            double xSpeed = world.rand.nextGaussian() * 0.02D;
            double ySpeed = world.rand.nextGaussian() * 0.02D;
            double zSpeed = world.rand.nextGaussian() * 0.02D;
            world.spawnParticle(EnumParticleTypes.CLOUD,
                    pos.getX() + world.rand.nextFloat() * 2.0D - 1.0D - xSpeed * 10.0D,
                    pos.getY() + world.rand.nextFloat() - ySpeed * 10.0D,
                    pos.getZ() + world.rand.nextFloat() * 2.0D - 1.0D - zSpeed * 10.0D,
                    xSpeed, ySpeed, zSpeed);
            world.spawnParticle(EnumParticleTypes.SMOKE_NORMAL,
                    pos.getX() + world.rand.nextFloat() * 2.0D - 1.0D - xSpeed * 10.0D,
                    pos.getY() + world.rand.nextFloat() - ySpeed * 10.0D,
                    pos.getZ() + world.rand.nextFloat() * 2.0D - 1.0D - zSpeed * 10.0D,
                    xSpeed, ySpeed, zSpeed);
        }
    }

    // ------------------------------------------------------------------
    // 结构被破坏
    // ------------------------------------------------------------------

    @SubscribeEvent
    public void onBlockBreak(BlockEvent.BreakEvent event) {
        if (event.isCanceled()) {
            return;
        }
        World world = event.getWorld();
        if (world.isRemote || MaidAltarBuilder.isRestoring()) {
            return;
        }
        TileEntityMaidAltar altar = MaidAltarBuilder.findByStructurePos(world, event.getPos());
        if (altar == null) {
            return;
        }
        // BreakEvent 在 vanilla 读取 state/removeBlock 之前触发：teardown 会把 38 格（含被点这格）
        // 还原为各自原方块，随后 vanilla 按原方块正常掉落这一格并移除它，其余 37 格留在原地。
        // 6 槽祭品由 teardown 统一吐出（每槽 1 件）。
        MaidAltarBuilder.teardown(world, altar, true);
    }

    /**
     * r49：爆炸联动（对齐上游 {@code BlockAltar#onBlockExploded}）。
     *
     * <p>爆炸名单里的任一祭坛格都触发整座祭坛散架：38 格先还原成玩家原来的原木/红羊毛并吐出
     * 6 槽祭品；该祭坛其余格子从本次爆炸名单移除（保留第一个受炸格按普通原木/羊毛被炸掉），
     * 不会把玩家搭的原木/羊毛白炸成空气，也不留任何隐形方块。
     */
    @SubscribeEvent
    public void onExplosionDetonate(net.minecraftforge.event.world.ExplosionEvent.Detonate event) {
        World world = event.getWorld();
        if (world == null || world.isRemote) {
            return;
        }
        java.util.List<BlockPos> affected = event.getAffectedBlocks();
        if (affected.isEmpty()) {
            return;
        }
        java.util.Map<TileEntityMaidAltar, BlockPos> found = new java.util.LinkedHashMap<>();
        for (BlockPos pos : new java.util.ArrayList<>(affected)) {
            TileEntityMaidAltar altar = MaidAltarBuilder.findByStructurePos(world, pos);
            if (altar != null && !altar.isTearingDown() && !found.containsKey(altar)) {
                found.put(altar, pos);
            }
        }
        for (java.util.Map.Entry<TileEntityMaidAltar, BlockPos> e : found.entrySet()) {
            // 先用坐标记住结构 38 格，再散架还原（还原后核心 TE 已移除）
            TileEntityMaidAltar before = findAltarByPos(world, e.getValue());
            if (before == null) continue;
            java.util.Set<BlockPos> cells = new java.util.HashSet<>();
            for (com.github.tartaricacid.touhoulittlemaid.block.MaidAltarStructure.Cell cell : before.getLayout().cells()) {
                cells.add(before.getOrigin().add(cell.x(), cell.y(), cell.z()));
            }
            MaidAltarBuilder.teardown(world, before, true);
            // 保留一个受炸格让它正常被炸（普通原方块），其余祭坛格从爆炸名单剔除
            BlockPos keep = e.getValue();
            if (!cells.contains(keep)) {
                keep = cells.iterator().next();
            }
            final BlockPos keepFinal = keep;
            affected.removeIf(p -> cells.contains(p) && !p.equals(keepFinal));
        }
    }

    private static TileEntityMaidAltar findAltarByPos(World world, BlockPos pos) {
        return MaidAltarBuilder.findByStructurePos(world, pos);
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
