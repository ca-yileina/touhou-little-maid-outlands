#!/usr/bin/env python3
"""
成就系统契约校验（build162）：
确认 43 个成就 JSON 结构正确、事件可埋点、父子链完整、图标与文案有效。
纯离线校验，不启动游戏。
"""
import json
import glob
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ADV = ROOT + "/src/main/resources/assets/touhou_little_maid/advancements"
ACH = ROOT + "/src/main/java/com/github/tartaricacid/touhoulittlemaid/advancements/MaidAchievements.java"
ITEMS = ROOT + "/src/main/java/com/github/tartaricacid/touhoulittlemaid/registry/MaidItems.java"
LANG_EN = ROOT + "/src/main/resources/assets/touhou_little_maid/lang/en_us.lang"
LANG_ZH = ROOT + "/src/main/resources/assets/touhou_little_maid/lang/zh_cn.lang"

passed = 0
failed = 0


def check(name, cond, detail=""):
    global passed, failed
    if cond:
        passed += 1
    else:
        failed += 1
        print(f"  FAIL: {name}" + (f" — {detail}" if detail else ""))


# 1.13 起才拆成独立 id 的物品（1.12.2 一律是「旧 id + data/metadata」）。
# 这类 id 写进 1.12.2 的成就图标会抛
#   JsonSyntaxException: Expected item to be an item, was unknown string 'minecraft:xxx'
# 让整条成就加载失败，并连带所有以它为 parent 的子节点一起消失。
THIRTEEN_PLUS_IDS = re.compile(
    r"^(?:"
    r"(?:white|orange|magenta|light_blue|yellow|lime|pink|gray|light_gray|cyan|purple|blue|brown|green|red|black)_"
    r"(?:wool|concrete|concrete_powder|stained_glass|stained_glass_pane|carpet|terracotta|wall_banner)"
    r"|enchanted_golden_apple"
    r")$"
)


def main():
    files = sorted(glob.glob(ADV + "/**/*.json", recursive=True))
    check("成就 JSON 数量 = 43（手办/凿子暂缓后）", len(files) == 43, f"实际 {len(files)}")

    ach_src = open(ACH, encoding="utf-8").read()
    items_src = open(ITEMS, encoding="utf-8").read()
    lang_en = open(LANG_EN, encoding="utf-8").read()
    lang_zh = open(LANG_ZH, encoding="utf-8").read()

    # 从 MaidItems.REGISTERED_IDS 提取本模组物品 id
    registered = set(re.findall(r'"([a-z_0-9]+)"',
                                items_src.split("REGISTERED_IDS")[1].split(");")[0]))
    # 从 MaidAchievements 提取事件名常量值
    events = set(re.findall(r'public static final String \w+ = "([a-z_0-9]+)";', ach_src))

    roots = []
    all_rel = set()
    for f in files:
        rel = os.path.relpath(f, ADV).replace(".json", "")
        all_rel.add(rel)
        try:
            d = json.load(open(f, encoding="utf-8"))
        except Exception as e:
            check(f"{rel} JSON 合法", False, str(e))
            continue

        # trigger 格式
        crit = d.get("criteria", {}).get("maid_event", {})
        check(f"{rel} trigger = maid_event",
              crit.get("trigger") == "touhou_little_maid:maid_event")
        event = crit.get("conditions", {}).get("event")
        check(f"{rel} 有 event 条件", bool(event))
        check(f"{rel} event 在 MaidAchievements 有常量", event in events,
              f"event={event}")

        # requirements
        check(f"{rel} requirements 单条件",
              d.get("requirements") == [["maid_event"]])

        # display.icon.item
        icon = d.get("display", {}).get("icon", {}).get("item", "")
        check(f"{rel} icon 有 item", bool(icon))
        if icon.startswith("touhou_little_maid:"):
            iid = icon.split(":", 1)[1]
            check(f"{rel} 模组图标物品已注册", iid in registered, f"id={iid}")
        elif icon.startswith("minecraft:"):
            check(f"{rel} 原版图标 id 非空", len(icon.split(":", 1)[1]) > 0)

        # translate key 在两种语言都存在
        title = d.get("display", {}).get("title", {}).get("translate", "")
        desc = d.get("display", {}).get("description", {}).get("translate", "")
        check(f"{rel} title 在 en_us", title in lang_en, f"key={title}")
        check(f"{rel} description 在 en_us", desc in lang_en, f"key={desc}")
        check(f"{rel} title 在 zh_cn", title in lang_zh, f"key={title}")
        check(f"{rel} description 在 zh_cn", desc in lang_zh, f"key={desc}")

        # 1.12.2 不该有这些字段
        check(f"{rel} 无 sends_telemetry_event", "sends_telemetry_event" not in d)

        # background 契约（build177 更正）：
        # 1.12.2 的 GuiAdvancementTab#func_191799_a 直接 bindTexture(display.getBackground())，
        # 不拼任何前缀；background 为 null 时走 else 分支 bindTexture(TextureManager.field_194008_a)
        # = new ResourceLocation("") —— 空路径贴图在 Outlands 上加载失败返回 null，
        # 随后 TextureUtil.func_110989_a 对 null 调 getWidth() 直接 NPE 崩客户端。
        # 因此：root 必须带完整贴图路径，且贴图文件真实存在；非 root 不应带。
        disp = d.get("display", {}) or {}
        bg = disp.get("background")
        if "parent" not in d:
            check(f"{rel} root 必须有 background", isinstance(bg, str) and bool(bg), f"bg={bg!r}")
            if isinstance(bg, str) and bg:
                m = re.fullmatch(r"([a-z0-9_.\-]+):(textures/.+\.png)", bg)
                check(f"{rel} background 是完整贴图路径", m is not None,
                      f"1.12.2 直接 bind 原样 RL，必须写 namespace:textures/xxx.png，实际 {bg!r}")
                if m:
                    tex = ROOT + f"/src/main/resources/assets/{m.group(1)}/{m.group(2)}"
                    check(f"{rel} background 贴图文件存在", os.path.isfile(tex), tex)
        else:
            check(f"{rel} 非 root 不带 background", bg is None, f"bg={bg!r}")

        # 图标物品必须是 1.12.2 真能解析的 id。1.13 把颜色方块拆成独立 id、
        # 把附魔金苹果改名为 enchanted_golden_apple，这些写在 1.12.2 会抛
        # JsonSyntaxException 让整条成就加载失败（连带子节点一起消失）。
        if icon.startswith("minecraft:"):
            bad = THIRTEEN_PLUS_IDS.match(icon.split(":", 1)[1])
            check(f"{rel} 图标不是 1.13+ 专有 id", bad is None,
                  f"{icon} 在 1.12.2 不存在，应改成旧 id + data（见 THIRTEEN_PLUS_IDS）")

        if "parent" not in d:
            roots.append(rel)

    # parent 引用完整性
    for f in files:
        d = json.load(open(f, encoding="utf-8"))
        parent = d.get("parent")
        if parent:
            pref = parent.replace("touhou_little_maid:", "")
            check(f"parent 存在: {pref}", pref in all_rel, f"缺失 {pref}")

    check("恰好 4 个 root 成就", len(roots) == 4, f"实际 {roots}")

    print(f"\n结果: PASS={passed} FAIL={failed}")
    print(f"VERDICT: {'PASS' if failed == 0 else 'FAIL'}")
    sys.exit(0 if failed == 0 else 1)


if __name__ == "__main__":
    main()
