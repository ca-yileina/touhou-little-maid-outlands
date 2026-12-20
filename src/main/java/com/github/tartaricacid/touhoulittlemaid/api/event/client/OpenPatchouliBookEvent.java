package com.github.tartaricacid.touhoulittlemaid.api.event.client;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidTaskIds;
import net.minecraftforge.fml.common.eventhandler.Cancelable;
import net.minecraftforge.fml.common.eventhandler.Event;

/**
 * <b>打开帕秋莉手册事件</b> —— 对齐 26.1
 * {@code api/event/client/OpenPatchouliBookEvent}。
 *
 * <p>点击女仆主界面的「任务手册」按钮时在客户端事件总线发布：
 * 默认行为是打开《记忆中的幻想乡》手册；附属可监听并 {@code cancel}，
 * 改为打开手册中与当前女仆任务对应的任意页面。
 */
@Cancelable
public class OpenPatchouliBookEvent extends Event {

    private final EntityMaid maid;
    private final String taskId;

    public OpenPatchouliBookEvent(EntityMaid maid, String taskId) {
        this.maid = maid;
        this.taskId = taskId == null ? MaidTaskIds.DEFAULT_TASK_ID : taskId;
    }

    public EntityMaid getMaid() {
        return this.maid;
    }

    /** 当前女仆任务 id（1.12.2 的任务蓝本键，如 {@code farm} / {@code attack}）。 */
    public String getTaskId() {
        return this.taskId;
    }

    /** 当前任务的蓝本；第三方任务（不在 21 个内置蓝本中）返回 {@code null}。 */
    public MaidTaskIds.Spec getTask() {
        return MaidTaskIds.BY_ID.get(this.taskId);
    }
}
