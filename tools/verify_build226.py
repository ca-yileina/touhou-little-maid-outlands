#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
build226 契约：以 build225 为基底的双向并集融合验证。

背景：build225 是别的 AI 从更早基线分叉的 6 版迭代（build220-225），
缺我方 build217/218/219 的 30+ 项改进；我方缺 build225 的渲染链修复与
build220-225 若干健壮性改进。本轮取并集，两边改进全部落到同一份源码。

验证分三组：
  A. 我方 build217/218/219 的改进已补入 build225 基底（逐文件断言）
  B. build225 基底自带的改进被保留（渲染链 + build220-225 健壮性）
  C. 渲染链成套性——这是「换肤界面渲染问题没修好」的根因：
     快照(9位) → 可见性(!sleeping) → 三个渲染器躺倒 → GL 纹理释放，缺一环即断。

每项从源码语义验证，接受等价/更强实现（两档/三档步进、yield/箭头 switch、
gamerule/ForgeEvent、absorb-copy/canFit 均视为等价）。
"""
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
RES = ROOT / "src/main/resources"

PASS = FAIL = 0

def check(name: str, cond: bool):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print(f"  FAIL  {name}")

def src(rel: str) -> str:
    return (PKG / rel).read_text(encoding="utf-8")


print("=== A. 我方 build217/218/219 改进已补入基底 ===")
# build219
maid = src("entity/EntityMaid.java")
check("setTaskId early return + 三连清理",
      "if (next.equals(this.dataManager.get(TASK_ID))) return;" in maid
      and "resetTaskExecutors();" in maid and "setWorking(false);" in maid)
check("resetTaskExecutors 调 cancelDraw", "AttackTaskExecutor.cancelDraw(this)" in maid)
check("坐下清攻击目标", "if (this.isSitting()) this.setAttackTarget(null);" in maid)
check("网络包清理已下沉（不重复）", "resetTaskExecutors()" not in src("network/MaidTaskPacket.java"))
joy = src("entity/JoyType.java")
check("JoyType 三个胜利枚举",
      all(x in joy for x in ("GOMOKU_WIN", "CCHESS_WIN", "WCHESS_WIN")))
bedrock_pose = src("client/BedrockPose.java")
check("BedrockPose !sleeping 门控（睡姿/坐姿互斥）",
      "boolean sitting = !sleeping &&" in bedrock_pose
      and "boolean riding = !sleeping &&" in bedrock_pose)
altar = src("command/CommandMaidAltar.java")
check("控制台自检用世界出生点",
      "sender instanceof EntityPlayer ? sender.getPosition() : world.getSpawnPoint()" in altar)
# build218
check("JoySeating 排除床 + 视线判定",
      all(x in src("entity/JoySeating.java") for x in ("isJoyFurniture", "withinMountReach", "BlockMaidBed")))
check("GuiClip scissor 栈 + move",
      all(x in src("client/gui/GuiClip.java") for x in ("ArrayDeque", "void move(")))
check("WirelessIO 两轮 isItemValidForSlot",
      "isItemValidForSlot" in src("item/bauble/WirelessIOBauble.java"))
check("ContainerMaidBauble 越界+分区",
      all(x in src("inventory/ContainerMaidBauble.java") for x in ("hotbar", "index < 0")))
check("AltarRecipes 延迟解析 FFD",
      "FarmersFutureDelight" in src("crafting/AltarRecipes.java"))
skin = src("client/GuiMaidSkin.java")
check("GuiMaidSkin 独立缩略图+动画",
      all(x in skin for x in ("thumbnailFor", "updateScreen", "GuiClip.move")))
# build217
nav = src("entity/ai/navigation/MaidPathNavigate.java")
check("执行层爬梯三件套",
      all(x in nav for x in ("activeLadder()", "onUpdateNavigation()", "entity.motionY")))
doors = src("entity/ai/MaidDoors.java")
check("木门/栅栏门独立配置+铁门守卫",
      all(x in doors for x in ("Flag.FENCE_GATE", "Material.IRON", "BlockFenceGate")))
combat = src("entity/ai/MaidCombatLogic.java")
check("拔刀剑命中记账 if(hit)", "boolean hit = target.attackEntityFrom" in combat and "if (hit) {" in combat)
reg = src("entity/task/MaidTaskExecutors.java")
check("任务注册健壮性（正则+命名空间归一化）",
      all(x in reg for x in ("ADDON_ID.matcher(taskId)", "canonicalId(taskId)", "MaidTaskIds.BY_ID.containsKey(path)")))


print("\n=== B. build225 基底自带改进已保留 ===")
anim = src("client/BedrockAnimation.java")
check("BedrockAnimation 9位快照 capture",
      "b.cubesAreHidden()" in anim and "b.getAlpha()" in anim)
check("resetBone 按快照还原 cubesHidden/alpha",
      "in.length > 7" in anim and "bone.cubesHidden(in[7]" in anim and "bone.alpha(in[8]" in anim)
check("RenderMaidNative 睡姿躺倒", "applyRotations" in src("client/RenderMaidNative.java"))
check("SkinTextureBinder GL 纹理释放", "deleteTexture" in src("client/SkinTextureBinder.java"))
check("MaidTaskPacket clearPath 已下沉到 setter",
      "getNavigator().clearPath();" in maid)
check("safeFileName 路径加固", "safeFileName" in src("skin/SkinPackDownloader.java"))
check("FFD 桥接注册条件化", "registerContentBridges" in src("entity/task/MaidTaskExecutors.java"))
check("FarmTaskExecutor 破坏方块前发 LivingDestroyBlockEvent（r16：逐格事件，替代误读上游的 mobGriefing 整体门控）",
      "ForgeEventFactory.onEntityDestroyBlock(maid, pos, state)" in src("entity/task/MaidBlockAccess.java")
      and "MaidBlockAccess.canDestroy(maid, world, pos)" in src("entity/task/FarmTaskExecutor.java"))
check("Honey canFit 无副作用预检（更强实现）",
      "canFit(output)" in src("entity/task/HoneyTaskExecutor.java"))


print("\n=== C. 渲染链成套性（渲染问题根因）===")
check("① 快照 9 位（capture 用 b.*、initialTransform 用 x.*，同位宽）",
      "b.cubesAreHidden()" in anim and "b.getAlpha()" in anim
      and "x.cubesAreHidden()" in anim and "x.getAlpha()" in anim)
check("② 可见性 !sleeping 门控", "!sleeping &&" in bedrock_pose)
renderers = ["client/RenderMaid.java", "client/GeoRenderMaid.java", "client/RenderMaidNative.java"]
check("③ 三个渲染器均有睡姿躺倒 applyRotations",
      all("applyRotations" in src(r) and "MaidBedPose.apply" in src(r) for r in renderers))
check("④ GL 纹理释放防泄漏", "deleteTexture" in src("client/SkinTextureBinder.java"))
# 资源完整性：老模型包 + 5 个 maid_icon（渲染问题的资源侧）
check("⑤ touhou_little_maid_old 老模型包齐全（69文件）",
      len(list((RES / "assets/touhou_little_maid_old").rglob("*.*"))) >= 69)
check("⑥ 5 个 maid_icon 图标齐全",
      len(list(RES.rglob("maid_icon.png"))) >= 5)


print(f"\n=== 汇总：{PASS} PASS / {FAIL} FAIL ===")
sys.exit(1 if FAIL else 0)
