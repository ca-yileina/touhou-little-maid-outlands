package com.github.tartaricacid.touhoulittlemaid.entity;

import com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidTaskIds;
import com.github.tartaricacid.touhoulittlemaid.playbook.ProfileData26;
import com.github.tartaricacid.touhoulittlemaid.playbook.TaskData26;
import net.minecraft.nbt.NBTTagCompound;

import java.util.Arrays;
import java.util.Objects;

/**
 * <b>把 v11 的 {@code NbtCodec} 从「形状描述」接到真实的 {@code NBTTagCompound}。</b>
 *
 * <p>26.1 用 {@code Codec} + {@code DataAttachment} + {@code StreamCodec} 承载实体数据；
 * 1.12.2 只有 {@code NBTTagCompound}。这里有两点与上游刻意不同：
 * <ul>
 *   <li>所有字段塞进一个独立子标签 {@value #TAG}，避免与 {@code EntityTameable}
 *       自身的 NBT 键（OwnerUUID、Sitting 等）冲突；</li>
 *   <li>自带 {@code schema} 版本号：1.12.2 没有 DataVersion / DFU，
 *       未知或缺失版本一律回落到 26.1 的默认值（与 {@code NbtCodec.migrate} 同策略）。</li>
 * </ul>
 *
 * <p>字段与 {@code NbtCodec.fieldMapping()} 一一对应：task_id / schedule /
 * restrict_center(int[3]) / restrict_radius，另加 model_id / sound_pack_id /
 * favorability / working。本类只依赖 {@code NBTTagCompound}，不依赖 {@code World}
 * 或实体实例，因此可在运行时直接做 round-trip 自检。
 */
public final class MaidNbt {

    /** 挂在实体 NBT 上的独立子标签名。 */
    public static final String TAG = "TLMData";

    /** 模拟 1.13+ DataVersion；字段形状变更时递增并补迁移分支。 */
    public static final int SCHEMA_VERSION = 1;

    /** 女仆可持久化数据的纯数据快照（record，现代 Java）。 */
    public record MaidData(
            String taskId,
            String schedule,
            String modelId,
            String soundPackId,
            int favorability,
            int experience,
            int restrictRadius,
            int[] restrictCenter,
            boolean working,
            boolean homeMode,
            boolean pickup,
            boolean rideable) {

        public MaidData {
            taskId = (taskId == null || taskId.isBlank()) ? MaidTaskIds.DEFAULT_TASK_ID : taskId;
            schedule = (schedule == null || schedule.isBlank())
                    ? MaidSchedule26.ALL.serializedName() : schedule;
            modelId = (modelId == null || modelId.isBlank())
                    ? ProfileData26.DEFAULT_MODEL_ID : modelId;
            soundPackId = (soundPackId == null || soundPackId.isBlank())
                    ? ProfileData26.DEFAULT_SOUND_PACK_ID : soundPackId;
            favorability = Math.max(0, favorability);
            restrictRadius = Math.max(0, restrictRadius);
            restrictCenter = (restrictCenter != null && restrictCenter.length == 3)
                    ? restrictCenter.clone() : new int[]{0, 0, 0};
        }

        public static MaidData defaults() {
            return new MaidData(
                    MaidTaskIds.DEFAULT_TASK_ID,
                    MaidSchedule26.ALL.serializedName(),
                    ProfileData26.DEFAULT_MODEL_ID,
                    ProfileData26.DEFAULT_SOUND_PACK_ID,
                    0,
                    0,
                    TaskData26.DEFAULT_RESTRICT_RADIUS,
                    new int[]{0, 0, 0},
                    false,  // working
                    false,  // homeMode：上游 26.1 默认关
                    true,   // pickup：build222 对齐 26.1 默认开
                    true);  // rideable：build222 对齐 26.1 默认开
        }

        @Override public int[] restrictCenter() { return restrictCenter.clone(); }

        /** record 默认对数组按引用比较，这里改成按内容，保证 NBT round-trip 可比。 */
        @Override public boolean equals(Object o) {
            return o instanceof MaidData d
                    && favorability == d.favorability
                    && experience == d.experience
                    && restrictRadius == d.restrictRadius
                    && working == d.working
                    && homeMode == d.homeMode
                    && pickup == d.pickup
                    && rideable == d.rideable
                    && taskId.equals(d.taskId)
                    && schedule.equals(d.schedule)
                    && modelId.equals(d.modelId)
                    && soundPackId.equals(d.soundPackId)
                    && Arrays.equals(restrictCenter, d.restrictCenter);
        }

        @Override public int hashCode() {
            return Objects.hash(taskId, schedule, modelId, soundPackId,
                    favorability, experience, restrictRadius, working,
                    homeMode, pickup, rideable) * 31
                    + Arrays.hashCode(restrictCenter);
        }
    }

    private MaidNbt() {}

    /** 写入 {@code NBTTagCompound}；这是 1.12.2 的真实 NBT API。 */
    public static NBTTagCompound write(MaidData data) {
        var tag = new NBTTagCompound();
        tag.setInteger("schema", SCHEMA_VERSION);
        tag.setString("task_id", data.taskId());
        tag.setString("schedule", data.schedule());
        tag.setString("model_id", data.modelId());
        tag.setString("sound_pack_id", data.soundPackId());
        tag.setInteger("favorability", data.favorability());
        tag.setInteger("experience", data.experience());
        tag.setInteger("restrict_radius", data.restrictRadius());
        tag.setIntArray("restrict_center", data.restrictCenter());
        tag.setBoolean("working", data.working());
        tag.setBoolean("home_mode", data.homeMode());
        tag.setBoolean("pickup", data.pickup());
        tag.setBoolean("rideable", data.rideable());
        return tag;
    }

