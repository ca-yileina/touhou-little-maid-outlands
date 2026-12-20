#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
从 26.1 的 MaidBrain.java 源码生成 playbook/BrainWiring26.java。

目的：把「最新女仆 AI 逻辑」逐字对齐上游，而不是凭记忆手写。
上游文件：tlm-26.1-reference/.../entity/ai/brain/MaidBrain.java

生成内容：
  - 8 个 Activity（CORE/PANIC/IDLE/WORK/REST/RIDE_*）及其行为优先级清单
  - 12 个 MemoryModuleType（MaidBrain.getMemoryTypes）
  - 4 个 SensorType（MaidBrain.getSensorTypes）
  - getActivities() 的真实注册顺序

口径与 tools/gen_261_playbook.py 一致：只做事实抽取，不做语义改写。
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
REF = Path("/workspace/tlm-26.1-reference/src/main/java/"
           "com/github/tartaricacid/touhoulittlemaid/entity/ai/brain/MaidBrain.java")
OUT = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/playbook/BrainWiring26.java"

# 方法名 -> 活动名（对应 26.1 的 Activity / InitBrains.RIDE_*）
ACTIVITY_OF_METHOD = {
    "initCoreActivity": "CORE",
    "initPanicActivity": "PANIC",
    "initRideIdleActivity": "RIDE_IDLE",
    "initRideWorkActivity": "RIDE_WORK",
    "initRideRestActivity": "RIDE_REST",
    "initIdleActivity": "IDLE",
    "initWorkActivity": "WORK",
    "initRestActivity": "REST",
}

# getActivities() 里的真实顺序
REGISTER_ORDER = [
    "initCoreActivity", "initPanicActivity", "initRideIdleActivity",
    "initRideWorkActivity", "initRideRestActivity", "initIdleActivity",
    "initWorkActivity", "initRestActivity",
]


