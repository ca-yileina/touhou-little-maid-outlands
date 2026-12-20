#!/usr/bin/env python3
"""离线验证「手持物挂点」——把剑按 LayerMaidEquipment 的同一套数学画到模型上。

用法：
    python3 tools/check_held_item.py <geo.json> <texture.png> <out.png> \
            [--bone armRight] [--scale 30] [--yaw 20] [--hand]

数学链路（与 Java 侧逐项对应）：

  1. 手心点 hand：取 arm 骨骼的 pivot（SauriaLib GeoBone.rotationPoint = geo pivot，
     像素单位）。定位骨骼（*PositioningBone / *Locator，可无 cube）同样适用 ——
     这正是产品 LayerMaidEquipment#handPose 的 v114 语义；v102 的「cube 最低顶点
     +0.8」估算早已废弃，且会让无 cube 的定位骨骼直接失败。
  2. 骨骼链变换：JSON 空间下 v -> R*(v - pivot) + pivot 逐级复合，
     等价于 SauriaLib MatrixStack 的 translate/moveToPivot/rotate。
  3. 物品帧：T(hand) · R_bone · Rx(-90) · Ry(180) · T(offset)，offset 对齐
     产品常量：定位骨骼 (0, HELD_TY, -0.0625)，普通手臂 (±1/16, HELD_TY, HELD_TZ)。
     变换顺序照抄上游 LayerMaidHeldItem，但 HELD_TZ 的符号按 SauriaLib 的
     y-up 空间修正（上游 y-down 的 -0.525 在这里是 +0.525）。
  4. 剑本体：item/handheld 的 thirdperson_righthand 显示变换
     rotation [0,-90,55] / translation [0,4,0.5] / scale 0.85，
     几何取 2x16x1 像素的薄片（贴图坐标对应钻石剑在 atlas 里的位置）。

输出：模型原色 + 半透明剑身，用来判断剑是否还插在裙摆/大腿里。
"""
import math
import sys

from PIL import Image, ImageDraw

sys.path.insert(0, __file__.rsplit("/", 1)[0])
from render_geo_preview import (  # noqa: E402
    FACES, apply, json_rot, load_geo, mat_mul, rot_matrix,
)

HAND_BONES = ("armRightPositioningBone", "armRight", "RightArm", "RightForeArm")

# LayerMaidHeldItem 的局部偏移。HELD_TZ 符号与上游字面值相反：
# 上游 y-down 空间里 -0.525 表示「沿手臂向下」，SauriaLib 是 y-up，
# 经 Rx(-90) 后世界 Y 偏移 = -z，所以要写 +0.525 才落到手心。
HELD_TY = 0.125
HELD_TZ = 0.525


def is_positioning(bone):
    """与产品 handPose 一致：命名定位骨骼或无 cube 的骨骼走定位分支。"""
    name = bone.get("name") or ""
    named = (name.endswith("PositioningBone") or name.endswith("Locator")
             or name.endswith("Hand"))
    return named or not (bone.get("cubes") or [])


def find_bone(bones, name, parent_rot=None, parent_pos=None, chain=None):
    """深度优先找骨骼，同时返回 (骨骼, 父旋转, 父位置, 祖先链)。"""
    for b in bones:
        if b.get("name") == name:
            return b, chain or []
        hit = find_bone(b.get("children", []) or [], name,
                        None, None, (chain or []) + [b])
        if hit:
            return hit
    return None


def bone_transform(chain, bone):
    """返回 (旋转矩阵, 平移)，即把骨骼局部坐标送到模型空间的变换。"""
    m = [[1, 0, 0], [0, 1, 0], [0, 0, 1]]
    pos = [0.0, 0.0, 0.0]
    for b in list(chain) + [bone]:
        pivot = b.get("pivot", [0, 0, 0])
        rb = json_rot(b.get("rotation", [0, 0, 0]))
        m2 = mat_mul(m, rb)
        off = [pivot[i] - sum(rb[i][k] * pivot[k] for k in range(3)) for i in range(3)]
        off = apply(m, off)
        pos = [off[i] + pos[i] for i in range(3)]
        m = m2

    def xf(p):
        d = apply(m, p)
        return [d[0] + pos[0], d[1] + pos[1], d[2] + pos[2]]
    return xf, m


def hand_point(bone):
    """手心 = 骨骼 pivot（像素），对应 SauriaLib GeoBone.rotationPoint。

    GeoBone.setPivotX 直接写 rotationPointX，GeoBuilder 从 geo 的 pivot 载入；
    产品 handPose 取 rotationPoint * PX 再送骨骼链矩阵。无 cube 的定位骨骼
    同样有 pivot，因此这里不再依赖 cube 顶点。
    """
    pivot = bone.get("pivot")
    if not pivot:
        return None
    return [float(pivot[0]), float(pivot[1]), float(pivot[2])]


