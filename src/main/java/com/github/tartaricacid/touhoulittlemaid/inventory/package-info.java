/**
 * <b>inventory</b> —— 对应上游 26.1 <code>{@code inventory/ + inventory/handler/}</code>。
 *
 * <p>1.12.2 手写 Container 槽位映射与 NBT 持久化；自定义 GUI 必须在客户端显式替换 player.openContainer。
 *
 * <p>包级映射与追随上游的流程见仓库根目录 <code>UPSTREAM-PARITY-MAP.md</code>；
 * 每次改动后运行 <code>python3 tools/check_project_integrity.py --strict</code>。
 *
 * @upstream 26.1 inventory/ + inventory/handler/
 * @parity EQUIVALENT
 */
package com.github.tartaricacid.touhoulittlemaid.inventory;
