#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build212 坐垫系统契约：63 款资源、NBT、GUI、回收与注册接线。"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
RES = ROOT / "src/main/resources/assets/touhou_little_maid"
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
    print("=== 坐垫系统契约校验（build212） ===")
    variant = read(PKG / "entity/ChairVariant.java")
    entries = re.findall(r'^\s+[A-Z][A-Z0-9_]*\("([^"]+)"', variant, re.M)
    check("ChairVariant 恰好 63 款", len(entries) == 63, str(len(entries)))
    check("款式 ID 唯一", len(entries) == len(set(entries)))

    missing_geometry, missing_texture = [], []
    for line in variant.splitlines():
        match = re.match(r'^\s+[A-Z][A-Z0-9_]*\("([^"]+)"', line)
        if not match:
            continue
        model = match.group(1).split(":", 1)[1]
        names = re.findall(r'"([^"]+)"', line)[1:]
        geometry_name = names[-2] if len(names) >= 2 else model
        texture_name = names[-1] if len(names) >= 2 else model
        if not (RES / f"models/chair/{geometry_name}.json").is_file():
            missing_geometry.append(geometry_name)
        if not (RES / f"textures/chair/{texture_name}.png").is_file():
            missing_texture.append(texture_name)
    check("每款 geometry 存在", not missing_geometry, str(missing_geometry[:8]))
    check("每款 texture 存在", not missing_texture, str(missing_texture[:8]))

    for lang in ("zh_cn", "en_us"):
        text = read(RES / f"lang/{lang}.lang")
        keys = set(re.findall(r'^(model\.[^=]+)=', text, re.M))
        expected = {f"model.{entry.replace(':', '.')}.name" for entry in entries}
        missing = sorted(expected - keys)
        check(f"{lang} 覆盖 63 个款式名", not missing, f"缺 {len(missing)}: {missing[:3]}")

    entity = read(PKG / "entity/EntityChair.java")
    item = read(PKG / "item/ItemPlaceable.java")
    renderer = read(PKG / "client/ChairModelRenderer.java")
    gui = read(PKG / "client/GuiChairModels.java")
    packet = read(PKG / "network/ChairModelPacket.java")
    proxy = read(PKG / "client/ClientProxy.java")
    common_proxy = read(PKG / "proxy/CommonProxy.java")
    network = read(PKG / "network/MaidSkinNetwork.java")

    check("款式经 DataParameter 跨端同步", "DataParameter<String> MODEL_ID" in entity and "dataManager.set(MODEL_ID" in entity)
    check("实体 NBT 保存 ChairModelId", "ChairVariant.MODEL_TAG" in entity and "compound.setString(ChairVariant.MODEL_TAG" in entity)
    check("物品 NBT 保存 ChairModelId", "MODEL_TAG" in variant and "stack.getTagCompound().setString(MODEL_TAG" in variant)
    check("回收与拾取均保留款式", "asItem()" in entity and "getVariant().apply(stack)" in entity)
    check("放置读取物品款式", "ChairVariant.fromStack(player.getHeldItem(hand))" in item)
    check("创造模式列出全部款式", "ChairVariant.values()" in item)
    check("占用回收先下座且失败不删除", "removePassengers()" in entity and "if (!getPassengers().isEmpty()) return;" in entity)
    check("潜行左击安全回收有权限与防重入校验", "hitByEntity" in entity and "recovering" in entity and "canCustomize" in entity)
    check("潜行右键打开款式 GUI", "openChairGui(this)" in entity and "openChairGui" in proxy and "openChairGui" in common_proxy)
    check("GUI 展示全部款式并分页", "ChairVariant.values()" in gui and "PAGE_SIZE" in gui and "pageCount" in gui)
    check("网络包只接受合法款式且校验建造权限", "ChairVariant.fromId" in packet and "canCustomize(player)" in packet)
    check("packet 已注册", "ChairModelPacket.Handler.class" in network)
    check("物品使用 ChairModelRenderer", "ChairModelRenderer.INSTANCE" in proxy)
    check("渲染器按款式选择 geometry/texture", "variant.geometry" in renderer or "getVariant().geometry" in renderer)
    check("渲染器恢复 GL 矩阵状态", "pushMatrix" in renderer and "popMatrix" in renderer)

    print(f"\nVERDICT: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
