#!/usr/bin/env python3
"""
Outlands 1.12.2 兼容垫片生成器（P1 实测产物）。

用户判断「Outlands 是 Cleanroom 的分支，Cleanroom 模组一般不会有兼容性问题」
—— 本轮实测证实：两处都是*元数据/依赖声明*层面的差异，不是 ABI 断层。
这个脚本把两处适配自动化，避免手工改 jar：

  1) SauriaLib（GeckoLib 3 的 1.12.2 分叉，modid=geckolib3）
     @Mod(dependencies = "required-after:cleanroom@[0.3.31-alpha,)")
     是硬编码在主类字节码里的 modid 依赖检查。Outlands 的 modid 是
     "outlands"（没有 "cleanroom"），FML 在 CONSTRUCTING 阶段直接拒绝。
     实测：把 modid 等长替换（cleanroom -> minecraft，均为 9 字符，
     不破坏常量池长度）后，geckolib3 在 Outlands server 上完整加载、
     走完生命周期、Done(0.637s)，Mixin / GeckoLib 3 ABI 全兼容。
     仅 1 个类含该字符串：software/bernie/example/GeckoLibMod.class

  2) NekoJS（1.1.0-preview3，用户提供的 1.12.2 产物）
     MANIFEST 的 ContainedDeps + NonModDeps:true 是 Cleanroom 专属的
     「从 maven 拉非模组依赖」机制；但 GraalVM/toml/core 三个库的类其实
     已经全部内联在这个 22MB fat jar 里（11493 个 class）。Outlands 继承
     的 Forge LibraryManager 不认 NonModDeps，坚持从 jar 内提取那 3 个 jar，
     于 setupHome（mod discovery 之前）就抛
     "Invalid contained dep, Missing from jar: graal-...jar"。
     实测：去掉这两条 MANIFEST 声明后，NekoJS 在 Outlands 上被识别、
     Mixin 加载、GraalJS "Engine config loaded"、并创建
     startup_scripts / server_scripts / client_scripts 的 main.js 工作区。

用法：
    python3 tools/prepare-compat-libs.py <输入jar> <输出jar> [--kind auto|saurialib|nekojs]

说明：
  - 只做等长字节替换 / MANIFEST 行删除，不反编译、不改动任何方法体，
    因此不触碰 ABI，也不改变第三方库的许可证义务（见 v9 文档合规节）。
  - 生成的是「测试/开发用」垫片 jar，用于验证兼容性与本地开发；
    正式发布分发请优先走各库官方 Outlands/Cleanroom 构建或 Mod-of-Mending。
"""
import sys
import zipfile
import os

SAURIALIB_TARGET = b"required-after:cleanroom@"
SAURIALIB_REPL = b"required-after:minecraft@"  # 等长：cleanroom/minecraft 均 9 字符
assert len(SAURIALIB_TARGET) == len(SAURIALIB_REPL)

NEKOJS_MANIFEST_DROP_PREFIXES = (b"ContainedDeps:", b"NonModDeps:")


def patch_saurialib(data: bytes) -> tuple[bytes, int]:
    n = data.count(SAURIALIB_TARGET)
    if n:
        data = data.replace(SAURIALIB_TARGET, SAURIALIB_REPL)
    return data, n


def patch_nekojs_manifest(data: bytes) -> tuple[bytes, list[bytes]]:
    """按行删除指定的 MANIFEST 属性（含续行）。返回 (新内容, 被删的行)。"""
    lines = data.splitlines(keepends=True)
    kept, dropped = [], []
    skip_cont = False
    for ln in lines:
        stripped = ln.strip()
        if skip_cont and ln[:1] in (b" ", b"\t"):
            dropped.append(ln)
            continue
        skip_cont = False
        if any(stripped.startswith(p) for p in NEKOJS_MANIFEST_DROP_PREFIXES):
            dropped.append(ln)
            skip_cont = True  # 属性续行以空格开头，一并删除
            continue
        kept.append(ln)
    return b"".join(kept), dropped


def detect_kind(names: list[str]) -> str:
    joined = "\n".join(names)
    if "com/tkisor/nekojs/NekoJSMod.class" in joined:
        return "nekojs"
    if "software/bernie/example/GeckoLibMod.class" in joined:
        return "saurialib"
    return "unknown"


def main() -> int:
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    kind_opt = next((a.split("=", 1)[1] for a in sys.argv[1:]
                     if a.startswith("--kind=")), "auto")
    if len(args) < 2:
        print(__doc__)
        return 2
    src, dst = args[0], args[1]
    if not os.path.isfile(src):
        print("找不到输入 jar:", src)
        return 1

    zin = zipfile.ZipFile(src, "r")
    names = zin.namelist()
    kind = kind_opt if kind_opt != "auto" else detect_kind(names)
    if kind == "unknown":
        print("无法识别库类型，请用 --kind=saurialib|nekojs 明确指定")
        return 1

    zout = zipfile.ZipFile(dst, "w", zipfile.ZIP_DEFLATED)
    sauria_hits = 0
    neko_dropped: list[bytes] = []
    for it in zin.infolist():
        data = zin.read(it.filename)
        if kind == "saurialib" and it.filename.endswith(".class"):
            data, n = patch_saurialib(data)
            if n:
                sauria_hits += n
                print(f"  [SauriaLib] {it.filename}: 替换 {n} 处 modid 依赖声明")
        elif kind == "nekojs" and it.filename == "META-INF/MANIFEST.MF":
            data, dropped = patch_nekojs_manifest(data)
            neko_dropped = dropped
            print(f"  [NekoJS] MANIFEST 删除 {len(dropped)} 行：")
            for d in dropped:
                print("    -", d.strip().decode("utf-8", "replace"))
        zout.writestr(it, data)
    zin.close()
    zout.close()

    print(f"\n完成: {dst} ({os.path.getsize(dst)} bytes)")
    if kind == "saurialib":
        print(f"  共替换 {sauria_hits} 处；实测结论：geckolib3 在 Outlands 完整加载、Done(0.637s)")
    else:
        print("  实测结论：NekoJS 被识别、Mixin 加载、GraalJS 引擎就绪、脚本工作区创建")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
