/**
 * <b>entity/task</b> —— 对应上游 26.1 <code>{@code entity/task/}</code>。
 *
 * <p>女仆工作台任务执行器；上游 41 条 Brain 行为只移植了核心子集，工作餐/偷吃/骑乘乞食等仍属暂缓范围。
 *
 * <p>包级映射与追随上游的流程见仓库根目录 <code>UPSTREAM-PARITY-MAP.md</code>；
 * 每次改动后运行 <code>python3 tools/check_project_integrity.py --strict</code>。
 *
 * @upstream 26.1 entity/task/
 * @parity DEGRADED
 */
package com.github.tartaricacid.touhoulittlemaid.entity.task;
