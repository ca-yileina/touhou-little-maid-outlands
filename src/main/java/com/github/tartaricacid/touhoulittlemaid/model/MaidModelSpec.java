package com.github.tartaricacid.touhoulittlemaid.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * <b>女仆模型的纯数据规格</b> —— 几何 / UV / 动画姿态，零 Minecraft 依赖。
 *
 * <p>26.1 用 GeckoLib 3 + Molang：模型是 {@code .geo.json} 骨骼文件、
 * 动画是 {@code .animation.json} 表达式，运行时由 {@code GeoEntityRenderer}
 * 解析。1.12.2 只有 {@code ModelBase} + {@code ModelRenderer.addBox} +
 * {@code setRotationAngles(float...)}，没有骨骼/动画文件。
 *
 * <p>因此这里<b>不搬 GeckoLib 资源</b>（上游资源包里也没有，且格式不兼容），
 * 而是把「女仆外观 + 26.1 的姿态语义」固化成一张可被程序消费的数据表：
 * {@code client/ModelMaid} 把 {@link #PARTS} 逐条喂给 {@code ModelRenderer}，
 * {@link #poseAngles} 把 26.1 的 Molang 动画（走路/工作/休息/慌乱/骑乘/欣喜）
 * 换算成 1.12.2 的关节 {@code rotateAngleX/Y/Z}。
 *
 * <p><b>为什么单独抽一层</b>：这张表不 import 任何客户端类，可在
 * {@code tools/verify-core.sh} 里编译并自测（UV 不越界、不重叠、姿态齐全），
 * 也能被 {@code tools/gen_maid_texture.py} 解析生成精确对齐的材质 PNG。
 * 沙箱没有 GPU 看不到画面，但「模型结构正确」是可验证的。
 */
public final class MaidModelSpec {

    public static final int TEXTURE_WIDTH = 64;
    public static final int TEXTURE_HEIGHT = 64;

    /** 26.1 动画语义 → 1.12.2 模型姿态。与 {@code BrainDecision.poseName()} 对齐。 */
    public enum Pose { IDLE, WALK, WORK, REST, PANIC, RIDE, JOY, BEG }

    /**
     * 一个部件：{@code addBox} 的偏移/尺寸、{@code setRotationPoint} 的旋转点、
     * 贴图偏移（{@code ModelRenderer(ModelBase, texU, texV)}）、材质主色。
     */
    public record Part(
            String name,
            float[] boxOffset,
            int width, int height, int depth,
            float[] rotationPoint,
            int texU, int texV,
            String hexColor
    ) {
        /** 1.12.2 ModelBox 的 UV 布局宽度 = 2*w + 2*d。 */
        public int uvWidth() { return 2 * width + 2 * depth; }

        /** 1.12.2 ModelBox 的 UV 布局高度 = h + d。 */
        public int uvHeight() { return height + depth; }
    }

    /** 单个部件的关节角（弧度）。 */
    public record Angles(float x, float y, float z) {}

    /** 单条 {@code part(...)} 的辅助构造，供生成脚本逐行解析。 */
    private static Part part(String name, float[] box, int w, int h, int d,
                             float[] pivot, int u, int v, String color) {
        return new Part(name, box, w, h, d, pivot, u, v, color);
    }

    /**
     * 女仆轮廓：头 / 后发 / 发饰 / 双马尾 / 身体 / 围裙 / 双臂 / 双腿 / 裙摆。
     * 材质为程序生成的原创配色，不触碰上游 CC BY-NC-SA 素材。
     */
    public static final List<Part> PARTS = List.of(
            part("head", new float[]{-4, -8, -4}, 8, 8, 8,
                    new float[]{0, 0, 0}, 0, 0, "#F2C9A0"),
            part("hairBack", new float[]{-4.5F, -8, 2}, 9, 9, 2,
                    new float[]{0, 0, 0}, 32, 0, "#3B2A33"),
            part("bow", new float[]{-2, -10, -2}, 4, 2, 2,
                    new float[]{0, 0, 0}, 52, 12, "#C8324B"),
            part("twinTailL", new float[]{-1, 0, -1}, 2, 7, 2,
                    new float[]{-5, -2, 2}, 0, 16, "#3B2A33"),
            part("twinTailR", new float[]{-1, 0, -1}, 2, 7, 2,
                    new float[]{5, -2, 2}, 8, 16, "#3B2A33"),
            part("body", new float[]{-4, 0, -2}, 8, 10, 4,
                    new float[]{0, 0, 0}, 16, 16, "#2A2430"),
            part("apron", new float[]{-4, 2, -2.3F}, 8, 7, 1,
                    new float[]{0, 0, 0}, 40, 16, "#F5F2EC"),
            part("armL", new float[]{-1, 0, -1}, 2, 10, 2,
                    new float[]{-5, 2, 0}, 0, 26, "#2A2430"),
            part("armR", new float[]{-1, 0, -1}, 2, 10, 2,
                    new float[]{5, 2, 0}, 8, 26, "#2A2430"),
            // 旧模型（ModelMaid）此前只有一整根方柱手臂，末端没有可辨识的手。
            // pivot 与同侧手臂完全一致，poseAngles 里让手复用手臂的角度即可同步摆动
            // （WORK 前伸 / PANIC 上举 / WALK 反相），不会与手臂脱节。
            part("handL", new float[]{-1, 10, -1}, 2, 3, 2,
                    new float[]{-5, 2, 0}, 44, 26, "#F2C9A0"),
            part("handR", new float[]{-1, 10, -1}, 2, 3, 2,
                    new float[]{5, 2, 0}, 52, 26, "#F2C9A0"),
            part("legL", new float[]{-1, 0, -1}, 2, 8, 2,
                    new float[]{-2, 14, 0}, 16, 30, "#1B1720"),
            part("legR", new float[]{-1, 0, -1}, 2, 8, 2,
                    new float[]{2, 14, 0}, 24, 30, "#1B1720"),
            part("skirt", new float[]{-6, 8, -5}, 12, 6, 10,
                    new float[]{0, 0, 0}, 0, 44, "#211C28"),
            // 背包：默认隐藏，由 ModelMaid 按 EntityMaid#getBackpackLevel() 显示。
            // 关键：1.12.2 ModelBox 的 front（眼睛所在面）是 +z，所以背后是 -z。
            // box z=-6..-2 正好贴在 body 背面（body z=-2..2），不会显示到胸前。
            // UV 占 (32,31)-(56,44)：body 到 y30、leg 止于 x32、skirt 从 y44 起，
            // handL/R 到 y31 —— 四邻均只边界相接，不与任何已占区域重叠。
            part("backpack", new float[]{-4, 0, -6}, 8, 9, 4,
                    new float[]{0, 0, 0}, 32, 31, "#6B4A32")
    );

    private MaidModelSpec() {}

    public static int partCount() { return PARTS.size(); }

    public static int boxCount() { return PARTS.size(); }

    public static int poseCount() { return Pose.values().length; }

    public static Part part(String name) {
        return PARTS.stream().filter(p -> p.name().equals(name)).findFirst().orElse(null);
    }

    /** 供生成脚本：把 PARTS 导出成 (name, u, v, uvW, uvH, hex) 列表。 */
    public static List<String> textureRegions() {
        var out = new ArrayList<String>();
        for (Part p : PARTS) {
            out.add("%s,%d,%d,%d,%d,%s".formatted(p.name(), p.texU(), p.texV(),
                    p.uvWidth(), p.uvHeight(), p.hexColor()));
        }
        return List.copyOf(out);
    }

    /**
     * <b>26.1 Molang 动画 → 1.12.2 关节角</b>的桥接函数。
     *
     * @param pose               由 {@code BrainDecision.poseName()} 决定的姿态
     * @param limbSwing          1.12.2 {@code setRotationAngles} 的走路相位
     * @param limbSwingAmount    走路幅度（站立时接近 0）
     * @param ticks              实体存活 tick（用于待机呼吸/欣喜摆动）
     */
    public static Map<String, Angles> poseAngles(Pose pose, float limbSwing,
                                                 float limbSwingAmount, float ticks) {
        var m = new LinkedHashMap<String, Angles>();
        for (Part p : PARTS) m.put(p.name(), new Angles(0, 0, 0));

        float swing = (float) Math.sin(limbSwing * 0.6662F) * limbSwingAmount;
        float breath = (float) Math.sin(ticks * 0.08F) * 0.03F;

        switch (pose) {
            case IDLE -> {
                m.put("armL", new Angles(breath, 0, 0.06F));
                m.put("armR", new Angles(-breath, 0, -0.06F));
                m.put("head", new Angles(breath * 0.5F, 0, 0));
            }
            case WALK -> {
                m.put("armL", new Angles(swing * 0.8F, 0, 0.05F));
                m.put("armR", new Angles(-swing * 0.8F, 0, -0.05F));
                m.put("legL", new Angles(-swing * 0.7F, 0, 0));
                m.put("legR", new Angles(swing * 0.7F, 0, 0));
                m.put("skirt", new Angles(swing * 0.06F, 0, 0));
                m.put("twinTailL", new Angles(swing * 0.15F, 0, 0.05F));
                m.put("twinTailR", new Angles(-swing * 0.15F, 0, -0.05F));
            }
            case WORK -> {
                // 26.1 工作时手臂前伸操作工具
                m.put("armL", new Angles(-1.0F + swing * 0.25F, 0, 0.15F));
                m.put("armR", new Angles(-1.0F - swing * 0.25F, 0, -0.15F));
                m.put("head", new Angles(0.18F, 0, 0));
                m.put("legL", new Angles(-swing * 0.4F, 0, 0));
                m.put("legR", new Angles(swing * 0.4F, 0, 0));
            }
            case REST -> {
                // 26.1 MaidBedTask / 坐姿：低头、手臂放松
                m.put("head", new Angles(0.35F, 0, 0));
                m.put("armL", new Angles(0.25F, 0, 0.12F));
                m.put("armR", new Angles(0.25F, 0, -0.12F));
                m.put("legL", new Angles(-0.6F, 0, 0));
                m.put("legR", new Angles(-0.6F, 0, 0));
            }
            case PANIC -> {
                // 26.1 MaidPanicTask / MaidRunAwayTask：双臂上举、快速摆腿
                m.put("armL", new Angles(-2.5F, 0, 0.35F));
                m.put("armR", new Angles(-2.5F, 0, -0.35F));
                m.put("head", new Angles(-0.15F, (float) Math.sin(ticks * 0.6F) * 0.3F, 0));
                m.put("legL", new Angles(-swing - 0.3F, 0, 0));
                m.put("legR", new Angles(swing + 0.3F, 0, 0));
            }
            case RIDE -> {
                // 26.1 RIDE_* 活动：站桩/坐姿，腿前伸
                m.put("legL", new Angles(-1.2F, 0, 0.1F));
                m.put("legR", new Angles(-1.2F, 0, -0.1F));
                m.put("armL", new Angles(-0.5F, 0, 0.1F));
                m.put("armR", new Angles(-0.5F, 0, -0.1F));
            }
            case JOY -> {
                m.put("armL", new Angles(-2.2F + breath, 0, 0.25F));
                m.put("armR", new Angles(-2.2F - breath, 0, -0.25F));
                m.put("head", new Angles(-0.1F, 0, 0));
                m.put("skirt", new Angles(0, 0, (float) Math.sin(ticks * 0.3F) * 0.08F));
            }
            case BEG -> {
                // 26.1 MaidBegTask：双臂前伸微微上抬（讨食），抬头望向主人，
                // 双马尾随呼吸轻摆。与 JOY 的「举手欢呼」区分开 —— 乞食是
                // 安静的、持续的请求动作，不是爆发式庆祝。
                m.put("armL", new Angles(-1.35F + breath * 0.5F, 0, 0.12F));
                m.put("armR", new Angles(-1.35F - breath * 0.5F, 0, -0.12F));
                m.put("head", new Angles(-0.22F + breath * 0.3F, 0, 0));
                m.put("twinTailL", new Angles(0, 0, (float) Math.sin(ticks * 0.12F) * 0.05F));
                m.put("twinTailR", new Angles(0, 0, -(float) Math.sin(ticks * 0.12F) * 0.05F));
            }
        }
        // 手是手臂的末端关节：pivot 与同侧手臂一致，角度也完全复用，
        // 保证手跟着手臂摆动（WORK 前伸 / PANIC 上举 / WALK 反相），不会脱节。
        m.put("handL", m.get("armL"));
        m.put("handR", m.get("armR"));
        return Map.copyOf(m);
    }

    /** 从 {@code BrainDecision.poseName()} 的字符串解析姿态，未知值回落 IDLE。 */
    public static Pose poseOf(String name) {
        try { return Pose.valueOf(name); }
        catch (IllegalArgumentException | NullPointerException e) { return Pose.IDLE; }
    }

    /**
     * 校验模型规格：UV 矩形必须在 64×64 内且两两不重叠、部件名唯一、
     * 尺寸为正。任何一项不满足都直接抛，避免带病渲染出花屏。
     */
    public static String validate() {
        if (PARTS.isEmpty()) throw new IllegalStateException("模型部件表为空");
        var names = new java.util.HashSet<String>();
        var rects = new ArrayList<int[]>();
        for (Part p : PARTS) {
            if (!names.add(p.name())) throw new IllegalStateException("部件名重复: " + p.name());
            if (p.width() <= 0 || p.height() <= 0 || p.depth() <= 0)
                throw new IllegalStateException("部件尺寸非正: " + p.name());
            int x2 = p.texU() + p.uvWidth(), y2 = p.texV() + p.uvHeight();
            if (p.texU() < 0 || p.texV() < 0 || x2 > TEXTURE_WIDTH || y2 > TEXTURE_HEIGHT)
                throw new IllegalStateException("UV 越界: " + p.name()
                        + " (" + p.texU() + "," + p.texV() + ")-(" + x2 + "," + y2 + ")");
            rects.add(new int[]{p.texU(), p.texV(), x2, y2});
        }
        for (int i = 0; i < rects.size(); i++) {
            for (int j = i + 1; j < rects.size(); j++) {
                int[] a = rects.get(i), b = rects.get(j);
                if (a[0] < b[2] && b[0] < a[2] && a[1] < b[3] && b[1] < a[3])
                    throw new IllegalStateException("UV 区域重叠: "
                            + PARTS.get(i).name() + " / " + PARTS.get(j).name());
            }
        }
        for (Pose pose : Pose.values()) {
            if (poseAngles(pose, 1.0F, 0.5F, 20.0F).size() != PARTS.size())
                throw new IllegalStateException("姿态缺失部件: " + pose);
        }
        return "%d 部件 / %d box / %d 姿态 / %dx%d 贴图"
                .formatted(partCount(), boxCount(), poseCount(), TEXTURE_WIDTH, TEXTURE_HEIGHT);
    }
}
