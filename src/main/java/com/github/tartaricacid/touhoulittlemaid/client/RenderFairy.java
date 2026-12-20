package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityFairy;
import com.github.tartaricacid.touhoulittlemaid.registry.MaidItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.entity.RenderSnowball;

/**
 * <b>妖精的精灵兜底渲染</b>（v126 引入，build 153 起仅作兜底）。
 *
 * <p>用 {@code fairy_spawn_egg} 物品图标做精灵，和 {@link RenderPowerPoint}
 * 同一套设施。**正常路径已不再是它**：build 153 起由 {@link GeoRenderFairy}
 * 渲染上游 bedrock 骨骼模型；本类只在「几何解析失败 / 骨骼渲染抛异常」时
 * 被 {@link GeoRenderFairy} 调用，保证最坏情况下玩家仍能看到一个可攻击、
 * 可掉 P 点的实体，而不是空气或崩溃。
 */
public class RenderFairy extends RenderSnowball<EntityFairy> {

    public RenderFairy(RenderManager renderManager) {
        super(renderManager, MaidItems.FAIRY_SPAWN_EGG, Minecraft.getMinecraft().getRenderItem());
    }
}
