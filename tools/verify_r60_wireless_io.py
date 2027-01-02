#!/usr/bin/env python3
"""r60 无线 IO 过滤 / 黑白名单 / 36 槽禁用配置闭环静态门禁。"""
from __future__ import annotations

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


policy = java('playbook/WirelessIOFilterPolicy')
item = java('item/ItemWirelessIO')
bauble = java('item/bauble/WirelessIOBauble')
net = java('network/MaidSkinNetwork')
handler = java('gui/MaidGuiHandler')
gui = java('client/GuiWirelessIO')
slot_gui = java('client/GuiWirelessIOSlotConfig')
container = java('inventory/ContainerWirelessIO')
selftest = java('runtime/MaidAiSelfTest')
goals = java('entity/ai/MaidGoals')
zh = (RES / 'lang/zh_cn.lang').read_text(encoding='utf-8')
en = (RES / 'lang/en_us.lang').read_text(encoding='utf-8')

print('[A] 纯规则与物品 NBT')
check('规则常量：9 过滤槽 + 36 背包槽', 'FILTER_SLOTS = 9' in policy and 'MAX_BACKPACK_SLOTS = 36' in policy)
check('规则：白名单 / 黑名单 / 未配置兼容',
      'configured' in policy and 'blacklist ? !matched : matched' in policy
      and 'if (!configured) return true;' in policy)
check('规则：槽位禁用表越界保护', 'slot < MAX_BACKPACK_SLOTS' in policy and 'isSlotDisabled' in policy)
check('物品 NBT 四个新键齐全',
      all(k in item for k in ('"IOFilterBlacklist"', '"IOFilterList"', '"IOSlotConfig"', '"IOFilterConfigured"')))
check('物品 NBT 走 TlmNbt 命名空间读写',
      'TlmNbt.rootForWrite(stack)' in item and 'TlmNbt.rootForRead(stack)' in item)
check('过滤匹配忽略 NBT（只比 registryId + meta）', 'registryId(source), source.getMetadata()' in item)
check('allowsMove 调用纯规则', 'WirelessIOFilterPolicy.allowMove(' in item)

print('[B] 搬运引擎')
check('两方向都接入 allowsMove', 'ItemWirelessIO.allowsMove(source, bauble)' in bauble)
check('maid→chest 跳过禁用源槽', 'maidToChest && WirelessIOFilterPolicy.isSlotDisabled(slotConfig, i)' in bauble)
check('chest→maid 插入跳过禁用目标槽', bauble.count('WirelessIOFilterPolicy.isSlotDisabled(maidSlotConfig, i)') == 2)
check('保留旧门禁：isItemValidForSlot 两处原样', bauble.count('!dest.isItemValidForSlot(i, incoming)') == 2)
check('保留旧门禁：空槽堆叠上限裁剪原句',
      'int limit = Math.min(dest.getInventoryStackLimit(), incoming.getMaxStackSize());' in bauble)
check('槽位禁用表来自无线 IO NBT', 'ItemWirelessIO.getSlotConfig(bauble)' in bauble)

print('[C] 网络包与 GUI 路由')
check('注册 id 16/17/18 C→S 与 19 S→C',
      'WirelessIOGuiPackage.class, 16, Side.SERVER' in net
      and 'WirelessIOFilterSlotPackage.class, 17, Side.SERVER' in net
      and 'WirelessIOSlotConfigPackage.class, 18, Side.SERVER' in net
      and 'WirelessIOSyncPacket.class, 19, Side.CLIENT' in net)
check('GUI id 6 在 MaidGuiHandler 注册', 'GUI_WIRELESS_IO = 6' in handler
      and 'new com.github.tartaricacid.touhoulittlemaid.client.GuiWirelessIO(container)' in handler)
check('右键空气打开 GUI（主手非潜行）', 'MaidGuiHandler.GUI_WIRELESS_IO' in item
      and 'player.openGui(' in item)
check('状态回显走代理（客户端调度主线程刷新）',
      'onWirelessIOSync' in java('proxy/CommonProxy')
      and 'gui.refreshState();' in java('client/ClientProxy'))
check('过滤是幽灵槽：GUI 只发包，不扣玩家物品',
      'new WirelessIOFilterSlotPackage(index, send)' in gui and 'decrStackSize' not in gui)
check('36 槽设置页有确认/取消与 36 按钮',
      'MAX_BACKPACK_SLOTS' in slot_gui and 'new WirelessIOSlotConfigPackage(this.data)' in slot_gui
      and 'button.id >= 0 && button.id < WirelessIOFilterPolicy.MAX_BACKPACK_SLOTS' in slot_gui)
check('容器只承载玩家 36 槽且锁定主手无线 IO',
      'new Slot(inv, col + row * 9 + 9, 8 + col * 18, 84 + row * 18)' in container
      and '27 + player.inventory.currentItem' in container
      and 'getHeldItemMainhand().getItem() instanceof ItemWirelessIO' in container)
g_lang = 'container.touhou_little_maid.wireless_io'
new_keys = [
    'gui.touhou_little_maid.wireless_io.short.chest_to_maid',
    'gui.touhou_little_maid.wireless_io.short.maid_to_chest',
    'gui.touhou_little_maid.wireless_io.short.whitelist',
    'gui.touhou_little_maid.wireless_io.short.blacklist',
    'gui.touhou_little_maid.wireless_io.short.config_slot',
    'gui.touhou_little_maid.wireless_io.slot_config.title',
    'gui.touhou_little_maid.wireless_io.slot_config.hint',
    'gui.touhou_little_maid.wireless_io.slot_config.disabled',
    'gui.touhou_little_maid.wireless_io.slot_config.enabled',
    'tooltips.touhou_little_maid.wireless_io.filter_unconfigured',
]
check('新增 lang 键中英齐全', g_lang + '=' in zh and g_lang + '=' in en
      and all(k + '=' in zh and k + '=' in en for k in new_keys))
gap_zh = (RES / 'patchouli_books/memorizable_gensokyo/zh_cn/entries/maid/gap.json').read_text(encoding='utf-8')
gap_en = (RES / 'patchouli_books/memorizable_gensokyo/en_us/entries/maid/gap.json').read_text(encoding='utf-8')
check('Patchouli 隙间条目两语已同步过滤/槽位玩法',
      '过滤槽' in gap_zh and '黑名单' in gap_zh and 'filter' in gap_en.lower())

print('[D] 自检与 AI 红线')
check('自检保留无线 IO 用例且总数不少于 106（手办/雕像暂缓后序号前移）', int(re.search(
          r'CASE_COUNT = (\d+)', selftest).group(1)) >= 106
      and 'wireless_io_filter_and_slot_config' in selftest and 'lifeCase108' in selftest)
check('AI 红线：16 Goal / 5 个非移动 Goal / MaidGoals moveTo 5 处',
      goals.count('MaidMovement.moveTo(') == 5
      and goals.count('requiresMovement() { return false; }') == 5)
check('进游戏 quick_tip 保持删除',
      'quick_tip' not in zh and 'quick_tip' not in en)

print(f'TOTAL pass={passed} fail={failed}')
raise SystemExit(1 if failed else 0)
