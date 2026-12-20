/**
 * <b>registry</b> —— 对应上游 26.1 <code>{@code init/}</code>。
 *
 * <p>集中式注册清单而非注解扫描；MaidItems / MaidBlocks / MaidRegistries 是「应当有什么」的唯一真相，校验脚本据此核对资源。
 *
 * <p>包级映射与追随上游的流程见仓库根目录 <code>UPSTREAM-PARITY-MAP.md</code>；
 * 每次改动后运行 <code>python3 tools/check_project_integrity.py --strict</code>。
 *
 * @upstream 26.1 init/
 * @parity EQUIVALENT
 */
package com.github.tartaricacid.touhoulittlemaid.registry;
