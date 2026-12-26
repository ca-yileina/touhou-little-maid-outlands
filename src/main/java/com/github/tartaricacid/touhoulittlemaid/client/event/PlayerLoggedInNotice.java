package com.github.tartaricacid.touhoulittlemaid.client.event;

import com.github.tartaricacid.touhoulittlemaid.compat.patchouli.PatchouliCompat;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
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

import java.util.List;

/**
 * <b>首次进入世界时提示安装 Patchouli</b> —— 对齐 26.1
 * {@code client/event/PlayerLoggedInNotice}。
 *
 * <p>仅在物理客户端生效：每次启动首次进入世界时检查一次，缺少 Patchouli 就
 * 在聊天栏发一条带下载链接的提示；已安装则只置位不打扰。使用客户端 tick
 * 而非 {@code PlayerLoggedInEvent}，兼容单人/多人且不依赖服务端事件总线。
 *
 * <p><b>r45</b>：同一次时机再补三行上手提示（{@code message.touhou_little_maid.quick_tip.*}）。
 * 32 格内已经有自己女仆的玩家不看——那说明早就上手了，每次启动再念一遍只会烦人。
 */
public final class PlayerLoggedInNotice {

    /** 上手提示的行数，与语言键 {@code quick_tip.1 .. quick_tip.N} 对应。 */
    static final int QUICK_TIP_LINES = 3;
    /** 这个范围内有自己的女仆就不发上手提示。 */
    private static final double OWNED_MAID_SCAN = 32.0D;

    private static boolean notFirst;

    /** 仅供测试/诊断：复位首次标记。 */
    public static void resetForTest() {
        notFirst = false;
    }

    /** 是否该给这位玩家发上手提示：身边没有自己的女仆才发。 */
    static boolean needsQuickTips(Minecraft mc) {
        EntityPlayer player = mc.player;
        if (player == null || mc.world == null) return false;
        List<EntityMaid> near = mc.world.getEntitiesWithinAABB(EntityMaid.class,
                player.getEntityBoundingBox().grow(OWNED_MAID_SCAN));
        for (EntityMaid maid : near) {
            if (maid.isEntityAlive() && maid.isOwnedBy(player)) return false;
        }
        return true;
    }

    /** 发送上手提示（假玩家/测试可直接调用）。 */
    public static void showQuickTips(EntityPlayer player) {
        if (player == null) return;
        for (int i = 1; i <= QUICK_TIP_LINES; i++) {
            player.sendMessage(new TextComponentTranslation("message.touhou_little_maid.quick_tip." + i));
        }
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || notFirst) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.player == null || mc.world == null) return;
        notFirst = true;
        if (!PatchouliCompat.isLoaded()) showMissingPatchouli(mc.player);
        // 上手提示排在 Patchouli 提示之后；身边已有自己的女仆则不打扰
        if (needsQuickTips(mc)) showQuickTips(mc.player);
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
