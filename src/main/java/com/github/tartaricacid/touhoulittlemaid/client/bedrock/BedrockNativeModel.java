package com.github.tartaricacid.touhoulittlemaid.client.bedrock;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javax.vecmath.Matrix3f;
import javax.vecmath.Matrix4f;
import javax.vecmath.Quat4f;
import javax.vecmath.SingularMatrixException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * <b>1.12.2 原生 Bedrock 几何编译器</b> —— 逐行复刻上游 26.1.2
 * {@code simplebedrockmodel} 的 legacy/new 读取链，把 Bedrock geo 编译成
 * 「骨骼树 + 每骨骼局部 quad（顶点 / UV / 法线 / 面亮度）」。
 *
 * <p>为什么要重写而不是继续改 GeoCompat：上游 legacy 模型走自研
 * {@code LegacyModelReader} + {@code BedrockCubeBox}，而移植版此前把全部模型
 * 塞进 SauriaLib（GeckoLib 3）用改 JSON 的方式去模拟，两套引擎在
 * origin/pivot 换算、box UV 展开、mirror 语义、空面处理上系统性不同 ——
 * 这是 Elaina「上游纯红袍、我们白裙」的根因，靠改 JSON 永远补不齐。
 * 本类与 {@link BedrockNativeRenderer} 组成与上游同构的原生引擎，
 * Bedrock 模型走它，Gecko 模型继续走 SauriaLib（双引擎并存）。
 *
 * <p><b>算法来源（务必保持逐行一致，勿凭感觉改）</b>：
 * <ul>
 *   <li>{@code BedrockModelUtil.convertPivot/convertOrigin/convertRotation}；</li>
 *   <li>{@code LegacyModelReader#load}（format_version 1.10.0，根级 texturewidth/height）；</li>
 *   <li>{@code NewModelReader#load}（minecraft:geometry + description）；</li>
 *   <li>{@code BedrockCubeBox} 的 uvs[] 表 + UV_ORDER_NO_MIRROR / MIRRORED +
 *       {@code BedrockCube.VERTEX_ORDER}；</li>
 *   <li>{@code BedrockCubePerFace} + {@code FaceItem.getRotatedUVs}（含 uv_rotation）；</li>
 *   <li>{@code BedrockCubePerFace.emptyFacesMask}（uv_size==[0,0] 跳面）。</li>
 * </ul>
 *
 * <p><b>坐标空间</b>：与上游一致，顶点在 Bedrock 原始空间（Y 向上、单位为 1/16 格），
 * 骨骼 pivot / cube origin 用 convertPivot/convertOrigin 消化为「相对父关节」的像素值。
 * 渲染器负责把每个骨骼的 translate+rotate 依次乘上去（见 BedrockNativeRenderer）。
 */
public final class BedrockNativeModel {

    /** 一个 quad = 4 顶点 + 4 UV + 面亮度 + 面名。 */
    public static final class Quad {
        public final float[][] v = new float[4][3]; // Bedrock 像素空间(1/16 格)
        public final float[][] uv = new float[4][2]; // 0..1（像素/texSize）
        public float light = 1.0F;
        public String face = "";
        int faceIndex;
        // 每个模型通常只有一个接触面，避免给数千个普通面各存一份边界。
        private record Contact(Node head, float y, float minX, float maxX, float minZ, float maxZ) {}
        private Contact contact;

        /** 顶面与头部底面在初始姿态相接时，模拟固定管线缺失的接触阴影。
         * 逐顶点换到当前头部坐标，头部隐藏、移开或抬高时自动恢复亮度。 */
        public float contactLight(Node body, int vertex) {
            if (contact == null || !contact.head.drawn || contact.head.singular) return 1.0F;
            Matrix4f b = body.pose, h = contact.head.pose;
            float[] point = v[vertex];
            float x = point[0], y = point[1], z = point[2];
            float dx = b.m00*x + b.m01*y + b.m02*z + (b.m03-h.m03)*16;
            float dy = b.m10*x + b.m11*y + b.m12*z + (b.m13-h.m13)*16;
            float dz = b.m20*x + b.m21*y + b.m22*z + (b.m23-h.m23)*16;
            // normal 是逆转置；其转置将点还原到头部局部空间，兼容缩放与层级剪切。
            Matrix3f inverseTranspose = contact.head.normal;
            float hx = dx*inverseTranspose.m00 + dy*inverseTranspose.m10 + dz*inverseTranspose.m20;
            float hy = dx*inverseTranspose.m01 + dy*inverseTranspose.m11 + dz*inverseTranspose.m21;
            float hz = dx*inverseTranspose.m02 + dy*inverseTranspose.m12 + dz*inverseTranspose.m22;
            float gap = Math.max(0, hy - contact.y);
            gap += Math.max(0, Math.max(contact.minX - hx, hx - contact.maxX));
            gap += Math.max(0, Math.max(contact.minZ - hz, hz - contact.maxZ));
            // 接触区按环境光保留约三成亮度，距离达到一个头部深度后恢复原光照。
            float t = Math.min(1, gap / (contact.maxZ - contact.minZ));
            return 0.30F + 0.70F * t * t * (3 - 2 * t);
        }
        /** 薄片装饰标记（退化平面 / 径向环片，见 needsDoubleSided），渲染时双面绘制。 */
        public boolean thin = false;
    }

    /**
     * 一个骨骼节点：局部变换 + 直属 quad + 子骨骼。
     *
     * <p>build210：直接实现 {@link AnimBone}，让 {@code BedrockAnimation} 那套
     * 上游脚本引擎可以原样驱动原生引擎 —— 之前只能画静态姿态。
     */
    public static final class Node implements AnimBone {
        public String name = "";
        /** 相对父的 pivot（像素，convertPivot 结果）。 */
        public float px, py, pz;
        /** build241：geo 里的原始 pivot（像素，Bedrock y-down）。装备层定位公式要用。 */
        public float rawPx, rawPy, rawPz;
        /** 局部旋转（弧度，convertRotation 结果）。 */
        public float rx, ry, rz;
        /** 骨骼自身初始旋转（动画基准，来自 JSON rotation）。 */
        public float initRx, initRy, initRz;
        /** 动画位移偏移（像素，父空间，等价上游 BedrockPart.offsetX/Y/Z）。 */
        public float ox, oy, oz;
        /** 动画缩放，以自身 pivot 为中心，默认单位矩阵。 */
        private float sx = 1, sy = 1, sz = 1;
        /** 是否渲染（含子树）；脚本只通过 {@link #hidden(boolean)} 改它。 */
        public boolean visible = true;
        public boolean mirror;
        // 编译时建立父节点优先的遍历顺序。每帧复用矩阵，避免消耗 GL 矩阵栈。
        final Matrix4f pose = new Matrix4f();
        final Matrix3f normal = new Matrix3f();
        boolean scaled, mirrored, singular;
        boolean drawn, hasThin;
        public Node parent;
        public final List<Quad> quads = new ArrayList<>();
        public final List<Node> children = new ArrayList<>();

        /** 初始快照，首次需要时生成：{rx,ry,rz,0,0,0, hidden?1:0}。 */
        private float[] initial;

        @Override
        public String name() {
            return name;
        }

        @Override
        public float rotX() {
            return rx;
        }

        @Override
        public void rotX(float rad) {
            rx = rad;
        }

        @Override
        public float rotY() {
            return ry;
        }

        @Override
        public void rotY(float rad) {
            ry = rad;
        }

        @Override
        public float rotZ() {
            return rz;
        }

        @Override
        public void rotZ(float rad) {
            rz = rad;
        }

        @Override
        public float posX() {
            return ox;
        }

        @Override
        public void posX(float v) {
            ox = v;
        }

        @Override
        public float posY() {
            return oy;
        }

        @Override
        public void posY(float v) {
            oy = v;
        }

        @Override
        public float posZ() {
            return oz;
        }

        @Override
        public void posZ(float v) {
            oz = v;
        }

        @Override public float scaleX() { return sx; }
        @Override public float scaleY() { return sy; }
        @Override public float scaleZ() { return sz; }
        @Override public void scaleX(float value) { sx = value; }
        @Override public void scaleY(float value) { sy = value; }
        @Override public void scaleZ(float value) { sz = value; }
        @Override public void resetAnimationScale() { sx = sy = sz = 1.0F; }

        @Override
        public boolean hidden() {
            return !visible;
        }

        @Override
        public void hidden(boolean hidden) {
            visible = !hidden;
        }

        @Override
        public int ownCubeCount() {
            return quads.size();
        }

        @Override
        public List<? extends AnimBone> children() {
            return children;
        }

        @Override
        public AnimBone parent() {
            return parent;
        }

        @Override
        public float[] initialTransform() {
            if (initial == null) {
                initial = new float[]{initRx, initRy, initRz, 0.0F, 0.0F, 0.0F, 0.0F};
            }
            return initial;
        }
    }

    /** 每帧动画求值回调：直接改各 Node 的 rx/ry/rz（相对初始姿态的增量）。 */
    @FunctionalInterface
    public interface Anim {
        void apply(BedrockNativeModel model);
    }

    public final Node root = new Node();
    /** 骨骼名 → 节点，动画/持物定位按名字取。 */
    public final Map<String, Node> byName = new HashMap<>();
    public int texWidth = 64;

    final List<Node> drawOrder = new ArrayList<>();
    private final Matrix4f local = new Matrix4f();
    private final Quat4f q = new javax.vecmath.Quat4f(0, 0, 0, 1);
    private final Quat4f axis = new Quat4f(0, 0, 0, 1);
    private int quadCount;
    private float topPx, widthPx, turnWidthPx;

    public boolean hasGeometry() { return quadCount > 0; }
    public float topPx() { return topPx; }
    public float widthPx() { return widthPx; }
    /** 以脚底为旋转轴，给跟随鼠标转动的预览留出前后方向的空间。 */
    public float turnWidthPx() { return turnWidthPx; }

    private void compileDrawOrder() {
        ArrayDeque<Node> pending = new ArrayDeque<>();
        pending.push(root);
        while (!pending.isEmpty()) {
            Node node = pending.pop();
            drawOrder.add(node);
            quadCount += node.quads.size();
            for (int i = node.children.size() - 1; i >= 0; i--) pending.push(node.children.get(i));
        }
        updatePose();
        bindContactFaces();
        // 静止姿态最高点。模型原点在脚底上方 24px，模型空间 Y 向下。
        for (Node node : drawOrder) {
            Matrix4f m = node.pose;
            for (Quad quad : node.quads) {
                for (float[] v : quad.v) {
                    float y = m.m10 * v[0] + m.m11 * v[1] + m.m12 * v[2] + m.m13 * 16;
                    topPx = Math.max(topPx, 24.0F - y);
                    float x = m.m00 * v[0] + m.m01 * v[1] + m.m02 * v[2] + m.m03 * 16;
                    float z = m.m20 * v[0] + m.m21 * v[1] + m.m22 * v[2] + m.m23 * 16;
                    widthPx = Math.max(widthPx, 2 * Math.abs(x));
                    turnWidthPx = Math.max(turnWidthPx, x * x + z * z);
                }
            }
        }
        turnWidthPx = 2 * (float) Math.sqrt(turnWidthPx);
    }

    // 只匹配共同父空间中相接、完整覆盖的水平面，排除饰片、分离骨骼和旋转造型。
    private void bindContactFaces() {
        Node head = byName.getOrDefault("head", byName.getOrDefault("Head", byName.get("headRoot")));
        Node body = byName.getOrDefault("body", byName.getOrDefault("Body", byName.get("torso")));
        if (head == null || body == null || head.parent != body.parent
                || head.rx != 0 || head.ry != 0 || head.rz != 0
                || body.rx != 0 || body.ry != 0 || body.rz != 0) return;
        for (Quad top : body.quads) {
            if (top.faceIndex != 0 || top.thin) continue;
            for (Quad bottom : head.quads) {
                if (bottom.faceIndex != 1 || bottom.thin) continue;
                float y = bottom.v[0][1];
                if (Math.abs(body.py + top.v[0][1] - head.py - y) > 0.02F) continue;
                float x0 = bottom.v[1][0], x1 = bottom.v[0][0];
                float z0 = bottom.v[0][2], z1 = bottom.v[2][2];
                if (x0 >= x1 || z0 >= z1) continue;
                boolean covered = true;
                for (float[] v : top.v) {
                    float x = v[0] + body.px - head.px, z = v[2] + body.pz - head.pz;
                    if (x < x0 || x > x1 || z < z0 || z > z1) covered = false;
                }
                if (!covered) continue;
                top.contact = new Quad.Contact(head, y, x0, x1, z0, z1);
                break;
            }
        }
    }

    /** 对齐 BedrockPart.translateAndRotate。动画偏移在适配层已经转成像素。 */
    private void updateNode(Node n) {
        local.setIdentity();
        if (n.rz != 0 || n.ry != 0 || n.rx != 0) {
            q.set(0, 0, 0, 1);
            if (n.rz != 0) {
                axis.set(0, 0, (float) Math.sin(n.rz / 2), (float) Math.cos(n.rz / 2));
                q.mul(axis);
            }
            if (n.ry != 0) {
                axis.set(0, (float) Math.sin(n.ry / 2), 0, (float) Math.cos(n.ry / 2));
                q.mul(axis);
            }
            if (n.rx != 0) {
                axis.set((float) Math.sin(n.rx / 2), 0, 0, (float) Math.cos(n.rx / 2));
                q.mul(axis);
            }
            local.set(q);
        }
        // T * R * S：只缩放旋转矩阵的列，不缩放自身 pivot/动画位移。
        local.m00 *= n.sx; local.m10 *= n.sx; local.m20 *= n.sx;
        local.m01 *= n.sy; local.m11 *= n.sy; local.m21 *= n.sy;
        local.m02 *= n.sz; local.m12 *= n.sz; local.m22 *= n.sz;
        local.m03 = (n.px + n.ox) / 16.0F;
        local.m13 = (n.py + n.oy) / 16.0F;
        local.m23 = (n.pz + n.oz) / 16.0F;
        if (n.parent == null) n.pose.set(local);
        else n.pose.mul(n.parent.pose, local);
        n.drawn = n.visible && (n.parent == null || n.parent.drawn);
        n.scaled = n.sx != 1 || n.sy != 1 || n.sz != 1 || (n.parent != null && n.parent.scaled);
        n.pose.getRotationScale(n.normal);
        n.mirrored = false;
        n.singular = false;
        if (n.scaled) {
            float det = n.normal.determinant();
            if (!Float.isFinite(det)) {
                n.drawn = false;
                n.normal.setZero();
                return;
            }
            if (det == 0) {
                // 单轴零缩放仍可留下平面。用余子式保留未退化面的法线，禁止求逆。
                n.singular = true;
                Matrix4f m = n.pose;
                n.normal.m00 = m.m11*m.m22-m.m12*m.m21;
                n.normal.m01 = m.m12*m.m20-m.m10*m.m22;
                n.normal.m02 = m.m10*m.m21-m.m11*m.m20;
                n.normal.m10 = m.m02*m.m21-m.m01*m.m22;
                n.normal.m11 = m.m00*m.m22-m.m02*m.m20;
                n.normal.m12 = m.m01*m.m20-m.m00*m.m21;
                n.normal.m20 = m.m01*m.m12-m.m02*m.m11;
                n.normal.m21 = m.m02*m.m10-m.m00*m.m12;
                n.normal.m22 = m.m00*m.m11-m.m01*m.m10;
                // 两轴及以上坍缩时整棵子树都没有可绘制面积。
                n.drawn &= n.normal.m00 != 0 || n.normal.m01 != 0 || n.normal.m02 != 0
                        || n.normal.m10 != 0 || n.normal.m11 != 0 || n.normal.m12 != 0
                        || n.normal.m20 != 0 || n.normal.m21 != 0 || n.normal.m22 != 0;
                return;
            }
            n.mirrored = det < 0;
            try {
                n.normal.invert();
                n.normal.transpose();
            } catch (SingularMatrixException ignored) {
                n.drawn = false;
                n.normal.setZero();
            }
        }
    }

    void updatePose() {
        for (int i = 0; i < drawOrder.size(); i++) updateNode(drawOrder.get(i));
    }

    /** 装备层读取本帧已求值的骨骼矩阵。副本允许调用者调整挂点。 */
    public Matrix4f posedAttachment(String boneName) {
        Node bone = byName.get(boneName);
        return bone == null ? null : new Matrix4f(bone.pose);
    }

    /** 供没有先绘制模型的调用方使用，包含刚写入的动画与根节点变换。 */
    public Matrix4f attachMatrix(String boneName) {
        if (!byName.containsKey(boneName)) return null;
        updatePose();
        return posedAttachment(boneName);
    }

    /** 骨骼是否存在（用于 hasRightArm / hasArmPositioningModel 判定）。 */
    public boolean hasBone(String boneName) {
        return boneName != null && byName.containsKey(boneName);
    }
    public int texHeight = 64;
    /** 模型 id，仅用于日志。 */
    public String modelId = "";

    // 上游 BedrockCube.VERTEX_ORDER：6 面 × 4 顶点索引
    private static final int[][] VERTEX_ORDER = {
            {5, 4, 0, 1}, {2, 3, 7, 6}, {1, 0, 3, 2},
            {4, 5, 6, 7}, {0, 4, 7, 3}, {5, 1, 2, 6},
    };
    // UV_ORDER 的 i 对应 VERTEX_ORDER[i] 的面，权威面序 down/up/north/south/west/east
    private static final String[] FACE_ORDER = {"down", "up", "north", "south", "west", "east"};
    private static final int[][] UV_ORDER_NO_MIRROR = {
            {1, 2, 6, 7}, {2, 3, 7, 6}, {1, 2, 7, 8},
            {4, 5, 7, 8}, {0, 1, 7, 8}, {2, 4, 7, 8},
    };
    private static final int[][] UV_ORDER_MIRRORED = {
            {2, 1, 6, 7}, {3, 2, 7, 6}, {2, 1, 7, 8},
            {5, 4, 7, 8}, {4, 2, 7, 8}, {1, 0, 7, 8},
    };
    private static final float[] FACE_LIGHT = {0.62F, 1.0F, 0.82F, 0.86F, 0.78F, 0.78F};
    // MC Direction 序：DOWN,UP,NORTH,SOUTH,WEST,EAST → FaceUVsItem.getFace 映射的 JSON 面名
    // 上游 FaceUVsItem.getFace: EAST->west, WEST->east, UP->down, DOWN->up, N/S 不变
    private static final String[] PERFACE_JSON_KEY = {"up", "down", "north", "south", "east", "west"};

    // ---- build233：薄片双面识别规则（从 Elaina 模型经验抽象为引擎通用能力）----
    // 背景：cull BACK 对「厚实体」是正确的（背面本就该剔除），但对两类几何会造成
    // 可见缺陷，必须双面绘制。两类都靠渲染器的 alphaFunc(GREATER,0.1) 剔除透明面，
    // 只留贴图面，故双面不会让不透明主体白面穿透。

    /** 退化平面阈值：最薄维 <= 此值视为「厚度 0 平面」（顶点重合、一透明一贴图）。 */
    private static final float DEGENERATE_THICKNESS = 0.01F;
    /**
     * 旋转环薄片阈值：最薄维 <= 此值且长宽比 >= THIN_ASPECT 且绕 Y 旋转 >= 此角度，
     * 判定为「径向环片」（帽檐/裙撑/花环的支撑条）。小于此角度的是贴身直条，
     * 双面会露出内侧白面，故不标记。25° 是实测安全分界（45°/90°/135° 命中，
     * 0°/17.5°/20° 不命中）。
     */
    private static final float THIN_MAX_THICKNESS = 0.6F;
    private static final float THIN_MIN_ASPECT = 5.0F;
    private static final float RADIAL_MIN_ANGLE = 0.436F; // ≈ 25°
    /** TLM_NATIVE_PLANAR=0 仅用于 A/B 取证回退，默认开启退化平面双面。 */
    private static final boolean PLANAR_DOUBLE_SIDED =
            !"0".equals(System.getenv("TLM_NATIVE_PLANAR"));

    /**
     * 判断一个 cube 是否需要双面绘制（薄片装饰，cull BACK 会剔掉可见面）。
     *
     * <p>两类安全双面：
     * <ul>
     *   <li><b>退化平面</b>：某维厚度≈0（裙摆 [6,11,0]、白围裙 [2,11,0]、头发丝、
     *       睫毛）。两个面顶点重合、UV 不同（一透明一贴图），cull BACK 只留朝相机
     *       那面，被剔的裙片消失 → 白色三角撕裂。双面全画后 alpha test 剔透明面、
     *       只留贴图面 → 完整纯红裙（对齐上游，用户实机基准）。</li>
     *   <li><b>径向环片</b>：有厚度但很薄 + 绕 Y 大角度旋转（帽子花环 12 片、帽檐
     *       支撑条）。这些片绕轴拼成环，内侧面朝相机时被 cull 剔掉 → 花环破碎成
     *       黑白三角。双面后任意角度可见。</li>
     * </ul>
     * 不标记「有厚度且不旋转的贴身薄片」——它们双面会让内部白面穿透覆盖主体。
     *
     * @param size     cube 的 size（像素）
     * @param boneRy   cube 所属骨骼的初始 Y 旋转（弧度）
     */
    private static boolean needsDoubleSided(float[] size, float boneRy) {
        float mn = Math.min(Math.abs(size[0]), Math.min(Math.abs(size[1]), Math.abs(size[2])));
        float mx = Math.max(Math.abs(size[0]), Math.max(Math.abs(size[1]), Math.abs(size[2])));

        // 1) 退化平面：厚度≈0 即命中，不再要求 mx 下限（极小平面同样需要双面）。
        if (mn <= DEGENERATE_THICKNESS) {
            return PLANAR_DOUBLE_SIDED;
        }

        // 2) 径向环片：有厚度薄片 + 长宽比 + 绕 Y 大角度。
        if (mn <= THIN_MAX_THICKNESS && (mx / mn) >= THIN_MIN_ASPECT
                && Math.abs(boneRy) >= RADIAL_MIN_ANGLE) {
            return true;
        }
        return false;
    }

    private BedrockNativeModel() {}

    /**
     * 解析一份 Bedrock geo 文本。自动识别 1.10 legacy 与 1.12+ new 两种布局。
     * 解析失败抛异常，由调用方决定回落策略。
     */
    public static BedrockNativeModel parse(String json, String modelId) {
        JsonElement parsed = JsonParser.parseString(json);
        if (parsed == null || !parsed.isJsonObject()) {
            throw new IllegalArgumentException("geo 不是 JSON 对象");
        }
        JsonObject doc = parsed.getAsJsonObject();
        BedrockNativeModel model = new BedrockNativeModel();
        model.modelId = modelId == null ? "" : modelId;

        JsonArray bones;
        if (doc.has("minecraft:geometry") && doc.get("minecraft:geometry").isJsonArray()) {
            // new 布局：description.texture_width/height
            JsonObject geo = doc.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
            JsonObject desc = geo.get("description").getAsJsonObject();
            model.texWidth = positiveInt(desc, "texture_width", 64);
            model.texHeight = positiveInt(desc, "texture_height", 64);
            bones = geo.get("bones").getAsJsonArray();
        } else {
            // legacy 布局：根级 texturewidth/height，geometry.xxx
            JsonObject legacy = null;
            for (String key : doc.keySet()) {
                if (key.startsWith("geometry.") && doc.get(key).isJsonObject()) {
                    legacy = doc.getAsJsonObject(key);
                    break;
                }
            }
            if (legacy == null) throw new IllegalArgumentException("找不到 geometry");
            // legacy deco(): texture 尺寸可能在 geometry 根，也可能在 description
            if (legacy.has("description") && legacy.get("description").isJsonObject()) {
                JsonObject desc = legacy.getAsJsonObject("description");
                model.texWidth = positiveInt(desc, "texture_width", positiveInt(legacy, "texturewidth", 64));
                model.texHeight = positiveInt(desc, "texture_height", positiveInt(legacy, "textureheight", 64));
            } else {
                model.texWidth = positiveInt(legacy, "texturewidth", 64);
                model.texHeight = positiveInt(legacy, "textureheight", 64);
            }
            bones = legacy.get("bones").getAsJsonArray();
        }
        if (bones == null) throw new IllegalArgumentException("geometry 无 bones");

        // 名字只用于查找。每条声明都必须持有独立的变换和几何。
        record Source(JsonObject data, Node node) {}
        List<Source> sources = new ArrayList<>();
        for (JsonElement e : bones) {
            if (!e.isJsonObject()) continue;
            JsonObject b = e.getAsJsonObject();
            Node n = new Node();
            n.name = str(b, "name", "");
            float[] pivot = vec(b, "pivot", new float[]{0, 0, 0});
            n.rawPx = pivot[0];
            n.rawPy = pivot[1];
            n.rawPz = pivot[2];
            sources.add(new Source(b, n));
            model.byName.putIfAbsent(n.name, n);
        }
        // 导出器按子树排列重名骨骼。使用最近的前置同名父节点，前向引用仍可解析。
        // 例如 kurokoma_saki 的两簇 leftHair 有相反的旋转，各自带三个子节点。
        Map<String, Node> preceding = new HashMap<>();
        for (Source source : sources) {
            Node n = source.node();
            String parent = str(source.data(), "parent", "");
            Node p = parent.isEmpty() ? null : preceding.getOrDefault(parent, model.byName.get(parent));
            if (p == null || createsCycle(n, p)) {
                p = model.root;
                n.parent = model.root;
            } else {
                n.parent = p;
            }
            p.children.add(n);
            preceding.put(n.name, n);
            model.fillBone(n, source.data());
        }
        model.compileDrawOrder();
        return model;
    }

    private static boolean createsCycle(Node child, Node parent) {
        // 按连接顺序保持无环，尚未连接的节点 parent 为 null。
        for (Node n = parent; n != null; n = n.parent) {
            if (n == child) return true;
        }
        return false;
    }

    private void fillBone(Node n, JsonObject bone) {
        n.mirror = bool(bone, "mirror", false);
        float[] pivot = {n.rawPx, n.rawPy, n.rawPz};
        Node parent = n.parent;
        n.px = n.rawPx - parent.rawPx;
        n.py = parent == root ? 24.0F - pivot[1] : parent.rawPy - pivot[1];
        n.pz = n.rawPz - parent.rawPz;

        float[] rotation = vecOrNull(bone, "rotation");
        if (rotation != null) {
            n.rx = convertRotation(rotation[0]);
            n.ry = convertRotation(rotation[1]);
            n.rz = convertRotation(rotation[2]);
            n.initRx = n.rx;
            n.initRy = n.ry;
            n.initRz = n.rz;
        }

        JsonArray cubes = bone.has("cubes") && bone.get("cubes").isJsonArray()
                ? bone.get("cubes").getAsJsonArray() : null;
        if (cubes == null) return;

        for (JsonElement ce : cubes) {
            if (!ce.isJsonObject()) continue;
            JsonObject cube = ce.getAsJsonObject();
            boolean cubeMirror = cube.has("mirror") && cube.get("mirror").isJsonPrimitive()
                    && cube.get("mirror").getAsJsonPrimitive().isBoolean()
                    ? cube.get("mirror").getAsBoolean() : n.mirror; // deco(): 未显式声明则继承骨骼 mirror
            bakeCube(n, cube, pivot, cubeMirror);
        }
    }

    /**
     * 把一个 cube 烘焙成最多 6 个 quad，加入骨骼。
     * cube 若带 rotation，上游 NewModelReader 会建一个子 part —— 这里等价地
     * 建一个匿名子 Node 承载它，使旋转链在渲染时生效。
     */
    private void bakeCube(Node bone, JsonObject cube, float[] bonePivot, boolean mirror) {
        float[] origin = vec(cube, "origin", new float[]{0, 0, 0});
        float[] size = vec(cube, "size", new float[]{1, 1, 1});
        float inflate = num(cube, "inflate", 0.0F);
        float[] cubeRot = vecOrNull(cube, "rotation");
        // build233：统一走引擎通用薄片识别（退化平面 + 径向环片两类安全双面），
        // 规则与常量见 needsDoubleSided 的注释。保持纯原生渲染链，不引入 SauriaLib。
        boolean isThin = needsDoubleSided(size, bone.ry);

        Node target = bone;
        float[] effOrigin = origin;
        float[] effPivot = bonePivot;
        if (cubeRot != null) {
            // 上游：cubeRenderer.setPos(convertPivot(bone, cube, i)) + setRotationAngle(cubeRot)
            //        cube 顶点用 convertOrigin(cube, i)（相对 cube 自己的 pivot）
            Node cn = new Node();
            float[] cubePivot = vec(cube, "pivot", new float[]{0, 0, 0});
            for (int i = 0; i < 3; i++) {
                float v = (i == 1) ? (bonePivot[i] - cubePivot[i]) : (cubePivot[i] - bonePivot[i]);
                if (i == 0) cn.px = v; else if (i == 1) cn.py = v; else cn.pz = v;
            }
            cn.rx = convertRotation(cubeRot[0]);
            cn.ry = convertRotation(cubeRot[1]);
            cn.rz = convertRotation(cubeRot[2]);
            cn.initRx = cn.rx; cn.initRy = cn.ry; cn.initRz = cn.rz;
            cn.parent = bone;
            bone.children.add(cn);
            target = cn;
            effPivot = cubePivot;
            effOrigin = origin;
        }

        // convertOrigin：y = pivot - origin - size；x/z = origin - pivot
        float ox = effOrigin[0] - effPivot[0];
        float oy = effPivot[1] - effOrigin[1] - size[1];
        float oz = effOrigin[2] - effPivot[2];

        float[] lo = {ox - inflate, oy - inflate, oz - inflate};
        float[] hi = {ox + size[0] + inflate, oy + size[1] + inflate, oz + size[2] + inflate};
        float[][] vv = cubeVertices(lo, hi);

        JsonElement uvEl = cube.has("uv") ? cube.get("uv") : null;
        if (uvEl != null && uvEl.isJsonObject()) {
            // per-face UV（BedrockCubePerFace + FaceItem.getRotatedUVs）
            JsonObject faces = uvEl.getAsJsonObject();
            for (int i = 0; i < 6; i++) {
                String face = FACE_ORDER[i];
                String jsonKey = PERFACE_JSON_KEY[i];
                JsonElement fe = faces.get(jsonKey);
                if (fe == null || !fe.isJsonObject()) continue;
                JsonObject fo = fe.getAsJsonObject();
                JsonElement uvA = fo.get("uv");
                JsonElement uvS = fo.get("uv_size");
                if (uvA == null || uvS == null || !uvA.isJsonArray() || !uvS.isJsonArray()) continue;
                float u = uvA.getAsJsonArray().get(0).getAsFloat();
                float v = uvA.getAsJsonArray().get(1).getAsFloat();
                float du = uvS.getAsJsonArray().get(0).getAsFloat();
                float dv = uvS.getAsJsonArray().get(1).getAsFloat();
                // emptyFacesMask：uv_size == [0,0] 跳面
                if (Math.abs(du) < 1e-9F && Math.abs(dv) < 1e-9F) continue;
                int rot = fo.has("uv_rotation") && fo.get("uv_rotation").isJsonPrimitive()
                        ? fo.get("uv_rotation").getAsInt() : 0;
                float[][] uvs = faceUvInst(u, v, du, dv, rot);
                addQuad(target, vv, i, uvs, face, isThin);
            }
        } else if (uvEl != null && uvEl.isJsonArray() && uvEl.getAsJsonArray().size() >= 2) {
            // box UV（BedrockCubeBox 的 uvs[] + UV_ORDER）
            float u = uvEl.getAsJsonArray().get(0).getAsFloat();
            float v = uvEl.getAsJsonArray().get(1).getAsFloat();
            float dx = (float) Math.floor(size[0]);
            float dy = (float) Math.floor(size[1]);
            float dz = (float) Math.floor(size[2]);
            float[] uvArr = {
                    u, u + dz, u + dz + dx, u + dz + dx + dx,
                    u + dz + dx + dz, u + dz + dx + dz + dx,
                    v, v + dz, v + dz + dy,
            };
            int[][] order = mirror ? UV_ORDER_MIRRORED : UV_ORDER_NO_MIRROR;
            for (int i = 0; i < 6; i++) {
                int a = order[i][0], b = order[i][1], c = order[i][2], d = order[i][3];
                // compile(): v0->(uvs[b],uvs[c]), v1->(uvs[a],uvs[c]), v2->(uvs[a],uvs[d]), v3->(uvs[b],uvs[d])
                float[][] uvs = {
                        {uvArr[b] / texWidth, uvArr[c] / texHeight},
                        {uvArr[a] / texWidth, uvArr[c] / texHeight},
                        {uvArr[a] / texWidth, uvArr[d] / texHeight},
                        {uvArr[b] / texWidth, uvArr[d] / texHeight},
                };
                addQuad(target, vv, i, uvs, FACE_ORDER[i], isThin);
            }
        }
    }

    private void addQuad(Node node, float[][] vv, int faceIdx, float[][] uvs, String face, boolean thin) {
        Quad q = new Quad();
        int[] vo = VERTEX_ORDER[faceIdx];
        for (int k = 0; k < 4; k++) {
            q.v[k] = vv[vo[k]].clone();
            q.uv[k] = uvs[k].clone();
        }
        q.light = FACE_LIGHT[faceIdx];
        q.face = face;
        q.faceIndex = faceIdx;
        q.thin = thin;
        node.hasThin |= thin;
        node.quads.add(q);
    }

    /** BedrockCubeBox.prepareVertices 的 8 顶点（像素空间，Y 向上）。 */
    private static float[][] cubeVertices(float[] lo, float[] hi) {
        float[][] v = new float[8][];
        v[0] = new float[]{lo[0], lo[1], lo[2]}; // X1 Y1 Z1
        v[1] = new float[]{hi[0], lo[1], lo[2]}; // X2 Y1 Z1
        v[2] = new float[]{hi[0], hi[1], lo[2]}; // X2 Y2 Z1
        v[3] = new float[]{lo[0], hi[1], lo[2]}; // X1 Y2 Z1
        v[4] = new float[]{lo[0], lo[1], hi[2]}; // X1 Y1 Z2
        v[5] = new float[]{hi[0], lo[1], hi[2]}; // X2 Y1 Z2
        v[6] = new float[]{hi[0], hi[1], hi[2]}; // X2 Y2 Z2
        v[7] = new float[]{lo[0], hi[1], hi[2]}; // X1 Y2 Z2
        return v;
    }

    /** FaceItem.getRotatedUVs：返回 [右上,左上,左下,右下] 的 4 组 UV。 */
    private float[][] faceUvInst(float u, float v, float du, float dv, int rot) {
        float u1 = u / texWidth, v1 = v / texHeight;
        float u2 = (u + du) / texWidth, v2 = (v + dv) / texHeight;
        return faceUvSized(u1, v1, u2, v2, rot);
    }

    private static float[][] faceUvSized(float u1, float v1, float u2, float v2, int rot) {
        // 右上(u2,v1) 左上(u1,v1) 左下(u1,v2) 右下(u2,v2)
        return switch (rot) {
            case 90 -> new float[][]{{u1, v1}, {u1, v2}, {u2, v2}, {u2, v1}};
            case 180 -> new float[][]{{u1, v2}, {u2, v2}, {u2, v1}, {u1, v1}};
            case 270 -> new float[][]{{u2, v2}, {u2, v1}, {u1, v1}, {u1, v2}};
            default -> new float[][]{{u2, v1}, {u1, v1}, {u1, v2}, {u2, v2}};
        };
    }

    private static float convertRotation(float degree) {
        return (float) (degree * Math.PI / 180.0);
    }

    private static int positiveInt(JsonObject o, String key, int fallback) {
        try {
            if (!o.has(key)) return fallback;
            int v = o.get(key).getAsInt();
            return v > 0 ? v : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    private static float num(JsonObject o, String key, float fallback) {
        try {
            return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsFloat() : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    private static boolean bool(JsonObject o, String key, boolean fallback) {
        try {
            if (o.has(key) && o.get(key).isJsonPrimitive() && o.get(key).getAsJsonPrimitive().isBoolean())
                return o.get(key).getAsBoolean();
        } catch (Exception ignored) {
        }
        return fallback;
    }

    private static String str(JsonObject o, String key, String fallback) {
        try {
            return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    private static float[] vec(JsonObject o, String key, float[] fallback) {
        float[] r = vecOrNull(o, key);
        return r == null ? fallback : r;
    }

    private static float[] vecOrNull(JsonObject o, String key) {
        try {
            JsonElement e = o.get(key);
            if (e == null || !e.isJsonArray()) return null;
            JsonArray a = e.getAsJsonArray();
            float[] r = new float[a.size()];
            for (int i = 0; i < a.size(); i++) r[i] = a.get(i).getAsFloat();
            return r;
        } catch (Exception e) {
            return null;
        }
    }
}
