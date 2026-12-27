#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r43 模型引擎专项门禁：确凿缺陷修复接线、BedrockClip 格式覆盖、Molang 求值器与控制器状态机、position 通道数学 oracle。"""
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
TEST = ROOT / "src/test/java/com/github/tartaricacid/touhoulittlemaid"
RES = ROOT / "src/main/resources/assets/touhou_little_maid"

PASS = 0
FAIL = 0


def check(name, cond):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name)


def method(text, header):
    i = text.find(header)
    if i < 0:
        raise AssertionError(f"missing: {header}")
    b = text.find("{", i)
    depth = 0
    for j in range(b, len(text)):
        if text[j] == "{":
            depth += 1
        elif text[j] == "}":
            depth -= 1
            if depth == 0:
                return text[b:j + 1]
    raise ValueError("unmatched brace")


def main():
    clip = (JAVA / "client/bedrock/BedrockClip.java").read_text(encoding="utf-8")
    anim = (JAVA / "client/BedrockAnimation.java").read_text(encoding="utf-8")
    batch = (JAVA / "client/MaidGeoBatch.java").read_text(encoding="utf-8")
    geo = (JAVA / "client/GeoRenderMaid.java").read_text(encoding="utf-8")
    cat = (JAVA / "client/MaidModelCatalog.java").read_text(encoding="utf-8")
    proxy = (JAVA / "client/ClientProxy.java").read_text(encoding="utf-8")
    reader = (JAVA / "skin/SkinPackReader.java").read_text(encoding="utf-8")
    gmodel = (JAVA / "client/MaidGeoModel.java").read_text(encoding="utf-8")
    molang = (JAVA / "client/bedrock/MolangEval.java").read_text(encoding="utf-8")
    ctrl = (JAVA / "client/bedrock/BedrockController.java").read_text(encoding="utf-8")
    auto = (JAVA / "client/AutoShot.java").read_text(encoding="utf-8")
    spec = (JAVA / "playbook/MaidGlobalConfigSpec.java").read_text(encoding="utf-8")

    print("[A] 确凿缺陷修复")
    check("pass 3（GLOW|TRANSLUCENT）走 needsBlend 位掩码且纯函数存在",
          "public static boolean needsBlend(int pass)" in batch
          and "(pass & TRANSLUCENT) != 0" in batch
          and "if (needsBlend(pass) && (pending >> TRANSLUCENT) != 0)" in batch
          and "pass == TRANSLUCENT &&" not in batch)
    rn = method(geo, "private void renderNative(")
    check("resolve()==null 补记 Route.NATIVE_FAILED 再回退",
          "Route.NATIVE_FAILED.logged.add(maid.getModelId());" in rn
          and 'renderFallback(maid, x, y, z, entityYaw, partialTicks, "native-unavailable");' in rn)
    check("CLIP_RESOLVER 以 maid.getModelId() 命中目录（根治 ResourceLocation 错键死链）",
          "CLIP_RESOLVER.apply(maid.getModelId())" in anim)
    check("换包全量失效：bedrockClips/runtimeBedrockAnimations/runtimeControllers/姿态去重集合",
          "bedrockClips.clear();" in cat and "runtimeBedrockAnimations.clear();" in cat
          and "runtimeControllers.clear();" in cat
          and "clearPoseFailureCache();" in cat
          and "POSE_FAILED.clear();" in gmodel and "REGISTER_FAILED.set(false);" in gmodel)
    check("SkinPackReader 为 BEDROCK 包保留 .json 动画原文",
          "if (ref.endsWith(\".json\")) {" in reader and "gecko && ref.endsWith(\".json\")" not in reader)
    check("rebuildRuntime 把包内 animation.json 编译为 clip、controller JSON 编译为控制器",
          "runtimeBedrockAnimations.put(id, clip);" in cat and "runtimeControllers.put(id, ctrl);" in cat
          and 'root.has("animation_controllers")' in cat)
    check("bedrockClip 优先命中运行时缓存再走目录 animation 资源",
          "runtimeBedrockAnimations.get(d.modelId())" in method(cat, "public com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockClip bedrockClip("))
    check("ClientProxy 注入控制器 resolver；控制器默认关（配置 BedrockAnimController=false，环境变量仅强制开）",
          "BedrockAnimation.setControllerResolver" in proxy
          and 'CONTROLLER_ENV = "1".equals(System.getenv("TLM_MODEL_CONTROLLER"))' in anim
          and "CONTROLLER_ENV || TouhouLittleMaid.BEDROCK_ANIM_CONTROLLER" in anim
          and 'Entry.bool("BedrockAnimController", "model", false,' in spec)

    print("[B] BedrockClip 格式覆盖")
    check("lerp_mode 与 curve 并列解析", '"lerp_mode"' in clip and "parseCurve" in clip)
    check("关键帧 pre/post 对象形态解析（vector 优先）",
          'ko.has("post")' in clip and 'ko.has("pre")' in clip and '"vector"' in clip)
    check("scale 轨道独立解析且提供 sampleScale",
          'readTrack(bo, "scale", bt, 2, boneCurve)' in clip and "public Map<String, float[]> sampleScale(" in clip)
    check("loop 字符串走 MolangEval 保守求值（未知表达式不循环）",
          "MolangEval.truth(str(loopEl)" in clip)
    check("blend_weight 常量/表达式保留到运行帧求值并 clamp",
          "float weight = 1f;" in clip and "weightExpr = str(w);" in clip
          and "public float weight(String clipName, Map<String, Double> vars)" in clip
          and "Math.max(0f, Math.min(1f, blendWeight))" in clip)
    check("r30 契约锚点仍在（linear/catmullrom 公式、mod、catch RuntimeException、Sample）",
          "(b.pre[0] - a.post[0]) * u" in clip and "(-p0[j] + 3 * p1[j] - 3 * p2[j] + p3[j])" in clip
          and "private static float mod" in clip and "catch (RuntimeException ex)" in clip
          and "new Sample(rot, pos, scale)" in clip)

    print("[C] MolangEval 纯求值器（零 MC 依赖）")
    check("MolangEval 不导入 Minecraft", "import net.minecraft" not in molang)
    check("支持三元/比较/与或非/四则/函数/别名 canonicalization",
          all(k in molang for k in ("double ternary(", "boolean truth(", "math.sin", "math.clamp",
                                     '"query."', '"variable."', '"temp."', '"q."', "statements(")))
    check("math.sin/cos 用角度制（对齐上游 MathBinding）",
          "Math.toRadians" in molang and "case \"math.cos\"" in molang)
    check("解析失败/除零/未知名一律安全返回 0",
          "catch (RuntimeException ex)" in molang and "return 0.0D;" in molang)
    check("standardVars 覆盖 query/ysm 与 r19 绑定同语义",
          "public static Map<String, Double> standardVars(" in molang
          and '"ysm.head_yaw"' in molang and '"query.anim_time"' in molang)

    print("[D] BedrockController 状态机（净新增、opt-in）")
    check("BedrockController 不导入 Minecraft", "import net.minecraft" not in ctrl)
    check("解析 format_version/animation_controllers/initial_state/states/transitions/on_entry/on_exit",
          '"animation_controllers"' in ctrl and '"initial_state"' in ctrl and '"transitions"' in ctrl
          and '"on_entry"' in ctrl and '"on_exit"' in ctrl and '"blend_weight"' in ctrl)
    check("4 跳转移上限与缺 initial 回落第一状态（确定性）",
          "hop < 4" in ctrl and "states.keySet().iterator().next()" in ctrl)
    check("Runtime 按女仆弱引用保存状态且 v.* 跨帧保留",
          "WeakHashMap" in anim and "private Map<String, Double> vars = new HashMap<>();" in ctrl)
    check("applyControllers 在 applyClips 之前叠加且异常降级 warnOnce",
          "Map<String, Double> controllerVars = applyControllers(c, clip, scripts, c.age, maid);" in anim
          and "warnOnce(\"ctrl:" in anim)
    check("未开启控制器时 r42 行为不变（默认 false + 空 clip 直接 return）",
          'if (!controllerEnabled() || clip == null || clip.isEmpty() || maid == null) return null;' in method(anim, "private static Map<String, Double> applyControllers("))
    player = (JAVA / "client/bedrock/BedrockClipPlayer.java").read_text(encoding="utf-8")
    native = (JAVA / "client/bedrock/BedrockNativeModel.java").read_text(encoding="utf-8")
    renderer = (JAVA / "client/bedrock/BedrockNativeRenderer.java").read_text(encoding="utf-8")
    check("普通 clip 与控制器层共用权重/旋转/position/scale 写回器",
          "BedrockClipPlayer.apply(" in method(anim, "private static void applyClips(")
          and "BedrockClipPlayer.apply(" in method(anim, "private static Map<String, Double> applyControllers(")
          and "clips.weight(name, vars)" in player and "bone.scaleX(scale(" in player)
    check("动画权重从单位缩放混合，骨骼每帧重置单位缩放",
          "1 + (target - 1) * weight" in player and "bone.resetAnimationScale();" in anim)
    check("缩放进入本地矩阵但不拉伸自身 pivot",
          "local.m00 *= n.sx" in native and "local.m03 = (n.px + n.ox) / 16.0F" in native)
    check("父缩放传递至子骨骼和装备挂点",
          "n.pose.mul(n.parent.pose, local)" in native and "public Matrix4f attachMatrix(" in native)
    check("非均匀缩放使用逆转置法线，负缩放恢复正面绕序",
          "n.normal.invert();" in native and "n.normal.transpose();" in native
          and "node.mirrored ? 3 - vertex : vertex" in renderer)
    check("零/负缩放与接触阴影退化路径可安全处理",
          "n.singular = true;" in native and "contact.head.singular" in native
          and "!Double.isFinite(length)" in renderer)
    check("控制器初始 on_entry、多个控制器与新帧 query 均执行",
          "if (!states.containsKey(controller)) execute(state.onEntry, externalVars);" in ctrl
          and "for (String ctrl : def.controllerNames())" in anim
          and "maid.motionY" in anim and "groundSpeed" in molang)
    for tcls, markers in [("BedrockClipPlayerTest", ("expressionWeightIsEvaluatedEveryFrameAndClamped", "scaleOnlyTrackReachesRuntimeAndInterpolatesFromIdentity")),
                          ("BedrockScaleTest", ("negativeScaleReversesWindingOncePerMirroredHierarchy", "nonUniformParentAndRotatedChildKeepNormalOrthogonalToSurface")),
                          ("BedrockControllerTest", ("initialEntryRunsOnceAndReadsFrameQueries", "controllersKeepIndependentStatesAndDefinitionIdentity"))]:
        source = TEST / "client/bedrock" / f"{tcls}.java"
        body = source.read_text(encoding="utf-8") if source.is_file() else ""
        check(f"{tcls} 覆盖本轮新增运行语义", all(marker in body for marker in markers))

    print("[E] position 通道离线数学 oracle（qingluka，默认仍关）")
    sample = json.loads((RES / "animations/chair/qingluka.animation.json").read_text(encoding="utf-8"))
    root_track = sample["animations"]["parallel0"]["bones"]["Root"]["position"]
    # Java 侧语义：linear 段内 u=(t-t0)/(t1-t0)，pos 单位=格，OFFSET_TO_PX=16；0.5s 处应在 -0.25 ↔ -0.55 之间
    def lerp_track(track, t):
        keys = sorted((float(k), v) for k, v in track.items() if isinstance(v, list))
        if t <= keys[0][0]:
            return keys[0][1]
        if t >= keys[-1][0]:
            return keys[-1][1]
        for (t0, v0), (t1, v1) in zip(keys, keys[1:]):
            if t0 <= t <= t1:
                u = 0.0 if t1 - t0 < 1e-6 else (t - t0) / (t1 - t0)
                return [a + (b - a) * u for a, b in zip(v0, v1)]
    y05 = lerp_track(root_track, 0.5)[1]
    check("oracle：Root.position@0.5s = -0.55 格（loop=true 端点回绕）", abs(y05 + 0.55) < 1e-3)
    y03 = lerp_track(root_track, 0.3)[1]
    check("oracle：@0.3s 线性内插介于 0.2917/0.3333 关键帧之间",
          -0.30476 <= y03 <= -0.25)
    check("position 通道仍默认关且保留 TLM_BEDROCK_ANIM_POS 开关（不盲翻默认）",
          "TLM_BEDROCK_ANIM_POS" in anim and "if (sample.pos != null && positionEnabled)" in player)
    check("控制器层的位移也走同一开关并按 layer 权重缩放",
          "BedrockClipPlayer.apply(" in method(anim, "private static Map<String, Double> applyControllers(")
          and "positionEnabled(), OFFSET_TO_PX" in method(anim, "private static Map<String, Double> applyControllers(")
          and "positionToPixels * weight" in player)

    print("[F] 真机数值断言接线与 JUnit")
    check("AutoShot.checkModelEngine 输出 [TLM/model-check] PASS|FAIL 并接在自检完成处",
          "[TLM/model-check] PASS" in auto and "[TLM/model-check] FAIL" in auto
          and "checkModelEngine();" in auto and "TLM_MODEL_ENGINE_CHECK" in auto)
    for tcls, marker in [("MolangEvalTest", "standardVarsMatchEngineSemantics"),
                         ("BedrockControllerTest", "runtimeTransitionsWhenMolangConditionTrue"),
                         ("BedrockClipFormatTest", "prePostObjectKeyframesResolve")]:
        check(f"{tcls} 存在且覆盖关键行为",
              (TEST / "client/bedrock" / f"{tcls}.java").is_file()
              and marker in (TEST / "client/bedrock" / f"{tcls}.java").read_text(encoding="utf-8"))
    check("禁改清单护栏未破坏（无 rotateCube 级改动、无 raw-rot、无薄片 cull 阈值改动痕迹）",
          "raw-rot" not in anim and "negateIndexXZ" not in cat and "compensateRotation" not in gmodel)

    print(f"\nRESULT: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    raise SystemExit(main())
