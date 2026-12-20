#!/usr/bin/env python3
"""
防回归契约：多模组环境下 NBT 导致物品变错误的修复门禁。

固化以下修复点：
  1. TlmNbt 命名空间隔离层存在，所有物品数据写进 TLMItemData 子标签；
  2. MaidStore.hasMaid 有物品类型守卫（TlmNbt.isStoreItem）；
  3. capture 剔除 ForgeCaps，spawn 有 try/catch 容错；
  4. 魂符/罗盘/铃铛/无线IO/卷轴 都接入命名空间写 + 旧键迁移读；
  5. 任何物品 NBT 写入都不再用 setTagCompound(new NBTTagCompound()) 整体覆盖。
"""
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"

passed = 0
failed = 0


def check(cond, msg):
    global passed, failed
    if cond:
        passed += 1
        print(f"  OK  {msg}")
    else:
        failed += 1
        print(f"  FAIL {msg}")


def java(rel):
    return (SRC / rel).read_text(encoding="utf-8")


def strip_comments(s):
    s = re.sub(r"/\*.*?\*/", "", s, flags=re.S)
    s = re.sub(r"//.*", "", s)
    return s


print("=== 1. TlmNbt 命名空间隔离层 ===")
tlm = java("item/TlmNbt.java")
tc = strip_comments(tlm)
check('String ROOT = "TLMItemData"' in tc, "命名空间根 = TLMItemData（不与通用键冲突）")
check('String FORGE_CAPS = "ForgeCaps"' in tc, "定义 ForgeCaps 剔除键")
check("boolean isStoreItem" in tc, "提供收纳物品类型守卫")
check("rootForWrite" in tc and "rootForRead" in tc, "写入/读取分离（写挂子标签不覆盖）")
check("readMigrated" in tc and "readStringMigrated" in tc, "提供旧键迁移读")

print("=== 2. MaidStore 类型守卫 + 能力隔离 + 容错 ===")
store = strip_comments(java("item/MaidStore.java"))
check("TlmNbt.isStoreItem(stack)" in store, "hasMaid/readStored 用物品类型守卫")
check("TlmNbt.rootForWrite(stack)" in store, "create 写入命名空间子标签")
check("TlmNbt.readMigrated(stack," in store, "readStored 迁移读")
check('removeTag(TlmNbt.FORGE_CAPS)' in store, "capture 剔除 ForgeCaps")
check("catch (RuntimeException e)" in store, "spawn 对脏 NBT 有容错降级")

print("=== 3. 魂符 ===")
slab = strip_comments(java("item/ItemSmartSlab.java"))
check("TlmNbt.isStoreItem(stack)" in slab, "魂符 hasMaid 有类型守卫")
check("TlmNbt.readMigrated(stack, TAG_MAID" in slab, "魂符迁移读（老石板不破坏）")
check("TlmNbt.rootForWrite" in slab, "魂符写入命名空间")
check("removeTag(TlmNbt.FORGE_CAPS)" in slab, "魂符 capture 剔除 ForgeCaps")
check("catch (RuntimeException e)" in slab, "魂符 spawnStored 容错")

print("=== 4. 河童罗盘（Count 与原版键同名，最高危）===")
compass = strip_comments(java("item/ItemKappaCompass.java"))
check("TlmNbt.rootForWrite(stack)" in compass, "罗盘 root() 走命名空间")
check("TlmNbt.rootForRead(stack)" in compass, "罗盘 readRoot() 命名空间优先 + 迁移")

print("=== 5. 铃铛 / 无线IO / 寻回卷轴 ===")
bell = strip_comments(java("item/ItemServantBell.java"))
check('TAG_MAID_UUID = "MaidUUID"' in bell
      and re.search(r"void bind\([^)]*\)\s*\{[^{}]*TlmNbt\.rootForWrite\(stack\)"
                    r"\.setString\(TAG_MAID_UUID, maid\.getUniqueID\(\)\.toString\(\)\)", bell)
      and bell.count("TlmNbt.rootForWrite(") == 1 and "TlmNbt.rootForRead(stack)" in bell
      and "data.getString(TAG_MAID_UUID)" in bell
      and "setTagCompound(" not in bell, "铃铛只在绑定时写命名空间 UUID，召回读取同一记录且不覆盖 tag")

io = strip_comments(java("item/ItemWirelessIO.java"))
check("TlmNbt.rootForWrite(stack)" in io, "无线IO 写入命名空间")
check("TlmNbt.rootForRead(stack)" in io, "无线IO 读取命名空间优先")

scroll = strip_comments(java("item/ItemFoxScroll.java"))
check("TlmNbt.rootForWrite(stack).setTag(TAG_TRACK" in scroll, "卷轴写入命名空间")
check("TlmNbt.rootForRead(stack)" in scroll, "卷轴读取命名空间优先")

print("=== 6. 全局：物品 NBT 写入不再无条件整体覆盖 ===")
# 排除 TlmNbt 自身（它内部有 setTagCompound 创建空 tag，属于受控入口）。
# 允许“仅当没有 tag 时初始化”的写法：它不会覆盖已有 NBT，不符合本门禁要防的风险。
guarded_init = re.compile(
    r"if\s*\([^{};]*hasTagCompound\s*\(\s*\)[^{};]*\)\s*\{?\s*"
    r"(?:[A-Za-z_$][\w$]*\.)?setTagCompound\s*\(\s*new\s+NBTTagCompound\s*\(\s*\)\s*\)\s*;?\s*\}?",
    flags=re.S,
)
offenders = []
for f in SRC.rglob("*.java"):
    if f.name in ("TlmNbt.java", "MaidV92Probe.java", "MaidV94Probe.java"):
        continue
    body = strip_comments(f.read_text(encoding="utf-8"))
    remaining = guarded_init.sub("", body)
    if re.search(r"setTagCompound\s*\(\s*new\s+NBTTagCompound", remaining):
        offenders.append(f.name)
check(not offenders, f"无无条件 setTagCompound(new ...) 覆盖写法（残留: {offenders}）")

print(f"\nRESULT: {passed} PASS / {failed} FAIL")
sys.exit(1 if failed else 0)
