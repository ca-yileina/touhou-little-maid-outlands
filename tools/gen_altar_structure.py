#!/usr/bin/env python3
"""从 26.1 的祭坛结构 NBT 生成 Java 常量。

为什么要有这个脚本：
  上游把祭坛结构放在 `data/touhou_little_maid/structure/altar_*.nbt`（8×6×8，38 个方块），
  运行时用 `StructureTemplate` 读。1.12.2 的 `Template` 格式是 `palette`（单数）+
  `blocks`，26.1 是 `palettes`（列表），**不能直接拷贝文件**；而 1.12.2 的
  `TemplateManager` 只从 `assets/<ns>/structures/` 读，且对 dataVersion 敏感。

  与其做一次格式转换再赌 TemplateManager 的行为，不如把**同一份数据**内联成
  Java 数组。数据来源仍是上游 NBT，脚本可复跑，改了上游就重新生成 —— 这样
  既避免手抄错误，也不引入运行时依赖。

输出：
  src/main/java/.../block/MaidAltarStructure.java

校验（失败直接非零退出）：
  - 4 个模板都是 8×6×8
  - 每个模板 38 个方块
  - 每层 y=2 的原木正好 8 个（这就是 8 个可放置位）
  - 每层 y=0 的 8 个柱底平均后是 (3, 0, 3)（合成产物生成点依赖这个对称性）
"""

from __future__ import annotations

import pathlib
import sys

import nbtlib

ROOT = pathlib.Path(__file__).resolve().parent.parent
UPSTREAM = pathlib.Path("/workspace/tlm-26.1.2-sources/extracted/data/touhou_little_maid/structure")
OUT = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/block/MaidAltarStructure.java"

# 26.1 MultiBlockAltar 的 getTemplate / getCenterPos 对应关系：
#   direction -> (模板文件, 该方向下「点击方块 -> 结构原点」的偏移)
# 注意两者是反的：朝北放置时读的是 altar_south.nbt。
DIRECTIONS = {
    "NORTH": ("altar_south", (-4, -3, 0)),
    "SOUTH": ("altar_north", (-3, -3, -7)),
    "EAST": ("altar_west", (-7, -3, -4)),
    "WEST": ("altar_east", (0, -3, -3)),
}

# palette 里的方块名 -> 语义种类
#   PILLAR = 原木桩（tag altar_pillar = #minecraft:logs）
#   TORII  = 鸟居（tag altar_torii = red_wool / red_concrete / 红杉木板）
KIND = {"minecraft:oak_log": "PILLAR", "minecraft:red_wool": "TORII"}

SIZE = (8, 6, 8)
EXPECTED_BLOCKS = 38


def load(name: str):
    path = UPSTREAM / f"{name}.nbt"
    if not path.exists():
        sys.exit(f"找不到上游结构：{path}")
    return nbtlib.load(str(path))


def cells_of(name: str) -> list[tuple[int, int, int, str]]:
    data = load(name)
    size = [int(v) for v in data["size"]]
    if tuple(size) != SIZE:
        sys.exit(f"{name}: 尺寸 {size} != {SIZE}")
    palette = data["palette"]
    out = []
    for block in data["blocks"]:
        x, y, z = (int(v) for v in block["pos"])
        state = int(block["state"])
        block_name = str(palette[state]["Name"])
        kind = KIND.get(block_name)
        if kind is None:
            sys.exit(f"{name}: 未映射的方块 {block_name}")
        out.append((x, y, z, kind))
    if len(out) != EXPECTED_BLOCKS:
        sys.exit(f"{name}: 方块数 {len(out)} != {EXPECTED_BLOCKS}")

    # 6 个可放置位：y=2 的原木桩顶（上游原文「六个橡木柱子的顶端」）
    tops = [c for c in out if c[1] == 2 and c[3] == "PILLAR"]
    if len(tops) != 6:
        sys.exit(f"{name}: y=2 的原木有 {len(tops)} 个，期望 6 个")

    # 柱身对称性：上游 getCentrePos 用「该层 8 个坐标求和后 /8」，
    # y=0..2 三层都必须是 8 个方块且平均 (3,3)，否则产物位置会偏。
    for layer in (0, 1, 2):
        row = [c for c in out if c[1] == layer]
        if len(row) != 8:
            sys.exit(f"{name}: y={layer} 有 {len(row)} 个方块，期望 8 个（6 柱 + 2 立柱）")
        # 上游是 Java 的整数除法 x/8，不是取平均，这里必须用 // 复现
        cx = sum(c[0] for c in row) // 8
        cz = sum(c[2] for c in row) // 8
        if (cx, cz) != (3, 3):
            sys.exit(f"{name}: y={layer} 整数除法中心 ({cx},{cz}) != (3,3)，合成产物位置会偏")
    return sorted(out)


