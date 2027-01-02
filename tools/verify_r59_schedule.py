#!/usr/bin/env python3
"""r59 三槽岗位日程 + 跨维女仆档案 + 小号/卷轴闭环静态契约门禁。"""
from __future__ import annotations

from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'src/main/java/com/github/tartaricacid/touhoulittlemaid'
RES = ROOT / 'src/main/resources/assets/touhou_little_maid'

passed = 0
failed = 0


def check(label: str, ok: bool, detail: str = '') -> None:
    global passed, failed
    if ok:
        passed += 1
        print('PASS', label)
    else:
        failed += 1
        print('FAIL', label, detail)


def java(rel: str) -> str:
    return (SRC / (rel + '.java')).read_text(encoding='utf-8')


policy = java('playbook/MaidSchedulePosPolicy')
state = java('entity/SchedulePosState')
home = java('entity/ai/MaidScheduleHome')
safety = java('entity/ai/TeleportSafety')
brain = java('entity/MaidBrainAi')
goals = java('entity/ai/MaidGoals')
maid = java('entity/EntityMaid')
tomb = java('entity/EntityTombstone')
world_data = java('world/MaidWorldData')
compass = java('item/ItemKappaCompass')
trumpet = java('item/ItemTrumpet')
scroll = java('item/ItemFoxScroll')
net = java('network/MaidSkinNetwork')
gui_main = java('client/GuiMaidMain')
gui_sched = java('client/GuiCheckSchedulePos')
gui_scroll = java('client/GuiFoxScroll')
selftest = java('runtime/MaidAiSelfTest')
zh = (RES / 'lang/zh_cn.lang').read_text(encoding='utf-8')
en = (RES / 'lang/en_us.lang').read_text(encoding='utf-8')

print('[A] 三槽岗位与半径规则')
check('默认半径 WORK=12 / IDLE=6 / REST=6',
      'DEFAULT_WORK_RADIUS = 12' in policy
      and 'DEFAULT_IDLE_RADIUS = 6' in policy
      and 'DEFAULT_REST_RADIUS = 6' in policy)
check('日程映射 ALL→WORK、phase 分槽',
      'MaidSchedule26.ALL' in policy and 'slotForPhase' in policy)
check('缺槽回退 WORK→IDLE、IDLE→WORK、REST→IDLE→WORK（不回退 REST）',
      'case WORK:' in policy and 'case REST:' in policy
      and policy.count('found = idle;') >= 2)
check('回岗阈值 (radius+4) 与远距传送阈值 max(64, 4*radius)',
      'radius + 4.0D' in policy and 'Math.max(64.0D, radius * 4.0D)' in policy)
check('NBT 子标签 MaidSchedulePos 且不污染旧 MaidData',
      'NBT_KEY = "MaidSchedulePos"' in state
      and 'schedulePos.writeToNBT(compound)' in maid
      and 'schedulePos.readFromNBT(compound)' in maid)
check('家模式开启且同维度同步 restrictCenter / restrictRadius',
      'maid.setRestrictCenter(center)' in home and 'maid.setRestrictRadius(t.radius())' in home)
check('调度器接入 MaidBrainAi.updateTask 且避开恐慌/战斗/骑乘/缺氧',
      'this.scheduleHome.tick(maid);' in brain
      and 'maid.brainAi().isSeekingAir() || maid.brainAi().evadingBlast()' in home
      and 'MaidActivity.PANIC' in home)
check('安全落点要求下方固体、非水非岩浆、可站立',
      'isSolid()' in safety and 'findSafeLanding' in safety and 'findTrumpetSpot' in safety)
check('超远回岗最多 10 次随机安全落点重试',
      'attempt < 10' in home and 'TeleportSafety.canStandAt' in home and 'TeleportSafety.safeTeleport' in home)

print('[B] AI 红线（16 Goal、canUse 纯读、MaidGoals moveTo=5）')
check('MaidGoals 内 MaidMovement.moveTo( 恰好 5 处',
      goals.count('MaidMovement.moveTo(') == 5,
      'count=' + str(goals.count('MaidMovement.moveTo(')))
check('MaidGoals 内 requiresMovement() { return false; } 恰好 5 处',
      goals.count('requiresMovement() { return false; }') == 5)
check('GECKO 不接入原生路径寻路',
      'GECKO' not in brain or '原生路径' not in home)

print('[C] 河童罗盘与小号')
check('罗盘写入三槽并自动开启家模式、立即刷新目标',
      'writeFromCompass(work, idle, rest, dim)' in compass
      and 'maid.setHomeModeEnable(true)' in compass
      and 'MaidScheduleHome.applyCurrentTarget(maid)' in compass)
