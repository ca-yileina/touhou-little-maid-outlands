#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""v72 死代码清理（精确、带断言、可重复执行）。

严格限定删除范围，每一处都有 audit_code_quality.py 的证据 + 人工复核：
  A. 15 行纯冗余 import（正文无引用、且不被 Javadoc {@link} 依赖）
  B. 2 个确凿零引用 private 成员（TAG_ORIGIN 常量 / scrollCreative 方法）

明确不删（避免误伤）：
  - 4 个「疑似死类」：ClientProxy 由 @Mod(clientSide=...) 反射加载；
    ExtensionRegistry/MaidTaskBook/MaidTaskState 被 DomainSelfTest/PlaybookSelfTest
    与 verify-core.sh 引用。0 次 Java 引用 != 无用。
  - 5 个服务于 Javadoc {@link} 的 import
  - 16 个空 catch：均为带注释的合理降级逻辑，删除会改变行为

幂等：已删除的项自动跳过；任一项找不到精确匹配即报错退出（不静默）。
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src" / "main" / "java" / "com" / "github" / "tartaricacid" / "touhoulittlemaid"

IMPORT_PRUNE = {
    "block/BlockModelSwitcherBlock.java": [
        "import com.github.tartaricacid.touhoulittlemaid.network.MaidSkinNetwork;"],
    "command/CommandMaidAltar.java": [
        "import net.minecraft.command.CommandBase;"],
    "entity/EntityMaid.java": [
        "import net.minecraft.entity.item.EntityItem;",
        "import net.minecraft.entity.monster.EntityCreeper;",
        "import net.minecraft.util.math.AxisAlignedBB;"],
    "entity/MaidSleeping.java": [
        "import com.github.tartaricacid.touhoulittlemaid.block.BlockJoy;"],
    "entity/task/BoardGamesTaskExecutor.java": [
        "import com.github.tartaricacid.touhoulittlemaid.block.BlockJoy;"],
    "entity/task/FishingTaskExecutor.java": [
        "import net.minecraft.init.Blocks;"],
    "entity/task/ShearTaskExecutor.java": [
        "import net.minecraft.util.math.AxisAlignedBB;"],
    "item/ItemBlockModelSwitcher.java": [
        "import com.github.tartaricacid.touhoulittlemaid.network.MaidGuiOpenPacket;",
        "import com.github.tartaricacid.touhoulittlemaid.network.MaidSkinNetwork;"],
    "registry/MaidItems.java": [
        "import com.github.tartaricacid.touhoulittlemaid.item.ItemModelSwitcher;"],
    "runtime/MaidAiSelfTest.java": [
        "import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidCombatLogic;",
        "import net.minecraft.world.WorldServer;",
        "import net.minecraftforge.common.util.FakePlayerFactory;"],
}

# 前置校验：这些 import 的简单名确实未在正文（去注释/字符串）出现
def strip_noise(s: str) -> str:
    out, i, n = [], 0, len(s)
    while i < n:
        c, nx = s[i], s[i + 1] if i + 1 < n else ""
        if c == "/" and nx == "/":
            j = s.find("\n", i)
            if j < 0: break
            out.append("\n"); i = j + 1; continue
        if c == "/" and nx == "*":
            j = s.find("*/", i + 2)
            if j < 0: break
            out.append("\n" * s[i:j].count("\n")); i = j + 2; continue
        if c == '"':
            i += 1
            while i < n:
                if s[i] == "\\": i += 2; continue
                if s[i] == '"': i += 1; break
                if s[i] == "\n": out.append("\n")
                i += 1
            out.append('""'); continue
        if c == "'":
            i += 1
            while i < n:
                if s[i] == "\\": i += 2; continue
                if s[i] == "'": i += 1; break
                i += 1
            out.append("''"); continue
        out.append(c); i += 1
    return "".join(out)


def main():
    removed = 0
    skipped = 0
    errors = []

    # ---- A. import ----
    for rel, lines in IMPORT_PRUNE.items():
        f = SRC / rel
        if not f.exists():
            errors.append(f"文件不存在: {rel}")
            continue
        t = f.read_text(encoding="utf-8")
        clean = strip_noise(t)
        body = "\n".join(l for l in clean.splitlines()
                         if not l.strip().startswith(("import ", "package ")))
        for imp in lines:
            simple = imp.strip().rstrip(";").rsplit(".", 1)[-1]
            # 前置断言：正文中确实没有该简单名（去噪后）
            if re.search(r"\b" + re.escape(simple) + r"\b", body):
                errors.append(f"拒绝删除 {rel}: {simple} 在正文仍有引用")
                continue
            if imp not in t:
                if f"import {simple}" in t:
                    errors.append(f"拒绝删除 {rel}: import 文本不精确匹配（{imp}）")
                else:
                    skipped += 1  # 已删除，幂等
                continue
            t = t.replace(imp, "", 1)
            removed += 1
        # 清理由此产生的连续空行（最多压到 1 个空行）
        t = re.sub(r"\n[ \t]*\n[ \t]*\n", "\n\n", t)
        f.write_text(t, encoding="utf-8")

    # ---- B. 零引用 private 成员 ----
    # B1: TileEntityMaidAltar.TAG_ORIGIN
    f = SRC / "block" / "TileEntityMaidAltar.java"
    t = f.read_text(encoding="utf-8")
    if '    private static final String TAG_ORIGIN = "Origin";\n' in t:
        # 断言："Origin" 字面量全文只出现这一次（即没有别处在用这个键）
        if t.count('"Origin"') != 1:
            errors.append("拒绝删除 TAG_ORIGIN: 'Origin' 字面量还有其它使用")
        else:
            t = t.replace('    private static final String TAG_ORIGIN = "Origin";\n', "", 1)
            f.write_text(t, encoding="utf-8")
            removed += 1
    else:
        skipped += 1

    # B2: AutoShot.scrollCreative —— 整个方法体（含注释），用大括号配对精确切除
    f = SRC / "client" / "AutoShot.java"
    t = f.read_text(encoding="utf-8")
    if "private void scrollCreative(" in t:
        if t.count("scrollCreative") != 1:
            errors.append("拒绝删除 scrollCreative: 全文出现次数 > 1，可能被引用")
        else:
            m = re.search(r"    /\*\* 滚到底[^\n]*\*/\n    private void scrollCreative\([\s\S]*?\n    \}\n", t)
            if not m:
                errors.append("拒绝删除 scrollCreative: 方法块正则未精确匹配")
            else:
                t = t[:m.start()] + t[m.end():]
                f.write_text(t, encoding="utf-8")
                removed += 1
    else:
        skipped += 1

    # ---- 报告 ----
    print(f"[prune] 删除 {removed} 处，跳过(已删/幂等) {skipped} 处")
    if errors:
        for e in errors:
            print("  [ERROR] " + e, file=sys.stderr)
        sys.exit(1)
    print("[prune] 全部通过前置断言，无静默失败")


if __name__ == "__main__":
    main()
