/**
 * <b>block</b> —— 对应上游 26.1 <code>{@code block/ + blockentity/}</code>。
 *
 * <p>方块与 TileEntity 都放本包（1.12.2 没有独立的 blockentity 包）。资源侧 blockstates 的 model 值不要写 block/ 前缀，Forge 会自动补，详见 UPSTREAM-PARITY-MAP.md 第 5 节。
 *
 * <p>包级映射与追随上游的流程见仓库根目录 <code>UPSTREAM-PARITY-MAP.md</code>；
 * 每次改动后运行 <code>python3 tools/check_project_integrity.py --strict</code>。
 *
 * @upstream 26.1 block/ + blockentity/
 * @parity EQUIVALENT
 */
package com.github.tartaricacid.touhoulittlemaid.block;
