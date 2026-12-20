#!/usr/bin/env python3
"""质量门禁修复契约（build193）：固化 PMD P1 与 SpotBugs Blocker/Critical 的 8 项真实修复。

这些是 java-coding-quality 技能实跑 PMD 7 + SpotBugs+FindSecBugs 后，
逐条核查确认为真阳性并修复的缺陷。误报类（容错 catch / 枚举穷举 switch /
数组返回 null / 引用比较 / Minor 规范项）不在本契约范围。
"""
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1] / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
PASS = 0
FAIL = 0

def read(rel):
    return (ROOT / rel).read_text(encoding="utf-8")

def check(name, cond):
    global PASS, FAIL
    if cond:
        PASS += 1
        print(f"  PASS  {name}")
    else:
        FAIL += 1
        print(f"  FAIL  {name}")

def block(src, marker, span=900):
    i = src.find(marker)
    return src[i:i + span] if i >= 0 else ""

print("== Q1 SpotBugs Blocker: MaidSleeping DM_INVALID_MIN_MAX ==")
sleep = read("entity/MaidSleeping.java")
check("Q1a 兜底扫描改为固定 6.0 而非恒等的 Math.min(6, radius)",
      "scanBlocksNearby(maid, 6.0D)" in sleep and "Math.min(6.0D, radius)" not in sleep)

print("== Q2 SpotBugs Critical: MaidInventory NP_NULL_ON_SOME_PATH ==")
inv = read("inventory/MaidInventory.java")
b = block(inv, "public void setInventorySlotContents")
check("Q2a 先归一化 null 到 EMPTY", "stack == null ? ItemStack.EMPTY : stack" in b)
check("Q2b 后续用归一化变量（if 条件用 normalized）",
      "if (!normalized.isEmpty()" in b and "if (!stack.isEmpty()" not in b)

print("== Q3 SpotBugs Critical: SkinPackDownloader abs(hashCode) ==")
dl = read("skin/SkinPackDownloader.java")
check("Q3a 用无符号十进制替代 Math.abs(hashCode)",
      "Integer.toUnsignedString(urlText.hashCode())" in dl and "Math.abs(urlText.hashCode())" not in dl)

print("== Q4 SpotBugs Critical: AutoShot 浮点循环计数器 ==")
shot = read("client/AutoShot.java")
check("Q4a 改用整数计数器 i", "for (int i = 0; i <= 7; i++)" in shot and "d += 0.5D" not in shot)

print("== Q5 PMD P1: UnsynchronizedStaticFormatter (ThreadLocal) ==")
gui = read("client/GuiMaidMain.java")
info = read("skin/SkinPackInfo.java")
check("Q5a GuiMaidMain DecimalFormat 用 ThreadLocal",
      "ThreadLocal<DecimalFormat> TWO_DIGITS" in gui and "TWO_DIGITS.get().format(v)" in gui)
check("Q5b SkinPackInfo SimpleDateFormat 用 ThreadLocal",
      "ThreadLocal<SimpleDateFormat> DATE_FORMAT" in info and "DATE_FORMAT.get().format" in info)

print("== Q6 PMD P1: EmptyCatchBlock 加可观测日志 ==")
cat = read("client/MaidModelCatalog.java")
b = block(cat, "读不到就乐观放行", 300)
check("Q6a 空 catch 补 debug 日志", "LOGGER.debug" in b)

print("== Q7 PMD P2: PreserveStackTrace 补 cause ==")
b = block(dl, "IOException combined", 300)
check("Q7a 复合 IOException 保留 primary 作 cause",
      "new IOException(" in b and "second.getMessage(), first)" in b)
check("Q7b backup 作 suppressed", "addSuppressed(second)" in b)

print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
sys.exit(1 if FAIL else 0)
