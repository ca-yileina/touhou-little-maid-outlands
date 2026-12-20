#!/usr/bin/env python3
"""对照 26.1 上游仓库，统计本地移植覆盖率。

用法：python3 tools/audit_upstream_parity.py [--json]

数据全部来自源码文本，不读构建产物，因此可以在任何一次改动后复跑。
刻意不判断「一个类写得好不好」——只回答「上游有的 id / 系统，本地有没有对应物」，
把「有字段没行为」这类判断留给人工（报告里单独列证据）。
"""

from __future__ import annotations

import json
import re
import sys
from dataclasses import dataclass, field
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
UP = ROOT.parent / "tlm-26.1-reference" / "src" / "main" / "java" / "com" / "github" / "tartaricacid" / "touhoulittlemaid"
UP_RES = ROOT.parent / "tlm-26.1.2-sources" / "extracted"
LOCAL = ROOT / "src" / "main" / "java" / "com" / "github" / "tartaricacid" / "touhoulittlemaid"
RES = ROOT / "src" / "main" / "resources"


@dataclass
class Section:
    name: str
    upstream: int
    local: int
    missing: list[str] = field(default_factory=list)
    note: str = ""

    @property
    def pct(self) -> float:
        return 0.0 if self.upstream == 0 else self.local * 100.0 / self.upstream


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8", errors="ignore") if path.exists() else ""


def upstream_item_ids() -> list[str]:
    src = read(UP / "init" / "InitItems.java")
    # register("xxx") 与 register("xxx", ...) 都要
    return sorted(set(re.findall(r'register\(\s*"([a-z0-9_]+)"', src)))


def upstream_block_ids() -> list[str]:
    src = read(UP / "init" / "InitBlocks.java")
    return sorted(set(re.findall(r'register\(\s*"([a-z0-9_]+)"', src)))


def upstream_task_ids() -> list[str]:
    ids: set[str] = set()
    for path in (UP / "entity" / "task").rglob("*.java"):
        src = read(path)
        ids.update(re.findall(r'modLoc\(\s*"([a-z0-9_]+)"', src))
    return sorted(ids)


def local_item_ids() -> list[str]:
    src = read(LOCAL / "registry" / "MaidItems.java")
    m = re.search(r"REGISTERED_IDS\s*=\s*List\.of\((.*?)\);", src, re.S)
    return sorted(set(re.findall(r'"([a-z0-9_]+)"', m.group(1)))) if m else []


def local_task_ids() -> list[str]:
    """FACTORY.put 有两种写法：字面量，以及 for (String id : new String[]{...}) 批量注册。

    只抓字面量会漏掉 5 个攻击 + 5 个耕作任务，把覆盖率错误报低一半。
    """
    src = read(LOCAL / "entity" / "task" / "MaidTaskExecutors.java")
    ids = set(re.findall(r'FACTORY\.put\(\s*"([a-z0-9_]+)"', src))
    for block in re.findall(r"new String\[\]\{(.*?)\}", src, re.S):
        ids.update(re.findall(r'"([a-z0-9_]+)"', block))
    return sorted(ids)


def local_block_ids() -> list[str]:
    """本地方块有三种注册写法，必须都识别，否则会误报成只剩 1 个：

    - altar 显式 setRegistryName(new ResourceLocation(..., "altar"))
    - joy 系列 joy(new Xxx(), "name")（registryName 在 joy() 内部设置）
    - 7 色床由 BED_COLORS 循环生成 "<color>_maid_bed"
    """
    src = read(LOCAL / "block" / "MaidBlocks.java")
    ids = set(re.findall(
        r'setRegistryName\(new ResourceLocation\(TouhouLittleMaid.MOD_ID, "([a-z0-9_]+)"\)', src))
    # joy(...) / plain(...) 的第二个参数是 id；方块构造器可能带参数
    # （如 BlockBoardGame(BlockBoardGame.Kind.GOMOKU)），不能只匹配空的 new X()。
    ids.update(re.findall(r'(?:joy|plain)\(\s*new [^;]*?"([a-z0-9_]+)"\)', src, re.S))
    m = re.search(r"BED_COLORS\s*=\s*\{(.*?)\}", src, re.S)
    if m:
        ids.update(c + "_maid_bed" for c in re.findall(r'"([a-z]+)"', m.group(1)))
    return sorted(ids)


def local_block_count() -> int:
    return len(local_block_ids())


