package com.github.tartaricacid.touhoulittlemaid.client;

import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.ScreenShotHelper;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 手册视觉取证探针（仅 TLM_BOOK_SHOT=1 注册，纯反射，零 Patchouli 编译依赖）。 */
public final class BookShotProbe {

    private static final Logger LOG = LogManager.getLogger("TLM-BookShot");
    private static final String P = "[TLM/book-shot] ";

    private static final class Target {
        final String entry;
        final int spread;
        final String anchor;
        final String name;
        Target(String entry, int spread, String anchor, String name) {
            this.entry = entry; this.spread = spread; this.anchor = anchor; this.name = name;
        }
    }

    private final List<Target> targets = new ArrayList<>();
    private int idx;
    private int phase;
    private int ticks;
    private Object book;
    private Class<?> guiCls;

    public static void installIfRequested() {
        if (!"1".equals(System.getenv("TLM_BOOK_SHOT"))) return;
        MinecraftForge.EVENT_BUS.register(new BookShotProbe());
        LOG.info(P + "enabled (TLM_BOOK_SHOT=1)");
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) return;
        try {
            if (phase == 0) {
                if (mc.world == null || mc.player == null) {
                    if (mc.currentScreen instanceof net.minecraft.client.gui.GuiMainMenu && ticks++ > 10) {
                        mc.launchIntegratedServer("New World", "New World",
                                new net.minecraft.world.WorldSettings(0L, net.minecraft.world.GameType.CREATIVE, false, false, net.minecraft.world.WorldType.FLAT));
                        ticks = 0;
                    }
                    return;
                }
                if (++ticks < 30) return;
                if (!prepare(mc)) {
                    if (ticks > 120) {
                        LOG.error(P + "book not ready, abort");
                        mc.shutdown();
                    }
                    ticks = 20;
                    return;
                }
                prepareTargets();
                openTarget(mc, 0);
                phase = 1;
                ticks = 0;
                return;
            }
            if (phase == 1) {
                if (mc.gameSettings.hideGUI) mc.gameSettings.hideGUI = true;
                if (++ticks < 15) return;
                try {
                    ScreenShotHelper.saveScreenshot(mc.gameDir, targets.get(idx).name + ".png",
                            mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
                    LOG.info(P + "SHOT {}", targets.get(idx).name);
                } catch (Throwable t) {
                    LOG.warn(P + "shot failed", t);
                }
                nextTarget(mc);
            }
        } catch (Throwable t) {
            LOG.error(P + "probe tick error idx=" + idx, t);
            try { mc.displayGuiScreen(null); } catch (Throwable ignored) {}
            nextTarget(mc);
        }
    }

    private static Field findField(Class<?> cls, String name) {
        for (Class<?> c = cls; c != null; c = c.getSuperclass()) {
            try { return c.getDeclaredField(name); } catch (NoSuchFieldException ignored) {}
        }
        return null;
    }

    private void nextTarget(Minecraft mc) {
        mc.displayGuiScreen(null);
        idx++;
        ticks = 0;
        if (idx >= targets.size()) {
            LOG.info(P + "RESULT=DONE targets={}", targets.size());
            mc.shutdown();
            return;
        }
        try {
            openTarget(mc, idx);
        } catch (Throwable t) {
            LOG.error(P + "open failed idx=" + idx, t);
            mc.displayGuiScreen(null);
            ticks = 12; // skip to next quickly after 3 ticks of blank render
            // keep phase 1 so next tick path shoots nothing? 直接递归推进下一个可用目标
            int guard = 0;
            while (idx < targets.size()) {
                idx++;
                if (idx >= targets.size()) break;
                try { openTarget(mc, idx); ticks = 0; break; }
                catch (Throwable ex) { LOG.error(P + "open failed idx=" + idx, ex); }
                if (++guard > 10) break;
            }
            if (idx >= targets.size()) {
                LOG.info(P + "RESULT=DONE targets={}", targets.size());
                mc.shutdown();
            }
        }
    }

