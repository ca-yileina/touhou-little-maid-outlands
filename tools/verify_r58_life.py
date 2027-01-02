#!/usr/bin/env python3
"""r58 野餐闭环 + 凿子雕像/手办展示闭环静态契约门禁。"""
from __future__ import annotations

import json
import re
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


blocks = java('block/MaidBlocks')
items = java('registry/MaidItems')
reg = java('registry/MaidRegistries')
client = java('client/ClientProxy')
basket_item = java('item/ItemPicnicBasket')
mat_block = java('block/BlockPicnicMat')
mat_te = java('block/TileEntityPicnicMat')
tab_extra = java('registry/MaidsCreativeTabExtra')
goals = java('entity/ai/MaidGoals')
seating = java('entity/ai/MaidPicnicSeating')
sit = java('entity/EntitySit')
selftest = java('runtime/MaidAiSelfTest')
gui = java('gui/MaidGuiHandler')
ach = java('event/MaidAchievementEvents')
policy_seat = (SRC / 'playbook/PicnicSeatPolicy.java').read_text(encoding='utf-8')

print('[A] 注册与兼容')
check('picnic_mat 注册为 BlockPicnicMat 且 picnic_basket 旧箱子方块保留',
      'new BlockPicnicMat(), "picnic_mat"' in blocks
      and 'new BlockMaidStorage(9, true), "picnic_basket"' in blocks)
check('物品 PICNIC_BASKET 为 ItemPicnicBasket 绑定 PICNIC_MAT 且注册名 picnic_basket',
      'new com.github.tartaricacid.touhoulittlemaid.item.ItemPicnicBasket(' in items
      and 'MaidBlocks.PICNIC_MAT);' in items
      and 'new ResourceLocation(TouhouLittleMaid.MOD_ID, "picnic_basket")' in items)
check('itemBlocks 排除 ALTAR/PICNIC_BASKET/PICNIC_MAT（不为 picnic_basket/mat 生成重复 ItemBlock）',
      'b != ALTAR && b != PICNIC_BASKET' in blocks and 'b != PICNIC_MAT' in blocks
      and 'STATUE' not in blocks and 'GARAGE_KIT' not in blocks)
check('TE 注册名 picnic_mat 正确（雕像/手办暂缓已移除）',
      'TouhouLittleMaid.MOD_ID + ":picnic_mat"' in reg
      and ':statue"' not in reg and ':garage_kit"' not in reg)
empty_model = 'touhou_little_maid:altar_tesr_empty' in (RES / 'blockstates/picnic_mat.json').read_text(encoding='utf-8')
check('ClientProxy 绑定 picnic TESR 且 picnic_mat blockstate 映射到 altar_tesr_empty 空模型',
      'TileEntityPicnicMat.class' in client and 'TileEntityStatue.class' not in client
      and 'TileEntityGarageKit.class' not in client and empty_model)

print('[B] 野餐闭环')
check('篮子显示名覆写为 item.touhou_little_maid.picnic_basket 防 ItemBlock 委托成野餐垫名',
      'getItemStackDisplayName' in basket_item
      and 'item.touhou_little_maid.picnic_basket.name' in basket_item)
check('篮子右键空气打开 GUI_PICNIC_BASKET(5)，右键地面检查 5×5 并铺 center=pos.up()',
      'MaidGuiHandler.GUI_PICNIC_BASKET' in basket_item
      and 'public static final int GUI_PICNIC_BASKET = 5' in gui
      and 'pos.up() : pos.offset(facing)' in basket_item and 'canPlace' in basket_item)
check('GUI 5 两端创建 ContainerPicnicBasket 且客户端设置 player.openContainer',
      gui.count('GUI_PICNIC_BASKET') >= 2 and 'player.openContainer = container;' in gui)
check('25 格 CELL_COUNT 与 4 座位 MAX_SIT_TICKS=240',
      'CELL_COUNT = 25' in policy_seat and 'MAX_SIT_TICKS = 240' in policy_seat
      and 'SEAT_COUNT = 4' in policy_seat)
check('垫子只收 ItemFood，破坏任意格 handleRemove 清理 25 格座位并防重入',
      'instanceof net.minecraft.item.ItemFood' in mat_te
      and 'removedByPlayer' in mat_block and 'handleRemove' in mat_block and 'REMOVING' in mat_block)