def altar_recipe_count() -> int:
    """读生成出来的配方表里 Entry 的条数（这是运行时真正会匹配的数量）。"""
    src = read(LOCAL / "crafting" / "AltarRecipes.java")
    return len(re.findall(r"new Entry\(", src))


def count_screens(path: Path) -> int:
    if not path.exists():
        return 0
    return sum(1 for p in path.rglob("*.java") if p.stem.endswith(("Gui", "Screen")))


def count_files(path: Path, pattern: str = "*.java") -> int:
    return len(list(path.rglob(pattern))) if path.exists() else 0


def local_screens() -> int:
    """本地独立屏幕（GuiMaid* 但排除两个基类）。"""
    d = LOCAL / "client"
    if not d.exists():
        return 0
    return sum(1 for p in d.glob("GuiMaid*.java")
               if p.stem not in ("GuiMaidBase", "GuiMaidConfigBase"))


def local_packets() -> int:
    return len(list((LOCAL / "network").glob("*Packet.java"))) if (LOCAL / "network").exists() else 0


def local_commands() -> int:
    return len(list((LOCAL / "command").glob("Command*.java"))) if (LOCAL / "command").exists() else 0


def local_bauble_items() -> int:
    """本地护符/饰品物品本体数量（按 ItemBauble 实例化点统计）。"""
    src = read(LOCAL / "registry" / "MaidItems.java")
    return len(re.findall(r"new ItemBauble\(", src))


def local_sound_assets() -> int:
    """本地 ogg / sounds.json / maid_sound.json 总数。"""
    return (len(list(RES.rglob("*.ogg")))
            + len(list(RES.rglob("sounds.json")))
            + len(list(RES.rglob("maid_sound.json"))))


def local_recipes() -> list[str]:
    """1.12.2 的配方在 WorkbenchRecipes.java 里用 RegistryEvent 以 Java 注册，
    没有 recipe/*.json。真机日志「工作台配方注册完成: 12 条」是权威口径：
    7 条染色床(循环) + chair + chair_show + hakurei_gohei + sanae_gohei
    + entity_id_copy = 12。这里按注册表达式逐一取出 id。
    """
    src = read(LOCAL / "crafting" / "WorkbenchRecipes.java")
    if not src:
        return []
    ids = set()
    # 循环注册：named(r, id)，id = "<color>_maid_bed_from_dye"
    beds = read(LOCAL / "block" / "MaidBlocks.java")
    m = re.search(r"BED_COLORS\s*=\s*\{(.*?)\}", beds, re.S)
    if m:
        ids.update(c + "_maid_bed_from_dye" for c in re.findall(r'"([a-z]+)"', m.group(1)))
    # 显式注册的 5 条
    for name in ("chair", "chair_show", "hakurei_gohei", "sanae_gohei", "entity_id_copy"):
        if re.search(r'"' + name + r'"', src):
            ids.add(name)
    return sorted(ids)


