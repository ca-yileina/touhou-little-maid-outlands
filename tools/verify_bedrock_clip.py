#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r28 校验：BedrockClip 关键帧求值器的解析/插值/loop/越界 语义（离线，用仓库真实样本对拍）。
不执行 Java，这里用等价的 Python 复算校验 Java 侧契约字段与样本关键帧是否被正确建模。"""
import json, os
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
CLIP_JAVA = (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/bedrock/BedrockClip.java").read_text(encoding="utf-8")
# 真实样本：椅子 qingluka 动画（Root.position 有完整时间轴）
SAMPLE = ROOT / "src/main/resources/assets/touhou_little_maid/animations/chair/qingluka.animation.json"
PASS = FAIL = 0
def check(n, c):
    global PASS, FAIL
    print(("  PASS  " if c else "  FAIL  ") + n)
    if c: PASS += 1
    else: FAIL += 1

# 1. Java 契约存在性
check("存在 parse(JsonObject)", "public static BedrockClip parse" in CLIP_JAVA)
check("存在 sample(clipName, timeSeconds)", "public Map<String, Sample> sample" in CLIP_JAVA)
check("旋转/位移用双侧关键帧线性插值", "(b.pre[0] - a.post[0]) * u" in CLIP_JAVA)
check("loop 取模 mod()", "private static float mod" in CLIP_JAVA and "c.loop ? mod" in CLIP_JAVA)
check("越界钳到首/末帧", "t < k.get(0).t" in CLIP_JAVA and "t >= k.get(k.size() - 1).t" in CLIP_JAVA)
check("解析异常安全返回空(不抛)", "catch (RuntimeException ex)" in CLIP_JAVA and "return new BedrockClip(new HashMap<>())" in CLIP_JAVA)
check("支持 vector 对象形态关键帧", '"vector"' in CLIP_JAVA)

# 2. 真实样本可被建模：解析 JSON，模拟 Java 语义验证关键帧
assert SAMPLE.exists(), "样本缺失"
data = json.loads(SAMPLE.read_text(encoding="utf-8"))
anim = data.get("animations", {})
check("样本含 animation 'parallel0'", "parallel0" in anim)
p0 = anim.get("parallel0", {})
check("parallel0 loop=true", p0.get("loop") is True)
check("parallel0 animation_length≈1", abs(float(p0.get("animation_length", 0)) - 1.0) < 1e-6)
root = p0.get("bones", {}).get("Root", {})
pos = root.get("position", {})
def val_at(timeline, t):
    ks = sorted((float(k), v) for k, v in timeline.items())
    if t <= ks[0][0]: return ks[0][1]
    if t >= ks[-1][0]: return ks[-1][1]
    for i in range(len(ks)-1):
        (t0,v0),(t1,v1) = ks[i], ks[i+1]
        if t0 <= t <= t1:
            u = 0 if (t1-t0)<1e-6 else (t-t0)/(t1-t0)
            return [v0[j]+(v1[j]-v0[j])*u for j in range(3)]
    return ks[-1][1]
check("Root.position @0.0 == [0.2,-0.55,0]",
      all(abs(a-b)<1e-4 for a,b in zip(val_at(pos,0.0), [0.2,-0.55,0])))
check("Root.position @0.5 == [-0.2,-0.55,0]",
      all(abs(a-b)<1e-4 for a,b in zip(val_at(pos,0.5), [-0.2,-0.55,0])))
check("Root.position @0.02085 为 0.0 与 0.0417 的中点(线性)",
      all(abs(a-b)<1e-3 for a,b in zip(val_at(pos,0.02085),
          [ (0.2+0.15792)/2, (-0.55+-0.71768)/2, 0 ])))

print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
# 3. 集成契约（apply 里调用 applyClips + 目录加载 + ClientProxy 注入）
BA = (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/BedrockAnimation.java").read_text(encoding="utf-8")
MMC = (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/MaidModelCatalog.java").read_text(encoding="utf-8")
CP = (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/ClientProxy.java").read_text(encoding="utf-8")
check("BedrockAnimation 有 applyClips 方法", "private static void applyClips" in BA)
check("apply 末尾调用 applyClips（在 applyHardcoded 之后）", "applyClips(c, clip, scripts, c.age, maid, controllerVars)" in BA)
check("applyClips 委托运行时写回器混合 rotation", "BedrockClipPlayer.apply(" in BA and "sample.rotDeg[0] * DEG * weight" in (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/bedrock/BedrockClipPlayer.java").read_text(encoding="utf-8"))
check("applyClips 时间用 age/20 秒", "ageTicks / 20.0F" in BA)
check("applyClips 异常安全降级", "catch (Throwable t)" in BA)
check("MaidModelCatalog 有 bedrockClip 懒加载", "public com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockClip bedrockClip" in MMC and "BedrockClip.parse(root)" in MMC)
check("ClientProxy 注入 setClipResolver", "BedrockAnimation.setClipResolver" in CP)
check("GECKO 模型不返回 clip（isBedrock 守卫）", "!d.isBedrock()" in MMC)
print(f"\n集成检查后累计: {PASS} PASS / {FAIL} FAIL")

# 4. r30 catmullrom + position 通道契约
BC = (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/bedrock/BedrockClip.java").read_text(encoding="utf-8")
check("Curve 枚举含 CATMULLROM/HOLD/LINEAR", "enum Curve" in BC and "CATMULLROM" in BC and "HOLD" in BC and "LINEAR" in BC)
check("解析 bone/track 级 curve 字段", '"curve"' in BC and "parseCurve" in BC)
check("catmullrom 标准公式存在", "(-p0[j] + 3 * p1[j] - 3 * p2[j] + p3[j])" in BC and "2 * p0[j] - 5 * p1[j] + 4 * p2[j] - p3[j]" in BC)
check("sample 同时返回 rot/pos/scale 且 scale 独立可采样", "new Sample(rot, pos, scale)" in BC and "sampleScale(" in BC)
# BedrockAnimation: position 默认关（env 门），offsetX 新增，旋转无条件应用
check("position 通道默认关(配置 BedrockAnimPosition 或 TLM_BEDROCK_ANIM_POS=1 才开)",
      'BEDROCK_POS_ENV = "1".equals(System.getenv("TLM_BEDROCK_ANIM_POS"))' in BA
      and "BEDROCK_POS_ENV || TouhouLittleMaid.BEDROCK_ANIM_POSITION" in BA)
check("applyClips 委托运行时写回器应用 rotation", "BedrockClipPlayer.apply(" in BA and "if (sample.rotDeg != null)" in (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/client/bedrock/BedrockClipPlayer.java").read_text(encoding="utf-8"))
check("offsetX 已新增", "void offsetX(String name, float delta)" in BA and "void offsetX(AnimBone b, float delta)" in BA)
print(f"\nr30 累计: {PASS} PASS / {FAIL} FAIL")
raise SystemExit(1 if FAIL else 0)
