package com.github.tartaricacid.touhoulittlemaid.command;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidGlobalConfigSpec;
import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.TextComponentString;

import java.util.Arrays;
import java.util.Locale;

/**
 * <b>{@code /tlm config}</b> —— 全局配置的服务端入口（由 {@code CommandMaidSkin} 分发）。
 *
 * <pre>
 *   /tlm config                      列出 7 项与当前值
 *   /tlm config get &lt;key&gt;            查单项
 *   /tlm config set &lt;key&gt; &lt;value&gt;    改单项（需权限 2），立即落盘并回读
 *   /tlm config reload               从磁盘重读全部项（手改过 .cfg 后免重启）
 * </pre>
 *
 * <p><b>为什么需要命令</b>：{@code .cfg} 里的 7 项里有 6 项由<b>服务端</b>逻辑读取
 * （换肤校验、魂符发放、祭坛 P 点掉落）。客户端 GUI 改的是客户端自己那份文件，
 * 在多人游戏里对服务端无效 —— 只做 GUI 等于给玩家一个「改了没反应」的假开关。
 * 服务端必须有这条真实写回路径，GUI 才敢把服务端项标成只读并指向这里。
 *
 * <p>权限：{@code list/get} 对所有人开放（只读无害），{@code set/reload}
 * 走 {@code canUseCommand(2, "tlm")}，与 {@code /gamerule} 同级。
 */
public final class CommandMaidConfig {

    private CommandMaidConfig() {}

    /** 供 {@code CommandMaidSkin} 判断是否要拦截。 */
    public static boolean owns(String sub) {
        return "config".equalsIgnoreCase(sub);
    }

    public static void handle(MinecraftServer server, ICommandSender sender, String[] args) {
        String sub = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "list";
        switch (sub) {
            case "list" -> list(sender);
            case "get" -> get(sender, args);
            case "set" -> set(sender, args);
            case "reload" -> reload(sender);
            default -> msg(sender, "用法: /tlm config <list|get|set|reload> ...");
        }
    }

    private static void list(ICommandSender sender) {
        msg(sender, "[TLM] 全局配置 " + MaidGlobalConfigSpec.ENTRIES.size()
                + " 项（配置文件 config/touhou_little_maid.cfg）");
        for (MaidGlobalConfigSpec.Entry e : MaidGlobalConfigSpec.ENTRIES) {
            var current = TouhouLittleMaid.currentValue(e.key());
            msg(sender, "  " + e.key() + " = " + (current.ok() ? current.value() : "?")
                    + "   [" + e.category() + " / " + (e.clientSide() ? "客户端" : "服务端") + "] "
                    + e.label());
        }
        msg(sender, "[TLM] 改单项: /tlm config set <key> <value>（需权限 2）");
    }

    private static void get(ICommandSender sender, String[] args) {
        if (args.length < 3) {
            msg(sender, "用法: /tlm config get <key>（可用: " + MaidGlobalConfigSpec.keyList() + "）");
            return;
        }
        MaidGlobalConfigSpec.Entry e = MaidGlobalConfigSpec.byKey(args[2]);
        if (e == null) {
            msg(sender, "[TLM] 未知配置项: " + args[2] + "（可用: " + MaidGlobalConfigSpec.keyList() + "）");
            return;
        }
        var current = TouhouLittleMaid.currentValue(e.key());
        msg(sender, "[TLM] " + e.key() + " = " + (current.ok() ? current.value() : "?"));
        msg(sender, "      " + e.label() + " · " + e.category() + " · "
                + (e.clientSide() ? "客户端项" : "服务端项") + " · 取值 " + e.rangeText());
        msg(sender, "      " + e.comment());
    }

    private static void set(ICommandSender sender, String[] args) {
        if (!sender.canUseCommand(2, "tlm")) {
            msg(sender, "[TLM] 修改服务端配置需要权限等级 2（管理员）。"
                    + "客户端本地项（AutoFetchInfo）可在女仆主界面 → 全局配置 里直接改。");
            return;
        }
        if (args.length < 4) {
            msg(sender, "用法: /tlm config set <key> <value>（可用: "
                    + MaidGlobalConfigSpec.keyList() + "）");
            return;
        }
        String key = args[2];
        // 值里可能有空格（例如多条皮肤包直链），从第 4 个参数起整段拼回
        String raw = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
        MaidGlobalConfigSpec.Result result = TouhouLittleMaid.applyGlobalConfig(key, raw);
        if (result.ok()) {
            msg(sender, "[TLM] " + key + " = " + result.value() + "（已写入配置文件并生效）");
        } else {
            msg(sender, "[TLM] 修改失败: " + result.message());
        }
    }

    private static void reload(ICommandSender sender) {
        if (!sender.canUseCommand(2, "tlm")) {
            msg(sender, "[TLM] 重载配置需要权限等级 2（管理员）。");
            return;
        }
        if (TouhouLittleMaid.CONFIG == null) {
            msg(sender, "[TLM] 配置尚未初始化");
            return;
        }
        TouhouLittleMaid.reloadGlobalConfig();
        msg(sender, "[TLM] 已从磁盘重载 " + MaidGlobalConfigSpec.ENTRIES.size() + " 项");
    }

    private static void msg(ICommandSender sender, String text) {
        sender.sendMessage(new TextComponentString(text));
    }
}
