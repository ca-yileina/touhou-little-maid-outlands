package com.github.tartaricacid.touhoulittlemaid.client.bedrock;

import java.util.List;

/**
 * <b>动画可驱动的骨骼视图</b>（build210）。
 *
 * <p>本项目有两条互不相通的渲染链：
 * <ul>
 *   <li>默认路径 —— SauriaLib/GeckoLib 的 {@code GeoBone}；</li>
 *   <li>原生路径 —— {@link BedrockNativeModel.Node}（与上游 26.1.2 同构）。</li>
 * </ul>
 *
 * <p>动画脚本（{@code BedrockAnimation} 里 81 个 key）原本直接操作
 * {@code GeoBone}，导致原生引擎只能渲染静态姿态。本接口把「脚本需要的那几件事」
 * 抽出来（角度 / 位移 / 显隐 / 子节点 / 初始快照），两边各自实现：
 * 脚本一行不改，就能同时驱动两套引擎。
 *
 * <p><b>单位约定</b>：角度为弧度，位移为 Bedrock 像素（1/16 格）。
 * 位移<b>只表示动画偏移量</b>（相当于上游 {@code BedrockPart.offsetX/Y/Z}），
 * 不含骨骼自身的 pivot —— 与 {@code GeoBone#getPositionY()} 的语义保持一致。
 */
public interface AnimBone {

    /** 骨骼名；匿名子节点可为空串。 */
    String name();

    float rotX();

    void rotX(float rad);

    float rotY();

    void rotY(float rad);

    float rotZ();

    void rotZ(float rad);

    /** 动画位移偏移（像素，父空间，+Y 向上）。 */
    float posX();

    void posX(float px);

    float posY();

    void posY(float px);

    float posZ();

    void posZ(float px);

    /** 原生动画的无量纲缩放；旧适配器保持单位缩放，不影响 GECKO。 */
    default float scaleX() { return 1.0F; }
    default float scaleY() { return 1.0F; }
    default float scaleZ() { return 1.0F; }
    default void scaleX(float value) {}
    default void scaleY(float value) {}
    default void scaleZ(float value) {}

    /** 共享模型每帧复位缩放，避免前一个实体的动画残留。 */
    default void resetAnimationScale() {}

    /** 是否整体隐藏（连同子树）。 */
    boolean hidden();

    void hidden(boolean hidden);

    /**
     * 「只隐藏自身 cube、仍渲染子骨骼」的第二种隐藏位。
     * 原生引擎没有这个概念（上游 BedrockPart 只有一个 visible），默认无操作。
     */
    default boolean cubesHidden() {
        return false;
    }

    default void cubesHidden(boolean hidden) {
    }

    /** 不透明度；原生引擎不做逐骨骼 alpha，恒为 1。 */
    default float alpha() {
        return 1.0F;
    }

    default void alpha(float alpha) {
    }

    /** 是否连子骨骼一起隐藏（SauriaLib 的 {@code childBonesAreHiddenToo}）。 */
    default boolean childrenHidden() {
        return false;
    }

    /** 该骨骼自身直属的几何数量（用来识别「带几何的手臂骨骼」）。 */
    int ownCubeCount();

    List<? extends AnimBone> children();

    AnimBone parent();

    /**
     * 初始变换快照 {@code {rotX, rotY, rotZ, posX, posY, posZ, hidden?1:0}}。
     *
     * <p>每帧动画开始时先复位到这份快照，再叠加脚本增量 —— 保证「脚本不写 = 回初始」，
     * 不会把上一个女仆或上一帧的姿态残留下来。
     */
    float[] initialTransform();
}
