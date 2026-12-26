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
count = int(re.search(r'caseIndex >= (\d+)', suite).group(1))
checks = {
    '自检清单连续、无重名': len(set(n for _, n in cases)) == count and [int(i) for i, _ in cases] == list(range(count)),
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
    checks['实测汇总'] = f'RESULT {count}/{count} passed, 0 failed' in log
for name, ok in checks.items():
    print('PASS' if ok else 'FAIL', name)
sys.exit(0 if all(checks.values()) else 1)
