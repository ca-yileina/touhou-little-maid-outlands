#!/usr/bin/env python3
"""把上游 26.1.2 的内置语音包移植成 1.12.2 可播放的布局。

上游结构（26.1）::

    assets/<pack_id>/maid_sound.json           语音包元数据
    assets/<pack_id>/lang/<locale>.json        sound_pack.<pack_id>.name/.desc
    assets/<pack_id>/sounds/maid/{ai,mode,environment}/*.ogg
                                               332 个 ogg

1.12.2 的 SoundRegistry 只认「同一个命名空间下的 sounds.json 键」：

    key  -> "sounds": [{"name": "<相对 assets/<ns>/sounds/ 的路径>"}]
    键的完整 id = <ns>:<key>，必须与 SoundEvent 的 registryName 完全一致。

跨命名空间（{"name": "littlemaid_peco:maid/ai/death1"}）在 1.12.2 不成立：
SoundEntry 解析时用 `new ResourceLocation(namespace, name)`，第二个参数是 path，
里面再带冒号就变成非法路径。因此必须把 ogg 复制到本模组命名空间下，
并用 `<pack_id>/maid/...` 前缀隔离不同语音包的同名文件。

产出：

    assets/touhou_little_maid/sounds/maid/empty.ogg            静音占位（上游自带）
    assets/touhou_little_maid/sounds/<pack>/maid/**/*.ogg      语音包本体
    assets/touhou_little_maid/sounds.json
        * 44 个基础事件键 -> maid/empty（与上游 InitSounds 一一对应，保底不报错）
        * 每个语音包实际存在的前缀 -> "<pack>.<事件键>"，指向该包真实 ogg 列表

语音包前缀 -> 上游事件键的映射来自 CustomSoundLoader.loadSoundEvent()。
"""
from __future__ import annotations

import json
import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
UPSTREAM = Path("/workspace/tlm-26.1.2-sources/extracted/assets/touhou_little_maid")
UP_PACK = UPSTREAM / "tlm_custom_pack" / "touhou_little_maid-1.0.0" / "assets"

ASSETS = ROOT / "src/main/resources/assets/touhou_little_maid"
SOUNDS = ASSETS / "sounds"
JSON_OUT = ASSETS / "sounds.json"

# 上游 44 个 sounds.json 键，全部指向占位音效。
# 顺序与 InitSounds 保持一致（mode.* / ai.* / environment.*）。
BASE_EVENTS = [
    "maid.mode.idle", "maid.mode.attack", "maid.mode.range_attack",
    "maid.mode.danmaku_attack", "maid.mode.farm", "maid.mode.feed",
    "maid.mode.shears", "maid.mode.milk", "maid.mode.torch",
    "maid.mode.feed_animal", "maid.mode.extinguishing", "maid.mode.snow",
    "maid.mode.break", "maid.mode.furnace", "maid.mode.brewing",
    "maid.ai.find_target", "maid.ai.hurt", "maid.ai.hurt_fire",
    "maid.ai.hurt_player", "maid.ai.tamed", "maid.ai.item_get",
    "maid.ai.death", "maid.ai.game_win", "maid.ai.game_lost",
    "maid.environment.hot", "maid.environment.cold", "maid.environment.rain",
    "maid.environment.snow", "maid.environment.morning", "maid.environment.night",
]

# 语音包目录前缀 -> 事件键（对齐 CustomSoundLoader.loadSoundEvent）
PREFIX_TO_EVENT = {
    ("mode", "idle"): "maid.mode.idle",
    ("mode", "attack"): "maid.mode.attack",
    ("mode", "range_attack"): "maid.mode.range_attack",
    ("mode", "farm"): "maid.mode.farm",
    ("mode", "feed"): "maid.mode.feed",
    ("mode", "torch"): "maid.mode.torch",
    ("mode", "furnace"): "maid.mode.furnace",
    ("ai", "find_target"): "maid.ai.find_target",
    ("ai", "hurt"): "maid.ai.hurt",
    ("ai", "hurt_fire"): "maid.ai.hurt_fire",
    ("ai", "hurt_player"): "maid.ai.hurt_player",
    ("ai", "tamed"): "maid.ai.tamed",
    ("ai", "item_get"): "maid.ai.item_get",
    ("ai", "death"): "maid.ai.death",
    ("environment", "morning"): "maid.environment.morning",
    ("environment", "night"): "maid.environment.night",
}


