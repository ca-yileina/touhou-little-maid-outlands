package com.github.tartaricacid.touhoulittlemaid.command;

import com.github.tartaricacid.touhoulittlemaid.item.MaidStore;
import com.github.tartaricacid.touhoulittlemaid.registry.MaidItems;
import com.github.tartaricacid.touhoulittlemaid.world.backups.MaidBackupStore;
import com.github.tartaricacid.touhoulittlemaid.world.backups.MaidBackupsManager;
import com.mojang.authlib.GameProfile;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.Style;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.util.text.event.ClickEvent;
import net.minecraft.util.text.event.HoverEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import java.util.concurrent.CompletionException;

/**
 * r61 {@code /tlm backup get} 的只读浏览与照片导出入口。
 *
 * <p>自动备份和磁盘格式由 {@link MaidBackupsManager} / {@link MaidBackupStore} 负责；
 * 这里只解析参数、检查权限，并把异步结果投递回服务端线程。第三级不会直接生成实体，
 * 而是生成普通照片，右键时仍走现有 {@code ItemPhoto -> MaidStore.spawn} 的主人校验。
 */
public final class CommandMaidBackup {

    private static final Logger LOG = LogManager.getLogger("TLM/maid-backups");
    private static final DateTimeFormatter DISPLAY_TIME = DateTimeFormatter
            .ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    private CommandMaidBackup() {}

    public static boolean owns(String sub) {
        return "backup".equalsIgnoreCase(sub);
    }

    public static void handle(MinecraftServer server, ICommandSender sender, String[] args) {
        if (args.length < 2 || !"get".equalsIgnoreCase(args[1])) {
            msg(sender, "command.touhou_little_maid.backup.usage");
            return;
        }
        if (args.length < 3 || args.length > 5) {
            msg(sender, "command.touhou_little_maid.backup.usage");
            return;
        }

        UUID ownerId = resolveOwner(server, sender, args[2]);
        if (ownerId == null) {
            msg(sender, "message.touhou_little_maid.maid_backup.owner_unknown", args[2]);
            return;
        }
        boolean self = sender instanceof EntityPlayer player
                && ownerId.equals(player.getUniqueID());
        if (!self && !sender.canUseCommand(2, "tlm")) {
            msg(sender, "message.touhou_little_maid.maid_backup.other_no_permission");
            return;
        }

        if (args.length == 3) {
            listMaids(server, sender, ownerId, args[2]);
            return;
        }
        UUID maidId = parseUuid(args[3]);
        if (maidId == null) {
            msg(sender, "message.touhou_little_maid.maid_backup.invalid_maid_uuid", args[3]);
            return;
        }
        if (args.length == 4) {
            listBackups(server, sender, ownerId, maidId, args[2]);
            return;
        }
        if (!sender.canUseCommand(2, "tlm")) {
            msg(sender, "message.touhou_little_maid.maid_backup.export_requires_op");
            return;
        }
        if (!(sender instanceof EntityPlayerMP player)) {
            msg(sender, "message.touhou_little_maid.maid_backup.player_only");
            return;
        }
        exportPhoto(server, player, ownerId, maidId, args[4], args[2]);
    }

    private static void listMaids(MinecraftServer server, ICommandSender sender,
                                  UUID ownerId, String ownerText) {
        MaidBackupsManager.listMaids(server, ownerId).whenComplete((maids, error) ->
                server.addScheduledTask(() -> {
                    if (error != null) {
                        reportFailure(sender, ownerId, error);
                        return;
                    }
                    if (maids == null || maids.isEmpty()) {
                        msg(sender, "message.touhou_little_maid.maid_backup.player.no_data", ownerText);
                        return;
                    }
                    msg(sender, "message.touhou_little_maid.maid_backup.player.separator", ownerText);
                    for (MaidBackupStore.MaidSummary maid : maids) {
                        String command = "/tlm backup get " + ownerId + " " + maid.maidId();
                        msg(sender, suggestion("message.touhou_little_maid.maid_backup.maid.line", command,
                                maid.name(), formatTime(maid.lastCapturedAt()), maid.dimension(),
                                maid.x(), maid.y(), maid.z(), maid.backupCount()));
                    }
                }));
    }

