package com.github.tartaricacid.touhoulittlemaid.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.nio.IntBuffer;
import java.util.ArrayDeque;

/**
 * <b>GUI 实体预览裁剪</b> —— 补回上游 26.1 {@code InventoryScreen} /
 * {@code AbstractMaidContainerGui} 的 scissor 语义。
 *
 * <p>26.1 在把女仆实体画进左上角预览框前会 {@code enableScissor}，把渲染
 * 严格限制在框内；1.12.2 的 {@code GuiInventory.drawEntityOnScreen} 没有这一步。
 * 于是第三方模型包里带 cube 级 {@code rotation} 的装饰件（如光环、袖摆、
 * 武器特效）一旦被 GeckoLib 以预设角度展开，就会画成一片巨大的扇形面片，
 * 从预览框溢出到血条/护甲/经验/好感四条状态栏上 —— 实机里那道「意义不明的
 * 橙红弧形」正是这么来的。
 *
 * <p>坐标换算：GL 的 {@code glScissor} 用 <b>framebuffer 物理像素、左下原点</b>，
 * 而界面绘制用的是「逻辑像素、左上原点」，且外层 {@code GuiMaidBase.drawScreen}
 * 还可能叠了一层 {@code GlStateManager.scale(uiScale)}。三者关系是：
 * <pre>
 *   物理像素 = 逻辑像素 × uiScale × ScaledResolution.getScaleFactor()
 *   物理 y   = displayHeight - (逻辑 y + 逻辑 h) × uiScale × scaleFactor
 * </pre>
 * 因此调用方传进来的一定是<b>逻辑坐标</b>（与 {@code blit} / {@code drawRect}
 * 同源），以及当前生效的 {@code uiScale}。
 *
 * <p><b>backport.5 融合</b>：改为 {@link ArrayDeque} 栈 + 保存父 scissor box，
 * 逐层求交并在 end 时还原父矩形。旧的布尔标记实现在「外层已有 scissor」
 * （嵌套界面 / 宿主裁剪）时会覆盖父 box 且退出后不还原，导致预览溢出。
 *
 * <p>本类只在物理客户端加载。LWJGL3 原生 {@code GL11} 与
 * {@code enable_lwjglx=true} 提供的兼容层 {@code GL11} 都含
 * {@code glScissor / GL_SCISSOR_TEST}，两者取其一都成立。
 */
public final class GuiClip {

    private static final ThreadLocal<ArrayDeque<GuiClip>> ACTIVE =
            ThreadLocal.withInitial(ArrayDeque::new);

    private final float pixelScale;
    private final int displayHeight;
    /** 外层 scissor box（x,y,w,h）；为 null 表示原本没有 scissor。 */
    private final IntBuffer parent;

    private GuiClip(float uiScale) {
        Minecraft mc = Minecraft.getMinecraft();
        pixelScale = Math.max(0.01F, uiScale) * Math.max(1, new ScaledResolution(mc).getScaleFactor());
        displayHeight = mc.displayHeight;
        if (GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)) {
            parent = BufferUtils.createIntBuffer(16);
            GL11.glGetInteger(GL11.GL_SCISSOR_BOX, parent);
        } else {
            parent = null;
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
        }
    }

    /** 把后续绘制裁剪到逻辑矩形 {@code (x, y, w, h)}。 */
    public static void begin(int x, int y, int w, int h, float uiScale) {
        GuiClip clip = new GuiClip(uiScale);
        ACTIVE.get().push(clip);
        clip.setRectangle(x, y, w, h);
    }

    /** 在同一裁剪层内移动矩形，不必每层都访问 GL 驱动（缩略图逐格绘制用）。 */
    public static void move(int x, int y, int w, int h) {
        ArrayDeque<GuiClip> stack = ACTIVE.get();
        if (!stack.isEmpty()) stack.element().setRectangle(x, y, w, h);
    }

    private void setRectangle(int x, int y, int w, int h) {
        int left = Math.round(x * pixelScale);
        int right = Math.round((x + w) * pixelScale);
        int bottom = displayHeight - Math.round((y + h) * pixelScale);
        int top = displayHeight - Math.round(y * pixelScale);
        if (parent != null) {
            left = Math.max(left, parent.get(0));
            bottom = Math.max(bottom, parent.get(1));
            right = Math.min(right, parent.get(0) + parent.get(2));
            top = Math.min(top, parent.get(1) + parent.get(3));
        }
        GL11.glScissor(left, bottom, Math.max(0, right - left), Math.max(0, top - bottom));
    }

    /** 结束裁剪；有父 scissor 则还原父矩形，否则关闭裁剪。 */
    public static void end() {
        ArrayDeque<GuiClip> stack = ACTIVE.get();
        if (stack.isEmpty()) return;
        GuiClip clip = stack.pop();
        if (clip.parent == null) {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
        } else {
            GL11.glScissor(clip.parent.get(0), clip.parent.get(1), clip.parent.get(2), clip.parent.get(3));
        }
    }
}
