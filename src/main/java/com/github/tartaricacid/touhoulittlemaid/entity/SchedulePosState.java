package com.github.tartaricacid.touhoulittlemaid.entity;

import com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedulePosPolicy;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.math.BlockPos;

/**
 * 女仆身上的三槽岗位坐标（WORK / IDLE / REST），对齐上游 26.1 {@code SchedulePos}。
 *
 * <p>存储在实体 NBT 的独立子标签 {@value #NBT_KEY} 中，不进 {@code MaidData} 旧 record，
 * 也不改变老存档默认行为（未写入前 {@code configured=false}）。
 */
public final class SchedulePosState {

    public static final String NBT_KEY = "MaidSchedulePos";

    public BlockPos workPos;
    public BlockPos idlePos;
    public BlockPos sleepPos;
    public int dimension;
    public boolean configured;

    public int workRadius = MaidSchedulePosPolicy.DEFAULT_WORK_RADIUS;
    public int idleRadius = MaidSchedulePosPolicy.DEFAULT_IDLE_RADIUS;
    public int restRadius = MaidSchedulePosPolicy.DEFAULT_REST_RADIUS;

    public SchedulePosState() {
    }

    public SchedulePosState copy() {
        SchedulePosState c = new SchedulePosState();
        c.writeInto(this);
        return c;
    }

    public void writeInto(SchedulePosState target) {
        target.workPos = workPos;
        target.idlePos = idlePos;
        target.sleepPos = sleepPos;
        target.dimension = dimension;
        target.configured = configured;
        target.workRadius = workRadius;
        target.idleRadius = idleRadius;
        target.restRadius = restRadius;
    }

    public boolean isConfigured() {
        return configured;
    }

    /** 上游 setHomeModeEnable：三槽未配置时用指定点初始化三槽，并标记 configured。 */
    public void initAllIfUnset(BlockPos fallback, int dim) {
        if (configured) return;
        BlockPos p = fallback == null ? BlockPos.ORIGIN : fallback;
        workPos = p;
        idlePos = p;
        sleepPos = p;
        dimension = dim;
        configured = true;
    }

    /** 上游 clear(EntityMaid)：把 IDLE/REST 归并到 WORK，configured=false。 */
    public void clearToWork(int dim) {
        idlePos = workPos;
        sleepPos = workPos;
        configured = false;
        dimension = dim;
        workRadius = MaidSchedulePosPolicy.DEFAULT_WORK_RADIUS;
        idleRadius = MaidSchedulePosPolicy.DEFAULT_IDLE_RADIUS;
        restRadius = MaidSchedulePosPolicy.DEFAULT_REST_RADIUS;
    }

    /** 上游 clear()：彻底清空。 */
    public void clearAll() {
        workPos = null;
        idlePos = null;
        sleepPos = null;
        configured = false;
        workRadius = MaidSchedulePosPolicy.DEFAULT_WORK_RADIUS;
        idleRadius = MaidSchedulePosPolicy.DEFAULT_IDLE_RADIUS;
        restRadius = MaidSchedulePosPolicy.DEFAULT_REST_RADIUS;
    }

    /** 罗盘写入三槽（IDLE/REST 未给时按上游回退逻辑保留或回落到 WORK）。 */
    public void writeFromCompass(BlockPos work, BlockPos idle, BlockPos rest, int dim) {
        workPos = work;
        idlePos = idle != null ? idle : work;
        sleepPos = rest != null ? rest : (idle != null ? idle : work);
        dimension = dim;
        configured = true;
        workRadius = MaidSchedulePosPolicy.DEFAULT_WORK_RADIUS;
        idleRadius = MaidSchedulePosPolicy.DEFAULT_IDLE_RADIUS;
        restRadius = MaidSchedulePosPolicy.DEFAULT_REST_RADIUS;
    }

    public MaidSchedulePosPolicy.Target targetFor(MaidSchedule26 schedule, long dayTime) {
        MaidSchedulePosPolicy.Slot slot = MaidSchedulePosPolicy.slotForDayTime(schedule, dayTime);
        return MaidSchedulePosPolicy.resolve(slot, vec(workPos), vec(idlePos), vec(sleepPos),
                workRadius, idleRadius, restRadius);
    }

    private static int[] vec(BlockPos pos) {
        return pos == null ? null : new int[]{pos.getX(), pos.getY(), pos.getZ()};
    }

    public void writeToNBT(NBTTagCompound compound) {
        NBTTagCompound tag = new NBTTagCompound();
        writePos(tag, "Work", workPos);
        writePos(tag, "Idle", idlePos);
        writePos(tag, "Sleep", sleepPos);
        tag.setInteger("Dimension", dimension);
        tag.setBoolean("Configured", configured);
        tag.setInteger("WorkRadius", workRadius);
        tag.setInteger("IdleRadius", idleRadius);
        tag.setInteger("SleepRadius", restRadius);
        compound.setTag(NBT_KEY, tag);
    }

    public void readFromNBT(NBTTagCompound compound) {
        if (compound == null || !compound.hasKey(NBT_KEY, 10)) {
            clearAll();
            return;
        }
        NBTTagCompound tag = compound.getCompoundTag(NBT_KEY);
        workPos = readPos(tag, "Work");
        idlePos = readPos(tag, "Idle");
        sleepPos = readPos(tag, "Sleep");
        dimension = tag.getInteger("Dimension");
        configured = tag.getBoolean("Configured");
        workRadius = tag.hasKey("WorkRadius")
                ? MaidSchedulePosPolicy.clampRadius(MaidSchedulePosPolicy.Slot.WORK, tag.getInteger("WorkRadius"))
                : MaidSchedulePosPolicy.DEFAULT_WORK_RADIUS;
        idleRadius = tag.hasKey("IdleRadius")
                ? MaidSchedulePosPolicy.clampRadius(MaidSchedulePosPolicy.Slot.IDLE, tag.getInteger("IdleRadius"))
                : MaidSchedulePosPolicy.DEFAULT_IDLE_RADIUS;
        restRadius = tag.hasKey("SleepRadius")
                ? MaidSchedulePosPolicy.clampRadius(MaidSchedulePosPolicy.Slot.REST, tag.getInteger("SleepRadius"))
                : MaidSchedulePosPolicy.DEFAULT_REST_RADIUS;
    }

    private static void writePos(NBTTagCompound tag, String key, BlockPos p) {
        if (p == null) return;
        tag.setInteger(key + "X", p.getX());
        tag.setInteger(key + "Y", p.getY());
        tag.setInteger(key + "Z", p.getZ());
    }

    private static BlockPos readPos(NBTTagCompound tag, String key) {
        if (!tag.hasKey(key + "X") || !tag.hasKey(key + "Y") || !tag.hasKey(key + "Z")) {
            return null;
        }
        return new BlockPos(tag.getInteger(key + "X"), tag.getInteger(key + "Y"), tag.getInteger(key + "Z"));
    }
}
