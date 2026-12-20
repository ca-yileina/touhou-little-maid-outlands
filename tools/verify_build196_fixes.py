#!/usr/bin/env python3
"""build196 契约：弹幕分档对齐上游 + attack entity 子命令前置。

- 弹幕：上游 TaskDanmakuAttack.enemyEntityTest 不过滤 target 本身，
  NEAREST_LIVING_ENTITIES 含主目标，故 entityCount 包含主目标；本地旧版
  `e != target` 把它排除，导致 2 只怪判自机狙、>5 只判 60°（少一档）。
- 命令：attack entity 子命令只查准星实体 id，不依赖女仆。旧版无条件先
  pickMaid，玩家身边没女仆时该纯查询子命令被提前拦截。
"""
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1] / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
PASS = 0
FAIL = 0


def read(rel):
    return (ROOT / rel).read_text(encoding="utf-8")


def check(name, cond, hint=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print(f"  PASS  {name}")
    else:
        FAIL += 1
        print(f"  FAIL  {name}" + (f"  [{hint}]" if hint else ""))


def body_strip_comments(src):
    """去掉 // 与 /* */ 注释，避免注释里的标识符干扰断言。"""
    out = []
    i = 0
    n = len(src)
    while i < n:
        if src.startswith("//", i):
            j = src.find("\n", i)
            i = n if j < 0 else j
        elif src.startswith("/*", i):
            j = src.find("*/", i + 2)
            i = n if j < 0 else j + 2
        else:
            out.append(src[i])
            i += 1
    return "".join(out)


print("== B1 弹幕分档对齐上游 enemyEntityTest（含主目标） ==")
atk = body_strip_comments(read("entity/task/AttackTaskExecutor.java"))
# 取 fireDanmaku 方法体范围：从声明到下一个 private/public 方法
start = atk.find("private void fireDanmaku(")
end = atk.find("private ", start + 10)
if end < 0:
    end = len(atk)
fire = atk[start:end] if start >= 0 else ""
check("B1a fireDanmaku 存在", start >= 0)
check("B1b 统计循环不再排除主目标（无 e != target）",
      "e != target" not in fire and "target != e" not in fire,
      "仍有 e != target，主目标被排除，分档少算一档")
check("B1c 仍排除女仆自身与死亡实体",
      "e != maid" in fire and "!e.isDead" in fire)
check("B1d 三档阈值保留（<=1 / <=5 / else）",
      "enemyCount <= 1" in fire and "enemyCount <= 5" in fire)

print("== B2 attack entity 子命令前置（不依赖女仆） ==")
cmd = body_strip_comments(read("command/CommandMaidAttack.java"))
h = cmd.find("public static void handle(")
h_end = cmd.find("private static void showEntityId", h)
handle = cmd[h:h_end] if h >= 0 else ""
check("B2a handle 存在", h >= 0)
e_pos = handle.find('"entity".equals(sub)')
pm_pos = handle.find("pickMaid(player)")
check("B2b entity 分支在 pickMaid 之前",
      e_pos >= 0 and pm_pos >= 0 and e_pos < pm_pos,
      "entity 子命令仍在 pickMaid 之后，会被『附近没有你的女仆』拦截")
check("B2c entity 分支调用 showEntityId 并 return",
      "showEntityId(sender, player)" in handle and "return;" in handle)
check("B2d switch 仍保留 entity 子命令（契约兼容）",
      '"entity" ->' in cmd)

print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
sys.exit(0 if FAIL == 0 else 1)