def main() -> None:
    if not UP_PACK.exists():
        raise SystemExit(f"上游语音包缺失: {UP_PACK}")

    SOUNDS.mkdir(parents=True, exist_ok=True)

    # 1) 静音占位，基础事件全部指向它
    empty_src = UPSTREAM / "sounds" / "maid" / "empty.ogg"
    empty_dst = SOUNDS / "maid" / "empty.ogg"
    empty_dst.parent.mkdir(parents=True, exist_ok=True)
    if empty_src.exists():
        shutil.copy2(empty_src, empty_dst)
        print(f"占位音效: {empty_dst.relative_to(ROOT)} ({empty_dst.stat().st_size} B)")
    else:
        print("!! 上游 empty.ogg 缺失")

    sound_json: dict[str, dict] = {
        key: {"category": "neutral", "sounds": [{"name": "maid/empty"}]}
        for key in BASE_EVENTS
    }

    # 2) 逐个语音包复制 ogg 并生成事件键
    packs = []
    for pack_dir in sorted(p for p in UP_PACK.iterdir() if p.is_dir()):
        meta = pack_dir / "maid_sound.json"
        src_sounds = pack_dir / "sounds" / "maid"
        if not meta.is_file() or not src_sounds.is_dir():
            continue
        pack_id = pack_dir.name

        copied = 0
        for cat in ("ai", "mode", "environment"):
            cat_src = src_sounds / cat
            if not cat_src.is_dir():
                continue
            dst_dir = SOUNDS / pack_id / "maid" / cat
            dst_dir.mkdir(parents=True, exist_ok=True)
            for ogg in sorted(cat_src.glob("*.ogg")):
                shutil.copy2(ogg, dst_dir / ogg.name)
                copied += 1

        # 按前缀分组
        for (cat, prefix), event in PREFIX_TO_EVENT.items():
            cat_src = src_sounds / cat
            if not cat_src.is_dir():
                continue
            files = sorted(
                p for p in cat_src.glob(f"{prefix}*.ogg")
                if p.stem[len(prefix):].isdigit()
            )
            if not files:
                continue
            key = f"{event}.{pack_id}"
            sound_json[key] = {
                "category": "neutral",
                "sounds": [{"name": f"{pack_id}/maid/{cat}/{p.stem}"} for p in files],
            }

        # 元数据 + 语言
        try:
            info = json.loads(meta.read_text(encoding="utf-8"))
        except Exception:
            info = {}
        packs.append((pack_id, info, copied))
        print(f"语音包 {pack_id}: 复制 {copied} 个 ogg")

    # 3) 写 sounds.json
    JSON_OUT.write_text(
        json.dumps(sound_json, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    total_keys = len(sound_json)
    voice_keys = sum(1 for k in sound_json if any(k.endswith("." + p[0]) for p in packs))
    print(f"\nsounds.json: {total_keys} 个键（基础 {len(BASE_EVENTS)} + 语音 {voice_keys}）")

    # 4) 汇总，供报告引用
    total_ogg = sum(1 for _ in SOUNDS.rglob("*.ogg"))
    print(f"resources 下 ogg 总数: {total_ogg}")

    for pack_id, info, _ in packs:
        name = info.get("pack_name", pack_id)
        author = info.get("author")
        print(f"  - {pack_id}: {name} / {author}")


if __name__ == "__main__":
    main()