check('罗盘潜行右键清空三槽并关闭家模式',
      'player.isSneaking()' in compass and 'clearAll()' in compass
      and 'maid.setHomeModeEnable(false)' in compass)
check('罗盘保留 verify_item_upgrade 需要的 setRestrictCenter(work)',
      'maid.setRestrictCenter(work);' in compass)
check('小号蓄力 20 tick、冷却 200 tick（COOLDOWN_TICKS=200）',
      'CHARGE_TICKS = 20' in trumpet and 'COOLDOWN_TICKS' in trumpet
      and 'COOLDOWN_TICKS = 200' in java('playbook/TrumpetPolicy')
      and 'setCooldown(this, COOLDOWN_TICKS)' in trumpet)
check('小号只拉当前维度自己名下女仆（world.loadedEntityList + isOwnedBy）',
      'worldIn.loadedEntityList' in trumpet and 'maid.isOwnedBy(player)' in trumpet
      and 'for (WorldServer' not in trumpet)
check('小号脱离骑乘并释放野餐座位、关闭家模式',
      'dismountRidingEntity()' in trumpet and 'releaseAndDismount' in trumpet
      and 'maid.setHomeModeEnable(false)' in trumpet)
check('小号对未加载/其他维度女仆只发提示不跨维度拉回',
      'countUnloadedForPlayer' in trumpet
      and '"message.touhou_little_maid.trumpet.unloaded_maid"' in trumpet
      and 'changeDimension' not in trumpet)

print('[D] 跨维档案与红白狐卷轴 GUI')
check('MaidWorldData 为 WorldSavedData 且挂在主世界 mapStorage',
      'extends WorldSavedData' in world_data and 'DATA_NAME = "tlm_maid_world_data"' in world_data
      and 'getMapStorage()' in world_data)
check('女仆生命周期挂钩：卸载写档案、加载/死亡移除档案',
      'onAddedToWorld' in maid and 'onRemovedFromWorld' in maid
      and 'putMaid' in maid and 'removeMaidByUuid' in maid)
check('墓碑生成写墓碑档案、销毁移除墓碑档案',
      'putTomb' in maid and 'onRemovedFromWorld' in tomb)
check('卷轴主手右键发 FoxScrollPackage 并合并实时实体+档案去重',
      'EnumHand.MAIN_HAND' in scroll and 'sendFoxScrollGui' in scroll
      and 'mergedMaids' in world_data and 'byId.put(maid.getUniqueID()' in world_data)
check('网络注册 13(S→C) / 14(S→C) / 15(C→S) 且不冲突',
      'SchedulePosSyncPacket.class, 13, Side.CLIENT' in net
      and 'FoxScrollPackage.class, 14, Side.CLIENT' in net
      and 'SetScrollPackage.class, 15, Side.SERVER' in net)
check('女仆主界面提供三槽岗位入口且主界面打开同步三槽数据',
      'BTN_SCHEDULE_POS = 30' in gui_main and 'GuiCheckSchedulePos' in gui_main
      and 'syncSchedulePosTo(player)' in java('gui/MaidGuiOpener'))
check('卷轴 GUI 按维度分组、分页 5 条、追踪走 SetScrollPackage',
      'PER_PAGE = 5' in gui_scroll and 'byDim' in gui_scroll
      and 'new SetScrollPackage(e.dim, e.x, e.y, e.z)' in gui_scroll)
check('追踪包服务端校验主手卷轴与坐标边界',
      'held.getItem() instanceof ItemFoxScroll' in java('network/SetScrollPackage')
      and '30_000_000L' in java('network/SetScrollPackage'))

print('[E] 本地化、手册与自检')
new_keys = [
    'gui.touhou_little_maid.schedule_pos.title',
    'gui.touhou_little_maid.button.schedule_pos',
    'gui.touhou_little_maid.fox_scroll.title_maid',
    'gui.touhou_little_maid.fox_scroll.track',
    'message.touhou_little_maid.trumpet.unloaded_maid',
    'message.touhou_little_maid.fox_scroll.tracked_pos',
]
check('新增 lang 键中英齐全',
      all(k + '=' in zh and k + '=' in en for k in new_keys))
check('进游戏 quick_tip 教程提示保持删除',
      'quick_tip' not in zh and 'quick_tip' not in en
      and 'quick_tip' not in ''.join(p.read_text(encoding='utf-8') for p in SRC.rglob('*.java')))
check('自检扩展至 ≥105 题并含三槽岗位与跨维档案用例（手办/雕像暂缓后序号前移）',
      any(f'CASE_COUNT = {n}' in selftest for n in range(105, 200))
      and 'schedule_three_slot_switch_and_radius' in selftest
      and 'fox_scroll_cross_dimension_and_track' in selftest)

print(f'TOTAL pass={passed} fail={failed}')
raise SystemExit(1 if failed else 0)
