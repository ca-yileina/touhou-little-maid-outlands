#!/usr/bin/env python3
"""检查女仆活动切换契约。传入集成服日志时同时核验逐项实测结果。"""
import re
import sys
from pathlib import Path

BASE = Path(__file__).resolve().parents[1] / 'src/main/java/com/github/tartaricacid/touhoulittlemaid'
def source(name):
    return (BASE / (name + '.java')).read_text(encoding='utf-8')

goals = source('entity/ai/MaidGoals')
scheduler = source('entity/ai/MaidGoalScheduler')
pickup = source('entity/task/MaidItemPickup')
feed = source('entity/task/FeedAnimalTaskExecutor')
milk = source('entity/task/MilkTaskExecutor')
suite = source('runtime/MaidAiSelfTest')
cases = re.findall(r'case (\d+) -> "([a-z0-9_]+)";', suite)
count = int(re.search(r'CASE_COUNT = (\d+)', suite).group(1))
checks = {
    '自检清单连续、无重名': 'caseIndex > lastCase' in suite and 'lastCase >= CASE_COUNT' in suite
        and len(set(n for _, n in cases)) == count and [int(i) for i, _ in cases] == list(range(count)),
    '第 84–89 题保留近战、换气和双威胁回归': [name for _, name in cases[84:90]] == [
        'melee_close_horde_yields_over_follow', 'nonwork_biter_not_tunnel_vision',
        'breath_covered_pool_side_exit', 'dual_lit_creeper_escape',
        'breath_blocked_exit_reroutes', 'mixed_lit_creeper_escape',
    ],
    '第 90–95 题覆盖深水三维导航、换气防传送与水下战斗': [name for _, name in cases[90:96]] == [
        'underwater_start_stays_at_feet', 'underwater_follow_vertical_shaft',
        'breath_no_teleport_when_owner_far', 'breath_drink_water_breathing_potion',
        'underwater_melee_pursuit_swims_to_target', 'breath_exempt_water_breathing_buff',
    ],
    '第 96–98 题覆盖野餐闭环（雕像与手办暂缓）': [name for _, name in cases[96:99]] == [
        'picnic_mat_place_and_expand', 'picnic_maid_sit_and_eat',
        'picnic_mat_break_cleanup',
    ],
    '第 99–104 题覆盖三槽岗位与跨维档案闭环': [name for _, name in cases[99:105]] == [
        'schedule_three_slot_switch_and_radius', 'schedule_far_return_and_safe_teleport',
        'compass_write_three_slots_and_clear', 'trumpet_teleport_and_cooldown',
        'maid_world_data_and_fox_scroll_merge', 'fox_scroll_cross_dimension_and_track',
    ],
    '第 105 题覆盖无线 IO 过滤与槽位配置': [name for _, name in cases[105:106]] == [
        'wireless_io_filter_and_slot_config',
    ],
    '第 106 题覆盖女仆备份规则与恢复照片净化': [name for _, name in cases[106:107]] == [
        'maid_backup_policy_and_photo_snapshot',
    ],
    '移动行为结束后交还路径': 'if (goal.requiresMovement()) MaidMovement.releasePath(maid);' in scheduler,
    '空转任务清理旧路径': 'if (!busy && !holdingTarget) MaidMovement.releasePath(maid);' in goals.split('class WorkGoal', 1)[1].split('class PickupGoal', 1)[0]
        and 'if (maid.getMoveHelper().isUpdating()) stopDirectMove(maid);' in source('entity/ai/MaidMovement'),
    '恐慌启停与活动层共用判断': goals.count('enginePanicking(maid)') >= 3 and 'lastDecision().panicking()' in goals,
    '远距离重聚兼顾战斗范围和传送距离': 'combatBlocksFollow' in goals and 'teleportDistance(maid)' in goals and 'MaidCombatLogic.attackLeashRadius(maid)' in goals,
    '漫游落点受家园限制': 'MaidPerception.withinHome(maid, spot)' in goals,
    '拾取扫描和实际吸收检查延迟': 'item.cannotPickup()' in pickup and 'entity.cannotPickup()' in pickup,
    '喂食和畜群计数排除女仆': '!(animal instanceof EntityMaid)' in feed and '!maid.isInLove()' in suite,
    '喂食检查年龄和食物并扣除对应槽位': all(k in feed for k in ('animal.getGrowingAge() != 0', 'animal.isBreedingItem(stack)', 'decrStackSize(slot, 1)')),
    '挤奶前复核位置、视线和背包容量': all(k in milk for k in ('!canMilk(maid, target, range)', 'MaidPerception.withinHome', 'canSee(cow)', 'inv.canFit(')) and 'entityDropItem' not in milk,
}
if len(sys.argv) == 2:
    log = Path(sys.argv[1]).read_text(encoding='utf-8', errors='replace')
    results = re.findall(r'\[TLM/ai-test\] case (\w+) (PASS|FAIL)', log)
    checks['实测结果与自检清单逐项吻合'] = results == [(name, 'PASS') for _, name in cases]
    summaries = re.findall(r'\[TLM/ai-test\] RESULT (.*)$', log, re.MULTILINE)
    checks['实测汇总'] = summaries == [f'{count}/{count} passed, 0 failed']
for name, ok in checks.items():
    print('PASS' if ok else 'FAIL', name)
sys.exit(0 if all(checks.values()) else 1)
