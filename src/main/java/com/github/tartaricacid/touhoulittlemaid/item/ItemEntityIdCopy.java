package com.github.tartaricacid.touhoulittlemaid.item;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.util.text.TextComponentString;

/**
 * <b>实体 ID 复制器</b> —— 对应 26.1 {@code entity_id_copy}。
 *
 * <p>上游把 {@code entity.getType()} 的注册名写进剪贴板，方便贴到命令里。
 * 1.12.2 的剪贴板接口 {@code GuiScreen#setClipboardString} 在客户端类里，
 * 物品的结算却在服务端（{@code processInteract} 只在服务端跑），
 * 直接调会 {@code NoClassDefFoundError}。
 *
 * <p>因此这里把「实体 id / UUID / 类型」打到玩家聊天栏，玩家自己复制。
 * 少一步自动化，但不引入客户端依赖，也不会在专用服务端炸掉。
 */
public final class ItemEntityIdCopy extends Item {

    public ItemEntityIdCopy() {
        this.setMaxStackSize(1);
        this.setMaxDamage(1);
    }

    /** 输出实体标识；返回 false 表示这条信息不值得消耗物品。 */
    public boolean copyInfo(Entity entity, EntityPlayer player) {
        if (entity.world.isRemote) return false;
        String type = net.minecraft.entity.EntityList.getEntityString(entity);
        player.sendStatusMessage(new TextComponentString(
                "id=" + entity.getEntityId() + "  uuid=" + entity.getUniqueID() + "  type=" + type), false);
        return true;
    }
}
