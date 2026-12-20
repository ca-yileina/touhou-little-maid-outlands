package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.client.gui.widget.FlatColorButton;
import com.github.tartaricacid.touhoulittlemaid.client.gui.widget.SoundEventRow;
import com.github.tartaricacid.touhoulittlemaid.client.gui.widget.SoundPackCard;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiSession;
import com.github.tartaricacid.touhoulittlemaid.network.MaidSkinNetwork;
import com.github.tartaricacid.touhoulittlemaid.network.MaidSoundPackPacket;
import com.github.tartaricacid.touhoulittlemaid.sound.MaidSoundCatalog;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.resources.I18n;

import java.io.IOException;
import java.util.List;

/**
 * <b>女仆声音包选择页</b> —— v90 按 26.1 {@code MaidSoundPackGui} 逐项复刻。
 *
 * <p>用户反馈「界面点都点不动 / 声音应用不了 / 想改成原项目更直观的 UI」，
 * 三个问题同根：旧实现每次交互都调 {@code MaidScreenFactory.refresh()}，
 * 它会 {@code displayGuiScreen(new GuiMaidSoundPack(...))} <b>重建整个 Screen</b>，
 * 于是：
 * <ul>
 *   <li>{@code initGui()} 又把 {@code selectedPack} 从实体读回旧值 → 点包选中
 *       立刻被覆盖，看起来「点了没反应」；</li>
 *   <li>「应用」发的还是被回滚的旧包 → 女仆声音不变，「应用不了」；</li>
 *   <li>在 {@code actionPerformed}（鼠标事件处理中）同步换 Screen，还会让按钮
 *       命中/遍历状态错乱。</li>
 * </ul>
 *
 * <p>修复：状态全部是<b>实例字段</b>，交互后只调 {@link #rebuild()} 就地
 * 清按钮重建，绝不换 Screen；与上游 {@code init()} 在「同一个 Screen 对象」上
 * {@code clearWidgets()} 的语义一致。{@code initGui()} 仅在首次从实体读一次
 * 当前语音包，之后完全由用户点击维护。
 *
 * <p>布局对齐上游 400×220 双栏：左栏 4 张声音包卡片（图标 / 名称 / 版本 /
 * 作者 / 日期 / 使用中对勾），右栏「应用此声音包」+ 13 行事件预览
 * （▷ 名称 N♫，点击试听），底部两个翻页器与页码。
 */
public final class GuiMaidSoundPack extends GuiMaidConfigBase {

    // ---- 按功能分段分配按钮 id，避免彼此及基类页签(1001+)冲突 ----
    private static final int BTN_APPLY = 10;
    private static final int BTN_BACK = 11;
    private static final int BTN_PACK_PAGE_PREV = 12;
    private static final int BTN_PACK_PAGE_NEXT = 13;
    private static final int BTN_EVENT_PAGE_PREV = 14;
    private static final int BTN_EVENT_PAGE_NEXT = 15;
    private static final int BTN_PREVIEW = 16;      // 试听当前选中包的待机音
    private static final int BTN_GOTO_INUSE = 17;   // 跳回「使用中」的包
    private static final int BTN_PACK_FIRST = 30;   // 30..33
    private static final int BTN_EVENT_FIRST = 50;  // 50..62

    private static final int PACK_PER_PAGE = 4;
    private static final int EVENT_PER_PAGE = 13;

    // ---- 上游布局常量（26.1 startX/startY 相对坐标）----
    private static final int PANEL_W = 400;
    private static final int PANEL_H = 220;
    private static final int LEFT_W = 240;
    private static final int RIGHT_X = 242;

    /** 当前点选的包 / 两栏页码。实例状态，跨 rebuild 保留。 */
    private String selectedPack;
    private int packPage;
    private int eventPage;
    /** 是否已完成首次「从实体读当前包」；避免 rebuild 时把用户选择覆盖回旧值。 */
    private boolean stateLoaded;

    public GuiMaidSoundPack(MaidGuiSession session) {
        super(session);
        this.selectedPack = MaidSoundCatalog.DEFAULT_PACK;
    }

    private int startX() { return Math.max(2, (this.width - PANEL_W) / 2); }
    private int startY() { return Math.max(2, (this.height - PANEL_H) / 2); }

    @Override
    public void initGui() {
        // 只在第一次（或换页新建 Screen）时同步实体当前语音包；rebuild() 不经过这里，
        // 所以用户点选/翻页/应用后的状态不会被覆盖 —— 这是「点得动、应用得了」的关键。
        if (!stateLoaded) {
            EntityMaid maid = maid();
            String current = maid == null
                    ? MaidSoundCatalog.DEFAULT_PACK : maid.getSoundPackId();
            this.selectedPack = MaidSoundCatalog.isKnownPack(current)
                    ? current : MaidSoundCatalog.DEFAULT_PACK;
            this.stateLoaded = true;
        }
        super.initGui();
    }

