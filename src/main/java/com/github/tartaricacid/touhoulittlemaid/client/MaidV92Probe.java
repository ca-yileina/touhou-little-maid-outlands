package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiHandler;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiOpener;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiTab;
import com.github.tartaricacid.touhoulittlemaid.inventory.MaidEquipmentInventory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.List;

/**
 * <b>v92 数据损坏复现探针（仅诊断用，TLM_V92_PROBE=1 才注册）</b>。
 *
 * <p>用户反馈「打开女仆界面依旧会导致有些物品消失」。历史上 #24 / #38 修过类似
 * 症状但没根治，所以这一轮不再靠推理，而是往<b>玩家背包 36 格 + 女仆背包/装备/
 * 饰品</b>塞满带唯一 NBT 名字的标记物品，然后在每个 GUI 动作前后逐格对比：
 * 服务端玩家背包、客户端玩家背包、两端容器槽数、女仆背包/装备/饰品。
 *
 * <p>核心取证点（1.12.2 容器硬契约）：服务端 {@code openGui} 下发
 * {@code SPacketWindowItems}，客户端 {@code Container.setAll(list)} 会按
 * <b>服务端清单长度</b>逐槽 {@code getSlot(i).putStack(...)}，而 {@code putStack}
 * 直接写回 {@code InventoryPlayer.setInventorySlotContents} —— 也就是玩家的真实背包。
 * 因此只要「服务端容器槽数 ≠ 客户端容器槽数」，玩家背包就会被女仆背包的数据
 * 错位覆盖，视觉上就是「有些物品消失」。槽数由 {@code maidInventory.getSizeInventory()}
 * 决定，而它随 {@code backpackLevel} 变化；若该等级没同步到客户端，两端必然不等。
 *
 * <p>本探针分两个场景：A 默认背包（6 格）、B 大背包（36 格），各跑一轮
 * 「打开主界面 → 切页签 → 回主界面 → 关界面」，逐步取证。
 */
public final class MaidV92Probe {

    private static final Logger LOG = LogManager.getLogger("TLM-v92");
    private static final String PREFIX = "[TLM/v92] ";

    /** 每格塞一种物品，count=i+1，NBT 名 P{i}，任何错位/覆盖都能被检测到。 */
    private static final Item[] MARKERS = {
            Items.DIAMOND, Items.IRON_INGOT, Items.GOLD_INGOT, Items.COAL,
            Items.REDSTONE, Items.FEATHER, Items.FLINT, Items.STICK,
            Items.STRING, Items.LEATHER, Items.DYE, Items.DIAMOND_SWORD,
    };

    private int step;
    private int tick;
    private EntityPlayerMP serverPlayer;
    private World world;
    private EntityMaid maid;

    /** 基线快照（服务端玩家背包 36 格）。 */
    private List<String> baseServerPlayer;
    private List<String> baseClientPlayer;
    private List<String> baseServerMaidBag;
    private List<String> baseServerMaidEquip;
    private List<String> baseServerMaidBauble;

    private final List<String> lines = new ArrayList<>();
    private int passed;
    private int failed;

    private MaidV92Probe() { }

