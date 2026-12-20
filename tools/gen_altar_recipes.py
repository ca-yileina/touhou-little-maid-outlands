#!/usr/bin/env python3
"""从 26.1 的 44 个祭坛配方生成 Java 常量表。

数据来源：`data/touhou_little_maid/recipe/altar_recipe/*.json`

要做两件事：
  1. 把 `#c:xxx` / `#minecraft:xxx` 这类 tag 映射到 1.12.2 的 **OreDictionary**。
     1.12.2 没有 tag 系统，OreDictionary 是唯一的等价物，语义一致。
  2. 把 `minecraft:xxx` 显式物品映射到 1.12.2 的 Blocks/Items。
     其中有两个 26.1 才有、1.12.2 没有的物品，必须替代（见 SUBSTITUTE）。

只输出「产物在本工程里真实存在」的配方：产物是未移植方块时跳过，
否则合成出来会变成空气。跳过的清单会在结尾打印，报告里逐项说明。
"""

from __future__ import annotations

import json
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
UPSTREAM = pathlib.Path("/workspace/tlm-26.1.2-sources/extracted/data/touhou_little_maid/recipe/altar_recipe")
OUT = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/crafting/AltarRecipes.java"

# ---------------------------------------------------------------------------
# tag -> 1.12.2 OreDictionary 名
# 一个 tag 可能对应多个 ore 名（任一命中即可），例如「鱼」在 1.12 分成生熟两个表。
# ---------------------------------------------------------------------------
TAG_TO_ORES: dict[str, list[str]] = {
    "#minecraft:planks": ["plankWood"],
    "#minecraft:logs": ["logWood"],
    "#minecraft:wool": ["wool"],
    "#minecraft:wool_carpets": ["carpet"],
    "#minecraft:fishes": ["listAllfishraw", "listAllfishcooked"],
    "#c:rods/wooden": ["stickWood"],
    "#c:obsidians": ["obsidian"],
    "#c:ingots/iron": ["ingotIron"],
    "#c:ingots/gold": ["ingotGold"],
    "#c:gems/diamond": ["gemDiamond"],
    "#c:gems/emerald": ["gemEmerald"],
    "#c:gems/lapis": ["gemLapis"],
    "#c:dusts/redstone": ["dustRedstone"],
    "#c:nuggets/gold": ["nuggetGold"],
    "#c:dyes/red": ["dyeRed"],
    "#c:dyes/cyan": ["dyeCyan"],
    "#c:dyes/black": ["dyeBlack"],
    "#c:dyes/white": ["dyeWhite"],
    "#c:dyes/yellow": ["dyeYellow"],
    "#c:dyes/orange": ["dyeOrange"],
    "#c:dyes/lime": ["dyeLime"],
    "#c:dyes/blue": ["dyeBlue"],
    "#c:crops/nether_wart": ["cropNetherWart"],
    "#c:feathers": ["feather"],
    "#c:ender_pearls": ["enderpearl"],
    "#c:chests/wooden": ["chestWood"],
    "#c:glass_panes": ["glassPane"],
}

# ---------------------------------------------------------------------------
# tag 的具体物品兜底
#
# 实测（run-server-headless 自检）：1.12.2 的 OreDictionary 里，下面这几个名字
# **存在但条目为空** —— getOreNames() 列得出来，getOres() 却是 size=0：
#   carpet / glassPane / listAllfishraw / listAllfishcooked
# 只写 ore 名的话，对应配方在游戏里永远合不出来，而且没有任何报错。
# 因此每个 tag 都配一组具体物品兜底：优先走 ore（兼容其它模组的等价物），
# ore 空时才用兜底。32767 = OreDictionary.WILDCARD_VALUE，表示任意 meta。
# ---------------------------------------------------------------------------
WILDCARD = 32767

