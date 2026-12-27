#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""祭坛客户端同步门禁（build149）。

祭坛是「服务端有状态、客户端要画」的典型：6 个槽里的物品由 TESR 悬空渲染。
1.12.2 有三条独立的同步义务，漏任何一条都会表现成「东西放上去看不见」：

  1. `getUpdatePacket()` 基类返回 null —— 不覆写就永远不发增量包；
  2. 改完数据必须 `world.notifyBlockUpdate(...)` —— `markDirty()` 只管存档写盘；
  3. `getRenderBoundingBox()` 默认取方块碰撞盒（满方块 = 1×1×1），
     而物品悬在柱顶上方、离本体 3 格以上，站在外围看时整块 TESR 被剔除。

另外两条是同一事故的伴随问题：
  4. 右键事件必须在<b>两端</b>都 cancel —— 只服务端 cancel 的话，客户端会本地
     预测「把方块放到原木柱顶」，再被服务端回滚，表现为方块闪烁；
  5. 建造前若核心位置有残留核心 TE，先 teardown 清理再重试（不得直接 return 卡死建造）。
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src" / "main" / "java" / "com" / "github" / "tartaricacid" / "touhoulittlemaid"

TE = SRC / "block" / "TileEntityMaidAltar.java"
EVENTS = SRC / "event" / "MaidAltarEvents.java"
BUILDER = SRC / "block" / "MaidAltarBuilder.java"

checks = []


def check(name, ok, detail=""):
    checks.append((name, bool(ok), detail))


def strip_comments(text: str) -> str:
    out, i, n = [], 0, len(text)
    while i < n:
        c = text[i]
        if c == "/" and i + 1 < n and text[i + 1] == "/":
            j = text.find("\n", i)
            i = n if j < 0 else j
        elif c == "/" and i + 1 < n and text[i + 1] == "*":
            j = text.find("*/", i + 2)
            i = n if j < 0 else j + 2
        elif c == '"':
            out.append(c)
            i += 1
            while i < n:
                out.append(text[i])
                if text[i] == "\\":
                    i += 2
                    continue
                if text[i] == '"':
                    i += 1
                    break
                i += 1
        else:
            out.append(c)
            i += 1
    return "".join(out)


def method_body(text: str, signature: str) -> str:
    m = re.search(re.escape(signature) + r"[^{]*\{", text)
    if not m:
        return ""
    i = text.find("{", m.start())
    depth, j = 0, i
    while j < len(text):
        if text[j] == "{":
            depth += 1
        elif text[j] == "}":
            depth -= 1
            if depth == 0:
                return text[i + 1:j]
        j += 1
    return text[i + 1:]


def main():
    te = strip_comments(TE.read_text(encoding="utf-8", errors="replace"))
    ev = strip_comments(EVENTS.read_text(encoding="utf-8", errors="replace"))
    bd = strip_comments(BUILDER.read_text(encoding="utf-8", errors="replace"))

    # 1. 三件套 + 包围盒
    for sig, label in (
            ("public NBTTagCompound getUpdateTag()", "getUpdateTag"),
            ("public SPacketUpdateTileEntity getUpdatePacket()", "getUpdatePacket"),
            ("public void onDataPacket(NetworkManager net, SPacketUpdateTileEntity packet)", "onDataPacket"),
            ("public AxisAlignedBB getRenderBoundingBox()", "getRenderBoundingBox"),
    ):
        check(f"1 覆写 {label}", bool(method_body(te, sig)),
              "缺了它客户端永远看不到 TE 变化")

    # 1b. pack 的第二个参数是原版 TE 类型 ID，不是序号
    gp = method_body(te, "public SPacketUpdateTileEntity getUpdatePacket()")
    check("1b 同步包类型传 0（自定义 TE）",
          re.search(r"new SPacketUpdateTileEntity\(\s*this\.pos\s*,\s*0\s*,", gp) is not None,
          "传 1..11 会冒用原版类型语义（1=刷怪笼 … 11=床）")

    # 2. syncToClient 必须同时 markDirty + notifyBlockUpdate
    sync = method_body(te, "private void syncToClient()")
    check("2a syncToClient 存在", bool(sync))
    if sync:
        check("2b 含 markDirty", "markDirty()" in sync)
        check("2c 含 notifyBlockUpdate", "notifyBlockUpdate" in sync,
              "只 markDirty 不会发包")
        check("2d 服务端独占", "isRemote" in sync)

    # 3. 三个写入口都必须走 syncToClient
    for sig, label in (
            ("public ItemStack setItem(int slot, ItemStack stack)", "setItem"),
            ("public void clearItems()", "clearItems"),
            ("public void configure(BlockPos origin, int horizontalIndex)", "configure"),
    ):
        body = method_body(te, sig)
        check(f"3 {label} 触发同步", "syncToClient()" in body,
              "数据变了但不发包 → 客户端停在旧状态")

    # 4. 包围盒覆盖整座结构（用 origin 而不是 pos）
    bb = method_body(te, "public AxisAlignedBB getRenderBoundingBox()")
    check("4 包围盒以 origin 为基准", "this.origin" in bb,
          "用 pos 只覆盖 1×1×1，柱顶物品会被剔除")

    # 5. 缺 origin 时有兜底，不能留在 (0,0,0)
    rd = method_body(te, "public void readFromNBT(NBTTagCompound compound)")
    check("5a readFromNBT 判 OriginX 是否存在", 'hasKey("OriginX")' in rd)
    check("5b 缺失时按 CORE_DY 反推", "CORE_DY" in rd or "CORE_DY" in te,
          "留在 (0,0,0) 会把物品画到世界原点")

    # 6. 右键事件：cancel 早于 isRemote
    ev_body = method_body(ev, "public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event)")
    check("6a onRightClickBlock 存在", bool(ev_body))
    if ev_body:
        cancel_at = ev_body.find("setCanceled(true)")
        client_at = ev_body.find("world.isRemote")
        check("6b 两端都 cancel 原版右键", 0 <= cancel_at < client_at,
              "客户端没 cancel → 本地预测放方块 → 闪烁")

    # 7. 残留核心必须清理而不是直接失败
    check("7 建造前清理残留核心", "teardown(world, stale, true)" in bd,
          "核心方块挖不掉，直接 return 会让祭坛永远建不起来")

    print("=" * 72)
    print("祭坛客户端同步门禁")
    print("=" * 72)
    failed = 0
    for name, ok, detail in checks:
        if ok:
            print(f"  PASS  {name}")
        else:
            failed += 1
            print(f"  FAIL  {name}" + (f"  —— {detail}" if detail else ""))
    print("-" * 72)
    print(f"{len(checks) - failed}/{len(checks)} 通过")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
