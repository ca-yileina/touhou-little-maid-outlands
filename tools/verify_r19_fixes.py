#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r19 修复门禁（只读源码 + 纯逻辑复算，不依赖 Minecraft / JDK）。

内容来自两份独立审计（渲染管线 + 女仆 AI）并逐条对照上游 26.1 源码核实：

渲染：
  R1 GECKO 模型不转头（缺 GeckoMaidEntity.codeAnimation 的 HEAD locator 旋转）
  R2 GECKO Molang 头部变量轴/符号错误（query.head_x/y_rotation、ysm.head_yaw/pitch 应取上游
     netHeadYaw=-相对偏航 / headPitch=-xRot，旧实现 +pitch/+yaw 且轴互换）
  R3 无几何的 BEDROCK/legacy 皮肤回退成 GECKO 的 winefox 几何（应按类型回退 BEDROCK 默认几何）
  R4 ysm.input_vertical/horizontal 读客户端恒为 0 的 moveForward/moveStrafing（应从位移投影）
  R5 GECKO GUI 预览不参与裁剪框适配（高个模型被裁头）
  R6 表情气泡被 render_entity_scale 二次缩放
  R7 坏 GECKO 几何每帧重解析并重建兜底模型
  R9 零缩放隐藏骨骼把气泡锚点顶高

AI：
  A1 家模式回家判定用 2D + getWorkRange，与 withinHome(3D) 打架
  A2 偷吃目标不可达时死锁（findEdible 无可达性过滤，tick 永不放�弃）
  A3 直走零进展自停是一次性窗口（动过 0.75 格后再也不触发）
  A4 偷吃/在家餐重复加经验（applyJoy 内部已 +1）
  A5 远程任务被投射物命中后被动举盾 100 tick（抢走 activeHand 无法拉弓）
  A6 MaidTemptGoal 起始未记录朝向（受惊动物 6 格内起步立即吓跑）
  A7 贴着储物方块时 canReach 返回 false（起点即最近节点）
  A8 HazardGoal 停止后不清路径
  A9 着火找水不判可达/家园边界
  A10 引爆规避兜底距离写死 6 格（高压苦力怕 13 格圈不够）
  A12 主人换乘载具后女仆留在旧载具

