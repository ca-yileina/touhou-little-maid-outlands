#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
从 26.1 的 entity/task/Task*.java 生成 playbook/BrainTaskInjection26.java。

背景：26.1 的 WORK 活动不是固定行为表，而是
    IMaidTask.createBrainTasks(maid) -> List<Pair<Integer, BehaviorControl>>
在运行时按当前任务 uid 动态注入（见 MaidBrain.initWorkActivity）。
本脚本把 21 个内置任务的注入行为逐字抽出来，供 1.12.2 侧的
MaidBrainEngine 在 WORK 活动时按 taskId 复现同样的仲裁。

解析用括号平衡而非行正则，因为上游存在：
  - 跨行 Pair.of(6, new Xxx<>(...))
  - 第二参数含逗号（new MaidFeedAnimalTask(0.6f, MaidConfig.X.get())）
  - 变量引用（Pair.of(5, supplementedTask)，变量由 Xxx.create(...) 赋值）
"""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
REF = Path("/workspace/tlm-26.1-reference/src/main/java/"
           "com/github/tartaricacid/touhoulittlemaid/entity/task")
OUT = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/playbook/BrainTaskInjection26.java"


def balanced_body(s: str, start: int) -> str:
    """从 start 处的 '{' 开始，返回花括号平衡的方法体（不含最外层括号）。"""
    i = s.find("{", start)
    if i < 0:
        return ""
    depth = 0
    for p in range(i, len(s)):
        if s[p] == "{":
            depth += 1
        elif s[p] == "}":
            depth -= 1
            if depth == 0:
                return s[i + 1:p]
    return s[i + 1:]


def find_pairs(s: str):
    """括号平衡地抽出所有 Pair.of(N, expr) 的 (priority, expr)。"""
    out = []
    i = 0
    while True:
        i = s.find("Pair.of(", i)
        if i < 0:
            break
        j = i + len("Pair.of(")
        m = re.match(r"\s*(\d+)\s*,", s[j:])
        if not m:
            i = j
            continue
        priority = int(m.group(1))
        k = j + m.end()
        depth = 1
        p = k
        while p < len(s) and depth > 0:
            c = s[p]
            if c == "(":
                depth += 1
            elif c == ")":
                depth -= 1
            p += 1
        expr = s[k:p - 1].strip() if p <= len(s) else s[k:].strip()
        out.append((priority, expr))
        i = p
    return out


def class_of(expr: str, var_map: dict):
    m = re.search(r"new\s+([A-Za-z0-9_]+)", expr)
    if m:
        return m.group(1)
    m = re.search(r"([A-Za-z0-9_]+)\.create\s*\(", expr)
    if m:
        return m.group(1)
    key = expr.strip()
    return var_map.get(key)


def main() -> int:
    if not REF.is_dir():
        print(f"上游目录不存在: {REF}")
        return 1
    # IFarmTask 的 default createBrainTasks：grass/farm/snow/sugar_cane 继承它
    ifarm_path = REF.parent.parent / "api" / "task" / "IFarmTask.java"
    farm_defaults = []
    if ifarm_path.is_file():
        ifarm = ifarm_path.read_text(encoding="utf-8")
        fpos = ifarm.find("default List<Pair<Integer, BehaviorControl<? super EntityMaid>>> createBrainTasks")
        if fpos >= 0:
            fbody = balanced_body(ifarm, fpos)
            fvars = {}
            for vm in re.finditer(
                    r"\b[A-Z][A-Za-z0-9_<>?, ]*\s+([A-Za-z0-9_]+)\s*=\s*"
                    r"(?:new\s+([A-Za-z0-9_]+)|([A-Za-z0-9_]+)\.create\s*\()",
                    fbody, re.S):
                fvars[vm.group(1)] = vm.group(2) or vm.group(3)
            for p, expr in find_pairs(fbody):
                c = class_of(expr, fvars)
                if c:
                    farm_defaults.append((p, c))
    print(f"IFarmTask 默认注入: {farm_defaults}")

    files = sorted(f for f in REF.glob("Task*.java")
                   if f.name not in {"TaskManager.java", "package-info.java"})
    tasks = {}
    for f in files:
        s = f.read_text(encoding="utf-8")
        m = re.search(r'modLoc\("([a-z0-9_]+)"\)', s)
        uid = m.group(1) if m else None
        if not uid:
            print(f"  [skip] {f.name}: 无 modLoc uid")
            continue
        pos = s.find("public List<Pair<Integer, BehaviorControl<? super EntityMaid>>> createBrainTasks")
        if pos < 0:
            if re.search(r"implements\s+IFarmTask", s):
                tasks[uid] = (f.name, list(farm_defaults))
                print(f"  [farm] {f.name} -> 继承 IFarmTask 默认注入")
            else:
                print(f"  [skip] {f.name}: 无 createBrainTasks")
            continue
        body = balanced_body(s, pos)

        # 变量名 -> 类名（BehaviorControl<...> x = Xxx.create(...) / new Xxx(...)）
        # 变量名 -> 类名：覆盖 BehaviorControl<...> x = X.create(...) 与
        # MaidTorchMoveTask x = new MaidTorchMoveTask(...) 两种上游写法
        var_map = {}
        for vm in re.finditer(
                r"\b[A-Z][A-Za-z0-9_<>?, ]*\s+([A-Za-z0-9_]+)\s*=\s*"
                r"(?:new\s+([A-Za-z0-9_]+)|([A-Za-z0-9_]+)\.create\s*\()",
                body, re.S):
            var_map[vm.group(1)] = vm.group(2) or vm.group(3)

        behaviors = []
        for prio, expr in find_pairs(body):
            cls = class_of(expr, var_map)
            if cls:
                behaviors.append((prio, cls))
        # 去重保序（同优先级、同类只留一次）
        seen = set()
        uniq = []
        for p, c in behaviors:
            if (p, c) not in seen:
                seen.add((p, c))
                uniq.append((p, c))
        tasks[uid] = (f.name, uniq)

    print(f"解析 {len(files)} 个 Task 文件 -> {len(tasks)} 个任务")
    total = 0
    for uid, (fname, bs) in sorted(tasks.items()):
        total += len(bs)
        print(f"  {uid:18s} {len(bs)} 行为  " + ", ".join(f"{p}:{c}" for p, c in bs))
    print(f"  合计 {total} 条任务注入行为")

    def jstr(x: str) -> str:
        return '"' + x.replace("\\", "\\\\").replace('"', '\\"') + '"'

    lines = [
        "package com.github.tartaricacid.touhoulittlemaid.playbook;",
        "",
        "import java.util.List;",
        "import java.util.Map;",
        "",
        "/**",
        " * <b>26.1 WORK 活动的任务动态注入行为表</b> —— 由",
        " * {@code tools/gen_task_brain_injection.py} 扫描上游",
        " * {@code entity/task/Task*.java} 的 {@code createBrainTasks} 生成，禁止手改。",
        " *",
        " * <p>26.1 里 WORK 活动的行为不是静态表：",
        " * {@code MaidBrain.initWorkActivity} 调 {@code maid.getTask().createBrainTasks(maid)}",
        " * 按当前任务 uid 注入 {@code Pair<priority, BehaviorControl>}。",
        " * 1.12.2 侧由 {@code ai/MaidBrainEngine.taskBehaviors(taskId)} 读取本表，",
        " * 复现同样的优先级仲裁。",
        f" *",
        f" * <p>扫描结果：{len(tasks)} 个任务 / {total} 条注入行为。",
        " */",
        "public final class BrainTaskInjection26 {",
        "",
        "    /** 复用 BrainWiring26.Behavior，activity 一律记为 WORK。 */",
        "    public static final Map<String, List<BrainWiring26.Behavior>> BY_TASK = Map.ofEntries(",
    ]
    entries = []
    for uid, (fname, bs) in sorted(tasks.items()):
        items = ", ".join(
            f"new BrainWiring26.Behavior({p}, {jstr(c)}, BrainWiring26.ActivityKey.WORK)"
            for p, c in bs) or ""
        entries.append(f"        Map.entry({jstr(uid)}, List.of({items}))")
    lines.append(",\n".join(entries))
    lines += [
        "    );",
        "",
        "    /** 全部任务 uid（与 MaidTaskIds 对齐）。 */",
        "    public static final List<String> TASK_IDS = List.of(",
        "        " + ", ".join(jstr(u) for u in sorted(tasks)),
        "    );",
        "",
        f"    public static final int SOURCE_INJECTION_COUNT = {total};",
        "",
        "    public static List<BrainWiring26.Behavior> of(String taskId) {",
        "        return BY_TASK.getOrDefault(taskId, List.of());",
        "    }",
        "",
        "    public static int size() { return BY_TASK.size(); }",
        "",
        "    public static int behaviorCount() {",
        "        return BY_TASK.values().stream().mapToInt(List::size).sum();",
        "    }",
        "",
        "    private BrainTaskInjection26() {}",
        "}",
        "",
    ]
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(lines), encoding="utf-8")
    print(f"\n写出: {OUT} ({len(lines)} 行)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
