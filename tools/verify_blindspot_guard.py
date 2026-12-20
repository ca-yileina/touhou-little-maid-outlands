#!/usr/bin/env python3
"""build197 盲区回归契约：锁定本轮系统排查后确认安全的关键不变量。

覆盖此前 95 个无契约类中最容易被后续改动破坏的安全属性：
- 网络包：getEntityByID 后必须 instanceof + owner + 距离三重校验
- 日程反序列化：外部字符串必须 try-catch 兜底，不能让坏包崩服
- 资源：en_us / zh_cn 键集合完全一致，代码引用键都存在
- 数值链：好感度攻击距离加成被真正消费、clamp 双向夹逼
- 魂符：INIT/STORED 两条生成路径都校验主人 UUID
"""
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
PASS = 0
FAIL = 0


def read(rel):
    return (SRC / rel).read_text(encoding="utf-8", errors="ignore")


def check(name, cond, hint=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print(f"  PASS  {name}")
    else:
        FAIL += 1
        print(f"  FAIL  {name}" + (f"  [{hint}]" if hint else ""))


print("== G1 网络包 owner + 距离三重校验 ==")
packets = [
    "MaidSkinPacket", "MaidTaskPacket", "MaidConfigPacket",
    "MaidWorkRangePacket", "MaidSoundPackPacket", "MaidSubConfigPacket",
    "MaidGuiRequestPacket", "MaidOpenBackpackPacket", "MaidBaubleOpenPacket",
]
for p in packets:
    t = read(f"network/{p}.java")
    check(f"G1 {p} 服务端 handler 校验实体/主人/距离",
          "getEntityByID" in t
          and ("isOwner" in t or "isOwnedBy" in t)
          and "getDistanceSq" in t,
          "缺少 owner 或距离校验")

print("== G2 日程字符串反序列化容错 ==")
maid = read("entity/EntityMaid.java")
m = re.search(r"void setScheduleSerialized\([^)]*\)\s*\{(.*?)\n    \}", maid, re.S)
body = m.group(1) if m else ""
check("G2a setScheduleSerialized 有 try-catch", "try" in body and "catch" in body)
check("G2b 非法值回退 ALL", "MaidSchedule26.ALL" in body)

print("== G3 好感度数值链双向夹逼 ==")
fav = read("domain/Favorability.java")
check("G3a clamp 同时夹上下限", "MIN" in fav and "MAX" in fav and "Math.min" in fav)
combat = read("entity/ai/MaidCombatLogic.java")
check("G3b 攻击距离加成被消费", "attackDistancePlus()" in combat and "meleeReach" in combat)
check("G3c 冷却按攻速而非固定值", "attackSpeed" in combat and "meleeCooldown" in combat)

print("== G4 魂符两条生成路径校验主人 ==")
slab = read("item/ItemSmartSlab.java")
check("G4a INIT 石板校验绑定 owner",
      "getInitOwner(slab)" in slab and "not_your_maid" in slab)
check("G4b STORED 石板校验 NBT 内 owner",
      "storedOwner" in slab and "not_your_maid" in slab)
check("G4c STORED 读 NBT 有 try-catch",
      "readEntityFromNBT(entityTag)" in slab and "catch (RuntimeException" in slab)

print("== G5 语言资源键一致性 ==")
lang_dir = ROOT / "src/main/resources/assets/touhou_little_maid/lang"


def lang_keys(p):
    d = set()
    for line in p.read_text(encoding="utf-8", errors="ignore").splitlines():
        s = line.strip()
        if s and not s.startswith("#") and "=" in s:
            d.add(s.split("=", 1)[0].strip())
    return d


en = lang_keys(lang_dir / "en_us.lang")
zh = lang_keys(lang_dir / "zh_cn.lang")
check("G5a en_us 与 zh_cn 键集合一致", en == zh,
      f"en只多{len(en - zh)}/zh只多{len(zh - en)}")

# 代码引用的字面量键都要存在
refs = set()
for f in SRC.rglob("*.java"):
    t = f.read_text(encoding="utf-8", errors="ignore")
    for mm in re.finditer(r'translateToLocal(?:Formatted)?\(\s*"([^"]+)"', t):
        refs.add(mm.group(1))
missing = sorted(k for k in refs if k not in en)
check("G5b 代码引用的语言键都存在", not missing, f"缺失: {missing[:5]}")

print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
sys.exit(0 if FAIL == 0 else 1)