用法: python3 tools/verify_r19_fixes.py
"""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
UP = ROOT.parent / "参考-上游26.1.2/src/main/java/com/github/tartaricacid/touhoulittlemaid"
PASS = FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + (("  <- " + detail) if detail else ""))


def strip(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r"//[^\n]*", "", text)


def read(rel, base=PKG):
    p = base / rel
    return strip(p.read_text(encoding="utf-8")) if p.exists() else ""


def body(text, header):
    idx = text.find(header)
    if idx < 0:
        return ""
    start = text.index("{", idx)
    depth = 0
    for i in range(start, len(text)):
        if text[i] == "{":
            depth += 1
        elif text[i] == "}":
            depth -= 1
            if depth == 0:
                return text[start:i]
    return ""


def main():
    batch = read("client/MaidGeoBatch.java")
    geo = read("client/GeoRenderMaid.java")
    mgm = read("client/MaidGeoModel.java")
    catalog = read("client/MaidModelCatalog.java")
    preview = read("client/MaidPreview.java")
    bounds = read("client/MaidModelBounds.java")
    goals = read("entity/ai/MaidGoals.java")
    move = read("entity/ai/MaidMovement.java")
    maid = read("entity/EntityMaid.java")
    tempt = read("entity/ai/MaidTemptGoal.java")
    vf = read("entity/ai/MaidVehicleFollow.java")

    print("== 上游证据：渲染 ==")
    if UP.exists():
        gme = read("client/entity/GeckoMaidEntity.java", UP)
        qb = read("geckolib3/core/molang/builtin/QueryBinding.java", UP)
        ys = read("client/animation/gecko/molang/YSMBinding.java", UP)
        ae = read("geckolib3/core/AnimatableEntity.java", UP)
        mi = read("client/animation/gecko/molang/variable/MoveInputVariable.java", UP)
        check("U1 上游 GeckoMaidEntity.codeAnimation 把 headPitch/netHeadYaw 加到 HEAD locator 骨骼",
              "locatorGroup(GeoLocatorType.HEAD)" in gme
              and "Math.toRadians(data.headPitch)" in gme and "Math.toRadians(data.netHeadYaw)" in gme)
        check("U2 上游 query.head_x_rotation=netHeadYaw、query.head_y_rotation=headPitch",
              'var("head_x_rotation", ctx -> ctx.data().netHeadYaw)' in qb
              and 'var("head_y_rotation", ctx -> ctx.data().headPitch)' in qb)
        check("U3 上游 ysm.head_yaw=netHeadYaw、ysm.head_pitch=headPitch",
              'var("head_yaw", ctx -> ctx.data().netHeadYaw)' in ys
              and 'var("head_pitch", ctx -> ctx.data().headPitch)' in ys)
        check("U4 上游 AnimatableEntity：headPitch=-rawHeadPitch、netHeadYaw=-livingState.yRot",
              "entityModelData.headPitch = -entityModelData.rawHeadPitch;" in ae
              and "netHeadYaw = -livingState.yRot;" in ae)
        check("U5 上游 input_* 由位置增量投影到实体朝向（atan2(z,x) 与视图偏航差）",
              "getPositionDelta()" in mi and "Mth.atan2(z, x)" in mi and "Mth.cos(" in mi and "Mth.sin(" in mi)
        rgt = read("geckolib3/geo/raw/tree/RawGeometryTree.java", UP)
        check("U6 上游 HEAD locator = stripNumSuffix 后等于 Head", "stripNumSuffix" in rgt and "GeoLocatorType.getByName" in rgt)

    print("== 渲染 R1：GECKO 头看目标 ==")
    check("R1a MaidGeoBatch 有 HEAD locator 识别（Head / Head<数字>）",
          "static boolean isHeadLocator(String name)" in batch and 'name.startsWith("Head")' in batch
          and "Character.isDigit(name.charAt(i))" in batch)
    check("R1b 渲染时把 headPitch/headYaw 临时叠加到骨骼 rotationX/rotationY 并还原",
          "bone.setRotationX(oldRotX + headPitchRad);" in batch
          and "bone.setRotationY(oldRotY + headYawRad);" in batch
          and "bone.setRotationX(oldRotX);" in batch and "bone.setRotationY(oldRotY);" in batch)
    check("R1c GeoRenderMaid.render 传 maid/partialTicks 给 MaidGeoBatch.draw",
          "geometry.draw(model, maid, partialTicks, red, green, blue, alpha)" in geo)
    check("R1d 头偏航/俯仰增量符号对齐上游（netHeadYaw=-相对偏航、headPitch=-xRot）",
          "Math.toRadians(-MathHelper.wrapDegrees(head - body))" in batch
          and "Math.toRadians(-pitch)" in batch)

    print("== 渲染 R2/R4：Molang 变量 ==")
    um = body(mgm, "private static void updateMolangContext(")
    check("R2a ysm.head_yaw / ysm.head_pitch 取负（上游 EntityModelData）",
          'parser.setValue("ysm.head_yaw", -yawOffset);' in um and 'parser.setValue("ysm.head_pitch", -pitch);' in um)
    check("R2b query.head_x_rotation=-yawOffset、query.head_y_rotation=-pitch（轴 + 符号修正）",
          'parser.setValue("query.head_x_rotation", -yawOffset);' in um
          and 'parser.setValue("query.head_y_rotation", -pitch);' in um
          and 'parser.setValue("query.head_x_rotation", pitch);' not in um)
    check("R4a input_vertical/horizontal 由位移 (posX-prevPosX, posZ-prevPosZ) 投影",
          "maid.posX - maid.prevPosX" in um and "Math.atan2(moveZ, moveX)" in um
          and "Math.cos(Math.toRadians(relative))" in um and "Math.sin(Math.toRadians(relative))" in um)
    check("R4b 不再读恒为 0 的 moveForward/moveStrafing", "maid.moveForward" not in um and "maid.moveStrafing" not in um)

    print("== 渲染 R3/R5/R6/R7/R9 ==")
    check("R3 无几何皮肤按类型回退：GECKO→winefox，BEDROCK→内置 BEDROCK 默认几何",
          "defaultBedrockGeo" in catalog
          and "geo = entry.isGecko() ? fallbackGeo : fallbackBedrockGeo;" in catalog
          and "defs.values().stream().filter(Def::isBedrock)" in catalog)
    check("R5 GECKO 预览用记录的真实包围盒参与 PreviewSizing.fit",
          "MaidModelBounds.turnWidthPx(def.modelId())" in preview and "MaidModelBounds.topPx(def.modelId(), 0.0F)" in preview
          and "recordById(modelId, top, maxHoriz)" in batch
          and "static void recordById(String modelId, float topBlocks, float maxHorizBlocks)" in bounds)
    check("R6 表情气泡在模型缩放矩阵之外渲染（GECKO + 原生两条路径），锚点按 s 换算",
          "MaidEmoteRenderer.render(maid, x, y + s * emoteAnchorY(maid), z, emote)" in geo
          and "MaidEmoteRenderer.render(maid, x, y + s * anchorY(maid, model.topPx()), z, emote)" in geo
          and geo.count("scaled = false;") >= 2)
    check("R7 坏几何兜底只构建一次并写入 MODEL_CACHE",
          "private GeoModel cachedFallback(ResourceLocation failed)" in mgm
          and 'MODEL_CACHE.put(failed.toString(), fallback);' in mgm
          and "if (cached != null) return cached;" in body(mgm, "private GeoModel builtinGeoModel("))
    check("R9 零缩放塌缩骨骼整棵子树跳过（不参与绘制与最高点记录）",
          "static boolean collapsed(GeoBone bone)" in batch and "if (collapsed(bone)) return;" in batch)

    print("== AI A1/A2/A3/A4 ==")
    hg = body(goals, "public static final class HomeGoal")
    check("A1 HomeGoal.outside 委托 MaidPerception.withinHome（3D 同判据）",
          "return !MaidPerception.withinHome(maid, new BlockPos(maid.posX, maid.posY, maid.posZ));" in hg
          and "getWorkRange()" not in body(hg, "static boolean outside("))
    se = body(goals, "public static final class StealEdibleGoal")
    check("A2 偷吃用 ApproachMemory<BlockPos>：start 判可达、tick 无进展拉黑、canUse 跳过拉黑目标",
          "ApproachMemory<BlockPos> approach" in se and "approach.reject(this.target, maid.ticksExisted)" in se
          and "approach.observe(this.target, Math.sqrt(distSq), maid.ticksExisted)" in se
          and "approach.blocked(edible, maid.ticksExisted)" in se)
    mu = body(move, "private static boolean moveToUnchecked(")
    check("A3 直走零进展改为滚动窗口：满一窗有进展就重置锚点",
          "if (state.ticks >= DIRECT_STUCK_TICKS)" in mu
          and "state.anchorX = maid.posX;" in mu and "state.anchorZ = maid.posZ;" in mu
          and mu.count("state.ticks = 0;") >= 2)
    check("A4 偷吃 / 在家餐不再重复加经验（applyJoy 内部已 +1）",
          'maid.applyJoy("StealEdibleBlock");\n' in goals
          and 'maid.applyJoy("StealEdibleBlock");\n            maid.addMaidExperience' not in goals
          and 'maid.applyJoy("HomeMeal");\n' in goals
          and 'applyJoy("HomeMeal");\n            if (gained) maid.addMaidExperience' not in goals
          and 'applyJoy("OnHomeMeal");\n            if (sat) maid.addMaidExperience' not in goals)

    print("== AI A5/A6/A7/A8/A9/A10/A12 ==")
    atk = body(maid, "public boolean attackEntityFrom(")
    sh = body(maid, "public void updateShieldBlock()")
    check("A5 被动举盾只给 attack 任务（投射物命中设置 + 每 tick 非 attack 清零）",
          '"attack".equals(this.getTaskId())' in atk
          and 'if (!"attack".equals(this.getTaskId())) this.passiveShieldTicks = 0;' in sh)
    check("A6 MaidTemptGoal.startExecuting 记录起始俯仰/偏航",
          "this.recordedPitch = this.maid.rotationPitch;" in tempt
          and "this.recordedYaw = this.maid.rotationYaw;" in tempt)
    hm = body(goals, "public static final class HomeMealGoal")
    check("A7 在家餐贴脸（d<=REACH_SQ）跳过 canReach",
          "if (d > REACH_SQ && !MaidMovement.canReach(maid, pos)) continue;" in hm)
    hz = body(goals, "public static final class HazardGoal")
    check("A8 HazardGoal.stop 清路径 + 停直走兜底",
          "maid.getNavigator().clearPath();" in body(hz, "public void stop(")
          and "MaidMovement.stopDirectMove(maid);" in body(hz, "public void stop("))
    fw = body(move, "private static BlockPos findWater(")
    check("A9 着火找水只认家园内且可达的水源",
          "MaidPerception.withinHome(maid, pos)" in fw and "canReach(maid, pos)" in fw)
    da = body(move, "public static void dodgeAwayFrom(")
    check("A10 引爆规避兜底距离按 clearRadius 缩放（至少退到圈外 0.5 格）",
          "clearRadius - current + 0.5D" in da and "Math.max(DODGE_FALLBACK_DISTANCE" in da)
    check("A12 主人换乘后先离开旧跟随载具",
          "onManagedVehicle && st.followedVehicle == maidVehicle && st.cooldown <= 0" in vf
          and vf.count("st.followedVehicle = null;") >= 2)

    print("== 纯逻辑复算 ==")
    def is_head(name):
        if name is None or not name.startswith("Head"): return False
        return all(c.isdigit() for c in name[4:])
    check("head locator：Head/Head2/Head12 命中，HeadTop/head/None 不命中",
          is_head("Head") and is_head("Head2") and is_head("Head12")
          and not is_head("HeadTop") and not is_head("head") and not is_head(None))
    def input_vec(yaw, dx, dz):
        if dx * dx + dz * dz < 1e-8: return (0.0, 0.0)
        move_angle = __import__("math").degrees(__import__("math").atan2(dz, dx))
        entity_yaw = 90.0 - ((-yaw + 180) % 360 - 180)
        rel = ((move_angle - entity_yaw) + 180) % 360 - 180
        import math
        return round(math.cos(math.radians(rel)), 6), round(math.sin(math.radians(rel)), 6)
    check("位移投影：朝北(yaw=180)前进 dz=-1 → vertical=+1；右移 dx=+1 → horizontal=+1",
          input_vec(0, 0, 1) == (1.0, 0.0) and input_vec(0, -1, 0) == (0.0, 1.0)
          and input_vec(0, 0, 0) == (0.0, 0.0))
    def fallback(clear, current): return max(6.0, clear - current + 0.5)
    check("兜底距离：高压(13)贴身(1 格) → 12.5 格；普通(7) 4 格 → 6 格",
          fallback(13.0, 1.0) == 12.5 and fallback(7.0, 4.0) == 6.0)

    print(f"\n{PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    raise SystemExit(main())