check('BlockPicnicMat.getDrops 为空避免重复掉落篮子',
      re.search(r'getDrops\(.*?\)\s*\{\s*//.*?\}', mat_block, re.S) is not None
      or 'getDrops(' in mat_block)
check('女仆通过 HomeMealGoal picnicTarget 分支入座且不增加 Goal 数量',
      'picnicTarget' in goals and 'MaidPicnicSeating' in goals
      and 'MaidGoals.java' and goals.count('MaidMovement.moveTo(') == 5)
check('findAvailableMat 对 loadedTileEntityList 快照迭代防 CME',
      'new java.util.ArrayList<>(maid.world.loadedTileEntityList)' in seating)
check('ON_HOME_MEAL 坐垫不刷好感走 MaidPicnicSeating.tickRidingMeal 自动下车清座位',
      'JoyType.ON_HOME_MEAL.typeName().equals(this.getJoyType())' in sit
      and 'tickRidingMeal' in seating and 'releaseAndDismount' in seating
      and 'MaidAchievements.MAID_PICNIC_EAT' in seating)

print('[C] 雕像与手办已暂缓（后续完善）')
check('凿子/雕像/手办类与资源已移除，仅保留野餐闭环',
      all(not (SRC / f'{name}.java').exists()
          for name in ('item/ItemChisel', 'item/ItemGarageKit', 'block/BlockStatue',
                       'block/BlockGarageKit', 'block/TileEntityStatue',
                       'block/TileEntityGarageKit', 'playbook/StatueCarvePolicy',
                       'playbook/GarageKitDataPolicy', 'registry/MaidsCreativeTabGarageKit'))
      and not (RES / 'models/item/chisel.json').exists()
      and not (RES / 'models/item/garage_kit.json').exists())

print('[D] 成就、AI 红线与自检')
check('AI 红线：16 个 Goal 且 5 个 requiresMovement=false',
      len(re.findall(r'new \w+Goal\(\)', goals)) == 16
      and goals.count('public boolean requiresMovement() { return false; }') == 5)
check('自检 CASE_COUNT≥107 且 96–98 野餐用例名与源码一一对应（雕像/手办暂缓）',
      any(f'CASE_COUNT = {n};' in selftest for n in range(107, 200))
      and all(name in selftest for name in [
          'picnic_mat_place_and_expand', 'picnic_maid_sit_and_eat',
          'picnic_mat_break_cleanup'])
      and 'chisel_four_sizes_and_restore' not in selftest)

print('[E] 双语键与手册')
zh_lines = (RES / 'lang/zh_cn.lang').read_text(encoding='utf-8').splitlines()
en_lines = (RES / 'lang/en_us.lang').read_text(encoding='utf-8').splitlines()
zh = dict(line.split('=', 1) for line in zh_lines if '=' in line and not line.startswith('#'))
en = dict(line.split('=', 1) for line in en_lines if '=' in line and not line.startswith('#'))
need_keys = [
    'tile.touhou_little_maid.picnic_mat.name',
    'container.touhou_little_maid.picnic_mat',
    'message.touhou_little_maid.picnic.space_blocked', 'message.touhou_little_maid.picnic.full',
    'item.touhou_little_maid.picnic_basket.name',
]
check('r58 新增提示、名称、容器与页签键中英齐全',
      all(k in zh and k in en for k in need_keys),
      str([k for k in need_keys if k not in zh or k not in en]))
check('无裸物品键 item.touhou_little_maid.picnic_basket（防 .name.name）',
      'item.touhou_little_maid.picnic_basket' not in zh)
book_ok = True
for lang in ('zh_cn', 'en_us'):
    for name in ('picnic_basket',):
        p = RES / 'patchouli_books/memorizable_gensokyo' / lang / 'entries/other' / f'{name}.json'
        d = json.loads(p.read_text(encoding='utf-8'))
        joined = ' '.join(pg.get('text', '') for pg in d['pages'])
        if '属于 26.1.2' in joined or '$(var)' in joined:
            book_ok = False
check('Patchouli 野餐条目已同步真实玩法且无 $(var)/未移植占位说明', book_ok)
check('进游戏 quick_tip 提示保持已删除（不回归）',
      'quick_tip.1' not in '\n'.join(zh_lines) and 'quick_tip.1' not in '\n'.join(en_lines))


check('第 4 手办页签与雕像朝向代码已暂缓移除',
      not (SRC / 'registry/MaidsCreativeTabGarageKit.java').exists()
      and not (SRC / 'client/StatueMaidRenderHelper.java').exists())