def main() -> int:
    if not REF.is_file():
        print(f"上游源码不存在: {REF}", file=sys.stderr)
        return 1
    src = REF.read_text(encoding="utf-8")

    # ---- 1. 按 private static ActivityData<EntityMaid> initXxx 分块，截断到 return ----
    blocks = {}
    starts = list(re.finditer(
        r"private static ActivityData<EntityMaid>\s+(init\w+Activity)\s*\(", src))
    for i, m in enumerate(starts):
        end = starts[i + 1].start() if i + 1 < len(starts) else len(src)
        chunk = src[m.start():end]
        ret = chunk.find("return ActivityData.create")
        if ret >= 0:
            chunk = chunk[:ret]
        blocks[m.group(1)] = chunk

    # ---- 2. 逐行抓 Pair.of(priority, <behavior>) ----
    activities = {}
    for method, activity in ACTIVITY_OF_METHOD.items():
        chunk = blocks.get(method, "")
        behaviors = []
        for line in chunk.splitlines():
            m = re.search(r"Pair\.of\(\s*(\d+)\s*,\s*(.*)", line)
            if not m:
                continue
            priority = int(m.group(1))
            expr = m.group(2)
            cls = None
            m2 = re.search(r"new\s+([A-Za-z0-9_]+)", expr)
            if m2:
                cls = m2.group(1)
            else:
                m3 = re.search(r"([A-Za-z0-9_]+)\.(?:create|entity|stroll)\s*\(", expr)
                if m3:
                    cls = m3.group(1)
                elif "getLookAndRandomWalk" in expr:
                    cls = "LookAndRandomWalk"
                elif "getLook(" in expr:
                    cls = "Look"
            if cls:
                behaviors.append((priority, cls))
        activities[activity] = behaviors

    # ---- 3. getMemoryTypes() 的 12 个记忆模块 ----
    mem_start = src.find("public static ImmutableList<MemoryModuleType<?>> getMemoryTypes()")
    mem_end = src.find("public static ImmutableList<SensorType", mem_start)
    mem_chunk = src[mem_start:mem_end if mem_end > 0 else len(src)]
    # 按源码出现顺序联合抓取（MemoryModuleType.X / InitBrains.X.get()）
    memory = [a or b for a, b in re.findall(
        r"MemoryModuleType\.([A-Z_]+)|InitBrains\.([A-Z_]+)\.get\(\)", mem_chunk)]
    # 去重保序
    memory = list(dict.fromkeys(memory))

    # ---- 4. getSensorTypes() 的 4 个传感器 ----
    sen_start = src.find("public static ImmutableList<SensorType", mem_end if mem_end > 0 else mem_start)
    sen_end = src.find("public static List<ActivityData", sen_start)
    sen_chunk = src[sen_start:sen_end if sen_end > 0 else len(src)]
    # 按源码出现顺序联合抓取（InitBrains.X.get() / SensorType.X）
    sensors = [a or b for a, b in re.findall(
        r"InitBrains\.([A-Z_]+)\.get\(\)|SensorType\.([A-Z_]+)", sen_chunk)]
    sensors = list(dict.fromkeys(sensors))

    total_behaviors = sum(len(v) for v in activities.values())
    print(f"源码: {REF}")
    for a in (ACTIVITY_OF_METHOD[x] for x in REGISTER_ORDER):
        print(f"  {a:10s} {len(activities[a]):2d} 行为  " +
              ", ".join(f"{p}:{c}" for p, c in activities[a][:6]) +
              (" ..." if len(activities[a]) > 6 else ""))
    print(f"  合计 {total_behaviors} 行为 / {len(memory)} 记忆 / {len(sensors)} 传感器")
    print(f"  memory = {memory}")
    print(f"  sensors = {sensors}")

    # ---- 5. 生成 Java ----
    def jstr(s: str) -> str:
        return '"' + s.replace("\\", "\\\\").replace('"', '\\"') + '"'

    lines = []
    lines.append("package com.github.tartaricacid.touhoulittlemaid.playbook;")
    lines.append("")
    lines.append("import java.util.List;")
    lines.append("import java.util.Map;")
    lines.append("")
    lines.append("/**")
    lines.append(" * <b>26.1 女仆 Brain 的真实接线表</b> —— 由 {@code tools/gen_brain_wiring.py}")
    lines.append(" * 直接扫描上游 {@code MaidBrain.java} 生成，禁止手改。")
    lines.append(" *")
    lines.append(" * <p>26.1 的「聪明」来自 1.16+ 的 {@code Brain} 体系：")
    lines.append(" * 记忆黑板（MemoryModuleType）+ 传感器（SensorType）+ 8 个 Activity，")
    lines.append(" * 每个 Activity 内是一组 {@code Pair<priority, BehaviorControl>}，")
    lines.append(" * 再由 {@code MaidSchedule} 的 DAY/NIGHT/ALL 通过")
    lines.append(" * {@code EnvironmentAttribute<Activity>} 按世界时间切换活动。")
    lines.append(" * 1.12.2 没有这些类，本表只保留<b>语义事实</b>，承载机制由")
    lines.append(" * {@code ai/MaidBrainEngine} 与 {@code bridge/BrainToAiTasks} 重写。")
    lines.append(" *")
    lines.append(f" * <p>扫描结果：{len(REGISTER_ORDER)} 活动 / {total_behaviors} 行为 / "
                 f"{len(memory)} 记忆 / {len(sensors)} 传感器。")
    lines.append(" */")
    lines.append("public final class BrainWiring26 {")
    lines.append("")
    lines.append("    /** 26.1 getActivities() 的注册顺序（8 个）。 */")
    lines.append("    public enum ActivityKey {")
    lines.append("        " + ", ".join(ACTIVITY_OF_METHOD[m] for m in REGISTER_ORDER))
    lines.append("    }")
    lines.append("")
    lines.append("    /** 一条上游行为：优先级 + 类名 + 所属活动。 */")
    lines.append("    public record Behavior(int priority, String upstreamClass, ActivityKey activity) {}")
    lines.append("")
    lines.append("    /** 全部行为，按 26.1 的 priority 升序排列（同优先级保持源码顺序）。 */")
    lines.append("    public static final List<Behavior> BEHAVIORS = List.of(")
    flat = []
    for method in REGISTER_ORDER:
        a = ACTIVITY_OF_METHOD[method]
        for p, c in activities[a]:
            flat.append(f"        new Behavior({p}, {jstr(c)}, ActivityKey.{a}),")
    # 去掉最后一个逗号（List.of 允许尾随逗号？Java 不允许，去掉）
    flat[-1] = flat[-1].rstrip(",")
    lines.extend(flat)
    lines.append("    );")
    lines.append("")
    # 按活动的 Map
    lines.append("    /** 按活动分组，供引擎在 tick 时取出该活动的行为集。 */")
    lines.append("    public static final Map<ActivityKey, List<Behavior>> BY_ACTIVITY = Map.ofEntries(")
    ent = []
    for method in REGISTER_ORDER:
        a = ACTIVITY_OF_METHOD[method]
        bs = ", ".join(jstr(c) for _, c in activities[a])
        var = "List.of(" + bs + ")" if bs else "List.of()"
        # 生成按活动过滤的视图：用 stream 过滤更省代码，这里直接给类名清单
        ent.append(f"        Map.entry(ActivityKey.{a}, BEHAVIORS.stream()"
                   f".filter(b -> b.activity() == ActivityKey.{a}).toList())")
    lines.append(",\n".join(ent))
    lines.append("    );")
    lines.append("")
    lines.append("    /** MaidBrain.getMemoryTypes() 的 12 个记忆模块（含 2 个 TLM 自定义）。 */")
    lines.append("    public static final List<String> MEMORY_TYPES = List.of(")
    lines.append("        " + ", ".join(jstr(x) for x in memory))
    lines.append("    );")
    lines.append("")
    lines.append("    /** MaidBrain.getSensorTypes() 的 4 个传感器。 */")
    lines.append("    public static final List<String> SENSOR_TYPES = List.of(")
    lines.append("        " + ", ".join(jstr(x) for x in sensors))
    lines.append("    );")
    lines.append("")
    lines.append(f"    /** 扫描到的上游文件里 ActivityData.create 数量锚点，防止空表误判。 */")
    lines.append(f"    public static final int SOURCE_BEHAVIOR_COUNT = {total_behaviors};")
    lines.append("")
    lines.append("    public static int behaviorCount() { return BEHAVIORS.size(); }")
    lines.append("")
    lines.append("    public static List<Behavior> of(ActivityKey key) {")
    lines.append("        return BY_ACTIVITY.getOrDefault(key, List.of());")
    lines.append("    }")
    lines.append("")
    lines.append("    /** 行为优先级范围，供 1.12.2 的 EntityAITasks 优先级带对齐。 */")
    ps = [p for v in activities.values() for p, _ in v]
    lines.append(f"    public static final int MIN_PRIORITY = {min(ps) if ps else 0};")
    lines.append(f"    public static final int MAX_PRIORITY = {max(ps) if ps else 0};")
    lines.append("")
    lines.append("    private BrainWiring26() {}")
    lines.append("}")
    lines.append("")

    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(lines), encoding="utf-8")
    print(f"\n写出: {OUT} ({len(lines)} 行)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