TAG_FALLBACK: dict[str, list[str]] = {
    "#minecraft:planks": [f"new ItemStack(Blocks.PLANKS, 1, {WILDCARD})"],
    "#minecraft:logs": [f"new ItemStack(Blocks.LOG, 1, {WILDCARD})"],
    "#minecraft:wool": [f"new ItemStack(Blocks.WOOL, 1, {WILDCARD})"],
    "#minecraft:wool_carpets": [f"new ItemStack(Blocks.CARPET, 1, {WILDCARD})"],
    "#minecraft:fishes": ["new ItemStack(Items.FISH, 1, 0)", "new ItemStack(Items.COOKED_FISH, 1, 0)"],
    "#c:rods/wooden": ["new ItemStack(Items.STICK)"],
    "#c:obsidians": ["new ItemStack(Blocks.OBSIDIAN)"],
    "#c:ingots/iron": ["new ItemStack(Items.IRON_INGOT)"],
    "#c:ingots/gold": ["new ItemStack(Items.GOLD_INGOT)"],
    "#c:gems/diamond": ["new ItemStack(Items.DIAMOND)"],
    "#c:gems/emerald": ["new ItemStack(Items.EMERALD)"],
    "#c:gems/lapis": ["new ItemStack(Items.DYE, 1, 4)"],
    "#c:dusts/redstone": ["new ItemStack(Items.REDSTONE)"],
    "#c:nuggets/gold": ["new ItemStack(Items.GOLD_NUGGET)"],
    "#c:dyes/red": ["new ItemStack(Items.DYE, 1, 1)"],
    "#c:dyes/cyan": ["new ItemStack(Items.DYE, 1, 6)"],
    "#c:dyes/black": ["new ItemStack(Items.DYE, 1, 0)"],
    "#c:dyes/white": ["new ItemStack(Items.DYE, 1, 15)"],
    "#c:dyes/yellow": ["new ItemStack(Items.DYE, 1, 11)"],
    "#c:dyes/orange": ["new ItemStack(Items.DYE, 1, 14)"],
    "#c:dyes/lime": ["new ItemStack(Items.DYE, 1, 10)"],
    "#c:dyes/blue": ["new ItemStack(Items.DYE, 1, 4)"],
    "#c:crops/nether_wart": ["new ItemStack(Items.NETHER_WART)"],
    "#c:feathers": ["new ItemStack(Items.FEATHER)"],
    "#c:ender_pearls": ["new ItemStack(Items.ENDER_PEARL)"],
    "#c:chests/wooden": ["new ItemStack(Blocks.CHEST)"],
    "#c:glass_panes": ["new ItemStack(Blocks.GLASS_PANE)"],
}

# ---------------------------------------------------------------------------
# 显式物品 -> 1.12.2 构造表达式
# ---------------------------------------------------------------------------
WOOL_META = {
    "white": 0, "orange": 1, "magenta": 2, "light_blue": 3, "yellow": 4, "lime": 5,
    "pink": 6, "gray": 7, "silver": 8, "cyan": 9, "purple": 10, "blue": 11,
    "brown": 12, "green": 13, "red": 14, "black": 15,
}

ITEMS: dict[str, str] = {
    "minecraft:paper": "new ItemStack(Items.PAPER)",
    "minecraft:hay_block": "new ItemStack(Blocks.HAY_BLOCK)",
    "minecraft:quartz_block": "new ItemStack(Blocks.QUARTZ_BLOCK)",
    "minecraft:ender_eye": "new ItemStack(Items.ENDER_EYE)",
    "minecraft:coal": "new ItemStack(Items.COAL, 1, 0)",
    "minecraft:clay_ball": "new ItemStack(Items.CLAY_BALL)",
    "minecraft:blaze_powder": "new ItemStack(Items.BLAZE_POWDER)",
    "minecraft:sugar": "new ItemStack(Items.SUGAR)",
    "minecraft:shield": "new ItemStack(Items.SHIELD)",
    "minecraft:note_block": "new ItemStack(Blocks.NOTEBLOCK)",
    "minecraft:granite": "new ItemStack(Blocks.STONE, 1, 1)",
    "minecraft:book": "new ItemStack(Items.BOOK)",
    "minecraft:lever": "new ItemStack(Blocks.LEVER)",
    "minecraft:hopper": "new ItemStack(Blocks.HOPPER)",
    "touhou_little_maid:film": "new ItemStack(MaidItems.FILM)",
}

