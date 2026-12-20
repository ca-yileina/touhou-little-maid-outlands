package com.github.tartaricacid.touhoulittlemaid.playbook;

/**
 * <b>动画权重的纯数学</b>（build 146，零 MC 依赖）。
 *
 * <p>为什么单独抽出来：这两个函数决定了「坐/骑/乞食/睡/举物」从布尔量
 * 变成 0..1 连续量后的过渡曲线，是"动画不僵硬"的核心。它们必须能被
 * 单元测试逐点断言（不越界、不抖动、能收敛），而不是只能靠进游戏肉眼看。
 *
 * <p>与 {@code ReachRange26} 同样的理由：{@code EntityMaid} 与
 * {@code BedrockAnimation} 都依赖 Minecraft 类，测试类路径里没有 MC，
 * 直接引用会 {@code NoClassDefFoundError}。纯函数放这里，两边都委托过来，
 * 保证「渲染插值」与「tick 推进」用的是同一份定义。
 */
public final class AnimWeights {

    private AnimWeights() {}

    /**
     * 朝目标逼近一步，<b>不越过</b>目标。
     *
     * <p>不用 {@code cur + (target - cur) * k} 的指数逼近：那样永远差一点，
     * 权重在 0.99 附近徘徊，姿态会「软绵绵地漂」；固定步长能在确定的
     * tick 数内到达，且到点即停，不会在目标附近来回抖。
     *
     * @param current 当前值
     * @param target  目标值（通常是 0 或 1）
     * @param step    每 tick 最大变化量（正数）
     */
    public static float approach(float current, float target, float step) {
        if (step <= 0.0F) return target;
        float delta = target - current;
        if (Math.abs(delta) <= step) return target;
        return current + Math.signum(delta) * step;
    }

    /**
     * 按渲染插值系数在「上一 tick」与「本 tick」之间取值。
     *
     * <p>{@code partial} 来自渲染帧（0~1），不是 tick。夹紧一次，
     * 防止某些渲染路径传 0 或越界值导致姿态突然跳。
     */
    public static float lerp(float prev, float cur, float partial) {
        float t = Math.max(0.0F, Math.min(1.0F, partial));
        return prev + (cur - prev) * t;
    }

    /** 两个权重取较大者 —— 坐/骑共用同一段腿角，叠加会变成两倍。 */
    public static float max(float a, float b) {
        return a >= b ? a : b;
    }
}