    @Override
    protected String title() {
        return I18n.format("gui.touhou_little_maid.custom_sound.pack.title");
    }

    @Override
    protected void buildButtons() {
        int sx = startX();
        int sy = startY();
        List<String> packs = MaidSoundCatalog.packs();
        List<String> events = eventsOfSelected();
        EntityMaid maid = maid();
        String inUse = maid == null ? "" : maid.getSoundPackId();

        // 左栏：4 张真实存在的声音包卡片（不足不画空块）
        int packStart = packPage * PACK_PER_PAGE;
        for (int i = 0; i < PACK_PER_PAGE; i++) {
            int idx = packStart + i;
            if (idx >= packs.size()) break;
            String id = packs.get(idx);
            this.buttonList.add(new SoundPackCard(BTN_PACK_FIRST + i,
                    sx + 5, sy + 19 + i * 45, id,
                    id.equals(selectedPack), id.equals(inUse)));
        }

        // 右栏：该包真实覆盖的事件，点一行试听（不足 13 行不画空按钮）
        int eventStart = eventPage * EVENT_PER_PAGE;
        for (int i = 0; i < EVENT_PER_PAGE; i++) {
            int idx = eventStart + i;
            if (idx >= events.size()) break;
            String key = events.get(idx);
            this.buttonList.add(new SoundEventRow(BTN_EVENT_FIRST + i,
                    sx + 245, sy + 41 + i * 12, key,
                    MaidSoundCatalog.eventLabel(key),
                    MaidSoundCatalog.sampleCount(selectedPack, key),
                    (i & 1) == 1));
        }

        // 「应用此声音包」+ 两个有真实功能的小按钮（不再是点不动的死图标）
        this.buttonList.add(new FlatColorButton(BTN_APPLY,
                sx + 245, sy + 19, 100, 18,
                I18n.format("gui.touhou_little_maid.custom_sound.pack.apply")));
        this.buttonList.add(new FlatColorButton(BTN_PREVIEW,
                sx + 349, sy + 19, 18, 18, "♪"));   // 试听
        this.buttonList.add(new FlatColorButton(BTN_GOTO_INUSE,
                sx + 371, sy + 19, 18, 18, "✓"));   // 跳到使用中
        // 右上角关闭（×）：随时回主界面，不必依赖 ESC
        this.buttonList.add(new FlatColorButton(BTN_BACK,
                sx + 382, sy + 2, 16, 14, "×"));

        // 左栏翻页 + 右栏翻页
        this.buttonList.add(new FlatColorButton(BTN_PACK_PAGE_PREV,
                sx + 5, sy + 201, 32, 16, "<"));
        this.buttonList.add(new FlatColorButton(BTN_PACK_PAGE_NEXT,
                sx + 203, sy + 201, 32, 16, ">"));
        this.buttonList.add(new FlatColorButton(BTN_EVENT_PAGE_PREV,
                sx + 245, sy + 201, 16, 16, "<"));
        this.buttonList.add(new FlatColorButton(BTN_EVENT_PAGE_NEXT,
                sx + 381, sy + 201, 16, 16, ">"));
    }

    /**
     * 就地重建按钮，保留全部实例状态。<b>绝不</b>调
     * {@code MaidScreenFactory.refresh()} —— 那会 new 一个 Screen 丢掉状态。
     * 与上游 {@code init()} 在对象内 {@code clearWidgets()} 重画等价。
     */
    private void rebuild() {
        this.buttonList.clear();
        this.buildButtons();
    }

    private List<String> eventsOfSelected() {
        return MaidSoundCatalog.eventsFor(selectedPack);
    }