def main():
    a = sys.argv[1:]
    if len(a) < 3:
        raise SystemExit(__doc__)
    geo_path, tex_path, out_path = a[0], a[1], a[2]
    bone_name = None
    scale, yaw, draw_hand = 26.0, 20.0, False
    i = 3
    while i < len(a):
        if a[i] == "--bone":
            bone_name = a[i + 1]; i += 2
        elif a[i] == "--scale":
            scale = float(a[i + 1]); i += 2
        elif a[i] == "--yaw":
            yaw = float(a[i + 1]); i += 2
        elif a[i] == "--hand":
            draw_hand = True; i += 1
        else:
            i += 1

    bones, tw, th = load_geo(geo_path)
    names = [bone_name] if bone_name else list(HAND_BONES)
    hit = None
    for nm in names:
        hit = find_bone(bones, nm)
        if hit:
            break
    if not hit:
        raise SystemExit("找不到手臂骨骼 %s" % names)
    bone, chain = hit
    xf, m = bone_transform(chain, bone)
    hp = hand_point(bone)
    if hp is None:
        raise SystemExit("骨骼 %s 没有 cube" % bone.get("name"))
    # hp 是模型单位(像素)，折算成方块 —— 与 Java 侧 hx/16 一致
    hand_world = [v / 16.0 for v in xf(hp)]

    # ── 物品帧：T(hand) · R_bone · Rx(-90) · Ry(180) · T(offset) ──
    # offset 对齐产品 LayerMaidEquipment BEDROCK 两分支：
    #   定位骨骼 → (0, HELD_TY, -0.0625)
    #   普通手臂 → (+1/16 右手, HELD_TY, HELD_TZ=+0.525)
    if is_positioning(bone):
        off = [0.0, HELD_TY, -0.0625]
    else:
        off = [1.0 / 16.0, HELD_TY, HELD_TZ]
    Rxs = rot_matrix(-90.0, 0, 0)
    Rys = rot_matrix(0, 180.0, 0)
    frame = mat_mul(mat_mul(m, Rxs), Rys)
    # JSON 空间的 y 是反的，镜像后 X 旋转等价于 -X；这里直接按数值复现，
    # 与 Java 侧 GlStateManager.rotate 序列一致（Java 在 y 向下的模型空间里转）。
    transl = apply(frame, off)
    origin = [hand_world[kk] + transl[kk] for kk in range(3)]
    # 物品自身显示变换：rotation [0,-90,55]，translation [0,4,0.5]/16，scale .85
    Rdisp = mat_mul(rot_matrix(0, -90.0, 0), rot_matrix(0, 0, 55.0))
    item_rot = mat_mul(frame, Rdisp)
    item_org = [origin[kk] + apply(item_rot, [0, 4 / 16.0, 0.5 / 16.0])[kk] for kk in range(3)]
    S = 0.85

    def place(p):
        d = [p[0] * S, p[1] * S, p[2] * S]
        d = apply(item_rot, d)
        return [d[kk] + item_org[kk] for kk in range(3)]

    # 剑：1/16 宽、16/16 长、1/16 厚，沿 +y 伸出（item/handheld 的几何语义）
    sword_pts = [place([x, y, 0]) for x in (-0.5 / 16, 0.5 / 16) for y in (0.0, 1.0)]

    # bug 修复：此前 sword_pts 算出来后从未画进图里，--hand 与不带 --hand
    # 产出的 PNG 字节完全相同，等于给了张「什么都没验证」的假证据。
    # 现在把剑根→剑尖作为红色线段、挂点作为黄色标记传给 render_geo_preview
    # （它原生支持 --seg / --marker），并把方块单位 ×16 换回像素模型空间。
    def px(v):
        return ",".join(f"{x * 16.0:.4f}" for x in v)

    import importlib
    rg = importlib.import_module("render_geo_preview")
    sys.argv = ["x", geo_path, tex_path, out_path,
                "--scale", str(scale), "--yaw", str(yaw),
                "--seg", px(sword_pts[0]) + "," + px(sword_pts[3]),
                "--marker", px(hand_world)]
    rg.main()

    print("手臂骨骼 = %s（祖先链 %s）" % (bone.get("name"), [b.get("name") for b in chain]))
    print("手心(模型空间) = %s -> 世界 %s" % ([round(v, 2) for v in hp],
                                        [round(v, 2) for v in hand_world]))
    print("物品原点(世界) = %s" % [round(v, 2) for v in origin])
    print("剑根 = %s" % [round(v, 2) for v in sword_pts[0]])
    print("剑尖 = %s" % [round(v, 2) for v in sword_pts[3]])


if __name__ == "__main__":
    main()