    @SuppressWarnings("unchecked")
    private boolean prepare(Minecraft mc) throws Exception {
        try {
            net.minecraft.client.resources.LanguageManager lm = mc.getLanguageManager();
            net.minecraft.client.resources.Language langObj =
                    new net.minecraft.client.resources.Language("zh_CN", "CN", "zh_CN", false);
            Field mf = lm.getClass().getDeclaredField("languageMap");
            mf.setAccessible(true);
            ((Map<String, Object>) mf.get(lm)).put("zh_CN", langObj);
            ((Map<String, Object>) mf.get(lm)).put("zh_cn", langObj);
            Field cf = lm.getClass().getDeclaredField("currentLanguage");
            cf.setAccessible(true);
            cf.set(lm, "zh_CN");
            mc.gameSettings.language = "zh_CN";
            mc.gameSettings.pauseOnLostFocus = false;
        } catch (Throwable t) {
            LOG.warn(P + "set lang warn", t);
        }

        Class<?> brCls = Class.forName("vazkii.patchouli.common.book.BookRegistry");
        Object br = brCls.getField("INSTANCE").get(null);
        Map<Object, Object> books = (Map<Object, Object>) brCls.getField("books").get(br);
        book = books.get(new ResourceLocation("touhou_little_maid:memorizable_gensokyo"));
        if (book == null) return false;

        // 切换 Patchouli currentLang 为 zh_cn 并重载手册内容，让截图走中文目录
        Class<?> crCls = Class.forName("vazkii.patchouli.client.book.ClientBookRegistry");
        Object cr = crCls.getField("INSTANCE").get(null);
        Field clField = crCls.getField("currentLang");
        clField.set(cr, "zh_cn");

        Object contents = book.getClass().getField("contents").get(book);
        Method reload = contents.getClass().getMethod("reload", boolean.class);
        reload.invoke(contents, true);
        Method errM = contents.getClass().getMethod("isErrored");
        Method exM = contents.getClass().getMethod("getException");
        Map<?, ?> entries = (Map<?, ?>) contents.getClass().getField("entries").get(contents);
        Map<?, ?> tmpls = (Map<?, ?>) contents.getClass().getField("templates").get(contents);
        Object rm = contents.getClass().getField("recipeMappings").get(contents);
        book.getClass().getField("useBlockyFont").setBoolean(book, false);
        LOG.info(P + "after zh_cn reload: isErrored={} ex={} entries={} templates={} recipeMappings={}",
                errM.invoke(contents), exM.invoke(contents), entries.size(), tmpls.size(),
                rm instanceof Map ? ((Map<?, ?>) rm).size() : rm);
        guiCls = Class.forName("vazkii.patchouli.client.book.gui.GuiBookEntry");
        return true;
    }

    private void prepareTargets() {
        targets.add(new Target("touhou_little_maid:overview/multiblocks_altar", 0, null, "r50-01-multiblock"));
        targets.add(new Target("touhou_little_maid:overview/altar_recipes", 0, null, "r50-02-index"));
        targets.add(new Target("touhou_little_maid:overview/altar_recipes", -1, "black_maid_bed", "r50-03-bed-recipe"));
        targets.add(new Target("touhou_little_maid:overview/altar_recipes", -1, "drown_protect_bauble", "r50-04-fish-recipe"));
        targets.add(new Target("touhou_little_maid:maid/maid_bauble", -1, "__FIRST_TEMPLATE__", "r50-05-bauble-recipes"));
        targets.add(new Target("touhou_little_maid:overview/altar_recipes", -1, "spawn_box", "r50-06-spawn-box"));
        targets.add(new Target("touhou_little_maid:overview/multiblocks_altar", -1, "__FIRST_TEMPLATE__", "r50-07-multiblock-recipes"));
    }

    @SuppressWarnings("unchecked")
    private void openTarget(Minecraft mc, int i) throws Exception {
        Target t = targets.get(i);
        Field cField = book.getClass().getField("contents");
        Object contents = cField.get(book);
        Map<Object, Object> entries = (Map<Object, Object>) contents.getClass().getField("entries").get(contents);
        Object entry = entries.get(new ResourceLocation(t.entry));
        if (entry == null) throw new IllegalStateException("entry missing: " + t.entry);
        Method getPages = entry.getClass().getMethod("getPages");
        List<?> pages = (List<?>) getPages.invoke(entry);
        int spread = t.spread;
        if (t.anchor != null) {
            if ("__FIRST_TEMPLATE__".equals(t.anchor)) {
                int found = -1;
                for (int k = 0; k < pages.size(); k++) {
                    Object p = pages.get(k);
                    Field tf = findField(p.getClass(), "type");
                    if (tf == null) continue;
                    tf.setAccessible(true);
                    if ("altar_recipe".equals(tf.get(p))) { found = k; break; }
                }
                LOG.info(P + "{} first altar_recipe page index={} pageCount={}", t.entry, found, pages.size());
                spread = found >= 0 ? found / 2 : 0;
            } else {
                Method ga = entry.getClass().getMethod("getPageFromAnchor", String.class);
                int p = (int) ga.invoke(entry, t.anchor);
                LOG.info(P + "anchor '{}' pageFromAnchor={} (pageCount={})", t.anchor, p, pages.size());
                spread = p < 0 ? 0 : p / 2;
            }
        }
        Object gui = guiCls.getConstructor(book.getClass(), entry.getClass(), int.class)
                .newInstance(book, entry, spread);
        mc.displayGuiScreen((net.minecraft.client.gui.GuiScreen) gui);
        LOG.info(P + "open {} spread={} pages={}", t.name, spread, pages.size());
    }
}
