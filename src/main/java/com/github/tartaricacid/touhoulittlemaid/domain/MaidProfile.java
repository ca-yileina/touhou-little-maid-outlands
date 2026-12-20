package com.github.tartaricacid.touhoulittlemaid.domain;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * 女仆核心档案（不可变值对象，纯 Java）。
 *
 * <p><b>record 的意义</b>：旧项目里女仆属性是一堆可变字段 + getter/setter +
 * 手写 NBT 读写，任何地方都能改，同步时容易出现状态撕裂。这里改成不可变
 * 值对象，所有「变更」都返回新实例，网络同步层只需传一个完整快照。
 *
 * <p>紧凑构造器做三件事：非空校验、数值夹逼、集合防御性拷贝
 * （{@code Set.copyOf} 保证传入的 Set 之后被修改也不会影响本对象）。
 *
 * <p><b>对应 26.1</b>：那边用 DataComponent / DataAttachment 承载同类数据；
 * 1.12.2 用 record + 手写 NBT 序列化（P2 实现），数据结构设计可直接对齐。
 */
public record MaidProfile(
        UUID owner,
        String name,
        String modelId,
        int favorability,
        int experience,
        String taskId,
        Set<String> tags) {

    public MaidProfile {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(modelId, "modelId");
        Objects.requireNonNull(taskId, "taskId");
        favorability = Favorability.clamp(favorability);
        experience = Math.max(0, experience);
        tags = tags == null ? Set.of() : Set.copyOf(tags);
    }

    public static MaidProfile newborn(UUID owner, String name) {
        return new MaidProfile(owner, name, "default", 0, 0, "idle", Set.of());
    }

    public int level() { return Favorability.levelFor(experience); }
    public MaidMood mood() { return MaidMood.fromFavorability(favorability); }

    /** 直接设定好感度（存档读入 / 指令设置用），仍走构造器夹逼。 */
    public MaidProfile withFavorability(int newValue) {
        return new MaidProfile(owner, name, modelId, newValue, experience, taskId, tags);
    }

    /** 按当前心情倍率累加好感度，返回新档案；用 long 过渡避免 int 溢出绕回负值。 */
    public MaidProfile gainFavorability(int delta) {
        long next = (long) favorability + Favorability.applyMood(delta, mood());
        return withFavorability((int) Math.min(next, Favorability.MAX));
    }

    public MaidProfile withExperience(int newValue) {
        return new MaidProfile(owner, name, modelId, favorability, newValue, taskId, tags);
    }

    public MaidProfile withTask(String newTaskId) {
        return new MaidProfile(owner, name, modelId, favorability, experience, newTaskId, tags);
    }

    public MaidProfile withModel(String newModelId) {
        return new MaidProfile(owner, name, newModelId, favorability, experience, taskId, tags);
    }

    public MaidProfile withTag(String tag) {
        var next = new HashSet<>(tags);
        next.add(tag);
        return new MaidProfile(owner, name, modelId, favorability, experience, taskId, next);
    }

    public boolean hasTag(String tag) { return tags.contains(tag); }
}
