package com.github.tartaricacid.touhoulittlemaid.playbook;

import java.util.Objects;

/**
 * 对齐 26.1 {@code entity/data/TaskData} 的任务数据。
 *
 * <p>26.1 是 {@code record TaskData(String taskId, MaidSchedule schedule,
 * BlockPos restrictCenter, int restrictRadius)}，用 DataAttachment + Codec 序列化；
 * 1.12.2 没有 DataAttachment/Codec，这里保留完全相同的字段与默认值语义，
 * 落地时写进 {@code NBTTagCompound}。{@code BlockPos} 用纯 Java 的三元组替代，
 * 保证这一层零 MC 依赖、可脱离游戏单测。
 */
public record TaskData26(
        String taskId,
        MaidSchedule26 schedule,
        BlockPos26 restrictCenter,
        int restrictRadius) {

    /** 26.1 {@code MaidConfig.MaidNonHomeRange} 的默认值，实测为 8。 */
    public static final int DEFAULT_RESTRICT_RADIUS = 8;

    public record BlockPos26(int x, int y, int z) {
        public static final BlockPos26 ZERO = new BlockPos26(0, 0, 0);
    }

    public TaskData26 {
        Objects.requireNonNull(restrictCenter, "restrictCenter");
        // 与 26.1 构造器一致：null 回落默认，半径为负夹到 0
        taskId = (taskId == null || taskId.isBlank())
                ? MaidTaskIds.DEFAULT_TASK_ID : taskId;
        schedule = schedule == null ? MaidSchedule26.ALL : schedule;
        restrictRadius = Math.max(0, restrictRadius);
    }

    public TaskData26() {
        this(MaidTaskIds.DEFAULT_TASK_ID, MaidSchedule26.ALL,
                BlockPos26.ZERO, DEFAULT_RESTRICT_RADIUS);
    }

    public TaskData26 withTaskId(String id) {
        return new TaskData26(id, schedule, restrictCenter, restrictRadius);
    }

    public TaskData26 withSchedule(MaidSchedule26 s) {
        return new TaskData26(taskId, s, restrictCenter, restrictRadius);
    }

    public TaskData26 withRestrictCenter(BlockPos26 pos) {
        return new TaskData26(taskId, schedule, pos, restrictRadius);
    }

    public TaskData26 withRestrictRadius(int radius) {
        return new TaskData26(taskId, schedule, restrictCenter, radius);
    }

    /** 是否为 26.1 内置任务；扩展任务由 ILittleMaid.addMaidTask 注册，可不在表内。 */
    public boolean isBuiltinTask() {
        return MaidTaskIds.BY_ID.containsKey(taskId);
    }

    /** 对齐 26.1 {@code IMaidTask.getName()} 的 {@code task.<namespace>.<path>} 命名。 */
    public String translationKey() {
        int colon = taskId.indexOf(':');
        String ns = colon < 0 ? "touhou_little_maid" : taskId.substring(0, colon);
        String path = colon < 0 ? taskId : taskId.substring(colon + 1);
        return "task." + ns + "." + path;
    }
}
