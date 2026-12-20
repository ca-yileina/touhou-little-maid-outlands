#!/usr/bin/env python3
"""
把上游内置默认模型包的 geckolib/lang/*.json 模型名/描述合并进本地 .lang。

26.1.2 把 27 个 GeckoLib 模型的名字/描述放在内置包内部
(tlm_custom_pack/.../assets/geckolib/lang/*.json)，不在主 lang 里。
1.12.2 侧换肤页 hover 会 I18n.format("model.geckolib.xxx.name")，
缺这些键就会显示原始 key。这里把 zh_cn / en_us 两个语种合并进来，
本地已有同名键时保留本地值（不覆盖工程自定义文案）。

用法: python3 tools/merge_model_lang.py
"""
import json
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]

UP = Path("/workspace/tlm-26.1.2-sources/extracted/assets/touhou_little_maid/"
          "tlm_custom_pack/touhou_little_maid-1.0.0/assets/geckolib/lang")
OUT = ROOT / "src/main/resources/assets/touhou_little_maid/lang"

# 上游 json 语种 -> 1.12.2 .lang 文件名
LANGS = {"zh_cn": "zh_cn.lang", "en_us": "en_us.lang"}


def read_lang(p: Path):
    """1.12.2 .lang: key=value，保留顺序，忽略注释行。"""
    keys = {}
    for line in p.read_text(encoding="utf-8").splitlines():
        if not line or line.startswith("#") or "=" not in line:
            continue
        k, v = line.split("=", 1)
        keys[k.strip()] = v
    return keys


def main():
    for src_lang, dst_name in LANGS.items():
        src = UP / f"{src_lang}.json"
        dst = OUT / dst_name
        if not src.exists() or not dst.exists():
            print(f"  [跳过] {src_lang}: 源或目标不存在")
            continue
        upstream = json.load(open(src, encoding="utf-8"))
        local = read_lang(dst)
        added = 0
        lines = dst.read_text(encoding="utf-8").splitlines()
        with dst.open("a", encoding="utf-8") as f:
            f.write(f"\n# === 内置 GeckoLib 模型名/描述（来自上游默认包 {src_lang}.json） ===\n")
            for k, v in upstream.items():
                if k in local:
                    continue  # 本地优先，不覆盖
                if not isinstance(v, str):
                    continue
                # .lang 的值不能含裸换行；上游值里没有，做个保险
                v = v.replace("\n", "\\n").replace("\r", "")
                f.write(f"{k}={v}\n")
                added += 1
        print(f"  {dst_name}: 合并 {added} 个模型键（上游 {len(upstream)} 个，本地原有 {len(local)} 个）")


if __name__ == "__main__":
    main()
