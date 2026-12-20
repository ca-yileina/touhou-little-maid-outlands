package com.github.tartaricacid.touhoulittlemaid.client.gui;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.ResourceLocation;

/**
 * <b>26.1 官方 GUI 图集绘制工具</b> —— 直接消费上游
 * {@code assets/touhou_little_maid/textures/gui/*.png}，不做任何重绘。
 *
 * <p>为什么可以原样复用：26.1 的 GUI 贴图仍是 <b>256×256 传统图集</b>
 * （{@code GuiTools.guiBlit} 的 {@code textureWidth/Height} 默认 256），
 * 与 1.12.2 的 {@link Gui#drawModalRectWithCustomSizedTexture} 完全同构，
 * 因此 <b>UV 坐标可以逐像素照搬</b>，不需要换算。
 *
 * <p>本类只在物理客户端加载（{@code client.gui} 包），服务端不引用。
 */
public final class GuiSprite {

    /** 官方图集统一边长。 */
    public static final int ATLAS = 256;

    /**
     * 调试开关：为 {@code true} 时，每个 {@link #blit} 都会在绘制区域外描一圈 1px 红框。
     *
     * <p>用途是排查「贴图错位」——边框画在 {@code blit} 的 x/y/w/h 上，与贴图内容同源，
     * 因此只要红框贴着图元的边界，就说明坐标没算错；若图元溢出或被切，红框会立刻露出来。
     * 任意女仆界面里按 <b>F9</b> 切换。
     */
    public static boolean DEBUG_BOUNDS = false;

    public static final ResourceLocation MAID_GUI_MAIN = tex("maid_gui_main");
    public static final ResourceLocation MAID_GUI_BUTTON = tex("maid_gui_button");
    public static final ResourceLocation MAID_GUI_SIDE = tex("maid_gui_side");
    public static final ResourceLocation MAID_GUI_TASK = tex("maid_gui_task");
    public static final ResourceLocation MAID_GUI_CONFIG = tex("maid_gui_config");
    public static final ResourceLocation MAID_GUI_BACKPACK = tex("maid_gui_backpack");
    /**
     * 18×18 标准凹槽，直接从 {@code maid_gui_main.png} 的玩家背包格
     * 逐像素裁出（v30）。26.1 的右上槽位由 {@code AbstractContainerScreen}
     * 用 sprite 动态绘制，1.12.2 的 {@code GuiContainer} 不会画，所以把同一块
     * 图元复用过来，保证女仆侧槽位与玩家背包槽位的边框/高光完全一致。
     */
    public static final ResourceLocation MAID_GUI_SLOT = tex("maid_gui_slot");
    public static final ResourceLocation MAID_GUI_BAUBLE = tex("maid_gui_bauble");
    /** 饰品箱按钮图集（v79）：关闭态 (0,0)-(54,63)，打开态 (0,63)-(54,126)。 */
    public static final ResourceLocation BAUBLE_BUTTON = tex("bauble_button");
    /**
     * 空槽幽灵图标图集（v79）：112×16，7 枚 16×16 横排。
     * 索引 0..5 = 头盔 / 胸甲 / 护腿 / 靴子 / 剑 / 盾，索引 6 = 背包第 6 格的 back_show。
     * 由 {@code tools/gen_v79_shrine_and_icons.py} 生成，观感对齐 1.21 的
     * {@code container/slot/*} 半透明白色轮廓。
     */
    public static final ResourceLocation MAID_SLOT_ICONS = tex("maid_slot_icons");
    /** 幽灵图标图集尺寸。 */
    public static final int SLOT_ICONS_W = 112;
    public static final int SLOT_ICONS_H = 16;
    /**
     * 声音包卡片左上角的默认包图标（v90）：从上游 26.1
     * {@code tlm_custom_pack/.../textures/sound_icon.png} 逐像素拷来的 16×16
     * 女仆头像，对应 26.1「默认音效」卡片的头像。卡片会把它放大到 32×32 画。
     */
    public static final ResourceLocation MAID_SOUND_DEFAULT_ICON = tex("maid_sound_default_icon");
    /** 26.1 声音包界面图集：含 (0,16,32,32) 蓝底音符、(32,0,16,16) 绿色对勾等。 */
    public static final ResourceLocation MAID_CUSTOM_SOUND = tex("maid_custom_sound");

    public static final ResourceLocation SKIN_SELECT = tex("skin_select");
    public static final ResourceLocation SKIN_SELECT_SIDE = tex("skin_select_side");
    public static final ResourceLocation SKIN_DETAIL = tex("skin_detail");
    public static final ResourceLocation DOWNLOAD_BACKGROUND = tex("download_background");
    public static final ResourceLocation EMPTY_MODEL_PACK = tex("empty_model_pack_icon");

    private GuiSprite() {}

    public static ResourceLocation tex(String name) {
        return new ResourceLocation(TouhouLittleMaid.MOD_ID, "textures/gui/" + name + ".png");
    }

    /** 以 256×256 图集绘制一个矩形块。 */
    public static void blit(ResourceLocation texture, int x, int y, int u, int v, int w, int h) {
        blit(texture, x, y, u, v, w, h, ATLAS, ATLAS);
    }

    /** 指定图集尺寸的绘制（动态贴图/非 256 图集时用）。 */
    public static void blit(ResourceLocation texture, int x, int y, int u, int v,
                            int w, int h, int textureWidth, int textureHeight) {
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        Minecraft.getMinecraft().getTextureManager().bindTexture(texture);
        Gui.drawModalRectWithCustomSizedTexture(x, y, u, v, w, h, textureWidth, textureHeight);
        if (DEBUG_BOUNDS) {
            // 只描 1px 外框，不填充，避免遮住图元本身。
            GlStateManager.disableTexture2D();
            Gui.drawRect(x, y, x + w, y + 1, 0xFFFF0000);
            Gui.drawRect(x, y + h - 1, x + w, y + h, 0xFFFF0000);
            Gui.drawRect(x, y, x + 1, y + h, 0xFFFF0000);
            Gui.drawRect(x + w - 1, y, x + w, y + h, 0xFFFF0000);
            GlStateManager.enableTexture2D();
        }
        GlStateManager.disableBlend();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
    }
}