    /**
     * 读取；缺 schema / 未来版本 / 脏数据一律回落默认值，
     * 等价于 DFU 的「未知版本按默认处理」，保证换版本后不会读到半截数据。
     */
    public static MaidData read(NBTTagCompound tag) {
        if (tag == null || !tag.hasKey("schema") || tag.getInteger("schema") != SCHEMA_VERSION)
            return MaidData.defaults();
        return new MaidData(
                str(tag, "task_id", MaidTaskIds.DEFAULT_TASK_ID),
                str(tag, "schedule", MaidSchedule26.ALL.serializedName()),
                str(tag, "model_id", ProfileData26.DEFAULT_MODEL_ID),
                str(tag, "sound_pack_id", ProfileData26.DEFAULT_SOUND_PACK_ID),
                tag.hasKey("favorability") ? Math.max(0, tag.getInteger("favorability")) : 0,
                tag.hasKey("experience") ? Math.max(0, tag.getInteger("experience")) : 0,
                tag.hasKey("restrict_radius")
                        ? Math.max(0, tag.getInteger("restrict_radius"))
                        : TaskData26.DEFAULT_RESTRICT_RADIUS,
                ints(tag, "restrict_center", new int[]{0, 0, 0}),
                tag.hasKey("working") && tag.getBoolean("working"),
                // 三个开关是 SCHEMA_VERSION 1 之后补的字段，不递增 schema 版本，
                // 以免旧存档被判为「未来版本」而整体回落默认值。
                // build222 对齐上游 26.1 ConfigData.DEFAULT_BOOLEAN_VALUE：
                // home_mode 缺键回落 false（上游默认关）；pickup/rideable 缺键回落 true
                // （上游默认开，自动捡物/可骑乘是核心玩法）。老档若已显式存过这几个键，
                // 仍按玩家原值读取，不被默认值覆盖。
                tag.hasKey("home_mode") && tag.getBoolean("home_mode"),
                !tag.hasKey("pickup") || tag.getBoolean("pickup"),
                !tag.hasKey("rideable") || tag.getBoolean("rideable"));
    }

    /** 挂到实体 NBT 根标签上。 */
    public static void attach(NBTTagCompound entityTag, MaidData data) {
        entityTag.setTag(TAG, write(data));
    }

    /** 从实体 NBT 根标签取出；没有子标签时返回默认值。 */
    public static MaidData extract(NBTTagCompound entityTag) {
        if (entityTag == null || !entityTag.hasKey(TAG)) return MaidData.defaults();
        return read(entityTag.getCompoundTag(TAG));
    }

    /**
     * 带旧皮肤迁移的读取（旧皮肤问题根治）。
     *
     * <p>1.12.2 老存档没有 {@value #TAG} 子标签，皮肤 id 曾经写在实体 NBT 根级
     * （{@code ModelId} / {@code SkinId} / {@code model} 等）。若直接走 {@link #extract}
     * 会整体回落默认值，玩家的旧皮肤丢失。这里在缺子标签（或子标签里没有有效
     * model_id）时，扫描根级旧键并归一，最大程度保住旧皮肤。
     */
    public static MaidData extractMigrated(NBTTagCompound entityTag) {
        MaidData base = extract(entityTag);
        if (entityTag == null) return base;

        // 新格式里已有非空、非默认占位的 model_id 时不迁移（尊重玩家当前选择）。
        // 注意 MaidData 构造器会把空串归一成默认 id，所以这里直接看原始子标签。
        boolean hasNewModel = false;
        if (entityTag.hasKey(TAG)) {
            NBTTagCompound sub = entityTag.getCompoundTag(TAG);
            hasNewModel = sub.hasKey("model_id")
                    && !sub.getString("model_id").isBlank();
        }

        String legacy = null;
        if (!hasNewModel) {
            for (String key : com.github.tartaricacid.touhoulittlemaid.skin.LegacySkinId.LEGACY_NBT_KEYS) {
                if (entityTag.hasKey(key, 8)) { // 8 = TAG_STRING（1.12.2 NBT 类型码）
                    String v = entityTag.getString(key);
                    if (v != null && !v.isBlank()) { legacy = v; break; }
                }
            }
        }
        if (legacy == null) return base;

        String normalized = com.github.tartaricacid.touhoulittlemaid.skin.LegacySkinId.normalize(legacy);
        if (normalized == null || normalized.equals(base.modelId())) return base;

        return new MaidData(
                base.taskId(), base.schedule(), normalized, base.soundPackId(),
                base.favorability(), base.experience(), base.restrictRadius(),
                base.restrictCenter(), base.working(), base.homeMode(),
                base.pickup(), base.rideable());
    }

    private static String str(NBTTagCompound tag, String key, String fallback) {
        String v = tag.hasKey(key) ? tag.getString(key) : "";
        return (v == null || v.isBlank()) ? fallback : v;
    }

    private static int[] ints(NBTTagCompound tag, String key, int[] fallback) {
        if (!tag.hasKey(key)) return fallback;
        int[] v = tag.getIntArray(key);
        return (v != null && v.length == 3) ? v : fallback;
    }
}
