#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""冗余清理 round2（build 155，精确、带断言、幂等）

只删两处经 audit_code_quality.py + 人工复核确认的冗余：
  A. BlockMaidBed.java 里未使用的 import net.minecraft.world.IBlockAccess
     —— 全文仅 import 行出现 1 次，正文与 Javadoc 均无引用。
  B. ItemPlaceable.java 里零引用的 private 字段 CHAIR_BOX_SLACK
     —— v142 重写放置逻辑后遗留；实际用 EntityChair.WIDTH/2.0D 算包围盒，
        该常量全文仅定义处 1 次。

明确不删（避免误伤，沿用 v72 prune_dead_code.py 的结论）：
  - 4 个 Forge @EventBusSubscriber / 反射加载类（ItemModelRegistrar/WorkbenchRecipes 等）
  - 被 DomainSelfTest/PlaybookSelfTest 引用的类
  - 26 处带注释的合理空 catch（降级逻辑，删了改变行为）
  - 150 组 NBT/样板重复块（领域模式重复，强行抽象反而增复杂度）

幂等：已删项自动跳过；任一断言失败即报错退出，不静默。
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"


def main() -> int:
    removed = 0
    skipped = 0
    errors: list[str] = []

    # ---- A. 未使用 import ----
    f = SRC / "block/BlockMaidBed.java"
    imp = "import net.minecraft.world.IBlockAccess;\n"
    if f.exists():
        t = f.read_text(encoding="utf-8")
        if imp in t:
            # 断言：去掉 import 行后，正文（含 Javadoc）不再出现 IBlockAccess
            body = t.replace(imp, "")
            if re.search(r"\bIBlockAccess\b", body):
                errors.append("拒绝删 IBlockAccess import：正文仍有引用")
            else:
                f.write_text(body, encoding="utf-8")
                removed += 1
        else:
            skipped += 1
    else:
        errors.append(f"文件不存在: {f}")

    # ---- B. 零引用 private 字段 ----
    f = SRC / "item/ItemPlaceable.java"
    field_block = (
        "    /** 椅子实体尺寸的包围盒留白：上游用 {@code noCollision} 判空，这里给 0.05 容错。 */\n"
        "    private static final double CHAIR_BOX_SLACK = 0.05D;\n\n"
    )
    if f.exists():
        t = f.read_text(encoding="utf-8")
        if "CHAIR_BOX_SLACK" in t:
            # 断言：全文只出现 1 次（定义处），删除块精确匹配
            if t.count("CHAIR_BOX_SLACK") != 1:
                errors.append("拒绝删 CHAIR_BOX_SLACK：全文出现次数 != 1，可能被引用")
            elif field_block not in t:
                errors.append("拒绝删 CHAIR_BOX_SLACK：字段块文本不精确匹配")
            else:
                f.write_text(t.replace(field_block, "", 1), encoding="utf-8")
                removed += 1
        else:
            skipped += 1
    else:
        errors.append(f"文件不存在: {f}")

    print(f"[prune-r2] 删除 {removed} 处，跳过(已删/幂等) {skipped} 处")
    if errors:
        for e in errors:
            print(f"  [ERROR] {e}", file=sys.stderr)
        return 1
    print("[prune-r2] 全部通过前置断言，无静默失败")
    return 0


if __name__ == "__main__":
    sys.exit(main())
