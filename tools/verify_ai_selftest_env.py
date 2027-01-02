#!/usr/bin/env python3
"""
AI 真机自检「环境可靠性」防回归契约。

血泪背景（build188）：
  真机 AI 自检连续多轮 RESULT 5/11，6 个导航类用例全 FAIL 且恒定
  `noPath=true moveHelper=false`。一开始误判为女仆 AI 逻辑缺陷，深入诊断
  （navDiag 增加 onGround/pos/below 字段）后发现真因是**自检场地被水淹**：
    onGround=false pos.y 从 46 一路漂到 62 below=minecraft:water
  女仆落水后 PathNavigateGround.canNavigate() 失败 → 所有导航用例饿死。
  这是夹具环境问题，不是女仆 AI 的问题。

本契约静态固化四处修复，任一缺失即返回非 0：
  1. buildArena 用「地表最高实体块 +2」抬高地基，场地绝对干燥；
  2. 场地/外圈先填石挤水，再清空气，四周高石墙挡外部水流；
  3. AutoShot 用 WorldSettings 强制新建干净世界，不加载被污染的旧存档；
  4. MaidAiSelfTest 给真人玩家主人「供氧保命」，避免瞬移落水淹死导致
     getOwner()=null、ownerDistance=Double.MAX_VALUE 的连锁饿死；
  5. navDiag 保留 onGround/below/pos 诊断字段（下次出问题能一锤定音）。
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"

fail = 0
def check(ok, msg):
    global fail
    print(("  PASS " if ok else "  FAIL ") + msg)
    if not ok:
        fail += 1

selftest = (SRC / "runtime/MaidAiSelfTest.java").read_text(encoding="utf-8")
autoshot = (SRC / "client/AutoShot.java").read_text(encoding="utf-8")

def strip_comments(text):
    """去掉 // 行注释，避免注释里提到的旧代码触发否定检测误报。"""
    return "\n".join(re.sub(r"//.*$", "", line) for line in text.splitlines())

selftest_code = strip_comments(selftest)
autoshot_code = strip_comments(autoshot)

# 1) buildArena 干燥地基：取 getHeight 抬 2 格，跳出 getTopSolidOrLiquidBlock 的水面陷阱
ba = re.search(r"private BlockPos buildArena\(BlockPos base\) \{(.*?)\n    \}", selftest, re.S)
check(bool(ba), "找到 buildArena 方法体")
if ba:
    body = ba.group(1)
    check("getHeight(" in body and "+ 2" in body,
          "buildArena 用 getHeight+2 抬高地基（不落在水面）")
    check("getTopSolidOrLiquidBlock" not in body,
          "buildArena 不再用 getTopSolidOrLiquidBlock（会返回水面高度）")
    check("setBlockToAir" in body and "Blocks.STONE" in body,
          "buildArena 先填石挤水再清空气")
    check("R + 1" in body or "R+1" in body,
          "四周石墙含外沿一圈，挡住外部水流")

# 2) AutoShot 强制新建世界：传 WorldSettings，不传 null
check("new net.minecraft.world.WorldSettings(" in autoshot,
      "AutoShot 新建世界时传入 WorldSettings")
check("launchIntegratedServer(folder, folder, settings)" in autoshot,
      "launchIntegratedServer 用 settings（非 null）强制建干净世界")
# AI 取证路径（stepAi，约 498 行之后）必须传 settings；普通截图路径仍传 null 属正常保留。
step_ai = autoshot_code[autoshot_code.find("private void stepAi"):]
check("launchIntegratedServer(folder, folder, settings)" in step_ai
      and "TLM_AI_SELFTEST_SAVE" in step_ai
      and "launchIntegratedServer(folder, folder, null)" not in step_ai,
      "AI 取证路径不再传 null 加载被污染的旧存档")

# 3) 真人玩家主人保活：setAir(300) + extinguish，避免瞬移落水淹死
check("this.owner.setAir(300)" in selftest,
      "自检主人保活：setAir(300)（1.12.2 无 getMaxAir）")
check("this.owner.extinguish()" in selftest,
      "自检主人保活：extinguish() 灭火")
check("getMaxAir()" not in selftest_code,
      "不使用当前映射不存在的 getMaxAir()")

# 4) navDiag 保留决定性诊断字段
nd = re.search(r"private String navDiag\(EntityMaid m\) \{(.*?)\n    \}", selftest, re.S)
check(bool(nd), "找到 navDiag 方法体")
if nd:
    body = nd.group(1)
    for field in ("onGround", "below=", "pos=(", "ownerAlive", "moveHelper", "noPath"):
        check(field in body, f"navDiag 保留诊断字段 {field}")

print(f"\nRESULT: {'PASS' if fail == 0 else f'FAIL ({fail})'}")
sys.exit(1 if fail else 0)
