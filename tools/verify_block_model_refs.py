#!/usr/bin/env python3
"""方块模型引用门禁（build 148）。

**这不是风格问题，是「方块放下去变紫黑格」的资源缺陷。**

1.12.2 的 blockstate `"model"` 值走 `Variant$Deserializer#getResourceLocationBlock`，
字节码里是一句**无条件**的字符串拼接（javap -v 的 BootstrapMethods）：

    #90 block/\\u0001        // 即 "block/" + path

也就是说：

    "model": "touhou_little_maid:maid_bed_tesr_empty"   -> models/block/maid_bed_tesr_empty.json   ✅
    "model": "touhou_little_maid:block/maid_bed_tesr_empty"
                                                        -> models/block/block/maid_bed_tesr_empty.json  ❌

原版对照：`assets/minecraft/blockstates/stone.json` 写的是 `"model": "stone"`，
全库 0 处出现 `block/`。

但 **模型文件的 `parent` 是另一套规则**：`parent` 直接当 ResourceLocation 解析成
`models/<path>.json`，**不会**补前缀，所以那里必须写 `block/xxx`。
两类引用长得像、规则相反，混用一次就是一批方块没有模型。

本门禁同时钉住两条相反的规则：

  A. blockstates 的 model：不得带 block/ 前缀，且目标 models/block/<path>.json 必须存在
  B. 模型文件的 parent：指向方块模型时必须带 block/，且目标必须存在

用法: python3 tools/verify_block_model_refs.py
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MOD_ID = "touhou_little_maid"
ASSETS = ROOT / "src/main/resources/assets" / MOD_ID

PASS = 0
FAIL = 0


def check(name: str, cond: bool, detail: str = "") -> None:
    global PASS, FAIL
    if cond:
        PASS += 1
        print(f"  PASS  {name}")
    else:
        FAIL += 1
        print(f"  FAIL  {name}" + (f"  [{detail}]" if detail else ""))


def model_refs(path: Path):
    """遍历 blockstates / 模型文件里的 model 与 parent 引用。"""
    data = json.loads(path.read_text(encoding="utf-8"))
    if not isinstance(data, dict):
        return
    for variant, body in (data.get("variants") or {}).items():
        if isinstance(body, dict):
            model = body.get("model")
            if model:
                yield variant, model
        elif isinstance(body, list):
            for item in body:
                if isinstance(item, dict) and item.get("model"):
                    yield variant, item["model"]
        elif isinstance(body, str):
            yield variant, body


def main() -> int:
    bs_dir = ASSETS / "blockstates"
    model_dir = ASSETS / "models/block"
    item_dir = ASSETS / "models/item"

    print("A. blockstates 的 model 引用")
    files = sorted(bs_dir.glob("*.json"))
    check("blockstates 目录非空", bool(files), str(bs_dir))

    prefixed: list[str] = []
    missing: list[str] = []
    total = 0
    for f in files:
        for variant, ref in model_refs(f):
            total += 1
            ns, _, path = ref.partition(":")
            if not path:
                # 无命名空间：minecraft 或省略 modid，1.12.2 会当 minecraft 处理，不归本模组管
                continue
            if ns != MOD_ID:
                continue
            if path.startswith(("block/", "item/")):
                prefixed.append(f"{f.name}:{variant} -> {ref}")
                continue
            if not (model_dir / f"{path}.json").exists():
                missing.append(f"{f.name}:{variant} -> {ref}（缺 models/block/{path}.json）")

    check("所有 blockstate 引用都已解析（数量 > 0）", total > 0, f"共 {total}")
    check("没有一处多写 block/ 前缀", not prefixed,
          (prefixed[0] if prefixed else "") + (f" …共 {len(prefixed)} 处" if prefixed else ""))
    check("每一处引用都能找到 models/block/<path>.json", not missing,
          (missing[0] if missing else "") + (f" …共 {len(missing)} 处" if missing else ""))

    print("B. 模型文件 parent 的相反规则")
    bad_parent: list[str] = []
    parent_checked = 0
    for d in (model_dir, item_dir):
        for f in sorted(d.glob("*.json")):
            data = json.loads(f.read_text(encoding="utf-8"))
            parent = data.get("parent") if isinstance(data, dict) else None
            if not isinstance(parent, str) or not parent:
                continue
            ns, _, path = parent.partition(":")
            if not path:
                continue  # 省略命名空间：minecraft 或内置父模型
            if ns != MOD_ID:
                continue
            parent_checked += 1
            # parent 指向方块模型时必须带 block/，否则会去 models/xxx.json 找
            if not path.startswith(("block/", "item/")):
                bad_parent.append(f"{f.name} -> parent={parent}")
            elif not (ASSETS / "models" / f"{path}.json").exists():
                bad_parent.append(f"{f.name} -> parent={parent}（文件不存在）")

    check("至少检查到一个带命名空间的 parent", parent_checked > 0, f"共 {parent_checked}")
    check("parent 指向方块模型时都带 block/ 且文件存在", not bad_parent,
          (bad_parent[0] if bad_parent else "") + (f" …共 {len(bad_parent)} 处" if bad_parent else ""))

    print("C. 字节码证据仍在（防止有人按相反方向「修正」）")
    # 这条不是运行时断言，而是记录「上面的规则从哪来」：若哪天有人改成
    # 「blockstates 必须写 block/」，请先重新 javap 这两个方法再动手。
    try:
        import subprocess
        jar = Path("/opt/env/gradle-home/caches/unimined/net/minecraft/minecraft/1.12.2")
        found = list(jar.rglob("*materialized*asmFixes*mcp.jar"))
        if not found:
            print("  SKIP  字节码证据（本机缓存里没有 searge jar）")
        else:
            out = subprocess.run(
                ["javap", "-p", "-v", "-classpath", str(found[0]),
                 "net.minecraft.client.renderer.block.model.Variant$Deserializer"],
                capture_output=True, text=True)
            check("Variant$Deserializer 仍在拼接 \"block/\"",
                  "block/\\u0001" in out.stdout or "block/" in out.stdout,
                  "javap 输出里找不到 block/ 拼接配方")
    except Exception as ex:  # noqa: BLE001 - 证据检查失败不应掩盖 A/B 的结论
        print(f"  SKIP  字节码证据（{ex}）")

    print()
    print(f"{PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