    @Override
    protected void onButton(GuiButton button) throws IOException {
        List<String> packs = MaidSoundCatalog.packs();
        List<String> events = eventsOfSelected();
        int id = button.id;

        if (id >= BTN_PACK_FIRST && id < BTN_PACK_FIRST + PACK_PER_PAGE) {
            int idx = packPage * PACK_PER_PAGE + (id - BTN_PACK_FIRST);
            if (idx >= 0 && idx < packs.size()) {
                selectedPack = packs.get(idx);
                eventPage = 0;
                rebuild();
            }
            return;
        }
        if (id >= BTN_EVENT_FIRST && id < BTN_EVENT_FIRST + EVENT_PER_PAGE) {
            int idx = eventPage * EVENT_PER_PAGE + (id - BTN_EVENT_FIRST);
            if (idx >= 0 && idx < events.size()) {
                MaidSoundPlayer.playPreview(maid(), selectedPack, events.get(idx));
            }
            return;
        }
        switch (id) {
            case BTN_APPLY -> {
                EntityMaid maid = maid();
                if (maid != null) maid.setSoundPackId(selectedPack); // 本地即时反馈
                MaidSkinNetwork.CHANNEL.sendToServer(
                        new MaidSoundPackPacket(session.maidId(), selectedPack));
                rebuild(); // 更新「使用中」绿勾，不换 Screen
            }
            case BTN_PREVIEW -> MaidSoundPlayer.playPreview(
                    maid(), selectedPack, MaidSoundCatalog.MODE_IDLE);
            case BTN_GOTO_INUSE -> {
                EntityMaid maid = maid();
                String inUse = maid == null
                        ? MaidSoundCatalog.DEFAULT_PACK : maid.getSoundPackId();
                if (MaidSoundCatalog.isKnownPack(inUse)) {
                    selectedPack = inUse;
                    packPage = MaidSoundCatalog.indexOfPack(inUse) / PACK_PER_PAGE;
                    eventPage = 0;
                    rebuild();
                }
            }
            case BTN_BACK -> MaidScreenFactory.backToMain();
            case BTN_PACK_PAGE_PREV -> {
                if (packPage > 0) { packPage--; rebuild(); }
            }
            case BTN_PACK_PAGE_NEXT -> {
                if ((packPage + 1) * PACK_PER_PAGE < packs.size()) {
                    packPage++; rebuild();
                }
            }
            case BTN_EVENT_PAGE_PREV -> {
                if (eventPage > 0) { eventPage--; rebuild(); }
            }
            case BTN_EVENT_PAGE_NEXT -> {
                if ((eventPage + 1) * EVENT_PER_PAGE < events.size()) {
                    eventPage++; rebuild();
                }
            }
            default -> { }
        }
    }

    @Override
    protected void drawContent(int mouseX, int mouseY, float partialTicks) {
        this.drawDefaultBackground();
        int sx = startX();
        int sy = startY();

        // 上游双栏深色底（左 240 / 右 158，中间 2px 缝）
        Gui.drawRect(sx, sy, sx + LEFT_W, sy + PANEL_H, 0xFF2A2A2A);
        Gui.drawRect(sx + RIGHT_X, sy, sx + PANEL_W, sy + PANEL_H, 0xFF2A2A2A);

        // 两栏标题（lang 里已带 §l§n 加粗下划线），居中且限宽
        String leftTitle = this.fontRenderer.trimStringToWidth(
                I18n.format("gui.touhou_little_maid.custom_sound.pack.title"), LEFT_W - 12);
        this.drawCenteredString(this.fontRenderer, leftTitle,
                sx + LEFT_W / 2, sy + 6, 0xFFFFFFFF);
        String rightTitle = this.fontRenderer.trimStringToWidth(
                I18n.format("gui.touhou_little_maid.custom_sound.sounds.preview"), 150);
        this.drawCenteredString(this.fontRenderer, rightTitle,
                sx + 321, sy + 6, 0xFFFFFFFF);

        // 事件列表下方的操作提示
        this.fontRenderer.drawString(
                this.fontRenderer.trimStringToWidth("点事件名试听 · ♪ 试听待机 · ✓ 定位使用中", 150),
                sx + 245, sy + 190, 0xFF9A9A9A, false);

        // 两栏页码
        List<String> packs = MaidSoundCatalog.packs();
        this.drawCenteredString(this.fontRenderer,
                (packPage + 1) + "/" + maxPage(packs.size(), PACK_PER_PAGE),
                sx + 120, sy + 205, 0xFFBBBBBB);
        this.drawCenteredString(this.fontRenderer,
                (eventPage + 1) + "/" + maxPage(eventsOfSelected().size(), EVENT_PER_PAGE),
                sx + 321, sy + 205, 0xFFBBBBBB);
    }

    /** 悬停在事件行上时显示上游同款「点击播放声音」提示。 */
    @Override
    protected void drawTooltips(int mouseX, int mouseY) {
        for (GuiButton b : this.buttonList) {
            // 1.12.2 的 GuiButton 没有 isMouseOver()；其 hovered 字段是 protected，
            // 屏幕类不能直接读，故由 SoundEventRow 暴露 isHovered() 这一 public getter。
            // super.drawScreen 已经画过按钮、刷新过 hovered，此处读到的是最新值。
            if (b instanceof SoundEventRow row && row.hasSamples() && row.isHovered()) {
                String tip = tr("tooltips.touhou_little_maid.custom_sound.play_sound",
                        "点击播放声音");
                this.drawHoveringText(java.util.List.of(tip), mouseX, mouseY);
                break;
            }
        }
    }

    private static int maxPage(int size, int perPage) {
        return Math.max(1, (size + perPage - 1) / perPage);
    }
}
