package com.github.tartaricacid.touhoulittlemaid.bridge;

import com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidTaskIds;
import com.github.tartaricacid.touhoulittlemaid.playbook.ProfileData26;
import com.github.tartaricacid.touhoulittlemaid.playbook.TaskData26;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * <b>Codec / DataComponent / DataAttachment → NBTTagCompound 降级器。</b>
 *
 * <p>26.1 的实体数据长这样（真实源码 {@code entity/data/TaskData.java}）：
 * <pre>{@code
 * record TaskData(String taskId, MaidSchedule schedule, BlockPos restrictCenter, int restrictRadius)
 * MapCodec<TaskData> CODEC = RecordCodecBuilder.mapCodec(...)
 * StreamCodec<RegistryFriendlyByteBuf, TaskData> STREAM_CODEC = StreamCodec.composite(...)
 * AttachmentType<TaskData> TYPE = AttachmentType.builder(TaskData::new).serialize(CODEC).sync(STREAM_CODEC)...
 * }</pre>
 * 1.12.2 里 {@code Codec}、{@code StreamCodec}、{@code AttachmentType}、
 * {@code RegistryFriendlyByteBuf} 全都不存在，只能用
 * {@code NBTTagCompound} + {@code Capability} 手写读写与同步。
 *
 * <p>另一个扁平化差异：1.13 起 MC 用 <b>DataVersion + DFU</b> 自动升级旧存档，
 * 1.12.2 没有这套机制。因此这里<b>自带 schema 版本号</b>：读档时遇到缺失或
 * 未知版本一律回落到 26.1 的默认构造值，等价于 DFU 的「未知版本按默认处理」，
 * 为后续各版本迁移留出 {@link #migrate} 入口。
 *
 * <p>本类是纯 Java、零 MC 依赖的 NBT 形状描述：真正接引擎时，把每个
 * {@link Nbt} 节点换成对应的 {@code NBTTagCompound#setString/setLong/setIntArray}
 * 调用即可，字段表一行不用改。
 */
public final class NbtCodec {

    /** 模拟 1.13+ 的 DataVersion；改动字段形状时递增并补迁移分支。 */
    public static final int SCHEMA_VERSION = 1;

    /** NBT 节点的最小类型集，sealed + 模式匹配是 现代 Java 的原生写法。 */
    public sealed interface Nbt permits Nbt.Str, Nbt.Int64, Nbt.Bool, Nbt.IntArr, Nbt.Compound {
        record Str(String value) implements Nbt {}
        record Int64(long value) implements Nbt {}
        record Bool(boolean value) implements Nbt {}
        /** 对应 1.12.2 的 {@code NBTTagIntArray}，用来存 BlockPos 三元组。 */
        record IntArr(int[] value) implements Nbt {
            public IntArr { value = value.clone(); }
            @Override public int[] value() { return value.clone(); }
            @Override public boolean equals(Object o) {
                return o instanceof IntArr other && Arrays.equals(value, other.value);
            }
            @Override public int hashCode() { return Arrays.hashCode(value); }
        }
        record Compound(Map<String, Nbt> value) implements Nbt {
            public Compound {
                value = Collections.unmodifiableMap(new LinkedHashMap<>(value));
            }
        }
    }

    private NbtCodec() {}

    // ------------------------------------------------------------------
    // TaskData26：对齐 26.1 TaskData 的 4 个字段
    // ------------------------------------------------------------------

    public static Nbt.Compound writeTask(TaskData26 data) {
        Objects.requireNonNull(data, "data");
        var pos = data.restrictCenter();
        var m = new LinkedHashMap<String, Nbt>();
        m.put("schema", new Nbt.Int64(SCHEMA_VERSION));
        m.put("task_id", new Nbt.Str(data.taskId()));
        m.put("schedule", new Nbt.Str(data.schedule().serializedName()));
        m.put("restrict_center", new Nbt.IntArr(new int[]{pos.x(), pos.y(), pos.z()}));
        m.put("restrict_radius", new Nbt.Int64(data.restrictRadius()));
        return new Nbt.Compound(m);
    }

    public static TaskData26 readTask(Nbt.Compound tag) {
        Objects.requireNonNull(tag, "tag");
        if (!schemaMatches(tag)) return migrate(tag);
        String taskId = str(tag, "task_id", MaidTaskIds.DEFAULT_TASK_ID);
        MaidSchedule26 schedule = scheduleOf(str(tag, "schedule", "all"));
        var pos = readPos(ints(tag, "restrict_center", new int[]{0, 0, 0}));
        int radius = (int) Math.max(0, integer(tag, "restrict_radius", TaskData26.DEFAULT_RESTRICT_RADIUS));
        return new TaskData26(taskId, schedule, pos, radius);
    }

    // ------------------------------------------------------------------
    // ProfileData26：对齐 26.1 ProfileData 的 2 个字段
    // ------------------------------------------------------------------

    public static Nbt.Compound writeProfile(ProfileData26 data) {
        Objects.requireNonNull(data, "data");
        var m = new LinkedHashMap<String, Nbt>();
        m.put("schema", new Nbt.Int64(SCHEMA_VERSION));
        m.put("model_id", new Nbt.Str(data.modelId()));
        m.put("sound_pack_id", new Nbt.Str(data.soundPackId()));
        return new Nbt.Compound(m);
    }

    public static ProfileData26 readProfile(Nbt.Compound tag) {
        Objects.requireNonNull(tag, "tag");
        if (!schemaMatches(tag)) return ProfileData26.defaults();
        return new ProfileData26(
                str(tag, "model_id", ProfileData26.DEFAULT_MODEL_ID),
                str(tag, "sound_pack_id", ProfileData26.DEFAULT_SOUND_PACK_ID));
    }

    /**
     * 1.12.2 没有 DFU，这里就是迁移入口：未知/旧版本一律按 26.1 默认值重建，
     * 保证换版本后不会读到半截数据。后续新增 schema 版本时在此补分支。
     */
    public static TaskData26 migrate(Nbt.Compound tag) {
        long version = integer(tag, "schema", 0);
        if (version == 0) return new TaskData26();      // 无版本号的旧档
        return new TaskData26();                          // 未来版本回落
    }

    public static boolean schemaMatches(Nbt.Compound tag) {
        return integer(tag, "schema", -1) == SCHEMA_VERSION;
    }

    /** 供日志/单测使用的字段快照，形状与 {@code NBTTagCompound#toString()} 接近。 */
    public static String describe(Nbt.Compound tag) {
        var sb = new StringBuilder("{");
        boolean first = true;
        for (var e : tag.value().entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append(e.getKey()).append(':');
            Nbt n = e.getValue();
            sb.append(switch (n) {
                case Nbt.Str s -> s.value();
                case Nbt.Int64 i -> Long.toString(i.value());
                case Nbt.Bool b -> Boolean.toString(b.value());
                case Nbt.IntArr a -> Arrays.toString(a.value());
                case Nbt.Compound c -> "{" + c.value().size() + " keys}";
            });
        }
        return sb.append('}').toString();
    }

    /** 26.1 → 1.12.2 的字段映射表，供报告/自检核对。 */
    public static Map<String, String> fieldMapping() {
        var m = new LinkedHashMap<String, String>();
        m.put("Codec<task_id:String>", "NBTTagCompound.setString(\"task_id\", ...)");
        m.put("Codec<schedule:MaidSchedule>", "setString(\"schedule\", serializedName)");
        m.put("Codec<restrict_center:BlockPos>", "setIntArray(\"restrict_center\", [x,y,z])");
        m.put("Codec<restrict_radius:INT>", "setInteger(\"restrict_radius\", ...)");
        m.put("AttachmentType.serialize(CODEC)", "Capability + NBT 手写读写");
        m.put("StreamCodec.sync()", "SimpleNetworkWrapper + IMessage.toBytes/fromBytes");
        return Collections.unmodifiableMap(m);
    }

    // ------------------------------------------------------------------
    // 内部读取工具：缺键/类型不符一律回落默认，绝不抛 NPE
    // ------------------------------------------------------------------

    private static String str(Nbt.Compound tag, String key, String fallback) {
        return tag.value().get(key) instanceof Nbt.Str s ? s.value() : fallback;
    }

    private static long integer(Nbt.Compound tag, String key, long fallback) {
        return tag.value().get(key) instanceof Nbt.Int64 i ? i.value() : fallback;
    }

    private static int[] ints(Nbt.Compound tag, String key, int[] fallback) {
        return tag.value().get(key) instanceof Nbt.IntArr a ? a.value() : fallback;
    }

    private static TaskData26.BlockPos26 readPos(int[] xyz) {
        if (xyz.length != 3) return TaskData26.BlockPos26.ZERO;
        return new TaskData26.BlockPos26(xyz[0], xyz[1], xyz[2]);
    }

    private static MaidSchedule26 scheduleOf(String raw) {
        try {
            return MaidSchedule26.fromSerialized(raw);
        } catch (RuntimeException e) {
            return MaidSchedule26.ALL;
        }
    }
}
