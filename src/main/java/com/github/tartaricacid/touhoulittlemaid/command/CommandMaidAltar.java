package com.github.tartaricacid.touhoulittlemaid.command;

import com.github.tartaricacid.touhoulittlemaid.block.MaidAltarBuilder;
import com.github.tartaricacid.touhoulittlemaid.block.MaidAltarStructure;
import com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks;
import com.github.tartaricacid.touhoulittlemaid.block.TileEntityMaidAltar;
import com.github.tartaricacid.touhoulittlemaid.crafting.AltarCrafting;
import com.github.tartaricacid.touhoulittlemaid.crafting.AltarRecipes;
import com.github.tartaricacid.touhoulittlemaid.data.MaidPower;
import net.minecraft.block.BlockColored;

import net.minecraft.command.ICommandSender;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * <b>{@code /tlm altar} 与 {@code /tlm power}</b>。
 *
 * <p>两件事：
 * <ul>
 *   <li>{@code altar test} —— <b>在真实世界里跑一遍完整链路</b>：摆结构 → 御币构建
 *       → 6 次右键放料 → 触发合成 → 断言产物与 P 点消耗 → 拆柱子 → 断言祭坛散架。
 *       这不是冒烟测试：它调的是玩家点击时走的同一条事件链
 *       （{@link PlayerInteractEvent.RightClickBlock}），用的是真实的
 *       {@code TileEntity}、真实的 {@code OreDictionary}、真实的 {@code EntityItem}。</li>
 *   <li>{@code power} —— 对齐上游 {@code PowerCommand}，给玩家加/查 P 点。</li>
 * </ul>
 */
public final class CommandMaidAltar {

    /** 自检固定用「北向」结构：点击点在结构南面正中偏左，便于确定性复现。 */
    private static final int TEST_FACING = net.minecraft.util.EnumFacing.NORTH.getHorizontalIndex();

    private CommandMaidAltar() {}

    // ------------------------------------------------------------------
    // 入口（由 CommandMaidSkin 分发过来）
    // ------------------------------------------------------------------

    public static final List<String> RECIPE_SUBS = List.of("info", "recipes", "recipe", "test");

    public static void handleAltar(MinecraftServer server, ICommandSender sender, String[] args) {
        String sub = args.length > 1 ? args[1].toLowerCase(java.util.Locale.ROOT) : "info";
        switch (sub) {
            case "info" -> info(sender);
            case "recipes" -> recipes(sender, args);
            case "recipe" -> recipe(sender, args);
            // r45：自检会在世界里搭拆祭坛结构，仅 OP 可用（服务端启动钩子直接调 runSelfTest，不经此处）
            case "test" -> {
                if (CommandMaidSkin.requireOp(sender, "/tlm altar test")) runSelfTest(server, sender);
            }
            default -> msg(sender, "/tlm altar <info|recipes [页码]|recipe <id|关键词>|test>");
        }
    }

    /** 供 Tab 补全使用的全部配方 id。 */
    public static List<String> recipeIds() {
        return AltarRecipes.ALL.stream().map(AltarRecipes.Entry::id).toList();
    }

    public static void handlePower(MinecraftServer server, ICommandSender sender, String[] args) {
        if (!(sender instanceof EntityPlayer player)) {
            msg(sender, "[TLM] 该命令需要玩家执行");
            return;
        }
        String op = args.length > 1 ? args[1].toLowerCase(java.util.Locale.ROOT) : "get";
        // r45：改写自己的 P 点等于凭空领资源，set / add 仅 OP 可用；查询保持所有人可用
        if (("set".equals(op) || "add".equals(op)) && !CommandMaidSkin.requireOp(sender, "/tlm power " + op)) {
            return;
        }
        switch (op) {
            case "get" -> msg(sender, String.format("[TLM] P 点 = %.2f / %.2f",
                    MaidPower.get(player), MaidPower.MAX));
            case "set" -> {
                Float v = parseFloat(args, 2);
                if (v == null) { msg(sender, "/tlm power set <数字>"); return; }
                MaidPower.set(player, v);
                msg(sender, String.format("[TLM] P 点已设为 %.2f", MaidPower.get(player)));
            }
            case "add" -> {
                Float v = parseFloat(args, 2);
                if (v == null) { msg(sender, "/tlm power add <数字>"); return; }
                MaidPower.add(player, v);
                msg(sender, String.format("[TLM] P 点 = %.2f", MaidPower.get(player)));
            }
            default -> msg(sender, "/tlm power <get|set <值>|add <值>>");
        }
    }

