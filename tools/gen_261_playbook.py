#!/usr/bin/env python3
"""从 26.1 真实源码生成 Java 玩法蓝本常量表（playbook 包）。

数据源：/workspace/tlm-26.1-reference（由 tools/fetch_261_reference.py 拉取）。
本脚本只做「读取真实源码 → 生成 Java 常量」，不参与任何玩法实现，
保证工程里携带的任务 / 物品 / 方块 / 实体 / Brain 清单与 26.1 仓库逐字对应，
而不是凭记忆或老 1.12 项目手抄。

用法：
    python3 tools/gen_261_playbook.py [26.1源码目录]
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(
    "/workspace/tlm-26.1-reference/src/main/java/com/github/tartaricacid/touhoulittlemaid")
OUT = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/playbook"
OUT.mkdir(parents=True, exist_ok=True)

BANNER = ("// 由 tools/gen_261_playbook.py 从 TouhouLittleMaid/TouhouLittleMaid-26.1 "
          "真实源码自动生成。\n// 请勿手改：重新运行生成脚本即可与上游同步。\n")


def java_str(s: str) -> str:
    return '"' + s.replace("\\", "\\\\").replace('"', '\\"') + '"'


def write(name: str, body: str) -> None:
    (OUT / name).write_text(BANNER + body, encoding="utf-8")
    print("  generated", name)


# ---------------------------------------------------------------- 任务蓝本
# PortStatus 是「26.1 玩法落到 1.12.2」的可行性判断，依据 MC 版本内容事实：
#   1.12.2 无 弩(1.14) / 三叉戟(1.13) / 蜂蜜瓶与蜂巢(1.15) / 下界合金(1.16)。
# note 是「本工程现在怎么落地」的事实备注（r45 逐条核对过 MaidTaskExecutors 与各执行器）。
# 玩家看到的任务提示不再直接打印 note（GuiMaidMain#taskTooltip 改用 lang 的 desc），
# 但它仍是开发期判断「这条任务怎么实现」的第一手说明，必须与代码一致。
PORT_TABLE = {
    "idle":            ("DIRECT", "默认待机；1.12.2 直接可用"),
    "attack":          ("DIRECT", "近战攻击；EntityAIAttackMelee 等价"),
    "ranged_attack":   ("DIRECT", "弓；EntityAIArrowAttack 等价（26.1 类名 TaskBowAttack）"),
    "crossbow_attack": ("NEEDS_MC_ITEM", "1.12.2 无原版弩：安装 FFD 时可用其弩，否则手持其它武器时降级为近战"),
    "trident_attack":  ("NEEDS_MC_ITEM", "1.12.2 无三叉戟：任务可切换，手持其它武器时降级为近战"),
    "danmaku_attack":  ("MOD_CONTENT", "需手持御币发射弹幕（本模组自建实体）；无御币时降级为近战"),
    "farm":            ("DIRECT", "常规耕作；按 1.12.2 的方块状态判定"),
    "sugar_cane":      ("DIRECT", "甘蔗 1.12.2 存在"),
    "melon":           ("DIRECT", "西瓜 1.12.2 存在"),
    "cocoa":           ("DIRECT", "可可豆 1.12.2 存在"),
    "honey":           ("NEEDS_MC_ITEM", "1.12.2 无蜂蜜内容：仅在安装 FFD 且蜂巢、蜂蜜瓶可用时开放该任务"),
    "grass":           ("REWRITE", "1.12.2 没有短草方块，花草判定已按本地方块重写"),
    "snow":            ("DIRECT", "雪球 1.12.2 存在"),
    "feed":            ("DIRECT", "喂主人"),
    "feed_animal":     ("DIRECT", "喂动物"),
    "shears":          ("DIRECT", "剪羊毛"),
    "milk":            ("DIRECT", "挤奶"),
    "torch":           ("DIRECT", "插火把"),
    "fishing":         ("DIRECT", "钓鱼；26.1 有 FishingTypeManager 扩展点"),
    "extinguishing":   ("REWRITE", "已重写为只依赖原版方块的灭火，不需要模组实体"),
    "board_games":     ("MOD_CONTENT", "五子棋 / 中国象棋 / 国际象棋棋盘已移植；女仆落座后与主人对局，应手由棋盘方块实体计算"),
}
GROUP_BY_INTERFACE = {
    "IAttackTask": "ATTACK",
    "IRangedAttackTask": "RANGED",
    "IFarmTask": "FARM",
    "IFeedTask": "FEED",
    "IMaidTask": "GENERAL",
}


def gen_tasks() -> None:
    specs = []
    for f in sorted((SRC / "entity/task").glob("Task*.java")):
        text = f.read_text(encoding="utf-8", errors="replace")
        if "class TaskManager" in text:
            continue
        uid_m = re.search(r'modLoc\("([a-z0-9_]+)"\)', text)
        itf_m = re.search(r"implements\s+([A-Za-z]+)", text)
        icon_m = re.search(r"Items\.([A-Z_]+)", text)
        if not (uid_m and itf_m):
            continue
        uid, itf = uid_m.group(1), itf_m.group(1)
        icon = icon_m.group(1) if icon_m else "AIR"
        status, note = PORT_TABLE.get(uid, ("REWRITE", "需按 1.12.2 API 重写"))
        group = GROUP_BY_INTERFACE.get(itf, "GENERAL")
        specs.append((uid, f.stem, itf, icon, group, status, note))
    specs.sort(key=lambda s: (s[4], s[0]))
    lines = "\n".join(
        f"        new Spec({java_str(u)}, {java_str(cls)}, {java_str(itf)}, {java_str(icon)}, "
        f"Group.{group}, PortStatus.{status}, {java_str(note)}),"
        for u, cls, itf, icon, group, status, note in specs
    )
    body = f'''package com.github.tartaricacid.touhoulittlemaid.playbook;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 26.1 {{@code entity/task/TaskManager}} 注册的 {len(specs)} 个内置任务的真实蓝本。 */
public final class MaidTaskIds {{

    public enum Group {{ ATTACK, RANGED, FARM, FEED, GENERAL }}

    /** 落到 1.12.2 时的可行性分类（依据 MC 各版本内容事实）。 */
    public enum PortStatus {{ DIRECT, REWRITE, NEEDS_MC_ITEM, MOD_CONTENT }}

    public record Spec(String uid, String implClass, String apiInterface, String iconItem,
                       Group group, PortStatus status, String note) {{}}

    public static final String DEFAULT_TASK_ID = "idle";

    /** 顺序按 26.1 的 api 任务接口族分组，组内按 uid 排序。 */
    public static final List<Spec> ALL = List.of(
{lines.rstrip(",")}
    );

    public static final Map<String, Spec> BY_ID = Map.copyOf(
            ALL.stream().collect(Collectors.toMap(Spec::uid, Function.identity())));

    public static int size() {{ return ALL.size(); }}
    public static long count(PortStatus status) {{
        return ALL.stream().filter(s -> s.status() == status).count();
    }}

    private MaidTaskIds() {{}}
}}
'''
    write("MaidTaskIds.java", body)


def parse_registry(path: Path, holder: str) -> tuple[list[str], dict[str, list[str]]]:
    """返回 (全部 id, 中文注释分组 → id 列表)。"""
    ids: list[str] = []
    groups: dict[str, list[str]] = {}
    current = "其他"
    for line in path.read_text(encoding="utf-8", errors="replace").splitlines():
        cm = re.match(r"\s*//\s*(.+)", line)
        if cm and "package-info" not in cm.group(1):
            current = cm.group(1).strip()
        for m in re.finditer(holder + r'\.register\("([a-z0-9_]+)"', line):
            ids.append(m.group(1))
            groups.setdefault(current, []).append(m.group(1))
    return ids, groups


def gen_registry_ids() -> None:
    items, item_groups = parse_registry(SRC / "init/InitItems.java", "ITEMS")
    blocks, _ = parse_registry(SRC / "init/InitBlocks.java", "BLOCKS")
    entities, _ = parse_registry(SRC / "init/InitEntities.java", "ENTITY_TYPES")

    def list_of(xs: list[str]) -> str:
        return "List.of(\n" + "".join(f"            {java_str(x)},\n" for x in xs).rstrip(",\n") + "\n    )"

    group_lines = "\n".join(
        f'            Map.entry({java_str(k)}, List.of({", ".join(java_str(x) for x in v)})),'
        for k, v in item_groups.items()
    )
    body = f'''package com.github.tartaricacid.touhoulittlemaid.playbook;

import java.util.List;
import java.util.Map;

/**
 * 26.1 {{@code init/InitItems}} / {{@code InitBlocks}} / {{@code InitEntities}} 的真实注册 id。
 * 这些是后续 P2 逐项实现时的目标清单，不代表当前已注册。
 */
public final class MaidRegistryIds {{

    /** 物品 {len(items)} 个。 */
    public static final List<String> ITEMS = {list_of(items)};

    /** 方块 {len(blocks)} 个。 */
    public static final List<String> BLOCKS = {list_of(blocks)};

    /** 实体 {len(entities)} 个。 */
    public static final List<String> ENTITIES = {list_of(entities)};

    /** 保留 26.1 InitItems 源码里的原始中文分组注释，作为移植批次依据。 */
    public static final Map<String, List<String>> ITEM_GROUPS = Map.ofEntries(
{group_lines.rstrip(",")}
    );

    private MaidRegistryIds() {{}}
}}
'''
    write("MaidRegistryIds.java", body)
    return len(items), len(blocks), len(entities)


# ---------------------------------------------------------------- Brain 蓝本
BRAIN_FAMILY = [
    ("Attack", "COMBAT"), ("Shoot", "COMBAT"), ("Melee", "COMBAT"),
    ("Trident", "COMBAT"), ("Snowball", "COMBAT"), ("Crossbow", "COMBAT"),
    ("Panic", "COMBAT"), ("Shield", "COMBAT"), ("ClearHurt", "COMBAT"),
    ("Farm", "FARM"), ("Shear", "FARM"), ("Milk", "FARM"), ("CollectHoney", "FARM"),
    ("Feed", "MEAL"), ("Meal", "MEAL"), ("StealEdible", "MEAL"), ("HomeMeal", "MEAL"),
    ("Bed", "SCHEDULE"), ("Sleep", "SCHEDULE"), ("Schedule", "SCHEDULE"),
    ("UpdateActivity", "SCHEDULE"), ("Await", "SCHEDULE"), ("Joy", "SCHEDULE"),
    ("MoveTo", "NAVIGATION"), ("Arrive", "NAVIGATION"), ("WalkTo", "NAVIGATION"),
    ("FollowOwner", "NAVIGATION"), ("Swim", "NAVIGATION"), ("Climb", "NAVIGATION"),
    ("RunAway", "NAVIGATION"), ("RunOne", "NAVIGATION"), ("InteractWithDoor", "NAVIGATION"),
    ("Torch", "UTILITY"), ("Extinguishing", "UTILITY"), ("Beg", "UTILITY"),
    ("BreathAir", "UTILITY"), ("HealSelf", "UTILITY"), ("Pickup", "UTILITY"),
    ("BoardGame", "GAME"), ("CheckRate", "GAME"), ("SetWalkTarget", "UTILITY"),
]
NEEDS_MC_FEATURE = {"Trident", "Crossbow", "CollectHoney", "BreathAir", "BreathAirStop"}


def gen_brain() -> None:
    tasks = []
    for f in sorted((SRC / "entity/ai/brain/task").glob("*.java")):
        if f.name == "package-info.java":
            continue
        name = f.stem
        family = "OTHER"
        for key, fam in BRAIN_FAMILY:
            if key in name:
                family = fam
                break
        if any(k in name for k in NEEDS_MC_FEATURE):
            strategy = "NEEDS_MC_FEATURE"
        elif family == "SCHEDULE" or "Activity" in name:
            strategy = "FSM_ONLY"
        elif family == "OTHER":
            strategy = "REWRITE_TO_AI_TASKS"
        else:
            strategy = "AI_TASKS"
        tasks.append((name, family, strategy))
    lines = "\n".join(
        f"        new Task({java_str(n)}, Family.{fam}, Strategy.{st}),"
        for n, fam, st in tasks
    )
    body = f'''package com.github.tartaricacid.touhoulittlemaid.playbook;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 26.1 {{@code entity/ai/brain/task}} 的 {len(tasks)} 个 Brain 行为，
 * 以及它们落到 1.12.2 {{@code EntityAITasks}} / 有限状态机的策略。
 * 1.12.2 没有 Brain/MemoryModule/Sensor，必须「借行为语义、换承载机制」。
 */
public final class BrainTasks26 {{

    public enum Family {{ COMBAT, FARM, MEAL, SCHEDULE, NAVIGATION, UTILITY, GAME, OTHER }}

    public enum Strategy {{
        /** 可改成 EntityAIBase 挂进 EntityAITasks。 */
        AI_TASKS,
        /** 依赖 1.13+ 的方块/物品，需自制内容或整体降级。 */
        NEEDS_MC_FEATURE,
        /** Brain 调度/活动切换语义，只能由 FSM 顶层表达。 */
        FSM_ONLY,
        /** 需按 1.12.2 导航/交互 API 重写。 */
        REWRITE_TO_AI_TASKS
    }}

    public record Task(String className, Family family, Strategy strategy) {{}}

    public static final List<Task> ALL = List.of(
{lines.rstrip(",")}
    );

    public static final Map<String, Task> BY_CLASS = Map.copyOf(
            ALL.stream().collect(Collectors.toMap(Task::className, Function.identity())));

    public static int size() {{ return ALL.size(); }}
    public static long count(Strategy s) {{
        return ALL.stream().filter(t -> t.strategy() == s).count();
    }}

    private BrainTasks26() {{}}
}}
'''
    write("BrainTasks26.java", body)
    return len(tasks)


def main() -> None:
    print("源:", SRC)
    gen_tasks()
    counts = gen_registry_ids()
    brain = gen_brain()
    print(f"生成完成：任务 {len(PORT_TABLE)} / 物品 {counts[0]} / 方块 {counts[1]} "
          f"/ 实体 {counts[2]} / Brain 行为 {brain}")


if __name__ == "__main__":
    main()
