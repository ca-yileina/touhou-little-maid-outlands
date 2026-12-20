package com.github.tartaricacid.touhoulittlemaid.client.event;

import com.github.tartaricacid.touhoulittlemaid.compat.patchouli.PatchouliCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.text.event.ClickEvent;
import net.minecraft.util.text.event.HoverEvent;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/**
 * <b>首次进入世界时提示安装 Patchouli</b> —— 对齐 26.1
 * {@code client/event/PlayerLoggedInNotice}。
 *
 * <p>仅在物理客户端生效：每次启动首次进入世界时检查一次，缺少 Patchouli 就
 * 在聊天栏发一条带下载链接的提示；已安装则只置位不打扰。使用客户端 tick
 * 而非 {@code PlayerLoggedInEvent}，兼容单人/多人且不依赖服务端事件总线。
 */
public final class PlayerLoggedInNotice {

    private static boolean notFirst;

    /** 仅供测试/诊断：复位首次标记。 */
    public static void resetForTest() {
        notFirst = false;
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || notFirst) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.player == null || mc.world == null) return;
        notFirst = true;
        if (PatchouliCompat.isLoaded()) return;
        showMissingPatchouli(mc.player);
    }

    /** 构造并发送缺失 Patchouli 的聊天提示（假玩家/测试可直接调用）。 */
    public static void showMissingPatchouli(EntityPlayer player) {
        if (player == null) return;
        String url = I18n.format("message.touhou_little_maid.missing_patchouli.url");
        TextComponentTranslation title = new TextComponentTranslation(
                "message.touhou_little_maid.missing_patchouli.title");
        title.getStyle().setColor(TextFormatting.GREEN).setBold(true);

        TextComponentTranslation click = new TextComponentTranslation(
                "message.touhou_little_maid.missing_patchouli.click_here");
        click.getStyle().setColor(TextFormatting.GOLD).setUnderlined(true)
                .setClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, url))
                .setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                        new TextComponentString(url)));

        ITextComponent message = title
                .appendSibling(new TextComponentString(" "))
                .appendSibling(click);
        player.sendMessage(message);
    }
}
