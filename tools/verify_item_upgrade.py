#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM 1.12.2 Outlands - 降级物品升级契约校验 (build 126)

固化对齐上游 26.1 的两处升级：
  A. ItemFoxScroll：TrackInfo 追踪（右键女仆记录坐标+维度，tooltip 回显）
  B. ItemKappaCompass：三槽岗位坐标（WORK/IDLE/REST）+ 维度 + 主槽设岗位中心

不依赖 Minecraft，只读源码。用法: python3 tools/verify_item_upgrade.py
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
SCROLL = PKG / "item/ItemFoxScroll.java"
COMPASS = PKG / "item/ItemKappaCompass.java"
MAID = PKG / "entity/EntityMaid.java"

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


def group_scroll():
    print("[A] 卷轴 TrackInfo 追踪")
    src = SCROLL.read_text(encoding="utf-8")
    check("定义 TAG_TRACK 键", 'TAG_TRACK = "FoxScrollTrack"' in src)
    check("setTrackInfo 写坐标+维度",
          "public static void setTrackInfo" in src
          and 'track.setInteger("dim", dimension)' in src
          and 'track.setInteger("x", pos.getX())' in src)
    check("getTrackInfo 读追踪信息", "public static NBTTagCompound getTrackInfo" in src)
    check("右键女仆 applyTo 转调入口", "public boolean applyTo(EntityMaid maid" in src)
    check("追踪写入玩家维度 (1.12.2 int)", "setTrackInfo(stack, player.dimension, p)" in src)
    check("潜行清除追踪", 'removeTag(TAG_TRACK)' in src)
    check("tooltip 回显追踪坐标",
          '"tooltip.touhou_little_maid.fox_scroll.tracked"' in src
          and 'track.getInteger("x")' in src)
    check("保留聊天列表行为", "listMaids(world, player)" in src and "listTombstones(world, player)" in src)
    check("EntityMaid 接线卷轴 applyTo",
          "ItemFoxScroll scroll" in MAID.read_text(encoding="utf-8")
          and "scroll.applyTo(this, player, held)" in MAID.read_text(encoding="utf-8"))


def group_compass():
    print("[B] 罗盘三槽岗位坐标")
    src = COMPASS.read_text(encoding="utf-8")
    check("三槽键 WORK/IDLE/REST",
          '{"WorkPos", "IdlePos", "RestPos"}' in src)
    check("记录维度 id", 'root.setInteger(TAG_DIM, player.dimension)' in src)
    check("按 count 依次写槽", "root.setTag(SLOTS[count], slot)" in src)
    check("槽满判定 (3 个)", "count >= SLOTS.length" in src)
    check("getSlot 读指定槽",
          "public static BlockPos getSlot(ItemStack stack, int index)" in src)
    check("潜行清全部", "clear(stack)" in src and "kappa_compass.cleared_all" in src)
    check("右键女仆主槽设岗位中心",
          "maid.setRestrictCenter(work)" in src)
    check("主槽取 WORK（getSlot index 0）",
          "getSlot(stack, 0)" in src)
    check("维度不符拒绝写入（按女仆维度）",
          "dim != maid.dimension" in src and "kappa_compass.maid_dimension_check" in src)
    check("与前一点距离超过 64 格拒绝记录",
          "64L * 64L" in src and "kappa_compass.far_away" in src)
    check("方块记录前校验维度一致",
          "kappa_compass.diff_dimension" in src)
    check("tooltip 逐槽回显", "for (int i = 0; i < count; i++)" in src and "slotNameColor(i)" in src)
    check("EntityMaid 接线罗盘 applyTo",
          "compass.applyTo(this, player, held)" in MAID.read_text(encoding="utf-8"))


def main():
    group_scroll()
    group_compass()
    print(f"\nVERDICT: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
