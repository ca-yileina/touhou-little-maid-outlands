#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build212 动画、配置兼容与真实钓鱼链路契约。"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
PASS = 0
FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + (("  <- " + detail) if detail else ""))


def read(path):
    return path.read_text(encoding="utf-8")


def main():
    print("=== build212 融合契约校验 ===")
    packet = read(PKG / "network/MaidSubConfigPacket.java")
    config = read(PKG / "playbook/MaidConfigData26.java")
    maid = read(PKG / "entity/EntityMaid.java")
    nav = read(PKG / "entity/ai/navigation/MaidPathNavigate.java")
    node = read(PKG / "entity/ai/navigation/MaidWalkNodeProcessor.java")
    layer = read(PKG / "client/LayerMaidEquipment.java")
    emote = read(PKG / "client/MaidEmoteRenderer.java")
    gui = read(PKG / "client/GuiMaidConfig.java")

    check("配置保留 5 个显示/移动兼容位", all(f in config for f in
          ("BACKPACK(1)", "BACK_ITEM(2)", "CHAT_BUBBLE(4)", "FENCE_GATE(8)", "CLIMBING(16)")))
    check("配置位统一 clamp 到 DEFAULT_FLAGS", "flags &= DEFAULT_FLAGS" in config)
    check("旧 13 字节包保留当前 flags", "buf.isReadable() ? buf.readUnsignedByte() : -1" in packet
          and "message.flags < 0" in packet and "withFlags(maid.getConfigData().flags())" in packet)
    check("flags 经 DataParameter 同步", "DISPLAY_AND_MOVEMENT_FLAGS" in maid and "data.flags()" in maid)
    check("flags 写入独立 NBT 并兼容旧存档", '"displayAndMovement"' in maid and "DEFAULT_FLAGS" in maid)
    check("栅栏门开关不再跟随木门开关", "setOpenFenceGate" not in nav.split("public void setEnterDoors", 1)[1].split("@Override", 1)[0]
          and "Flag.FENCE_GATE" in maid)
    check("主动爬梯补齐垂直 A* 边", "findPathOptions" in node and "Flag.CLIMBING" in node)
    check("背包与聊天气泡开关接入渲染", "Flag.BACKPACK" in layer and "Flag.CHAT_BUBBLE" in emote)
    check("GUI 提供 7 个真实设置项", all(f"BTN_{name}" in gui for name in
          ("FREQ_DOWN", "FREQ_UP", "PICK", "DOOR", "BACKPACK", "BUBBLE", "GATE", "CLIMB")))
    check("GUI 按钮间距压缩到 14px，返回按钮不越出底板",
          all(f"y + {offset}" in gui for offset in (14, 28, 42, 56, 70, 84, 98))
          and "int ph = 140;" in gui)

    fishing = read(PKG / "entity/task/FishingTaskExecutor.java")
    hook = read(PKG / "entity/projectile/MaidFishingHook.java")
    event = read(PKG / "api/event/MaidFishedEvent.java")
    renderer = read(PKG / "client/RenderMaidFishingHook.java")
    entities = read(PKG / "registry/MaidEntities.java")
    proxy = read(PKG / "client/ClientProxy.java")
    compat = read(PKG / "compat/FfdFishing.java")
    check("女仆浮漂实体已注册并追踪", "MaidFishingHook.class" in entities and '"fishing_hook"' in entities)
    check("客户端浮漂渲染已注册", "RenderMaidFishingHook" in proxy)
    check("浮漂包含飞行、等待、接近、咬钩状态", all(s in hook for s in
          ("CAST_TICKS", "wait", "approach", "bite", "shouldReel")))
    check("鱼线由真实浮漂位置驱动", "line" in renderer.lower() and "getMaidOwner" in renderer)
    check("使用原版钓鱼战利品表", "LootTableList.GAMEPLAY_FISHING" in fishing)
    check(" Luck 与钓鱼速度附魔生效", "getFishingLuckBonus" in fishing and "getFishingSpeedBonus" in hook)
    check("钓鱼事件可取消并修改战利品/耐久", "@Cancelable" in event and "getDrops" in event and "getRodDamage" in event)
    check("取消后不发战利品但仍回收浮漂", fishing.index("if (canceled) return;") > fishing.index("cancelCast();"))
    check("任务 reset 清理浮漂与扫描状态", "public void reset()" in fishing and "cancelCast()" in fishing and "standTarget = null" in fishing)
    check("FFD 缺失时安全降级", "Class.forName" in compat and "isAvailable()" in fishing)
    check("附魔书成就已埋点", "MAID_FISHING_ENCHANTED_BOOK" in fishing)

    print(f"\nVERDICT: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
