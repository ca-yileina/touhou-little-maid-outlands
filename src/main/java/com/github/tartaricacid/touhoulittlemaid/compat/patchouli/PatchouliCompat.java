package com.github.tartaricacid.touhoulittlemaid.compat.patchouli;

import com.github.tartaricacid.touhoulittlemaid.api.event.client.OpenPatchouliBookEvent;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Loader;

/**
 * <b>Patchouli 手册联动入口</b> —— 对齐 26.1 {@code compat/patchouli/PatchouliCompat}。
 *
 * <p>零硬依赖：Patchouli 未安装时由 UI 层显示下载提示页，本类只负责在已安装时
 * 发布 {@link OpenPatchouliBookEvent} 并调用默认打开逻辑（允许附属取消事件后
 * 自行打开指定页面）。
 */
public final class PatchouliCompat {

    public static final String MOD_ID = "patchouli";

    private PatchouliCompat() {}

    public static boolean isLoaded() {
        return Loader.isModLoaded(MOD_ID);
    }

    /** 女仆主界面「任务手册」按钮入口（客户端调用）。 */
    public static boolean openTaskBook(EntityMaid maid, String taskId) {
        if (!isLoaded()) return false;
        OpenPatchouliBookEvent event = new OpenPatchouliBookEvent(maid, taskId);
        MinecraftForge.EVENT_BUS.post(event);
        if (event.isCanceled()) return true;
        return OpenDefaultBook.open(event.getTaskId());
    }
}