    public static void installIfRequested() {
        if (!"1".equals(System.getenv("TLM_V92_PROBE"))) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null) mc.gameSettings.pauseOnLostFocus = false;
        MinecraftForge.EVENT_BUS.register(new MaidV92Probe());
        LOG.info(PREFIX + "enabled (TLM_V92_PROBE=1)");
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) return;
        this.tick++;
        try {
            run(mc);
        } catch (Throwable t) {
            LOG.error(PREFIX + "step {} 抛异常，终止", step, t);
            mc.shutdown();
        }
    }

    private void next() { this.step++; this.tick = 0; }

    private void check(String name, boolean ok, String detail) {
        lines.add((ok ? "PASS " : "FAIL ") + name + " | " + detail);
        if (ok) passed++; else failed++;
        LOG.info(PREFIX + "{} {} | {}", ok ? "PASS" : "FAIL", name, detail);
    }

    // ------------------------------------------------------------------
    // 快照工具
    // ------------------------------------------------------------------

    /** 玩家背包 36 格快照（mainInventory：0..8 快捷栏，9..35 主背包）。 */
    private static List<String> snapPlayer(InventoryPlayer inv) {
        List<String> out = new ArrayList<>(36);
        if (inv == null) return out;
        for (int i = 0; i < 36; i++) {
            ItemStack s = inv.getStackInSlot(i);
            out.add(brief(s));
        }
        return out;
    }

    /** 女仆背包 / 装备 / 饰品快照。 */
    private static List<String> snapInv(net.minecraft.inventory.IInventory inv) {
        List<String> out = new ArrayList<>();
        if (inv == null) return out;
        for (int i = 0; i < inv.getSizeInventory(); i++) out.add(brief(inv.getStackInSlot(i)));
        return out;
    }

    private static String brief(ItemStack s) {
        if (s == null || s.isEmpty()) return "_";
        String name = "";
        if (s.hasTagCompound() && s.getTagCompound().hasKey("TLMProbe")) {
            name = s.getTagCompound().getString("TLMProbe");
        }
        String item = s.getItem().getRegistryName() == null
                ? "?" : s.getItem().getRegistryName().getPath();
        return item + "x" + s.getCount() + (name.isEmpty() ? "" : "#" + name);
    }

    /** 逐格列出与基线不同的格子，形如 "12:DIAMONx13#P12 -> _"。 */
    private static String diff(List<String> base, List<String> now) {
        if (base == null || now == null) return "基线/当前为空";
        List<String> d = new ArrayList<>();
        int n = Math.min(base.size(), now.size());
        for (int i = 0; i < n; i++) {
            if (!base.get(i).equals(now.get(i))) d.add(i + ":" + base.get(i) + " -> " + now.get(i));
        }
        if (base.size() != now.size()) d.add("SIZE " + base.size() + " -> " + now.size());
        return d.isEmpty() ? "无变化" : String.join(" , ", d);
    }

    private static int lost(List<String> base, List<String> now) {
        if (base == null || now == null) return 0;
        int c = 0;
        for (int i = 0; i < Math.min(base.size(), now.size()); i++) {
            if (!base.get(i).equals("_") && now.get(i).equals("_")) c++;
        }
        return c;
    }

    /** 塞满标记物品；返回自身便于链式。 */
    private static void fillPlayer(InventoryPlayer inv, String tag) {
        if (inv == null) return;
        for (int i = 0; i < 36; i++) {
            ItemStack s = new ItemStack(MARKERS[i % MARKERS.length], (i % 8) + 1);
            NBTTagCompound nbt = new NBTTagCompound();
            nbt.setTag("TLMProbe", new NBTTagString(tag + i));
            s.setTagCompound(nbt);
            inv.setInventorySlotContents(i, s);
        }
    }

    private EntityMaid clientMaid(Minecraft mc) {
        if (mc.world == null || maid == null) return null;
        net.minecraft.entity.Entity e = mc.world.getEntityByID(maid.getEntityId());
        return e instanceof EntityMaid m ? m : null;
    }

    /** 服务端容器槽数 / 客户端容器槽数，用于验证根因。 */
    private int serverContainerSlots() {
        return serverPlayer == null || serverPlayer.openContainer == null
                ? -1 : serverPlayer.openContainer.inventorySlots.size();
    }

    private int clientContainerSlots(Minecraft mc) {
        return mc.player == null || mc.player.openContainer == null
                ? -1 : mc.player.openContainer.inventorySlots.size();
    }

    private int serverMaidBagSize() {
        return maid == null ? -1 : maid.getMaidInventory().getSizeInventory();
    }

    private int clientMaidBagSize(Minecraft mc) {
        EntityMaid cm = clientMaid(mc);
        return cm == null ? -1 : cm.getMaidInventory().getSizeInventory();
    }

    /** 记录一次完整基线。 */
    private void captureBaseline(Minecraft mc) {
        baseServerPlayer = snapPlayer(serverPlayer == null ? null : serverPlayer.inventory);
        baseClientPlayer = snapPlayer(mc.player == null ? null : mc.player.inventory);
        baseServerMaidBag = snapInv(maid == null ? null : maid.getMaidInventory());
        baseServerMaidEquip = snapInv(maid == null ? null : maid.getMaidEquipment());
        baseServerMaidBauble = snapInv(maid == null ? null : maid.getMaidBauble());
    }

    /** 在指定步骤对比并打印取证；label 用于日志区分。 */
    private void report(Minecraft mc, String label) {
        List<String> sPlayer = snapPlayer(serverPlayer == null ? null : serverPlayer.inventory);
        List<String> cPlayer = snapPlayer(mc.player == null ? null : mc.player.inventory);
        List<String> sMaid = snapInv(maid == null ? null : maid.getMaidInventory());
        List<String> sEquip = snapInv(maid == null ? null : maid.getMaidEquipment());
        List<String> sBauble = snapInv(maid == null ? null : maid.getMaidBauble());
        int sSlots = serverContainerSlots();
        int cSlots = clientContainerSlots(mc);
        LOG.info(PREFIX + "---- {} ----", label);
        LOG.info(PREFIX + "  容器槽数 服务端={} 客户端={} | 女仆背包容量 服务端={} 客户端={}",
                sSlots, cSlots, serverMaidBagSize(), clientMaidBagSize(mc));
        LOG.info(PREFIX + "  服务端玩家背包变化: {}", diff(baseServerPlayer, sPlayer));
        LOG.info(PREFIX + "  客户端玩家背包变化: {}", diff(baseClientPlayer, cPlayer));
        LOG.info(PREFIX + "  女仆背包变化: {}", diff(baseServerMaidBag, sMaid));
        LOG.info(PREFIX + "  女仆装备变化: {}", diff(baseServerMaidEquip, sEquip));
        LOG.info(PREFIX + "  女仆饰品变化: {}", diff(baseServerMaidBauble, sBauble));
        LOG.info(PREFIX + "  丢失计数 服务端玩家={} 客户端玩家={}",
                lost(baseServerPlayer, sPlayer), lost(baseClientPlayer, cPlayer));
        // 断言：任一动作后玩家背包都不该出现「基线有、现在空」的格子
        int lostS = lost(baseServerPlayer, sPlayer);
        int lostC = lost(baseClientPlayer, cPlayer);
        check(label + " 玩家背包无物品丢失", lostS == 0 && lostC == 0,
                "服务端丢失=" + lostS + " 客户端丢失=" + lostC
                        + " | 槽数 server=" + sSlots + " client=" + cSlots);
        check(label + " 两端容器槽数一致", sSlots == cSlots,
                "server=" + sSlots + " client=" + cSlots
                        + " 女仆背包 server=" + serverMaidBagSize() + " client=" + clientMaidBagSize(mc));
    }

    // ------------------------------------------------------------------
    // 主流程
    // ------------------------------------------------------------------

    private void run(Minecraft mc) {
        switch (step) {
            case 0 -> {
                if (mc.currentScreen instanceof GuiMainMenu) {
                    next();
                    mc.addScheduledTask(() -> mc.launchIntegratedServer("New World", "New World", null));
                }
            }
            case 1 -> {
                if (mc.world != null && mc.player != null) {
                    if (mc.currentScreen != null) {
                        mc.displayGuiScreen(null);
                        this.tick = 0;
                        return;
                    }
                    if (tick > 60) {
                        MinecraftServer srv = mc.getIntegratedServer();
                        serverPlayer = srv == null ? null
                                : srv.getPlayerList().getPlayerByUUID(mc.player.getUniqueID());
                        world = serverPlayer == null ? null : serverPlayer.getServerWorld();
                        if (serverPlayer == null || world == null) {
                            LOG.error(PREFIX + "拿不到服务端玩家/世界，终止");
                            mc.shutdown();
                            return;
                        }
                        world.setWorldTime(6000L);
                        next();
                    }
                }
            }
            case 2 -> { spawnMaid(); next(); }
            case 3 -> {
                // 塞满标记物品：玩家背包 + 女仆背包/装备/饰品
                fillPlayer(serverPlayer.inventory, "SRV");
                fillMaid(maid);
                next();
            }
            case 4 -> {
                // 等背包同步到客户端，然后记基线（场景 A：默认 6 格背包）
                if (tick == 30) {
                    captureBaseline(mc);
                    LOG.info(PREFIX + "基线记录完成 | 服务端玩家背包={} 女仆背包={}",
                            baseServerPlayer.size(), baseServerMaidBag.size());
                    next();
                }
            }
            case 5 -> {
                // 打开主界面（真实服务端 openGui 路径）
                if (tick == 5) {
                    MaidGuiOpener.open(serverPlayer, MaidGuiHandler.GUI_MAID_MAIN, maid);
                }
                if (tick == 45) {
                    shot(mc, "v92-A-open-main");
                    report(mc, "场景A 打开主界面");
                    next();
                }
            }
            case 6 -> {
                // 切到换肤页（detachContainer → 纯 Screen）
                if (tick == 5) MaidScreenFactory.showTab(MaidGuiTab.SKIN);
                if (tick == 35) {
                    // v93：内置皮肤从 27 涨到 234，换肤页的分页/网格必须还正常
                    shot(mc, "v92-A-skin-page");
                    report(mc, "场景A 切换肤页");
                    next();
                }
            }
            case 7 -> {
                // 回主界面（C→S 往返重新 openGui）
                if (tick == 5) MaidScreenFactory.backToMain();
                if (tick == 45) {
                    report(mc, "场景A 回主界面");
                    next();
                }
            }
            case 8 -> {
                // 关界面
                if (tick == 5) MaidScreenFactory.exit();
                if (tick == 35) {
                    report(mc, "场景A 关闭界面");
                    next();
                }
            }
            case 9 -> {
                // 场景 B：给女仆装大背包（36 格），制造两端容量差异
                if (tick == 5) {
                    maid.setBackpackLevel(3);
                    fillPlayer(serverPlayer.inventory, "SRVB");
                    LOG.info(PREFIX + "已给女仆装大背包，服务端容量={} ",
                            maid.getMaidInventory().getSizeInventory());
                }
                if (tick == 40) {
                    captureBaseline(mc);
                    LOG.info(PREFIX + "场景B 基线 | 服务端女仆背包={} 客户端女仆背包={}",
                            serverMaidBagSize(), clientMaidBagSize(mc));
                    next();
                }
            }
            case 10 -> {
                if (tick == 5) MaidGuiOpener.open(serverPlayer, MaidGuiHandler.GUI_MAID_MAIN, maid);
                if (tick == 45) {
                    shot(mc, "v92-B-open-main");
                    report(mc, "场景B 打开主界面(大背包)");
                    next();
                }
            }
            case 11 -> {
                if (tick == 5) MaidScreenFactory.showTab(MaidGuiTab.SKIN);
                if (tick == 35) {
                    report(mc, "场景B 切换肤页");
                    next();
                }
            }
            case 12 -> {
                if (tick == 5) MaidScreenFactory.backToMain();
                if (tick == 45) {
                    report(mc, "场景B 回主界面");
                    next();
                }
            }
            case 13 -> {
                if (tick == 5) MaidScreenFactory.exit();
                if (tick == 35) {
                    report(mc, "场景B 关闭界面");
                    next();
                }
            }
            case 14 -> {
                dump();
                mc.shutdown();
                next();
            }
            default -> { }
        }
    }

    private void spawnMaid() {
        for (net.minecraft.entity.Entity e : new ArrayList<>(world.loadedEntityList)) {
            if (e instanceof EntityMaid old) old.setDead();
        }
        maid = new EntityMaid(world);
        maid.setPosition(serverPlayer.posX, serverPlayer.posY, serverPlayer.posZ + 2.0D);
        maid.rotationYaw = 180.0F;
        world.spawnEntity(maid);
        maid.setOwnerId(serverPlayer.getUniqueID());
        maid.setTamed(true);
        maid.setHealth(maid.getMaxHealth());
        maid.setNoAI(true);
        LOG.info(PREFIX + "MAID id={} 就绪", maid.getEntityId());
    }

    /** 给女仆背包/装备/饰品塞标记物品。装备槽要放能放进去的物品（不做护甲类型限制时随便放）。 */
    private static void fillMaid(EntityMaid m) {
        if (m == null) return;
        net.minecraft.inventory.IInventory bag = m.getMaidInventory();
        for (int i = 0; i < bag.getSizeInventory(); i++) {
            ItemStack s = new ItemStack(MARKERS[i % MARKERS.length], (i % 5) + 1);
            NBTTagCompound nbt = new NBTTagCompound();
            nbt.setTag("TLMProbe", new NBTTagString("BAG" + i));
            s.setTagCompound(nbt);
            bag.setInventorySlotContents(i, s);
        }
        net.minecraft.inventory.IInventory eq = m.getMaidEquipment();
        // 主手/副手槽（4/5）不受护甲类型限制，塞两个可识别物品
        for (int idx : new int[]{MaidEquipmentInventory.SLOT_MAINHAND,
                MaidEquipmentInventory.SLOT_OFFHAND}) {
            ItemStack s = new ItemStack(Items.DIAMOND_SWORD, idx == 4 ? 1 : 2);
            NBTTagCompound nbt = new NBTTagCompound();
            nbt.setTag("TLMProbe", new NBTTagString("EQ" + idx));
            s.setTagCompound(nbt);
            eq.setInventorySlotContents(idx, s);
        }
    }

    private void shot(Minecraft mc, String name) {
        try {
            ScreenShotHelper.saveScreenshot(mc.gameDir,
                    name + "-w" + mc.displayWidth + ".png",
                    mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            LOG.info(PREFIX + "SHOT {}", name);
        } catch (Throwable t) {
            LOG.warn(PREFIX + "截图失败 {}", name, t);
        }
    }

    private void dump() {
        LOG.info(PREFIX + "========== 逐项结果 ==========");
        for (String s : lines) LOG.info(PREFIX + "{}", s);
        LOG.info(PREFIX + "VERDICT passed={} failed={} allOk={}", passed, failed, failed == 0);
    }
}
