/**
 * <b>entity</b> —— 对应上游 26.1 <code>{@code entity/passive/ + entity/data/ + entity/favorability/}</code>。
 *
 * <p>EntityMaid 单类承载上游拆成多个 Manager/Data 的职责；好感度曲线、睡觉、血量修复在本包与 playbook 之间分工。
 *
 * <p>包级映射与追随上游的流程见仓库根目录 <code>UPSTREAM-PARITY-MAP.md</code>；
 * 每次改动后运行 <code>python3 tools/check_project_integrity.py --strict</code>。
 *
 * @upstream 26.1 entity/passive/ + entity/data/ + entity/favorability/
 * @parity DEGRADED
 */
package com.github.tartaricacid.touhoulittlemaid.entity;
