#!/usr/bin/env python3
"""LittleMaidAPI 门面契约门禁（占位符 → 真实能力）。

背景：LittleMaidAPI 是零方法空接口，LittleMaidAPIImpl 是空类，
但主类已 setInstance 正式安装。本门禁锁定「对外 API 必须真实委托已有能力」，
防止 API 再次退化成空壳。

纯文本断言，不依赖 MC 运行时。
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
API = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/api/LittleMaidAPI.java"
IMPL = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/internal/LittleMaidAPIImpl.java"
GATE = ROOT / "tools/verify_api_facade.py"

passed = 0
failed = 0


def check(name, cond):
    global passed, failed
    if cond:
        passed += 1
        print(f"  PASS  {name}")
    else:
        failed += 1
        print(f"  FAIL  {name}")


def main():
    api = API.read_text(encoding="utf-8")
    impl = IMPL.read_text(encoding="utf-8")

    print("A. API 不再是零方法空接口")
    # 声明的方法（排除 static instance()/setInstance() 和两个默认嵌套类构造器）
    declared = re.findall(r"^\s{4}(?:public\s+)?(?:default\s+)?[\w<>\[\],\s]+\s+(\w+)\s*\(", api, re.M)
    declared = [m for m in declared if m not in ("instance", "setInstance", "LittleMaidAPI")]
    check("API 声明至少 3 个实例方法", len(declared) >= 3)
    for expected in ("isBauble", "getBaubleEffect", "hasTask", "taskCount", "isMuted"):
        check(f"API 暴露 {expected}", expected in declared)

    print("B. 实现真正委托已有能力（非空类）")
    check("Impl 实现 LittleMaidAPI", "implements LittleMaidAPI" in impl)
    for target in ("BaubleManager", "MaidTaskExecutors"):
        check(f"Impl 委托 {target}", target in impl)
    # 至少有 5 个 @Override
    overrides = re.findall(r"@Override", impl)
    check("Impl 至少 5 个 @Override", len(overrides) >= 5)

    print("C. 主类仍正式安装门面")
    maincls = (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/TouhouLittleMaid.java").read_text(encoding="utf-8")
    check("主类 setInstance(new LittleMaidAPIImpl())",
          "setInstance(new LittleMaidAPIImpl())" in maincls)

    print("D. 注释口径更新（不再自称空骨架）")
    check("API 注释不再写「零方法」承诺", "零方法" not in api)

    print(f"\n=== {passed} PASS / {failed} FAIL ===")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