# 26.1 有、1.12.2 没有的物品。用最近的等价物替代，报告里单独说明。
SUBSTITUTE: dict[str, tuple[str, str]] = {
    # 1.14 才加入竹子；甘蔗同为「植物纤维」，且是 1.12 唯一可再生的同类材料
    "minecraft:bamboo": ("new ItemStack(Items.REEDS)", "甘蔗"),
    # 1.14 才加入木桶；木桶 = 可容纳物品的木制容器，用箱子替代
    "minecraft:barrel": ("new ItemStack(Blocks.CHEST)", "箱子"),
}

# 产物是可产出的物品 id（由 MaidItems.REGISTERED_IDS 提供）
SKIP_RECIPES: dict[str, str] = {
    "spawn_box": "产物是 EntityBox（女仆魔盒），该实体尚未移植",
}


def registered_result_ids() -> set[str]:
    src = (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/registry/MaidItems.java").read_text(encoding="utf-8")
    m = re.search(r"REGISTERED_IDS\s*=\s*List\.of\((.*?)\);", src, re.S)
    if not m:
        sys.exit("MaidItems.java 里找不到 REGISTERED_IDS")
    return set(re.findall(r'"([a-z0-9_]+)"', m.group(1)))


def ing_expr(raw: str) -> tuple[str, str]:
    """返回 (Java 表达式, 人类可读标签)。映射不到直接退出，避免静默丢配方。"""
    if raw.startswith("#"):
        ores = TAG_TO_ORES.get(raw)
        if ores is None:
            sys.exit(f"tag 未映射：{raw}（请在 TAG_TO_ORES 里补上对应的 OreDictionary 名）")
        args = ", ".join(f'"{o}"' for o in ores)
        fallbacks = TAG_FALLBACK.get(raw)
        if fallbacks is None:
            sys.exit(f"tag 缺少具体物品兜底：{raw}（1.12.2 的 ore 条目可能是空的）")
        fb = ", ".join(fallbacks)
        return f'Ing.ore("{raw}", new String[]{{{args}}}, new ItemStack[]{{{fb}}})', raw

    expr = ITEMS.get(raw)
    if expr is not None:
        return f'Ing.item({expr}, "{raw}")', raw
    sub = SUBSTITUTE.get(raw)
    if sub is not None:
        return f'Ing.item({sub[0]}, "{raw}")', f"{raw}->{sub[1]}"
    if raw.startswith("minecraft:") and raw.endswith("_wool"):
        color = raw[len("minecraft:"):-len("_wool")]
        meta = WOOL_META.get(color)
        if meta is None:
            sys.exit(f"未知羊毛颜色：{raw}")
        return f'Ing.item(new ItemStack(Blocks.WOOL, 1, {meta}), "{raw}")', raw
    sys.exit(f"物品未映射：{raw}（请在 ITEMS 或 SUBSTITUTE 里补上）")


def main() -> int:
    have = registered_result_ids()
    entries, skipped, subs_used = [], [], set()

    for path in sorted(UPSTREAM.glob("*.json")):
        data = json.loads(path.read_text(encoding="utf-8"))
        name = path.stem
        if name in SKIP_RECIPES:
            skipped.append((name, SKIP_RECIPES[name]))
            continue

        result = data["result"]["id"]
        result_id = result.split(":")[1]
        if result_id not in have:
            skipped.append((name, f"产物 {result} 未注册（方块/实体未移植）"))
            continue

        ing_lines = []
        for raw in data["ingredients"]:
            expr, label = ing_expr(raw)
            if "->" in label:
                subs_used.add(label)
            # 结尾不留逗号：Java 的参数列表不支持尾随逗号（和 Python 不一样）
            ing_lines.append(f"                    {expr}")

        entity = data["entity"]
        entries.append(f"""            new Entry("{name}", {data['power']}f, "{result_id}", "{entity}",
                    List.of(
{("," + chr(10)).join(ing_lines)}
                    ))""")

    total = len(list(UPSTREAM.glob("*.json")))
    header = HEADER.replace("@@TOTAL@@", str(total)).replace("@@COUNT@@", str(len(entries)))
    # 条目之间用 ",\n" 拼，最后一条不带逗号（Java 不支持尾随逗号）
    src = header + ",\n".join(entries) + "\n" + FOOTER
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(src, encoding="utf-8")

    print(f"已生成 {OUT.relative_to(ROOT)}：{len(entries)} 个可用配方")
    if subs_used:
        print("替代材料：")
        for s in sorted(subs_used):
            print(f"  {s}")
    print(f"跳过 {len(skipped)} 个：")
    for name, why in skipped:
        print(f"  {name:26} {why}")
    return 0


HEADER = '''package com.github.tartaricacid.touhoulittlemaid.crafting;

import com.github.tartaricacid.touhoulittlemaid.registry.MaidItems;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import java.util.List;

/**
 * <b>祭坛配方表</b>——由 {@code tools/gen_altar_recipes.py} 从上游 26.1 的
 * {@code data/touhou_little_maid/recipe/altar_recipe/*.json} 生成，<b>请勿手改</b>。
 *
 * <p>上游 @@TOTAL@@ 个配方里，本工程注册了 @@COUNT@@ 个。差集全部是「产物是尚未移植的方块」，
 * 生成时已逐条排除（见脚本输出），不会出现「合成了但产出空气」。
 *
 * <p>tag 映射到 1.12.2 的 OreDictionary（1.12.2 没有 tag 系统）；
 * 只有 {@code minecraft:bamboo} 与 {@code minecraft:barrel} 是 1.14 才加入的物品，
 * 分别用甘蔗、箱子替代 —— 这是平台限制，不是遗漏。
 */
public final class AltarRecipes {

    /**
     * 一条配方。
     *
     * @param id          上游配方名，仅用于日志与调试
     * @param power       消耗的 P 点（1.0 = 100 P 点，上游 {@code PowerAttachment.MAX_POWER = 5}）
     * @param resultId    产物物品 id（不含命名空间）
     * @param entity      产物形态：{@code minecraft:item} / {@code touhou_little_maid:maid}
     * @param ingredients 无序材料表，顺序无关
     */
    public record Entry(String id, float power, String resultId, String entity, List<Ing> ingredients) {}

    /**
     * 一种材料。
     *
     * <p>{@code ores} 是 OreDictionary 名（任一命中即可，兼容其它模组的等价物），
     * {@code fallbacks} 是具体物品兜底。<b>两者都要有</b>：1.12.2 里
     * {@code carpet} / {@code glassPane} / {@code listAllfish*} 这些 ore 名
     * 存在但条目为空（getOreNames 列得出来、getOres 返回 size=0），
     * 只写 ore 的配方在游戏里永远合不出来且不报错。
     */
    public record Ing(List<String> ores, List<ItemStack> fallbacks, String label) {
        public static Ing item(ItemStack stack, String label) {
            return new Ing(List.of(), List.of(stack), label);
        }

        public static Ing ore(String label, String[] ores, ItemStack[] fallbacks) {
            return new Ing(List.of(ores), List.of(fallbacks), label);
        }
    }

    /** 全部可用配方。 */
    public static final List<Entry> ALL = List.of(
'''

FOOTER = '''
    );

    private AltarRecipes() {}
}
'''


if __name__ == "__main__":
    raise SystemExit(main())
