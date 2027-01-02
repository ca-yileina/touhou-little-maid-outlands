#!/usr/bin/env python3
"""全局配置门禁（build 148）。

背景：主界面侧边栏的「全局配置」按钮此前点了只弹一句「尚未移植」——典型的占位符。
把它做成真功能时，真正会出问题的不是「有没有界面」，而是**三条链路各写一份键名**：

    读取（onPreInit 的 cfg.getBoolean("X", ...)）
    写入（applyGlobalConfig 的 Property 键）
    展示（GUI 的行、命令的补全）

任意一处拼错一个字母，表现都是「改了没反应」：不报错、不抛异常、日志里也没有痕迹。
本门禁把「表是唯一事实源」钉死：

  A. 占位符已消失（没有 notifyNotPorted、BTN_SIDE_CONFIG 真的打开新屏）
  B. 读取/写入/展示三处的键集合与 MaidGlobalConfigSpec.ENTRIES 完全一致
  C. 写回链路完整（setValue → save → 从 Property 回读，缺一步就会「文件变了但游戏没变」）
  D. 命令与权限（服务端项必须有一条真实写回路径，不能只有客户端假开关）
  E. GUI 不硬编码行（新增配置项时不需要改 GUI 代码）

只读源码，不依赖 Minecraft。用法: python3 tools/verify_global_config.py
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"

MAIN = PKG / "TouhouLittleMaid.java"
SPEC = PKG / "playbook/MaidGlobalConfigSpec.java"
CMD = PKG / "command/CommandMaidConfig.java"
CMD_ROOT = PKG / "command/CommandMaidSkin.java"
GUI = PKG / "client/GuiGlobalConfig.java"
GUI_MAIN = PKG / "client/GuiMaidMain.java"
TEST = ROOT / "src/test/java/com/github/tartaricacid/touhoulittlemaid/playbook/MaidGlobalConfigSpecTest.java"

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


def strip_comments(src: str) -> str:
    """去掉 // 与 /* */ 注释，避免注释里的字样骗过断言。"""
    src = re.sub(r"/\*.*?\*/", "", src, flags=re.S)
    src = re.sub(r"//[^\n]*", "", src)
    return src


def read(path: Path) -> str:
    return strip_comments(path.read_text(encoding="utf-8"))


def method_body(src: str, header: str) -> str:
    """按大括号配平截取方法体（能正确处理嵌套 switch/if）。"""
    i = src.find(header)
    if i < 0:
        return ""
    j = src.find("{", i + len(header) - 1)
    if j < 0:
        return ""
    depth = 0
    for k in range(j, len(src)):
        if src[k] == "{":
            depth += 1
        elif src[k] == "}":
            depth -= 1
            if depth == 0:
                return src[j:k + 1]
    return src[j:]


def switch_cases(body: str) -> set[str]:
    return set(re.findall(r'case\s+"([A-Za-z0-9_]+)"\s*->', body))


def spec_entries() -> list[tuple[str, str]]:
    """从表里取 (kind, key)。kind ∈ bool / intRange / floatRange / list。"""
    src = read(SPEC)
    return re.findall(r'Entry\.(bool|intRange|floatRange|list)\(\s*"([A-Za-z0-9_]+)"', src)