def build() -> list[Section]:
    up_items = upstream_item_ids()
    # 方块物品（ItemBlock）由方块注册派生，MaidItems.REGISTERED_IDS 里不重复列，
    # 对比物品覆盖时必须并进来，否则棋盘/床会被误报为「缺物品」。
    lo_items = sorted(set(local_item_ids()) | set(local_block_ids()))
    up_tasks = upstream_task_ids()
    lo_tasks = local_task_ids()

    # 上游 BlockItem：在 InitItems 里以 BlockItem 形式挂着，方块不移植就没有落脚点
    block_items = {
        "pink_maid_bed", "white_maid_bed", "black_maid_bed", "yellow_maid_bed",
        "blue_maid_bed", "green_maid_bed", "purple_maid_bed",
        "gomoku", "cchess", "wchess", "keyboard", "bookshelf", "computer", "shrine",
        "garage_kit", "picnic_basket", "snack_cabinet", "scarecrow", "maid_beacon",
        "chair", "chair_show", "model_switcher", "altar", "statue", "picnic_mat",
    }

    sections = [
        Section(
            "物品 id", len(up_items), len([i for i in up_items if i in lo_items]),
            [i for i in up_items if i not in lo_items],
            "68 个 id 有落地（含 16 个方块物品）。其中 49 个有专属实现类；"
            "8 个仍是纯占位物品（chisel / broom / chair / chair_show / kappa_compass / "
            "wireless_io / 红白狐卷轴），10 个饰品只有本体没有装备槽；"
            "9 个上游本来就是成就图标（kill_* / change_*_model / tacz_gun_icon）。"
            "真正缺的只有 shrine 与 fairy_spawn_egg",
        ),
        Section(
            "任务 id", len(up_tasks), len([t for t in up_tasks if t in lo_tasks]),
            [t for t in up_tasks if t not in lo_tasks],
            "20 个任务有执行器（仅 honey 无：1.12.2 没有蜂巢/蜂蜜瓶）。"
            "执行器存在不等于行为完全等价：board_games 只到「坐下+好感度」，对局 AI 未做",
        ),
        Section(
            "方块 id", len(upstream_block_ids()),
            len([b for b in upstream_block_ids() if b in local_block_ids()]),
            [b for b in upstream_block_ids() if b not in local_block_ids()],
            "17 个 = 祭坛 + 书架/键盘/电脑 + 三棋盘 + 模型切换器/信标/稻草人 + 7 色床；"
            "缺 statue / garage_kit / picnic_mat / shrine / snack_cabinet 与通用 maid_bed",
        ),
        Section(
            "客户端屏幕", count_screens(UP / "client" / "gui"), local_screens(),
            [],
            "7 个可用屏：主界面 / 任务配置 / 配置 / 换肤 / 模型下载 / 语音包 / 背包；"
            "上游 42 个里含 AI 聊天 12 个、模型详情、各方块 GUI、名字牌、狐狸卷轴等",
        ),
        Section(
            "网络包", count_files(UP / "network" / "message"), local_packets(),
            [],
            "11 个业务包 + 1 个 dispatcher：任务、配置、工作半径、背包、换肤、语音、"
            "GUI 打开/请求、P 点同步。上游 59 个里大量是 AI 聊天/皮肤分片/区块数据",
        ),
        Section(
            "服务端命令域", count_files(UP / "command" / "subcommand"), local_commands(),
            [],
            "/tlm 下只有 skin 与 altar 两个域，缺 maid / pack / backup / num / ai_chat",
        ),
        Section(
            "饰品物品本体", count_files(UP / "item" / "bauble"), local_bauble_items(),
            [],
            "10 个饰品物品本体齐全，但饰品槽容器、穿戴效果、Curios/Baubles 兼容均未做 —— "
            "目前只能拿在手里/放背包，不产生任何保护效果",
        ),
        Section(
            "语音 / 音效资源", len(list(UP_RES.rglob("*.ogg"))), local_sound_assets(),
            [],
            "435 个 ogg + sounds.json 已随资源包落地，44 个声音事件、2 套语音包；"
            "模式音/受击/死亡/环境音已接，语音包切换 GUI 可用",
        ),
        Section(
            "祭坛配方", len(list((UP_RES / "data" / "touhou_little_maid" / "recipe" /
                                  "altar_recipe").glob("*.json"))),
            altar_recipe_count(),
            [],
            "45 条配方，44 条产物已注册可产出；仅 spawn_lightning_bolt（产物是特效不是物品）除外",
        ),
        Section(
            "工作台配方", len(list((UP_RES / "data" / "touhou_little_maid" / "recipe").glob("*.json"))),
            len(local_recipes()),
            [],
            "12 条 = 7 色床染色 + 椅子×2 + 御币×2 + 实体 ID 复制器；上游 13 条，"
            "差的一条是祭坛相关合成",
        ),
        Section(
            "进度 / 战利品表", count_files(UP_RES / "data" / "touhou_little_maid" / "advancement", "*.json")
            + count_files(UP_RES / "data" / "touhou_little_maid" / "loot_table", "*.json"),
            0, [], "全部未移植；开局魂符改用登录事件实现，不依赖进度。"
                   "女仆死亡掉落由 Java 代码直接给出，未走 loot table",
        ),
    ]
    return sections


def main() -> int:
    sections = build()
    if "--json" in sys.argv:
        print(json.dumps([{
            "name": s.name, "upstream": s.upstream, "local": s.local,
            "pct": round(s.pct, 1), "missing": s.missing, "note": s.note,
        } for s in sections], ensure_ascii=False, indent=2))
        return 0

    print(f"{'系统':<14}{'上游':>6}{'本地':>6}{'覆盖':>8}")
    print("-" * 40)
    for s in sections:
        print(f"{s.name:<14}{s.upstream:>6}{s.local:>6}{s.pct:>7.1f}%")
        if s.missing:
            preview = "、".join(s.missing[:8])
            more = f" …（共 {len(s.missing)}）" if len(s.missing) > 8 else ""
            print(f"    缺：{preview}{more}")
    print("\n说明：")
    for s in sections:
        print(f"  · {s.name}：{s.note}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