    private static void listBackups(MinecraftServer server, ICommandSender sender,
                                    UUID ownerId, UUID maidId, String ownerText) {
        MaidBackupsManager.listBackups(server, ownerId, maidId).whenComplete((backups, error) ->
                server.addScheduledTask(() -> {
                    if (error != null) {
                        reportFailure(sender, ownerId, error);
                        return;
                    }
                    if (backups == null || backups.isEmpty()) {
                        msg(sender, "message.touhou_little_maid.maid_backup.maid.no_backups", maidId);
                        return;
                    }
                    msg(sender, "message.touhou_little_maid.maid_backup.maid.separator", ownerText);
                    for (MaidBackupStore.BackupInfo backup : backups) {
                        String command = "/tlm backup get " + ownerId + " " + maidId + " "
                                + backup.fileName();
                        msg(sender, suggestion("message.touhou_little_maid.maid_backup.file.line", command,
                                backup.fileName(), formatTime(backup.capturedAt())));
                    }
                }));
    }

    private static void exportPhoto(MinecraftServer server, EntityPlayerMP player, UUID ownerId,
                                    UUID maidId, String fileName, String ownerText) {
        MaidBackupsManager.readSnapshot(server, ownerId, maidId, fileName).whenComplete((snapshot, error) ->
                server.addScheduledTask(() -> {
                    if (error != null) {
                        Throwable cause = unwrap(error);
                        if (cause instanceof IOException
                                && cause.getMessage() != null
                                && cause.getMessage().contains("not found")) {
                            msg(player, "message.touhou_little_maid.maid_backup.file.not_found", fileName);
                        } else {
                            msg(player, "message.touhou_little_maid.maid_backup.file.invalid", fileName);
                        }
                        LOG.warn("[TLM/backup] 导出 {} / {} / {} 失败: {}",
                                ownerId, maidId, fileName, cause.getMessage());
                        return;
                    }
                    ItemStack photo = MaidStore.createFromBackupSnapshot(
                            MaidItems.PHOTO, snapshot.entityCopy(), snapshot.maidName());
                    if (!player.inventory.addItemStackToInventory(photo)) {
                        msg(player, "message.touhou_little_maid.maid_backup.inventory_full");
                        return;
                    }
                    msg(player, "message.touhou_little_maid.maid_backup.file.exported",
                            snapshot.maidName(), formatTime(snapshot.capturedAt()));
                }));
    }

    private static ITextComponent suggestion(String translation, String command, Object... args) {
        TextComponentTranslation component = new TextComponentTranslation(translation, args);
        component.setStyle(new Style()
                .setColor(TextFormatting.AQUA)
                .setClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command))
                .setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                        new TextComponentTranslation(
                                "message.touhou_little_maid.maid_backup.click", command))));
        return component;
    }

    private static UUID resolveOwner(MinecraftServer server, ICommandSender sender, String raw) {
        if ("@s".equalsIgnoreCase(raw)) {
            return sender instanceof EntityPlayer player ? player.getUniqueID() : null;
        }
        UUID literal = parseUuid(raw);
        if (literal != null) return literal;
        if (server.getPlayerList() != null) {
            EntityPlayerMP online = server.getPlayerList().getPlayerByUsername(raw);
            if (online != null) return online.getUniqueID();
        }
        if (server.getPlayerProfileCache() != null) {
            GameProfile profile = server.getPlayerProfileCache().getGameProfileForUsername(raw);
            if (profile != null && profile.getId() != null) return profile.getId();
        }
        return null;
    }

    private static UUID parseUuid(String raw) {
        if (raw == null) return null;
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static void reportFailure(ICommandSender sender, UUID ownerId, Throwable error) {
        Throwable cause = unwrap(error);
        LOG.warn("[TLM/backup] 查询 {} 的女仆备份失败: {}", ownerId, cause.getMessage());
        msg(sender, "message.touhou_little_maid.maid_backup.read_failed");
    }

    private static Throwable unwrap(Throwable error) {
        if (error instanceof CompletionException && error.getCause() != null) {
            return error.getCause();
        }
        return error == null ? new IOException("unknown") : error;
    }

    private static String formatTime(long epochMillis) {
        return DISPLAY_TIME.format(Instant.ofEpochMilli(epochMillis));
    }

    private static void msg(ICommandSender sender, String key, Object... args) {
        sender.sendMessage(new TextComponentTranslation(key, args));
    }

    private static void msg(ICommandSender sender, ITextComponent component) {
        sender.sendMessage(component);
    }
}
