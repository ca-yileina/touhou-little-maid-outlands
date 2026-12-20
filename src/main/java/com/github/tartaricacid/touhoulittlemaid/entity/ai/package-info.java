/**
 * <b>entity/ai</b> —— 对应上游 26.1 <code>{@code entity/ai/brain/task/ + ai/manager/entity/}</code>。
 *
 * <p>1.12.2 无 Brain/Activity/Memory，改为 MaidGoal + MaidGoalScheduler（抢占式仲裁）+ MaidPerception。真机行为验收由 runtime/MaidAiSelfTest 驱动。
 *
 * <p>包级映射与追随上游的流程见仓库根目录 <code>UPSTREAM-PARITY-MAP.md</code>；
 * 每次改动后运行 <code>python3 tools/check_project_integrity.py --strict</code>。
 *
 * @upstream 26.1 entity/ai/brain/task/ + ai/manager/entity/
 * @parity DEGRADED
 */
package com.github.tartaricacid.touhoulittlemaid.entity.ai;
