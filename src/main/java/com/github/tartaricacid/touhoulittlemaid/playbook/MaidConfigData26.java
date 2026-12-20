package com.github.tartaricacid.touhoulittlemaid.playbook;

import java.util.Objects;

/**
 * <b>女仆子配置数据（零 MC 依赖，可单测）</b> —— 对齐 26.1
 * {@code entity/data/ConfigData}。
 *
 * <p>完整保留 26.1 的 8 个字段：背包/背物/聊天气泡三个显示开关、声音频率、
 * 拾取类型、开门、栅栏门与主动爬梯。显示和移动选项使用兼容 backport.5 的
 * 位掩码，旧 13 字节网络包与旧 NBT 没有该字段时保持当前值或默认全开。
 *
 * <p>本类不 import 任何 {@code net.minecraft}，任何改动都能在纯 Java 里
 * 断言 clamp / 循环 / round-trip，不依赖显卡与游戏实例。
 */
public record MaidConfigData26(int soundFreq, PickType pickType, boolean openDoor, int flags) {

    /** 26.1 {@code ConfigData} 默认 1.0，这里用百分数表示，步长 10。 */
    public static final int DEFAULT_SOUND_FREQ = 100;
    public static final int MIN_SOUND_FREQ = 0;
    public static final int MAX_SOUND_FREQ = 100;
    public static final int FREQ_STEP = 10;

    public enum Flag {
        BACKPACK(1), BACK_ITEM(2), CHAT_BUBBLE(4), FENCE_GATE(8), CLIMBING(16);
        private final int mask;
        Flag(int mask) { this.mask = mask; }
    }

    public static final int DEFAULT_FLAGS = 31;

    public MaidConfigData26(int soundFreq, PickType pickType, boolean openDoor) {
        this(soundFreq, pickType, openDoor, DEFAULT_FLAGS);
    }

    public boolean enabled(Flag flag) { return (flags & flag.mask) != 0; }

    public MaidConfigData26 withFlag(Flag flag, boolean enabled) {
        return withFlags(enabled ? flags | flag.mask : flags & ~flag.mask);
    }

    public MaidConfigData26 withFlags(int value) {
        return new MaidConfigData26(soundFreq, pickType, openDoor, value);
    }

    /** 对齐 26.1 {@code PickType}：全部 / 仅物品 / 仅经验。 */
    public enum PickType {
        ALL, ITEM, XP;

        public PickType next() { return values()[(ordinal() + 1) % values().length]; }

        public PickType previous() {
            return values()[(ordinal() - 1 + values().length) % values().length];
        }

        public static PickType of(int ordinal) {
            return values()[Math.floorMod(ordinal, values().length)];
        }

        public String label() {
            return switch (this) {
                case ALL -> "全部";
                case ITEM -> "仅物品";
                case XP -> "仅经验";
            };
        }
    }

    public MaidConfigData26 {
        Objects.requireNonNull(pickType, "pickType");
        soundFreq = clampFreq(soundFreq);
        flags &= DEFAULT_FLAGS;
    }

    public static MaidConfigData26 defaults() {
        return new MaidConfigData26(DEFAULT_SOUND_FREQ, PickType.ALL, true);
    }

    /** 从网络包/存档的裸值构造，统一在这里 clamp，调用方不必重复校验。 */
    public static MaidConfigData26 of(int soundFreq, int pickTypeOrdinal, boolean openDoor) {
        return new MaidConfigData26(soundFreq, PickType.of(pickTypeOrdinal), openDoor);
    }

    public static int clampFreq(int raw) {
        return Math.max(MIN_SOUND_FREQ, Math.min(MAX_SOUND_FREQ, raw));
    }

    public MaidConfigData26 withSoundFreq(int value) {
        return new MaidConfigData26(value, pickType, openDoor, flags);
    }

    public MaidConfigData26 cycleFreqUp() {
        int next = soundFreq + FREQ_STEP;
        return withSoundFreq(next > MAX_SOUND_FREQ ? MIN_SOUND_FREQ : next);
    }

    public MaidConfigData26 cycleFreqDown() {
        int next = soundFreq - FREQ_STEP;
        return withSoundFreq(next < MIN_SOUND_FREQ ? MAX_SOUND_FREQ : next);
    }

    public MaidConfigData26 withPickType(PickType type) {
        return new MaidConfigData26(soundFreq, type, openDoor, flags);
    }

    public MaidConfigData26 withOpenDoor(boolean value) {
        return new MaidConfigData26(soundFreq, pickType, value, flags);
    }

    /**
     * 环境音冷却倍数：频率 100% 时用基础间隔，50% 时间隔加倍，
     * 0% 返回 {@code -1} 表示彻底静音（调用方跳过播放）。
     */
    public double ambientIntervalMultiplier() {
        if (soundFreq <= 0) return -1.0D;
        return 100.0D / soundFreq;
    }

    public String soundFreqLabel() { return soundFreq + "%"; }

    public String openDoorLabel() { return openDoor ? "开启" : "关闭"; }

    public String oneLine() {
        return "频率=" + soundFreqLabel() + " 拾取=" + pickType.label()
                + " 开门=" + openDoorLabel() + " flags=" + flags;
    }
}
