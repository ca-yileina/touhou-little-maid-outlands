#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r45 好用专项门禁：御币 P 点显示 / 操作提示 / 任务提示玩家向 / 首次上手提示 / 命令权限与补全 /
攻击目标图形配置 / 模型引擎配置开关（含关键帧扩展语义应急开关），外加硬红线复核。"""
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
TEST = ROOT / "src/test/java/com/github/tartaricacid/touhoulittlemaid"
LANG = ROOT / "src/main/resources/assets/touhou_little_maid/lang"

PASS = 0
FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + (("  ← " + str(detail)) if detail else ""))


def block(text, start_idx):
    b = text.find("{", start_idx)
    depth = 0
    for i in range(b, len(text)):
        if text[i] == "{":
            depth += 1
        elif text[i] == "}":
            depth -= 1
            if depth == 0:
                return text[b:i + 1]
    raise ValueError("unmatched brace")


def method(text, header):
    i = text.find(header)
    if i < 0:
        raise AssertionError(f"missing: {header}")
    return block(text, i)


def strip_comments(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r"//[^\n]*", "", text)


def lang_keys(file):
    out = {}
    for line in (LANG / file).read_text(encoding="utf-8").splitlines():
        if line.startswith("#") or "=" not in line:
            continue
        k, _, v = line.partition("=")
        out[k.strip()] = v
    return out


def main():
    proxy = (JAVA / "client/ClientProxy.java").read_text(encoding="utf-8")
    power_hud = (JAVA / "client/hud/GoheiPowerHud.java")
    tips_hud = (JAVA / "client/hud/MaidTipsHud.java")
    spec = (JAVA / "playbook/MaidTipsSpec.java").read_text(encoding="utf-8")
    main_gui = (JAVA / "client/GuiMaidMain.java").read_text(encoding="utf-8")
    notice = (JAVA / "client/event/PlayerLoggedInNotice.java").read_text(encoding="utf-8")
    cmd_root = (JAVA / "command/CommandMaidSkin.java").read_text(encoding="utf-8")
    cmd_altar = (JAVA / "command/CommandMaidAltar.java").read_text(encoding="utf-8")
    cmd_attack = (JAVA / "command/CommandMaidAttack.java").read_text(encoding="utf-8")
    table = (JAVA / "command/TlmCompletionTable.java").read_text(encoding="utf-8")
    packet = (JAVA / "network/MaidAttackConfigPacket.java").read_text(encoding="utf-8")
    network = (JAVA / "network/MaidSkinNetwork.java").read_text(encoding="utf-8")
    maid = (JAVA / "entity/EntityMaid.java").read_text(encoding="utf-8")
    task_cfg = (JAVA / "client/GuiMaidTaskConfig.java").read_text(encoding="utf-8")
    codec = (JAVA / "playbook/AttackGroupsCodec.java").read_text(encoding="utf-8")
    cfg_base = (JAVA / "client/GuiMaidConfigBase.java").read_text(encoding="utf-8")
    layer_equip = (JAVA / "client/LayerMaidEquipment.java").read_text(encoding="utf-8")
    zh = lang_keys("zh_cn.lang")
    en = lang_keys("en_us.lang")

    print("[A] 御币 P 点显示 + 操作提示（r44 删的是常驻占位条，这里恢复的是上游同款）")
    check("PowerOverlay 占位类仍不存在", not (JAVA / "client/PowerOverlay.java").exists())
    check("两个 HUD 类存在", power_hud.is_file() and tips_hud.is_file())
    if power_hud.is_file() and tips_hud.is_file():
        ph = power_hud.read_text(encoding="utf-8")
        th = tips_hud.read_text(encoding="utf-8")
        check("类名不含被 r44 门禁禁止的 PowerOverlay 子串",
              "PowerOverlay" not in power_hud.name and "PowerOverlay" not in tips_hud.name
              and "PowerOverlay" not in strip_comments(proxy))
        check("P 点显示只在主手是御币时画（ItemGohei.isGohei），且尊重 F1 隐藏 HUD",
              "ItemGohei.isGohei(mc.player.getHeldItemMainhand())" in ph and "hideGUI" in ph
              and "RenderGameOverlayEvent.Post" in ph and "ElementType.ALL" in ph)
        check("P 点显示画上游同款位置 (5,5) 图标 + (20,10) 粗体数值，读 MaidPower.clientValue",
              "MaidItems.POWER_POINT" in ph and "MaidPower.clientValue" in ph
              and "5, 5)" in ph and "20, 10" in ph and "TextFormatting.BOLD" in ph)
        check("ClientProxy 在客户端事件总线上注册两个 HUD",
              "client.hud.GoheiPowerHud()" in proxy and "client.hud.MaidTipsHud()" in proxy
              and "MinecraftForge.EVENT_BUS.register(" in proxy)
        check("操作提示只看准星命中的活女仆、第一人称、非旁观",
              "mc.objectMouseOver" in th and "instanceof EntityMaid maid" in th
              and "thirdPersonView != 0" in th and "isSpectator()" in th
              and "isEntityAlive()" in th)
        check("与女仆同骑一个实体时不提示（对齐上游防闪烁）",
              "player.getRidingEntity() == maid.getRidingEntity()" in th)
        check("版式对齐上游：准星右侧 32px、宽 120 折行、maid_tips_icon.png",
              "/ 2 + 32" in th and "listFormattedStringToWidth(" in th
              and "textures/gui/maid_tips_icon.png" in th
              and (ROOT / "src/main/resources/assets/touhou_little_maid/textures/gui/maid_tips_icon.png").is_file())
        check("喷溅/滞留药水与非空魂符不会被消费，因此不提示",
              "ItemSplashPotion" in th and "ItemLingeringPotion" in th
              and "slab.type() != ItemSmartSlab.Type.EMPTY" in th)
    check("MaidTipsSpec 零 MC 导入", "import net.minecraft" not in spec)
    spec_keys = set(re.findall(r'"(overlay\.touhou_little_maid\.[a-z_]+\.tips)"', spec))
    check("映射表覆盖上游 11 条里的 9 条 + 本工程 9 条扩展（共 18 个语言键）",
          len(spec_keys) == 18, f"实际 {len(spec_keys)}")
    check("每个提示键在两份语言文件里都有", all(k in zh and k in en for k in spec_keys), str(sorted(k for k in spec_keys if k not in zh or k not in en)))
    check("未实现的上游交互不提示：剪刀拆背包 / 调试棒",
          "minecraft:shears" not in spec and "debug_stick" not in spec
          and "remove_backpack" not in spec)
    check("转让工具只对「不是自己的女仆」提示（与 processInteract 的消费条件一致）",
          'MOD + "owner_conversion_tool", "overlay.touhou_little_maid.ntr_item.tips"' in spec
          and "UNOWNED_TIPS = Map.of(" in spec and "(owned ? OWNED_TIPS : UNOWNED_TIPS).get(itemKey)" in spec
          and "maid.isOwnedBy(player)" in (tips_hud.read_text(encoding="utf-8") if tips_hud.is_file() else ""))
    mt = (TEST / "playbook/MaidTipsSpecTest.java")
    check("MaidTipsSpecTest 存在且核对两份语言文件", mt.is_file()
          and "everyTipKeyExistsInBothLanguageFiles" in mt.read_text(encoding="utf-8"))

    print("[B] 任务提示玩家向 + 首次上手提示 + 过时注释/调试日志")
    tt = method(main_gui, "private List<String> taskTooltip(")
    check("任务提示不再打印开发备注（行为池 / 每 tick 驱动 / 高版本降级）",
          all(s not in tt for s in ("行为池：", "作业执行器已接入", "高版本专属内容已降级", "behaviorCount"))
          and "behaviorCount" not in main_gui)
    check("任务提示改为：名称 + 描述 + 需要（task.<uid>.need）+ ID；不可用时如实说明原因",
          '".desc"' in tt and '".need"' in tt and "task_tooltip.need_prefix" in tt
          and "task_tooltip.unavailable_prefix" in tt and '"§8ID: "' in tt)
    need_zh = {k.split(".")[2] for k in zh if re.fullmatch(r"task\.touhou_little_maid\.[a-z_]+\.need", k)}
    need_en = {k.split(".")[2] for k in en if re.fullmatch(r"task\.touhou_little_maid\.[a-z_]+\.need", k)}
    check("「需要」只给逐条核实过的 7 个任务写，且中英一致",
          need_zh == need_en == {"attack", "ranged_attack", "crossbow_attack", "trident_attack",
                                 "danmaku_attack", "board_games", "honey"}, str(sorted(need_zh ^ need_en)))
    task_ids = (JAVA / "playbook/MaidTaskIds.java").read_text(encoding="utf-8")
    uids = re.findall(r'new Spec\("([a-z_]+)"', task_ids)
    desc_zh = {k.split(".")[2] for k in zh if re.fullmatch(r"task\.touhou_little_maid\.[a-z_]+\.desc", k)}
    check("21 个内置任务每个都有中文描述", len(uids) == 21 and all(u in desc_zh for u in uids), str(sorted(set(uids) - desc_zh)))
    gen = (ROOT / "tools/gen_261_playbook.py").read_text(encoding="utf-8")
    check("生成表备注不再有过时说法（棋类「对局 AI 未移植」、弩/三叉戟「需自制」）",
          "未移植" not in task_ids and "需自制" not in task_ids
          and "应手由棋盘方块实体计算" in task_ids and "对局 AI 仍未移植" not in (JAVA / "entity/task/MaidTaskExecutors.java").read_text(encoding="utf-8")
          and "r45 逐条核对过" in gen)
    check("描述与事实不符的 5 条已改（棋类 / 弩 / 三叉戟 / 繁殖上限 / 钓鱼椅子）",
          "并与你对弈" in zh["task.touhou_little_maid.board_games.desc"]
          and "FFD" in zh["task.touhou_little_maid.crossbow_attack.desc"]
          and "FFD" in zh["task.touhou_little_maid.trident_attack.desc"]
          and "繁殖上限" not in zh["task.touhou_little_maid.feed_animal.desc"]
          and "椅子" not in zh["task.touhou_little_maid.fishing.desc"])
    check("进游戏不发送额外上手提示（无扫描或发送逻辑）",
          "quick_tip" not in notice and "showQuickTips" not in notice and "needsQuickTips" not in notice)
    check("进游戏上手提示的中英语言键已清理",
          not any(k.startswith("message.touhou_little_maid.quick_tip.") for k in zh)
          and not any(k.startswith("message.touhou_little_maid.quick_tip.") for k in en))
    check("Patchouli 缺失提示行为不变（缺才提示）",
          "if (!PatchouliCompat.isLoaded()) showMissingPatchouli(mc.player);" in notice)
    check("开页签的调试日志降为 debug；背包模型加载失败只告警一次",
          "LOGGER.debug(" in method(cfg_base, "private void addTab(")
          and "LOAD_WARNED.add(level)" in layer_equip)

    print("[C] 命令权限 / Tab 补全 / 攻击目标图形配置")
    check("/tlm give 仅 OP（权限 2）",
          'if (!requireOp(sender, "/tlm give")) return;' in method(cmd_root, "private static void handleGive("))
    check("/tlm altar test 仅 OP（服务端启动钩子直接调 runSelfTest，不受影响）",
          'if (CommandMaidSkin.requireOp(sender, "/tlm altar test")) runSelfTest(server, sender);'
          in method(cmd_altar, "public static void handleAltar("))
    hp = method(cmd_altar, "public static void handlePower(")
    check("/tlm power 只拦 set / add，get 仍对所有人开放",
          '("set".equals(op) || "add".equals(op)) && !CommandMaidSkin.requireOp(sender, "/tlm power " + op)' in hp
          and 'case "get" ->' in hp)
    check("requireOp 用权限等级 2（与 config set 同级）并给出提示",
          'sender.canUseCommand(2, "tlm")' in method(cmd_root, "static boolean requireOp(")
          and "需要 OP 权限" in cmd_root)
    check("/tlm 根命令覆写 getTabCompletions 并按前缀过滤",
          "public List<String> getTabCompletions(" in cmd_root
          and "TlmCompletionTable.candidates(args, sources(sender))" in cmd_root
          and "getListOfStringsMatchingLastWord(args, candidates)" in cmd_root)
    check("补全表零 MC 依赖", "import net.minecraft" not in table)
    roots = re.search(r"ROOT = List\.of\(([^)]*)\)", table)
    root_words = re.findall(r'"([a-z]+)"', roots.group(1)) if roots else []
    cmd_config = (JAVA / "command/CommandMaidConfig.java").read_text(encoding="utf-8")
    owned = cmd_altar + cmd_attack + cmd_config
    check("补全表的一级子命令与 /tlm 分发分支一一对应（不多不少）",
          len(root_words) == 9 and len(set(root_words)) == 9 and all(
              f'"{w}".equalsIgnoreCase(args[0])' in cmd_root
              or f'"{w}".equalsIgnoreCase(sub)' in owned
              or f'"{w}".equalsIgnoreCase(args[1])' in owned
              or (w == "backup" and "CommandMaidBackup.owns(args[0])" in cmd_root)
              for w in root_words), str(root_words))
    check("/tlm 分发到的每个子域都在补全表里（反向：不漏）",
          all(w in root_words for w in ("altar", "power", "attack", "backup", "config",
                                         "sound", "give", "sit", "skin")))
    check("补全表覆盖 config / attack / skin / sound / power 的下一级菜单",
          all(k in table for k in ('List.of("list", "get", "set", "reload")',
                                   'List.of("list", "set", "clear", "entity")',
                                   'List.of("friendly", "neutral", "hostile")',
                                   'List.of("get", "set", "add")')))
    check("实体 id 对到 EntityList 真实键（接受省略 minecraft:）",
          "registeredEntityIds()" in cmd_attack and '"minecraft:" + id' in cmd_attack
          and "resolveEntityId(" in cmd_attack)
    ap = method(packet, "static void apply(")
    check("攻击配置包三项校验 + 实体 id 必须真实 + 条目上限",
          "maid.isTamed() || !maid.isOwner(player)" in ap and "getDistanceSq(player) > 64.0D" in ap
          and "CommandMaidAttack.resolveEntityId(message.targetId)" in ap
          and "AttackGroupsCodec.MAX_ENTRIES" in ap and "maid.setAttackType(" in ap)
    check("攻击配置包注册为 discriminator 12（C→S）",
          "MaidAttackConfigPacket.class, 12, Side.SERVER" in network)
    check("EntityMaid 新增同步槽 ATTACK_GROUPS，写入点与 NBT 读取都同步",
          'DataParameter<String> ATTACK_GROUPS' in maid and 'register(ATTACK_GROUPS, "")' in maid
          and "AttackGroupsCodec.encode(attackGroups)" in method(maid, "public void setAttackType(")
          and maid.count("AttackGroupsCodec.encode(attackGroups)") == 2
          and "public java.util.Map<String, com.github.tartaricacid.touhoulittlemaid.playbook.MonsterType26>\n            syncedAttackGroups()" in maid)
    check("NBT 持久化字面量未动（A2c/A2d 旧门禁契约）",
          "compound.setTag(NBT_ATTACK_GROUPS, groups)" in maid
          and "compound.hasKey(NBT_ATTACK_GROUPS, 10)" in maid)
    check("编码器零 MC、上限 64、永不抛异常", "import net.minecraft" not in codec
          and "MAX_ENTRIES = 64" in codec and (TEST / "playbook/AttackGroupsCodecTest.java").is_file())
    check("任务配置页：攻击/远程任务切到攻击面板（attack_task_config 贴图）",
          'GuiSprite.tex("attack_task_config")' in task_cfg and "Group.ATTACK" in task_cfg
          and "Group.RANGED" in task_cfg and "syncedAttackGroups()" in task_cfg
          and (ROOT / "src/main/resources/assets/touhou_little_maid/textures/gui/attack_task_config.png").is_file())
    check("攻击面板：回车添加、类型循环、移除、翻页、服务端同步后重建行按钮",
          "keyCode == 28" in task_cfg and "MaidAttackConfigPacket.SET" in task_cfg
          and "MaidAttackConfigPacket.REMOVE" in task_cfg and "BTN_PAGE_PREV" in task_cfg
          and "syncCode(maid()).equals(builtFrom)" in task_cfg and "MaidAttackConfigPacket(" in task_cfg)
    check("非攻击任务的默认页面（±1/±4 / 重置 / 返回 / 工作半径）保留",
          '"-4"' in task_cfg and '"重置"' in task_cfg and '"返回"' in task_cfg
          and 'GuiSprite.tex("default_task_config")' in task_cfg and "pushRadius(" in task_cfg)

    print("[D] 模型引擎开关（默认值不变 + 配置可覆盖）")
    gspec = (JAVA / "playbook/MaidGlobalConfigSpec.java").read_text(encoding="utf-8")
    check("配置表新增 3 个客户端项：控制器 false / 位置 false / 关键帧扩展 true",
          'Entry.bool("BedrockAnimController", "model", false,' in gspec
          and 'Entry.bool("BedrockAnimPosition", "model", false,' in gspec
          and 'Entry.bool("BedrockClipExtended", "model", true,' in gspec
          and gspec.count('"model",') == 3)
    tl = (JAVA / "TouhouLittleMaid.java").read_text(encoding="utf-8")
    check("三个落点都是 volatile，默认值与配置表一致，读写分支齐全",
          "volatile boolean BEDROCK_ANIM_CONTROLLER = false" in tl
          and "volatile boolean BEDROCK_ANIM_POSITION = false" in tl
          and "volatile boolean BEDROCK_CLIP_EXTENDED = true" in tl
          and all(f'case "{k}" -> BEDROCK_' in tl for k in ("BedrockAnimController", "BedrockAnimPosition", "BedrockClipExtended"))
          and tl.count("BEDROCK_CLIP_EXTENDED") >= 3)
    anim = (JAVA / "client/BedrockAnimation.java").read_text(encoding="utf-8")
    check("环境变量仍可强制开控制器 / 位置轨道，平时读配置",
          'CONTROLLER_ENV = "1".equals(System.getenv("TLM_MODEL_CONTROLLER"))' in anim
          and 'BEDROCK_POS_ENV = "1".equals(System.getenv("TLM_BEDROCK_ANIM_POS"))' in anim
          and "CONTROLLER_ENV || TouhouLittleMaid.BEDROCK_ANIM_CONTROLLER" in anim
          and "BEDROCK_POS_ENV || TouhouLittleMaid.BEDROCK_ANIM_POSITION" in anim
          and "CONTROLLER_ENABLED" not in anim and "BEDROCK_ANIM_POS_ENABLED" not in anim)
    check("关键帧扩展语义开关每帧同步到引擎，切换时让已解析的 clip 失效",
          "static void syncToggles()" in anim and "syncToggles();" in anim
          and "BedrockClip.isExtended()" in anim and "MaidModelCatalog.invalidateClips()" in anim
          and "public static void invalidateClips()" in (JAVA / "client/MaidModelCatalog.java").read_text(encoding="utf-8"))
    check("CONTROLLER_RUNTIME 的访问全部在 synchronized 块里（渲染线程写、重载线程清）",
          anim.count("synchronized (CONTROLLER_RUNTIME)") == 2
          and "CONTROLLER_RUNTIME.get(maid)" in method(anim, "controllerRuntime(EntityMaid maid,")
          and "CONTROLLER_RUNTIME.clear();" in method(anim, "public static void clearControllerCache()"))
    clip = (JAVA / "client/bedrock/BedrockClip.java").read_text(encoding="utf-8")
    player = (JAVA / "client/bedrock/BedrockClipPlayer.java").read_text(encoding="utf-8")
    check("关闭扩展语义 = r43 旧行为：post 折叠成 pre、片段权重恒 1、缩放不写回",
          "extended ? new Key(t, pre, post) : new Key(t, pre, pre)" in clip
          and "private static volatile boolean extended = true;" in clip
          and "BedrockClip.isExtended() ? clips.weight(name, vars) : 1f" in player
          and "if (sample.scale != null && BedrockClip.isExtended()) {" in player)
    # 真机截图暴露的两处版式缺陷：占位符溢出压住「添加」、14 宽的按钮把「-4」裁成「-」
    # （FlatColorButton 把文字裁到「按钮宽 − 4」，两个字符要 17 宽）
    check("攻击面板：占位符按输入框宽度裁剪，半径按钮宽到放得下 -4/+4",
          "trimStringToWidth(INPUT_PLACEHOLDER, 73)" in task_cfg
          and "bx + 28, by + 25, 17, 13, \"-4\")" in task_cfg
          and "bx + 85, by + 25, 17, 13, \"+4\")" in task_cfg
          and ', 14, 13, "-4")' not in task_cfg
          and "fitName(entityName(" in task_cfg)
    gg = (JAVA / "client/GuiGlobalConfig.java").read_text(encoding="utf-8")
    check("全局配置页按钮高度跟着行距走（多配置项时小窗口不再重叠）",
          "Math.min(18, rowH - 1)" in gg)
    gst = (TEST / "playbook/MaidGlobalConfigSpecTest.java").read_text(encoding="utf-8")
    check("JUnit：配置表计数 + 模型引擎开关默认值与客户端项断言",
          "MaidGlobalConfigSpec.ENTRIES.size()" in gst and "assertEquals(" in gst
          and "modelEngineSwitchesKeepTheirDefaultsAndAreClientSide" in gst
          and '"model").contains(e.category())' in gst)

    print("[E] 硬红线复核（本轮不改 AI 行为）")
    goals = (JAVA / "entity/ai/MaidGoals.java").read_text(encoding="utf-8")
    check("仍 16 个 Goal、恰好 5 个 requiresMovement=false",
          len(re.findall(r"boolean canUse\(EntityMaid maid, MaidPerception p\)", goals)) == 16
          and len(re.findall(r"requiresMovement\(\)\s*\{\s*return false;\s*\}", goals)) == 5)
    check("无苦力怕躲女仆 / 无踹飞冲量 / 自检仍 86 题 / P 点登录同步保留",
          not (JAVA / "entity/ai/CreeperAvoidMaidGoal.java").exists()
          and not (JAVA / "event/MaidWorldEvents.java").exists()
          and "SHOVE_IMPULSE" not in (JAVA / "entity/ai/MaidCombatLogic.java").read_text(encoding="utf-8")
          and "caseIndex > lastCase" in (JAVA / "runtime/MaidAiSelfTest.java").read_text(encoding="utf-8")
          and "MaidPower.syncToClient" in (JAVA / "event/MaidPlayerEvents.java").read_text(encoding="utf-8"))
    ct = (TEST / "command/TlmCompletionTableTest.java")
    check("补全表 JUnit 存在", ct.is_file() and "runtimeSourcesAreUsedOnlyWhereTheyApply" in ct.read_text(encoding="utf-8"))

    print("[F] 真机取证接线（AutoShot：模型检查新断言 + 界面截图流程）")
    shot = (JAVA / "client/AutoShot.java").read_text(encoding="utf-8")
    mc_body = method(shot, "private static void checkModelEngine()")
    check("模型检查覆盖关键帧扩展写回与回退（ext-apply / legacy-apply / pre-post 两侧）",
          all(tag in mc_body for tag in ("ext-apply;", "pre-post-on;", "pre-post-off;", "legacy-apply;"))
          and "BedrockClip.setExtended(false);" in mc_body)
    check("模型检查覆盖多控制器 / on_entry / on_exit / 简写层",
          all(tag in mc_body for tag in ("multi-names;", "initial-state;", "initial-on-entry;",
                                         "shorthand-layers;", "second-controller;", "on-exit;")))
    check("模型检查覆盖配置开关接进引擎 + 真实数据扫描",
          "BedrockAnimation.syncToggles();" in mc_body and "clip-not-invalidated;" in mc_body
          and "real-samples:" in mc_body and "[TLM/model-check] real-scan" in mc_body)
    check("模型检查仍是「打日志 + 置标志」，不抛异常",
          "[TLM/model-check] FAIL" in mc_body and "modelCheckFailed = true;" in mc_body
          and "throw new" not in mc_body)
    # 真机上一段坏 JSON 会让整个模型检查直接判 FAIL，且只有跑到那一步才知道 —— 离线先钉住
    blocks = re.findall(r'"""\n(.*?)"""', mc_body, re.S)
    bad = []
    for b in blocks:
        try:
            json.loads(b)
        except ValueError as ex:
            bad.append(str(ex))
    check(f"模型检查内嵌的 {len(blocks)} 段 JSON 文本块全部可解析", len(blocks) == 5 and not bad, bad)
    ui = method(shot, "private void stepUiShots(Minecraft mc)")
    check("界面截图流程：P 点 / 提示 / 攻击面板 / 缩放 A/B 五张，带总兜底与异常隔离",
          all(name in ui for name in ("ui-01-power-hud", "ui-02-tips", "ui-03-attack-panel",
                                      "ab-scale-on", "ab-scale-off"))
          and "++uiTotal > 1200" in ui and "catch (Throwable t)" in ui)
    check("界面截图流程不改默认开关：A/B 前记原值、拍完还原",
          "uiCfgExtended = TouhouLittleMaid.BEDROCK_CLIP_EXTENDED;" in shot
          and "TouhouLittleMaid.BEDROCK_CLIP_EXTENDED = uiCfgExtended;" in ui)
    check("配置页开着时 stepAi 顶部的关屏守卫放行",
          "!(UI_SHOTS && uiGuiOpen)" in shot and "uiGuiOpen = true;" in shot and "uiGuiOpen = false;" in shot)
    build = method(shot, "private void buildUiStage(Minecraft mc)")
    check("取证女仆在服务端生成（客户端本地生成的实体不进 id 索引，配置页找不到她）",
          "sw.spawnEntity(m);" in build and "uiMaidServerId = m.getEntityId();" in build
          and "mc.world.spawnEntity(uiMaid)" not in build
          and "mc.world.getEntityByID(uiMaidServerId) instanceof EntityMaid synced" in shot)

    print(f"\nRESULT: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    raise SystemExit(main())
