package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.registry.MaidItems;
import com.github.tartaricacid.touhoulittlemaid.registry.MaidRegistries;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.item.Item;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.ModelRegistryEvent;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;

/**
 * <b>物品模型注册</b> —— 只有真实进游戏才会暴露的缺口。
 *
 * <p>1.12.2 的 {@code ModelLoader.onRegisterItems}（反编译 Outlands 的
 * {@code ModelLoader} 确认）只遍历 {@code customMeshDefinitions} 与
 * {@code customModels} 两张表，也就是只有显式调用过
 * {@code setCustomModelResourceLocation} / {@code setCustomMeshDefinition}
 * 的物品才有 inventory 模型映射。<b>它不会按 registry name 自动兜底。</b>
 *
 * <p>本项目此前把 {@code models/item/*.json} 和贴图都放齐了，却从未注册映射，
 * 结果 66 个物品在创造物品栏、快捷栏、手持时全部渲染成紫黑棋盘（missing model）。
 * 因为模型文件本身存在、加载无异常，编译、资源校验、服务端启动、主菜单都测不出来 ——
 * 实测真实客户端打开创造物品栏才定位到。
 *
 * <p>这里在 {@link ModelRegistryEvent} 里按注册清单逐项注册：
 * {@code new ModelResourceLocation(item.getRegistryName(), "inventory")}，
 * 对应 {@code assets/<modid>/models/item/<name>.json}。方块本体走
 * {@code blockstates/*.json}，由 ModelLoader 自动处理，不在此注册。
 */
@Mod.EventBusSubscriber(modid = TouhouLittleMaid.MOD_ID, value = Side.CLIENT)
public final class ItemModelRegistrar {

    private ItemModelRegistrar() {}

    @SubscribeEvent
    public static void onModelRegistry(ModelRegistryEvent event) {
        int registered = 0;
        int skipped = 0;
        for (MaidRegistries.Entry<Item> entry : MaidItems.entries()) {
            Item item = entry.value();
            ResourceLocation name = item == null ? null : item.getRegistryName();
            if (name == null) {
                skipped++;
                continue;
            }
            ModelLoader.setCustomModelResourceLocation(
                    item, 0, new ModelResourceLocation(name.toString(), "inventory"));
            registered++;
        }
        // r36：御币手持 3D 模型变体（GUI 仍用 2D 图标，由 GoheiInHandModels 按视角分派）
        GoheiInHandModels.registerVariants();
        TouhouLittleMaid.LOGGER.info(
                "[TLM/client] inventory 模型注册完成: {} 个物品, 跳过 {} 个(无 registry name)",
                registered, skipped);
    }
}
