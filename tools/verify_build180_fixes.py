#!/usr/bin/env python3
"""build180 修复契约：背包锁格 / P点样式 / P点同步 / 动画细分 / 气泡fallback。

源码级断言，防止这轮对齐被后续改动悄悄回退。只读，不修改任何文件。
"""
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"

passed = failed = 0


def check(desc, cond):
    global passed, failed
    if cond:
        passed += 1
        print(f"  [OK] {desc}")
    else:
        failed += 1
        print(f"  [FAIL] {desc}")


def read(rel):
    p = SRC / rel
    return p.read_text(encoding="utf-8") if p.exists() else ""


print("== 1. 背包锁格渲染（build186 起并入 GuiMaidMain，独立屏类已删除） ==")
gui = read("client/GuiMaidMain.java")
check("主界面调用 drawLockedBackpackRows()", "drawLockedBackpackRows();" in gui)
check("锁图标 UV(165,0) 11x11", "165, 0, 11, 11" in gui)
check("整条暗带 + 单格压暗双层", "0x55202830" in gui and "0x8C1A2028" in gui)
check("按背包容量决定锁定档位", "TIER_CAPACITY[tier]" in gui)
check("锁行坐标 58/76、81/117、122/158", "{58, 76}" in gui and "{81, 117}" in gui and "{122, 158}" in gui)

print("== 2. P点落地样式（对齐上游 2x2 quad + translate 先于 scale） ==")
rp = read("client/RenderPowerPoint.java")
check("顶点 x=-1~1 y=-0.25~1.75", "-1.0F, -0.25F" in rp and "1.0F, 1.75F" in rp)
# translate(0,0.1,0) 必须出现在 scale 之前
i_tr = rp.find("translate(0.0F, 0.1F, 0.0F)")
i_sc = rp.find("scale(SCALE, SCALE, SCALE)")
check("上浮 translate 在 scale 之前", 0 <= i_tr < i_sc)
check("保留半透明发光 alpha=128", "ALPHA = 128" in rp)

print("== 3. P点投掷同步（消除延迟：范围16/每tick） ==")
me = read("registry/MaidEntities.java")
blk = me[me.find("THROW_POWER_POINT"):me.find("DANMAKU")]
check("tracker(16, 1, true)", ".tracker(16, 1, true)" in blk)

print("== 4. 动画细分（对齐上游 predicateUse/predicateSwing） ==")
em = read("entity/EntityMaid.java")
check("useAnimationSuffix 存在", "String useAnimationSuffix" in em)
check("swingAnimationSuffix 存在", "String swingAnimationSuffix" in em)
check("使用动作按主/副手基名动态拼接后缀",
      'String base = maid.getActiveHand() == net.minecraft.util.EnumHand.MAIN_HAND ? "use_mainhand" : "use_offhand";' in em
      and 'String clip = base + ":" + useAnimationSuffix' in em)
check("挥击按主/副手动态拼接 swing 后缀",
      '(offhand ? "swing_offhand:" : "swing:") + suffix' in em)
check("御币有真实专属 use 后缀", 'ItemGohei.isGohei(stack)) return "gohei";' in em)
check("具体动画缺失时回退到通用动画",
      'GECKO_ANIMATION_CHECK.test(getModelId(), clip) ? clip : base' in em
      and 'pickAnimation(maid.getModelId(), (offhand ? "swing_offhand:" : "swing:") + suffix, base)' in em
      and '"swing_hand"' in em and '"use_mainhand"' in em)

print("== 5. 气泡 fallback 路径 ==")
geo = read("client/GeoRenderMaid.java")
fb = geo[geo.find("renderFallback"):]
check("fallback 路径调用 MaidEmoteRenderer", "MaidEmoteRenderer.render" in fb)

print(f"\n结果: {passed} PASS / {failed} FAIL")
sys.exit(1 if failed else 0)