def main() -> int:
    for path in (MAIN, SPEC, CMD, CMD_ROOT, GUI, GUI_MAIN):
        if not path.exists():
            print(f"缺少源文件: {path}")
            return 2

    entries = spec_entries()
    keys = [k for _, k in entries]
    bool_keys = {k for kind, k in entries if kind == "bool"}
    int_keys = {k for kind, k in entries if kind == "intRange"}
    float_keys = {k for kind, k in entries if kind == "floatRange"}

    print("A. 占位符已消失")
    main_gui = read(GUI_MAIN)
    check("GuiMaidMain 不再有 notifyNotPorted 方法",
          "notifyNotPorted" not in main_gui)
    check("GuiMaidMain 不再出现「尚未移植」提示文案",
          "尚未移植" not in main_gui)
    side_match = re.search(r"case BTN_SIDE_CONFIG\s*->\s*([^\n;]+;)", main_gui)
    side = side_match.group(1) if side_match else ""
    check("BTN_SIDE_CONFIG 分支真正打开 GuiGlobalConfig",
          "new GuiGlobalConfig" in side, side[:80])
    check("BTN_SIDE_CONFIG 分支不再走提示路径",
          "sendMessage" not in side and "displayGuiScreen" in side)

    print("B. 表是唯一事实源")
    # build244：补回大佬版 GivePatchouliBook / MaidGomokuOwnerLimit 两项 → 12 项；
    # r45：3 个模型引擎开关（客户端项）→ 15 项；r61：两个备份项 → 17 项
    check("表里有 17 个配置项", len(entries) == 17, f"实际 {len(entries)}")
    check("键名与历史 .cfg 逐字一致", set(keys) == {
        "ClientPackDownloadUrls", "MaidChangeModel", "AutoFetchInfo",
        "GiveSmartSlab", "GivePatchouliBook", "MaidGomokuOwnerLimit",
        "PowerFromVanillaMobs", "PowerMobChance", "PowerPerMobHealth",
        "EnableEmoji", "EmojiCheckRate", "EmojiSymbolWeight",
        "BedrockAnimController", "BedrockAnimPosition", "BedrockClipExtended",
        "MaidBackupIntervalSeconds", "MaidBackupMaxCount",
    }, str(sorted(keys)))
    check("键名无重复", len(keys) == len(set(keys)))

    main_src = read(MAIN)
    load = method_body(main_src, "private static void loadGlobalConfig(Configuration cfg)")
    check("loadGlobalConfig 遍历 MaidGlobalConfigSpec.ENTRIES",
          "MaidGlobalConfigSpec.ENTRIES" in load)
    check("loadGlobalConfig 里没有手写键名（防第二份字符串）",
          not re.search(r'get(Boolean|Float|StringList)\(\s*"', load),
          "仍有 getXxx(\"字面量\") 调用")
    check("loadGlobalConfig 用 getInt 读取整数项",
          "cfg.getInt(" in load and "e.defaultInt()" in load)

    apply_bool = switch_cases(method_body(main_src, "private static void applyBool(String key, boolean value)"))
    current_bool = switch_cases(method_body(main_src, "private static boolean currentBool(String key)"))
    apply_int = switch_cases(method_body(main_src, "private static void applyInt(String key, int value)"))
    current_int = switch_cases(method_body(main_src, "private static int currentInt(String key)"))
    apply_float = switch_cases(method_body(main_src, "private static void applyFloat(String key, float value)"))
    current_float = switch_cases(method_body(main_src, "private static float currentFloat(String key)"))
    check("applyBool 的 case 集合 == 布尔项集合", apply_bool == bool_keys,
          f"{sorted(apply_bool)} vs {sorted(bool_keys)}")
    check("currentBool 的 case 集合 == 布尔项集合", current_bool == bool_keys,
          f"{sorted(current_bool)} vs {sorted(bool_keys)}")
    check("applyInt 的 case 集合 == 整数项集合", apply_int == int_keys,
          f"{sorted(apply_int)} vs {sorted(int_keys)}")
    check("currentInt 的 case 集合 == 整数项集合", current_int == int_keys,
          f"{sorted(current_int)} vs {sorted(int_keys)}")
    check("applyFloat 的 case 集合 == 浮点项集合", apply_float == float_keys,
          f"{sorted(apply_float)} vs {sorted(float_keys)}")
    check("currentFloat 的 case 集合 == 浮点项集合", current_float == float_keys,
          f"{sorted(current_float)} vs {sorted(float_keys)}")
    check("写入与显示用的是同一组布尔分支名",
          switch_cases(method_body(main_src, "private static void applyBool")) ==
          switch_cases(method_body(main_src, "private static boolean currentBool")))

    print("C. 写回链路完整")
    check("CONFIG 是可赋值的静态字段",
          re.search(r'public static Configuration CONFIG;', main_src) is not None)
    check("onPreInit 里把 Configuration 实例交给 CONFIG",
          re.search(r'CONFIG\s*=\s*cfg;', main_src) is not None)
    apply_cfg = method_body(main_src, "public static MaidGlobalConfigSpec.Result applyGlobalConfig")
    check("写入走 Property.setValue / setValues",
          "setValue(" in apply_cfg and "setValues(" in apply_cfg)
    check("写入后落盘", re.search(r'\bcfg\.save\(\)', apply_cfg) is not None)
    check("落盘后从 Property 回读（防「文件变了内存没变」）",
          all(t in apply_cfg for t in ("property.getBoolean()", "property.getInt()",
                                       "property.getDouble()", "property.getStringList()")))
    check("浮点用 Double 写回（Property 的 DOUBLE 类型）",
          "Double.parseDouble" in apply_cfg)
    check("未知键给出可执行提示（列出可用键）",
          "MaidGlobalConfigSpec.keyList()" in apply_cfg)
    check("reloadGlobalConfig 存在且调用 Configuration.load()",
          "public static void reloadGlobalConfig()" in main_src and "cfg.load();" in main_src)

    print("D. 命令与权限")
    cmd = read(CMD)
    cmd_cases = switch_cases(method_body(cmd, "public static void handle(MinecraftServer server"))
    check("命令支持 list/get/set/reload", cmd_cases == {"list", "get", "set", "reload"}, str(sorted(cmd_cases)))
    check("set 有权限检查（权限 2）",
          "canUseCommand(2" in method_body(cmd, "private static void set(ICommandSender sender"))
    check("reload 有权限检查（权限 2）",
          "canUseCommand(2" in method_body(cmd, "private static void reload(ICommandSender sender"))
    check("set 把多词值整段拼回（直链里含空格/逗号不丢）",
          "Arrays.copyOfRange(args, 3, args.length)" in cmd)
    root_cmd = read(CMD_ROOT)
    check("/tlm 根命令分发到 CommandMaidConfig",
          "CommandMaidConfig.owns" in root_cmd and "CommandMaidConfig.handle" in root_cmd)
    check("/tlm usage 里列出 config",
          re.search(r'skin\|sound\|give\|sit\|altar\|power\|config', root_cmd) is not None)

    print("E. GUI 不硬编码行")
    gui = read(GUI)
    check("GuiGlobalConfig 复用 GuiMaidBase（继承既有缩放逻辑）",
          re.search(r'class GuiGlobalConfig extends GuiMaidBase', gui) is not None)
    build = method_body(gui, "protected void buildButtons()")
    check("buildButtons 按 ENTRIES 循环建控件",
          "MaidGlobalConfigSpec.ENTRIES" in build)
    check("GUI 里没有硬编码任何配置键名",
          not any(f'"{k}"' in gui for k in keys),
          str([k for k in keys if f'"{k}"' in gui]))
    check("服务端项按 clientSide() 与单人状态判定可编辑",
          "clientSide()" in gui and "isIntegratedServerRunning()" in gui)
    check("不可编辑时指向 /tlm config set",
          "/tlm config set" in gui)
    key_typed = method_body(gui, "protected void keyTyped(char typedChar, int keyCode)")
    check("ESC 回主界面而不是退出整个 GUI",
          "keyCode == 1" in key_typed and "backToMain" in key_typed)
    check("改完立即写回（不是关屏才存）",
          "TouhouLittleMaid.applyGlobalConfig" in gui)

    print("F. 测试")
    if TEST.exists():
        test = read(TEST)
        check("测试断言表里恰好 17 项", "assertEquals(17" in test)
        check("测试覆盖越界拒绝（不是 clamp）", "1.5" in test and "不能 clamp" in TEST.read_text(encoding="utf-8"))
        check("测试覆盖中文布尔值", "是" in test and "否" in test)
    else:
        check("MaidGlobalConfigSpecTest 存在", False, str(TEST))

    print()
    print(f"{PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
