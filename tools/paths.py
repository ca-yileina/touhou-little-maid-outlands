"""统一的路径解析（v141：支持交接包里的 upstream-26.1.2-reference 布局）。

迁移类脚本（`convert_*` / `gen_*` / `port_*` / `sync_*`）原本写死了开发机上的绝对路径，
换机器后需要按下面的约定改，或者直接用本模块：

    from paths import REPO_ROOT, UPSTREAM_JAVA, UPSTREAM_ASSETS, upstream_java

约定
----
- **仓库根**：本文件所在目录的上一级（即 `tlm-maid/`）
- **上游 26.1.2 源码根**：按以下顺序取第一个存在的

  1. 环境变量 `TLM_UPSTREAM_2612`
  2. `<仓库根>/../tlm-26.1.2-sources/extracted`（反编译 sources jar 的产物）
  3. `<仓库根>/../upstream-26.1.2-reference`（交接总包自带的参考副本）
  4. `<仓库根>/upstream-26.1.2-reference`

  上面 1/2 是「extracted」布局（`com/` + `assets/` + `data/` 直接在根下），
  3/4 是「源码仓库」布局（`src/main/java/com/...`；**不含 assets**）。
  本模块把两种布局统一成 `UPSTREAM_JAVA` / `UPSTREAM_DATA` / `UPSTREAM_ASSETS`，
  后者在交接包里通常不存在，调用方应据此降级为 SKIP 而不是 FAIL。

- **上游参考副本**（`fetch_261_reference.py` 的产物）：环境变量 `TLM_UPSTREAM_REF`，
  否则尝试 `<仓库根>/../tlm-26.1-reference`

也可以用环境变量覆盖，例如：

    TLM_UPSTREAM_2612=/path/to/extracted python3 tools/gen_animation_scripts.py
"""

from __future__ import annotations

import os
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[1]

JAVA_SUFFIX = Path("com/github/tartaricacid/touhoulittlemaid")
JAVA_SUFFIX_SRC = Path("src/main/java/com/github/tartaricacid/touhoulittlemaid")


def _first_dir(*candidates: Path | str | None) -> Path | None:
    for candidate in candidates:
        if not candidate:
            continue
        path = Path(candidate)
        if path.is_dir():
            return path
    return None


def _resolve_upstream_root() -> Path | None:
    env = os.environ.get("TLM_UPSTREAM_2612")
    return _first_dir(
        env,
        REPO_ROOT.parent / "tlm-26.1.2-sources" / "extracted",
        REPO_ROOT.parent / "upstream-26.1.2-reference",
        REPO_ROOT / "upstream-26.1.2-reference",
        REPO_ROOT.parent / "tlm-26.1-reference",
    )


# 上游源码根（可能是 extracted 或 reference 布局）；不存在时为 None
UPSTREAM_2612: Path | None = _resolve_upstream_root()

# 上游 java 包目录（.../com/github/tartaricacid/touhoulittlemaid）
UPSTREAM_JAVA: Path | None = None
# 上游资源 / 数据目录；交接包通常只有 data，没有 assets
UPSTREAM_ASSETS: Path | None = None
UPSTREAM_DATA: Path | None = None

if UPSTREAM_2612 is not None:
    UPSTREAM_JAVA = _first_dir(UPSTREAM_2612 / JAVA_SUFFIX, UPSTREAM_2612 / JAVA_SUFFIX_SRC)
    UPSTREAM_ASSETS = _first_dir(
        UPSTREAM_2612 / "assets" / "touhou_little_maid",
        UPSTREAM_2612 / "src/main/resources/assets/touhou_little_maid",
    )
    UPSTREAM_DATA = _first_dir(
        UPSTREAM_2612 / "data" / "touhou_little_maid",
        UPSTREAM_2612 / "src/main/resources/data" / "touhou_little_maid",
    )

# 上游参考副本（fetch_261_reference.py 的输出）
UPSTREAM_REF: Path = Path(
    str(os.environ.get("TLM_UPSTREAM_REF", REPO_ROOT.parent / "tlm-26.1-reference"))
)

# 本地源码 / 资源
LOCAL_JAVA = REPO_ROOT / "src" / "main" / "java" / "com" / "github" / "tartaricacid" / "touhoulittlemaid"
LOCAL_ASSETS = REPO_ROOT / "src" / "main" / "resources" / "assets" / "touhou_little_maid"
LOCAL_DATA = REPO_ROOT / "src" / "main" / "resources" / "data" / "touhou_little_maid"


def upstream_java(relative: str) -> Path | None:
    """取上游 java 文件；不存在返回 None（调用方据此 SKIP，而不是抛异常）。"""
    if UPSTREAM_JAVA is None:
        return None
    path = UPSTREAM_JAVA / relative
    return path if path.is_file() else None


def upstream_asset(relative: str) -> Path | None:
    """取上游资源文件（交接包通常没有 assets，返回 None 属预期）。"""
    if UPSTREAM_ASSETS is None:
        return None
    path = UPSTREAM_ASSETS / relative
    return path if path.is_file() else None


def upstream_data(relative: str) -> Path | None:
    if UPSTREAM_DATA is None:
        return None
    path = UPSTREAM_DATA / relative
    return path if path.is_file() else None


def describe() -> str:
    def fmt(path: Path | None) -> str:
        return str(path) if path else "（缺失）"

    return "\n".join(
        [
            f"REPO_ROOT        {REPO_ROOT}",
            f"UPSTREAM_2612    {fmt(UPSTREAM_2612)}",
            f"UPSTREAM_JAVA    {fmt(UPSTREAM_JAVA)}",
            f"UPSTREAM_ASSETS  {fmt(UPSTREAM_ASSETS)}",
            f"UPSTREAM_DATA    {fmt(UPSTREAM_DATA)}",
            f"LOCAL_JAVA       {fmt(LOCAL_JAVA)}",
        ]
    )


def upstream_or_die() -> Path:
    """返回可用的上游源码根；不可用时给出清晰的获取方式后退出。"""
    if UPSTREAM_JAVA is not None and UPSTREAM_2612 is not None:
        return UPSTREAM_2612
    raise SystemExit(
        "找不到上游 26.1.2 源码。\n"
        "  期望路径之一:\n"
        "    - <仓库根>/../tlm-26.1.2-sources/extracted\n"
        "    - <仓库根>/../upstream-26.1.2-reference（交接总包自带）\n"
        "  或设置环境变量 TLM_UPSTREAM_2612=<包含 com/ 或 src/main/java 的目录>。\n"
        "  获取方式: 拉取 TouhouLittleMaid 26.1 分支，或反编译 26.1.2 sources jar。"
    )


if __name__ == "__main__":
    print(describe())