    /** 非法数字返回 null，绝不静默把 P 点写成 0 或 1。 */
    private static Float parseFloat(String[] args, int index) {
        if (args.length <= index) return null;
        try {
            return Float.parseFloat(args[index]);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------
    // info：配方覆盖率
    // ------------------------------------------------------------------

    private static void info(ICommandSender sender) {
        msg(sender, "[TLM] 祭坛配方 " + AltarRecipes.ALL.size() + " 条，全部已移植可合成；"
                + "用 /tlm altar recipes 查看，/tlm altar recipe <id|关键词> 查看材料");
        List<String> dead = AltarCrafting.deadIngredients();
        if (dead.isEmpty()) {
            msg(sender, "[TLM] 材料映射自检：全部命中 OreDictionary / 具体物品");
        } else {
            msg(sender, "[TLM] 材料映射自检：发现 " + dead.size() + " 个死材料（这些配方永远合不出来）");
            for (String s : dead) {
                msg(sender, "  - " + s);
            }
        }
    }

    // ------------------------------------------------------------------
    // recipes / recipe：所有人可用的配方速查（解决本地无 JEI 的查配方痛点）
    // ------------------------------------------------------------------

    private static void recipes(ICommandSender sender, String[] args) {
        com.github.tartaricacid.touhoulittlemaid.crafting.AltarRecipeHelp.RecipesQuery q =
                com.github.tartaricacid.touhoulittlemaid.crafting.AltarRecipeHelp.parseRecipesQuery(args);
        if (q.badPage()) {
            msg(sender, "[TLM] 页码必须是数字（用法：/tlm altar recipes [页码] 或 recipes <关键词> [页码]）");
            return;
        }
        String query = q.search();
        List<AltarRecipes.Entry> found = com.github.tartaricacid.touhoulittlemaid.crafting
                .AltarRecipeHelp.search(AltarRecipes.ALL, query);
        if (found.isEmpty()) {
            msg(sender, "[TLM] 没有匹配的祭坛配方：" + query);
            return;
        }
        int pages = com.github.tartaricacid.touhoulittlemaid.crafting.AltarRecipeHelp.pageCount(found.size());
        int page = q.page();
        msg(sender, String.format("[TLM] 祭坛配方 %d 条，第 %d/%d 页（/tlm altar recipe <id> 看材料）",
                found.size(), Math.max(1, Math.min(pages, page)), pages));
        for (AltarRecipes.Entry entry : com.github.tartaricacid.touhoulittlemaid.crafting
                .AltarRecipeHelp.page(found, page)) {
            msg(sender, com.github.tartaricacid.touhoulittlemaid.crafting.AltarRecipeHelp
                    .summary(entry, resultName(entry)));
        }
    }

    private static void recipe(ICommandSender sender, String[] args) {
        if (args.length <= 2) {
            msg(sender, "/tlm altar recipe <id|关键词>");
            return;
        }
        String query = args[2];
        List<AltarRecipes.Entry> found = com.github.tartaricacid.touhoulittlemaid.crafting
                .AltarRecipeHelp.search(AltarRecipes.ALL, query);
        if (found.isEmpty()) {
            msg(sender, "[TLM] 没有匹配的祭坛配方：" + query);
            return;
        }
        if (found.size() > 1 && !found.get(0).id().equalsIgnoreCase(query)) {
            msg(sender, "[TLM] 匹配到 " + found.size() + " 条，输入完整 id 查看其中一条：");
            for (AltarRecipes.Entry entry : found) {
                msg(sender, com.github.tartaricacid.touhoulittlemaid.crafting.AltarRecipeHelp
                        .summary(entry, resultName(entry)));
            }
            return;
        }
        AltarRecipes.Entry entry = found.get(0);
        for (String line : com.github.tartaricacid.touhoulittlemaid.crafting.AltarRecipeHelp
                .detail(entry, resultName(entry), ingredientNames(entry))) {
            msg(sender, line);
        }
    }

    private static String resultName(AltarRecipes.Entry entry) {
        if ("spawn_lightning_bolt".equals(entry.id())) return "闪电";
        if ("touhou_little_maid:maid".equals(entry.entity())) {
            return "spawn_box".equals(entry.id()) ? "召唤女仆" : "从胶片复活女仆";
        }
        net.minecraft.item.Item item = net.minecraft.item.Item.getByNameOrId(
                com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid.MOD_ID + ":" + entry.resultId());
        if (item == null) return entry.resultId();
        return com.github.tartaricacid.touhoulittlemaid.crafting.AltarRecipeHelp
                .stripFormatting(new ItemStack(item).getDisplayName());
    }

    private static List<String> ingredientNames(AltarRecipes.Entry entry) {
        List<String> names = new ArrayList<>();
        for (AltarRecipes.Ing ing : entry.ingredients()) {
            List<ItemStack> fallbacks = ing.fallbacks();
            if (!fallbacks.isEmpty() && !fallbacks.get(0).isEmpty()) {
                names.add(com.github.tartaricacid.touhoulittlemaid.crafting.AltarRecipeHelp
                        .stripFormatting(fallbacks.get(0).getDisplayName()));
            } else {
                names.add(ing.label());
            }
        }
        return names;
    }

    // ------------------------------------------------------------------
    // test：真实路径自检
    // ------------------------------------------------------------------

    /** 供服务端启动钩子与命令共同调用。 */
    public static void runSelfTest(MinecraftServer server, ICommandSender sender) {
        World world = sender.getEntityWorld();
        if (world.isRemote) {
            msg(sender, "[TLM] 只能在服务端执行");
            return;
        }
        List<String> log = new ArrayList<>();
        boolean pass = true;

        // build219：控制台 sender 的 getPosition() 是 (0,0,0)，自检会在错误坐标找不到平地；
        // 对齐 backport——非玩家 sender 改用世界出生点作为基准。
        BlockPos base = (sender instanceof EntityPlayer ? sender.getPosition() : world.getSpawnPoint())
                .add(0, 0, 10);
        BlockPos origin = null;
        EntityPlayer player = null;
        EntityItem product = null;

        try {
            origin = findFlatSpot(world, base);
            if (origin == null) {
                msg(sender, "[TLM][test] 找不到 8×6×8 的平地，请站到空旷处再试");
                return;
            }
            maidStructure(world, origin);
            log.add("PASS 结构已搭建 @" + origin);

            // 配方表自检：用每条配方自己的材料反凑样例，再走一次真实匹配。
            // 能抓住「OreDictionary 名字拼错」「材料栈为空」这类沉默故障 ——
            // 它们在游戏里的表现只是「这条配方永远合不出来」，没有任何报错。
            pass &= testAllRecipes(log);

            // 翻译键自检：1.12.2 的 Item#getTranslationKey() 自己会补 "item."，
            // 手写前缀会拼成 item.item.*，游戏里直接显示原始键（实测踩过）。
            // 服务端不加载语言文件，所以这里校验「键的形状」而不是「译文」。
            String key = com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.HAKUREI_GOHEI
                    .getTranslationKey();
            boolean keyOk = "item.touhou_little_maid.hakurei_gohei".equals(key);
            log.add((keyOk ? "PASS" : "FAIL") + " 物品翻译键 = " + key);
            pass &= keyOk;

            // 假玩家：走的是与真实玩家完全相同的事件链
            player = FakePlayerFactory.getMinecraft(server.getWorld(0));
            player.setPosition(origin.getX() + 0.5D, origin.getY() + 1.0D, origin.getZ() - 2.5D);
            MaidPower.set(player, 1.0F);

            MaidAltarStructure.Layout layout = MaidAltarStructure.of(TEST_FACING);
            // origin = click + offset  =>  click = origin - offset
            // 对 SOUTH 布局 offset 是 (-3,-3,-7)，于是 click = origin + (3,3,7)，
            // 正好落在 altar_north 结构里 (3,3,7) 那块「第四层中间偏左」的羊毛上
            BlockPos click = new BlockPos(
                    origin.getX() - layout.offsetX(),
                    origin.getY() - layout.offsetY(),
                    origin.getZ() - layout.offsetZ());

            TileEntityMaidAltar altar = buildAltar(world, click, player);
            boolean built = altar != null;
            log.add((built ? "PASS" : "FAIL") + " 御币构建祭坛（点击 " + click + "）");
            pass &= built;
            if (built) {
                // r49：38 格全部替换为隐形 altar 替身，外观交给上游 Bedrock 模型
                int altarBlocks = 0;
                for (MaidAltarStructure.Cell cell : layout.cells()) {
                    if (world.getBlockState(origin.add(cell.x(), cell.y(), cell.z())).getBlock() == MaidBlocks.ALTAR) {
                        altarBlocks++;
                    }
                }
                BlockPos firstRel = new BlockPos(layout.cells()[0].x(), layout.cells()[0].y(),
                        layout.cells()[0].z());
                boolean all38 = altarBlocks == 38 && altar.originalStateAt(firstRel) != null;
                log.add((all38 ? "PASS" : "FAIL") + " 38 格替换为 altar 替身（" + altarBlocks + "/38）");
                pass &= all38;
            }
            if (!built) {
                msg(sender, "[TLM][test] 构建失败，结构方块：");
                dumpStructure(world, origin, sender);
                return;
            }

            // 放 6 件材料：御币 = 3 木棍 + 3 纸（power 0.15，最容易凑的配方）
            ItemStack[] materials = {
                    new ItemStack(Items.STICK), new ItemStack(Items.STICK), new ItemStack(Items.STICK),
                    new ItemStack(Items.PAPER), new ItemStack(Items.PAPER), new ItemStack(Items.PAPER)
            };
            BlockPos[] tops = altar.topPositions();
            for (int i = 0; i < materials.length && i < tops.length; i++) {
                player.setHeldItem(EnumHand.MAIN_HAND, materials[i].copy());
                PlayerInteractEvent.RightClickBlock event = new PlayerInteractEvent.RightClickBlock(
                        player, EnumHand.MAIN_HAND, tops[i], EnumFacing.UP, new Vec3d(0.5D, 1.0D, 0.5D));
                MinecraftForge.EVENT_BUS.post(event);
            }

            int filled = altar.itemCount();
            float powerAfter = MaidPower.get(player);
            product = findProduct(world, origin);

            boolean crafted = product != null;
            log.add((crafted ? "PASS" : "FAIL") + " 6 件材料触发合成"
                    + (crafted ? "，产物 " + product.getItem().getDisplayName() : ""));
            pass &= crafted;

            boolean consumed = Math.abs(powerAfter - 0.85F) < 0.001F;
            log.add((consumed ? "PASS" : "FAIL") + String.format(
                    " P 点消耗 0.15（期望 0.85，实际 %.2f）", powerAfter));
            pass &= consumed;

            boolean cleared = filled == 0;
            log.add((cleared ? "PASS" : "FAIL") + " 材料清空（残留 " + filled + " 件）");
            pass &= cleared;

            // P 点实体：真实生成一个 16 点的实体，走 onCollideWithPlayer 拾取路径
            player.xpCooldown = 0;
            float beforePower = MaidPower.get(player);
            com.github.tartaricacid.touhoulittlemaid.entity.EntityPowerPoint point =
                    new com.github.tartaricacid.touhoulittlemaid.entity.EntityPowerPoint(
                            world, origin.getX() + 0.5D, origin.getY() + 5.0D, origin.getZ() + 0.5D, 16);
            point.throwTime = 0;
            world.spawnEntity(point);
            point.onCollideWithPlayer(player);
            float gained = MaidPower.get(player) - beforePower;
            boolean pointOk = Math.abs(gained - 0.16F) < 0.001F && point.isDead;
            log.add((pointOk ? "PASS" : "FAIL") + String.format(
                    " P 点实体拾取 +%.2f（期望 +0.16，实体已销毁=%s）", gained, point.isDead));
            pass &= pointOk;

            // 娱乐方块：放一个书架 → 女仆自己坐上去 → 好感度真的涨
            pass &= testJoyBlock(world, origin, player, log);

            // r48：2 件短配方（black_maid_bed = 黑色羊毛 + 任意木板）也能合成
            pass &= testShortRecipe(world, altar, origin, player, log);

            // r48：空胶片 reborn_maid 必须被拒绝，且材料/P 点不变
            pass &= testEmptyFilmRejected(world, altar, origin, player, log);

            // 拆一根柱子 → 祭坛应当整体散架
            BlockPos pillar = altar.topPositions()[0];
            TileEntityMaidAltar found = MaidAltarBuilder.findByStructurePos(world, pillar);
            boolean detected = found != null;
            log.add((detected ? "PASS" : "FAIL") + " 破坏联动：柱顶被识别为祭坛结构");
            pass &= detected;

            BlockPos corePos = altar.getPos();
            MaidAltarBuilder.teardown(world, altar, true);
            boolean gone = world.getBlockState(corePos).getBlock() != MaidBlocks.ALTAR;
            log.add((gone ? "PASS" : "FAIL") + " 拆除后核心方块消失");
            pass &= gone;
            boolean restored = MaidAltarBuilder.matches(world, origin, layout);
            log.add((restored ? "PASS" : "FAIL") + " 拆除后 38 格还原为原木/红羊毛原方块");
            pass &= restored;

            // r48：重建祭坛后，用非玩家方式破坏结构 → 周期校验应自动散架
            TileEntityMaidAltar rebuilt = buildAltar(world, click, player);
            if (rebuilt != null) {
                pass &= testPeriodicValidationTeardown(world, rebuilt.getOrigin(), log);
            } else {
                log.add("FAIL 周期校验：重建祭坛失败");
                pass = false;
            }

        } finally {
            // 无论成败都清干净，避免自检在世界里留垃圾
            if (product != null) {
                product.setDead();
            }
            if (!world.isRemote) {
                cleanup(world, origin, sender);
            }
        }

        msg(sender, "[TLM][test] ===== 祭坛真实路径自检 =====");
        for (String line : log) {
            msg(sender, "  " + line);
        }
        msg(sender, pass ? "[TLM][test] 结论：全部通过" : "[TLM][test] 结论：有断言失败，见上");
        msg(sender, "[TLM][test] RESULT=" + (pass ? "PASS" : "FAIL"));

        // 由环境变量触发时，跑完直接关服，让脚本拿得到干净的退出码
        if ("1".equals(System.getenv("TLM_SELFTEST_EXIT"))) {
            server.initiateShutdown();
        }
    }

    /**
     * 娱乐方块真实路径：放方块 → 女仆寻路/坐下 → 坐垫结算好感度。
     *
     * <p>这段能抓住三类沉默故障：
     * <ul>
     *   <li>方块注册了但 {@code ITileEntityProvider} 没生效 → 拿不到 TileEntityJoy，永远坐不上；</li>
     *   <li>{@code BlockJoy.createSit()} 的坐标算错 → 坐垫生成在方块里，{@code startRiding} 失败；</li>
     *   <li>好感度 type 名与 {@code JoyType} 对不上 → 坐上去但永远不涨。</li>
     * </ul>
     */
    private static boolean testJoyBlock(World world, BlockPos origin, EntityPlayer player, List<String> log) {
        // 放在祭坛外侧的空地上，避免和结构互相干扰
        BlockPos joyPos = origin.add(6, 0, -4);
        world.setBlockState(joyPos, com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.BOOKSHELF
                .getDefaultState(), 3);

        com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid maid =
                com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid.createTamed(world, player);
        maid.setPosition(joyPos.getX() + 0.5D, joyPos.getY(), joyPos.getZ() + 0.5D);
        world.spawnEntity(maid);

        int before = maid.getFavorability();
        boolean handled = com.github.tartaricacid.touhoulittlemaid.entity.JoySeating.trySit(maid);
        boolean sitting = maid.getRidingEntity() instanceof com.github.tartaricacid.touhoulittlemaid.entity.EntitySit;

        int after = before;
        if (sitting) {
            com.github.tartaricacid.touhoulittlemaid.entity.EntitySit sit =
                    (com.github.tartaricacid.touhoulittlemaid.entity.EntitySit) maid.getRidingEntity();
            // ticksExisted 从 0 开始，前两次 update 就跨过 %20 == 0 的结算点
            sit.onUpdate();
            sit.onUpdate();
            after = maid.getFavorability();
        }

        boolean ok = handled && sitting && after == before + 2;
        log.add((ok ? "PASS" : "FAIL") + String.format(
                " 娱乐方块：坐下=%s 好感度 %d→%d（期望 +2）", sitting, before, after));

        // r48：先离开书架坐垫并清掉书架，再把女仆移到床边；
        // 此前女仆仍骑着上一个 EntitySit 且 JoySeating 的 20 tick 缓存仍指向书架，
        // 床测试实际拿到的是旧座位（好感度恒不涨）。
        maid.dismountRidingEntity();
        if (maid.getRidingEntity() != null) {
            maid.getRidingEntity().setDead();
        }
        world.setBlockToAir(joyPos);
        // 床属于睡眠日程（BlockMaidBed 被 JoySeating 排除在普通座位之外），
        // 必须走 MaidSleeping.trySleep —— 单独验一次，防止 type 名写错。
        BlockPos bedPos = origin.add(6, 0, -2);
        world.setBlockState(bedPos, com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks
                .byId("pink_maid_bed").getDefaultState(), 3);
        maid.setPosition(bedPos.getX() + 0.5D, bedPos.getY(), bedPos.getZ() + 0.5D);
        com.github.tartaricacid.touhoulittlemaid.entity.JoySeating.forgetCache(maid);
        int bedBefore = maid.getFavorability();
        boolean bedHandled = com.github.tartaricacid.touhoulittlemaid.entity.MaidSleeping.trySleep(maid);
        boolean bedSitting = maid.getRidingEntity() instanceof com.github.tartaricacid.touhoulittlemaid.entity.EntitySit;
        int bedAfter = maid.getFavorability();
        boolean bedOk = bedHandled && bedSitting && bedAfter == bedBefore + 2;
        log.add((bedOk ? "PASS" : "FAIL") + String.format(
                " 女仆床：坐下=%s 好感度 %d→%d（期望 +2）", bedSitting, bedBefore, bedAfter));
        ok &= bedOk;

        // 方块与物品的注册面
        int blocks = com.github.tartaricacid.touhoulittlemaid.registry.MaidRegistries.registeredBlockCount();
        boolean blockOk = blocks == com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.ALL.size();
        log.add((blockOk ? "PASS" : "FAIL") + " 方块注册 " + blocks + " / "
                + com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.ALL.size());
        ok &= blockOk;

        // 方块物品的翻译键必须是 tile.*（ItemBlock 走 Block#getLocalizedName）
        String bedKey = com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.PINK_MAID_BED_ITEM
                .getTranslationKey();
        boolean bedKeyOk = "tile.touhou_little_maid.pink_maid_bed".equals(bedKey);
        log.add((bedKeyOk ? "PASS" : "FAIL") + " 方块物品翻译键 = " + bedKey);
        ok &= bedKeyOk;

        // 清理：女仆、坐垫、两个方块
        maid.dismountRidingEntity();
        if (maid.getRidingEntity() != null) {
            maid.getRidingEntity().setDead();
        }
        maid.setDead();
        world.setBlockToAir(joyPos);
        world.setBlockToAir(bedPos);
        return ok;
    }

    /**
     * 逐条配方反凑材料并匹配。样例取自 OreDictionary 的第一个条目，
     * 因此同时验证了「材料映射表」和「匹配算法」两件事。
     */
    private static boolean testAllRecipes(List<String> log) {
        int ok = 0;
        List<String> failures = new ArrayList<>();
        for (AltarRecipes.Entry entry : AltarRecipes.ALL) {
            ItemStack[] slots = new ItemStack[TileEntityMaidAltar.SLOTS];
            java.util.Arrays.fill(slots, ItemStack.EMPTY);
            boolean buildable = true;
            for (int i = 0; i < entry.ingredients().size() && i < slots.length; i++) {
                ItemStack sample = sampleOf(entry.ingredients().get(i));
                if (sample.isEmpty()) {
                    buildable = false;
                    failures.add(entry.id() + ":材料[" + i + "] " + entry.ingredients().get(i).label()
                            + " 取不到样例");
                    break;
                }
                slots[i] = sample;
            }
            if (!buildable) {
                continue;
            }
            AltarRecipes.Entry hit = AltarCrafting.match(slots);
            if (hit != null && hit.id().equals(entry.id())) {
                ok++;
            } else {
                failures.add(entry.id() + " -> " + (hit == null ? "无匹配" : hit.id()));
            }
        }
        boolean pass = failures.isEmpty();
        log.add((pass ? "PASS" : "FAIL") + " 配方自检 " + ok + "/" + AltarRecipes.ALL.size() + " 条可匹配"
                + (pass ? "" : "，失败：" + String.join(", ", failures)));
        if (!pass) {
            // 把候选的 OreDictionary 名打出来，直接看出「正确的名字该写什么」
            for (String probe : new String[]{"carpet", "glassPane", "listAllfishraw", "listAllfishcooked",
                    "plankWood", "stickWood", "ingotIron"}) {
                log.add("    getOres(" + probe + ").size = "
                        + net.minecraftforge.oredict.OreDictionary.getOres(probe).size());
            }
        }
        return pass;
    }

    private static ItemStack sampleOf(AltarRecipes.Ing ing) {
        for (String ore : ing.ores()) {
            net.minecraft.util.NonNullList<ItemStack> ores = net.minecraftforge.oredict.OreDictionary.getOres(ore);
            // 1.12.2 的 ore 条目里可能夹着空栈（registerOre 传了 EMPTY），
            // 直接取 get(0) 会拿到空栈，看起来像「材料凑不出样例」
            for (ItemStack candidate : ores) {
                if (candidate.isEmpty()) {
                    continue;
                }
                ItemStack first = candidate.copy();
                first.setCount(1);
                return first;
            }
        }
        // ore 条目为空时用具体物品兜底（1.12.2 的 carpet / glassPane / listAllfish* 就是这种）
        for (ItemStack fallback : ing.fallbacks()) {
            if (!fallback.isEmpty()) {
                ItemStack one = fallback.copy();
                one.setCount(1);
                return one;
            }
        }
        return ItemStack.EMPTY;
    }

    private static TileEntityMaidAltar buildAltar(World world, BlockPos click, EntityPlayer player) {
        if (!MaidAltarBuilder.tryBuild(world, click, player)) {
            return null;
        }
        // tryBuild 成功后核心方块必然存在于某个位置，这里按结构公式找回来
        // （核心 = 结构原点 + (3,4,3)，原点由点击点与朝向推出）
        MaidAltarStructure.Layout layout = MaidAltarStructure.of(TEST_FACING);
        BlockPos origin = new BlockPos(
                layout.originX(click.getX()), layout.originY(click.getY()), layout.originZ(click.getZ()));
        BlockPos core = origin.add(
                MaidAltarStructure.CENTRE_DX, MaidAltarStructure.CORE_DY, MaidAltarStructure.CENTRE_DZ);
        net.minecraft.tileentity.TileEntity te = world.getTileEntity(core);
        return te instanceof TileEntityMaidAltar altar ? altar : null;
    }

    private static EntityItem findProduct(World world, BlockPos origin) {
        for (Entity entity : world.loadedEntityList) {
            if (!(entity instanceof EntityItem item)) {
                continue;
            }
            if (item.getItem().getItem() == com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.HAKUREI_GOHEI
                    && item.getPosition().distanceSq(origin) < 256.0D) {
                return item;
            }
        }
        return null;
    }

    /** r48：2 件短配方也能合成，产物落在世界并被回收。 */
    private static boolean testShortRecipe(World world, TileEntityMaidAltar altar, BlockPos origin,
                                           EntityPlayer player, List<String> log) {
        // 清理可能残留的槽
        for (int i = 0; i < TileEntityMaidAltar.SLOTS; i++) {
            altar.setItem(i, ItemStack.EMPTY);
        }
        float beforePower = MaidPower.get(player);
        BlockPos[] tops = altar.topPositions();
        // black_maid_bed = 黑色羊毛(wool:15) + 任意木板(planks:32767)
        ItemStack[] mats = {
                new ItemStack(Blocks.WOOL, 1, 15),
                new ItemStack(Blocks.PLANKS, 1, 32767)
        };
        for (int i = 0; i < mats.length; i++) {
            player.setHeldItem(EnumHand.MAIN_HAND, mats[i].copy());
            PlayerInteractEvent.RightClickBlock event = new PlayerInteractEvent.RightClickBlock(
                    player, EnumHand.MAIN_HAND, tops[i], EnumFacing.UP, new Vec3d(0.5D, 1.0D, 0.5D));
            MinecraftForge.EVENT_BUS.post(event);
        }
        EntityItem bed = null;
        for (Entity entity : world.loadedEntityList) {
            if (entity instanceof EntityItem item
                    && item.getItem().getItem() == com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.BLACK_MAID_BED_ITEM
                    && item.getPosition().distanceSq(origin) < 256.0D) {
                bed = item;
                break;
            }
        }
        if (bed != null) bed.setDead();
        boolean ok = bed != null
                && altar.itemCount() == 0
                && Math.abs(MaidPower.get(player) - (beforePower - 0.2F)) < 0.001F;
        log.add((ok ? "PASS" : "FAIL") + " 2 件短配方（black_maid_bed）合成"
                + (bed != null ? "" : "，未找到产物 black_maid_bed"));
        return ok;
    }

    /** r48：空胶片 reborn_maid 必须被拒绝：不扣 P 点、不清材料、不产新女仆。 */
    private static boolean testEmptyFilmRejected(World world, TileEntityMaidAltar altar, BlockPos origin,
                                                 EntityPlayer player, List<String> log) {
        for (int i = 0; i < TileEntityMaidAltar.SLOTS; i++) {
            altar.setItem(i, ItemStack.EMPTY);
        }
        // 确保 P 点足够
        MaidPower.set(player, 1.0F);
        ItemStack[] mats = {
                new ItemStack(com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.FILM),
                new ItemStack(Items.DYE, 1, 4),
                new ItemStack(Items.GOLD_INGOT),
                new ItemStack(Items.REDSTONE),
                new ItemStack(Items.IRON_INGOT),
                new ItemStack(Items.COAL, 1, 0)
        };
        BlockPos[] tops = altar.topPositions();
        int maidsBefore = countMaids(world, origin);
        for (int i = 0; i < mats.length; i++) {
            player.setHeldItem(EnumHand.MAIN_HAND, mats[i].copy());
            PlayerInteractEvent.RightClickBlock event = new PlayerInteractEvent.RightClickBlock(
                    player, EnumHand.MAIN_HAND, tops[i], EnumFacing.UP, new Vec3d(0.5D, 1.0D, 0.5D));
            MinecraftForge.EVENT_BUS.post(event);
        }
        int maidsAfter = countMaids(world, origin);
        boolean ok = Math.abs(MaidPower.get(player) - 1.0F) < 0.001F
                && altar.itemCount() == mats.length
                && maidsAfter == maidsBefore;
        log.add((ok ? "PASS" : "FAIL") + String.format(
                " 空胶片被拒绝：P 点=%.2f 槽位=%d 女仆 %d→%d",
                MaidPower.get(player), altar.itemCount(), maidsBefore, maidsAfter));
        return ok;
    }

    private static int countMaids(World world, BlockPos origin) {
        int n = 0;
        for (Entity entity : world.loadedEntityList) {
            if (entity instanceof com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid
                    && entity.getPosition().distanceSq(origin) < 1024.0D) {
                n++;
            }
        }
        return n;
    }

    /** r48：非玩家破坏结构（直接改方块）后周期校验自动散架并退料。 */
    private static boolean testPeriodicValidationTeardown(World world, BlockPos origin, List<String> log) {
        TileEntityMaidAltar current = findAltarAt(world, origin);
        if (current == null) {
            log.add("FAIL 周期校验：找不到祭坛核心");
            return false;
        }
        // 放一件材料并破坏一块结构方块（setBlockState 不会触发 BreakEvent）
        current.setItem(0, new ItemStack(Items.STICK));
        MaidAltarStructure.Layout layout = MaidAltarStructure.of(current.getHorizontalIndex());
        BlockPos broken = null;
        for (MaidAltarStructure.Cell cell : layout.cells()) {
            BlockPos pos = origin.add(cell.x(), cell.y(), cell.z());
            if (!world.isAirBlock(pos)) {
                broken = pos;
                break;
            }
        }
        if (broken == null) {
            log.add("FAIL 周期校验：结构没有可破坏方块");
            return false;
        }
        world.setBlockToAir(broken);
        // 直接调用 TE.update() 20 次触发节流校验（无需等世界 tick）
        boolean scheduled = false;
        for (int i = 0; i < 25 && !scheduled; i++) {
            current.update();
            scheduled = current.getWorld().getBlockState(current.getPos()).getBlock()
                    != com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.ALTAR;
            // 调度到主线程：假玩家/服务端上下文里 addScheduledTask 可能同步执行
        }
        boolean gone = world.getBlockState(current.getPos()).getBlock()
                != com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.ALTAR;
        boolean restored = MaidAltarBuilder.matches(world, current.getOrigin(), layout);
        log.add((gone && restored ? "PASS" : "FAIL") + " 非玩家破坏结构 → 自动散架并还原原方块");
        return gone;
    }

    private static TileEntityMaidAltar findAltarAt(World world, BlockPos origin) {
        BlockPos core = origin.add(
                MaidAltarStructure.CENTRE_DX, MaidAltarStructure.CORE_DY, MaidAltarStructure.CENTRE_DZ);
        net.minecraft.tileentity.TileEntity te = world.getTileEntity(core);
        return te instanceof TileEntityMaidAltar altar ? altar : null;
    }

    // ------------------------------------------------------------------
    // 世界操作
    // ------------------------------------------------------------------

    /**
     * 从基准点向上/下找一个 8×6×8 全空的位置。
     *
     * <p>只检查「全空」而不是「地面平整」：自检要的是能摆下结构，
     * 至于结构 3 格柱底下面是什么并不影响判定。
     */
    private static BlockPos findFlatSpot(World world, BlockPos base) {
        for (int dy = 8; dy >= -8; dy--) {
            BlockPos origin = base.add(-3, dy, -7);
            if (!areaClear(world, origin)) {
                continue;
            }
            // 底面必须整片有实体方块托着，否则会建在虚空里（超平坦 y&lt;0 全是空气）
            boolean grounded = true;
            for (int x = 0; x < 8 && grounded; x++) {
                for (int z = 0; z < 8; z++) {
                    if (world.isAirBlock(origin.add(x, -1, z))) {
                        grounded = false;
                        break;
                    }
                }
            }
            if (grounded) {
                return origin;
            }
        }
        return null;
    }

    private static boolean areaClear(World world, BlockPos origin) {
        for (int x = 0; x < 8; x++) {
            for (int y = 0; y < 6; y++) {
                for (int z = 0; z < 8; z++) {
                    if (!world.isAirBlock(origin.add(x, y, z))) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static void maidStructure(World world, BlockPos origin) {
        MaidAltarStructure.Layout layout = MaidAltarStructure.of(TEST_FACING);
        for (MaidAltarStructure.Cell cell : layout.cells()) {
            BlockPos pos = origin.add(cell.x(), cell.y(), cell.z());
            switch (cell.kind()) {
                case PILLAR -> world.setBlockState(pos, Blocks.LOG.getDefaultState(), 2);
                case TORII -> world.setBlockState(pos,
                        Blocks.WOOL.getDefaultState().withProperty(BlockColored.COLOR, EnumDyeColor.RED), 2);
            }
        }
    }

    private static void dumpStructure(World world, BlockPos origin, ICommandSender sender) {
        MaidAltarStructure.Layout layout = MaidAltarStructure.of(TEST_FACING);
        int shown = 0;
        for (MaidAltarStructure.Cell cell : layout.cells()) {
            BlockPos pos = origin.add(cell.x(), cell.y(), cell.z());
            String actual = world.getBlockState(pos).getBlock().getRegistryName() + "";
            String expect = cell.kind().name();
            if (shown++ < 12) {
                msg(sender, "    (" + cell.x() + "," + cell.y() + "," + cell.z() + ") 期望 "
                        + expect + "，实际 " + actual);
            }
        }
    }

    private static void cleanup(World world, BlockPos origin, ICommandSender sender) {
        if (origin == null) {
            return;
        }
        MaidAltarStructure.Layout layout = MaidAltarStructure.of(TEST_FACING);
        for (MaidAltarStructure.Cell cell : layout.cells()) {
            BlockPos pos = origin.add(cell.x(), cell.y(), cell.z());
            if (!world.isAirBlock(pos)) {
                world.setBlockToAir(pos);
            }
        }
        // 核心方块也清掉（正常流程已 teardown，这里兜底）
        for (int dy = 0; dy <= 6; dy++) {
            BlockPos pos = origin.add(MaidAltarStructure.CENTRE_DX, dy, MaidAltarStructure.CENTRE_DZ);
            if (world.getBlockState(pos).getBlock() == MaidBlocks.ALTAR) {
                world.setBlockToAir(pos);
            }
        }
        msg(sender, "[TLM][test] 已清理测试区域");
    }

    private static void msg(ICommandSender sender, String text) {
        sender.sendMessage(new TextComponentString(text));
    }

    /** 供 {@code CommandMaidSkin} 判断是否要拦截：这两个子命令由本类处理。 */
    public static boolean owns(String sub) {
        return "altar".equalsIgnoreCase(sub) || "power".equalsIgnoreCase(sub);
    }
}