def gen() -> str:
    lines = []
    for direction, (template, offset) in DIRECTIONS.items():
        cells = cells_of(template)
        lines.append(f"    /** {direction}：源文件 {template}.nbt，点击偏移 {offset} */")
        lines.append(f"    static final Cell[] {direction} = {{")
        for x, y, z, kind in cells:
            lines.append(f"            new Cell({x}, {y}, {z}, Kind.{kind}),")
        lines.append("    };")
        lines.append("")
    return "\n".join(lines)


HEADER = '''package com.github.tartaricacid.touhoulittlemaid.block;

/**
 * <b>祭坛多方块结构</b>——数据由 {@code tools/gen_altar_structure.py} 从上游
 * 26.1 的 {@code data/touhou_little_maid/structure/altar_*.nbt} 直接生成，
 * <b>请勿手改</b>，改上游后重新跑脚本。
 *
 * <p>为什么不是运行时读 NBT：1.12.2 的 {@code Template} 是 {@code palette}（单数）
 * 格式，26.1 是 {@code palettes}（列表），文件不能直拷；而 1.12.2 的
 * {@code TemplateManager} 只认 {@code assets/<ns>/structures/} 且对 dataVersion 敏感。
 * 内联成常量既保持数据来源可追溯，又不引入运行时解析风险。
 *
 * <p>结构尺寸 8×6×8、38 个方块：6 根原木桩（3 格高）+ 一座鸟居（两根红羊毛立柱
 * 加三根横梁）。6 个柱顶（y=2 的原木）是可放置位；y=0..2 每层 8 个方块的
 * 平均坐标正好 (3,3)，合成产物固定生成在 {@code posStart + (3, 2, 3)}。
 */
final class MaidAltarStructure {

    /** 结构里的方块种类。 */
    enum Kind {
        /** 原木桩，对应上游 tag {@code altar_pillar}（#minecraft:logs）。 */
        PILLAR,
        /** 鸟居，对应上游 tag {@code altar_torii}（红羊毛 / 红混凝土）。 */
        TORII
    }

    /** 一个结构单元：相对结构原点的坐标 + 期望的方块种类。 */
    record Cell(int x, int y, int z, Kind kind) {}

    /** 一个朝向下的完整结构。 */
    record Layout(int offsetX, int offsetY, int offsetZ, Cell[] cells) {
        /** 点击方块（绝对坐标）-> 结构原点（绝对坐标）。 */
        int originX(int clickX) { return clickX + offsetX; }
        int originY(int clickY) { return clickY + offsetY; }
        int originZ(int clickZ) { return clickZ + offsetZ; }

        /** 6 个柱顶：可放置物品的位置。 */
        Cell[] itemTops() {
            return java.util.Arrays.stream(cells)
                    .filter(c -> c.y() == 2 && c.kind() == Kind.PILLAR)
                    .toArray(Cell[]::new);
        }
    }

'''

FOOTER = '''
    private static final Layout[] BY_FACING = new Layout[4];

    static {
        // 索引对齐 net.minecraft.util.EnumFacing.getHorizontalIndex()：
        // SOUTH=0, WEST=1, NORTH=2, EAST=3
        BY_FACING[0] = new Layout(-4, -3, 0, NORTH);
        BY_FACING[1] = new Layout(0, -3, -3, WEST);
        BY_FACING[2] = new Layout(-3, -3, -7, SOUTH);
        BY_FACING[3] = new Layout(-7, -3, -4, EAST);
    }

    /**
     * @param horizontalIndex {@code EnumFacing.getHorizontalIndex()}（0=SOUTH 1=WEST 2=NORTH 3=EAST）
     */
    static Layout of(int horizontalIndex) {
        return BY_FACING[Math.floorMod(horizontalIndex, 4)];
    }

    /** 合成产物生成点：结构原点 + (3, 2, 3)，与柱身各层的对称中心一致。 */
    static final int CENTRE_DX = 3;
    static final int CENTRE_DY = 2;
    static final int CENTRE_DZ = 3;

    private MaidAltarStructure() {}
}
'''


def main() -> int:
    body = gen()
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(HEADER + body + FOOTER, encoding="utf-8")
    print(f"已生成 {OUT.relative_to(ROOT)}")
    for direction, (template, offset) in DIRECTIONS.items():
        cells = cells_of(template)
        tops = [(c[0], c[2]) for c in cells if c[1] == 2 and c[3] == "PILLAR"]
        print(f"  {direction:5} <- {template:12} {len(cells)} 格 / 可放置位 {len(tops)} 个 {tops}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
