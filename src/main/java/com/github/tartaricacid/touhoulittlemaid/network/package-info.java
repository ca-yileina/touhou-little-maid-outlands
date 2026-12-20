/**
 * <b>network</b> —— 对应上游 26.1 <code>{@code network/message/ + network/client/}</code>。
 *
 * <p>只保留玩法必需的服务端/客户端包；上游 48 个 message 大部分对应未移植的 AI 服务。
 *
 * <p>包级映射与追随上游的流程见仓库根目录 <code>UPSTREAM-PARITY-MAP.md</code>；
 * 每次改动后运行 <code>python3 tools/check_project_integrity.py --strict</code>。
 *
 * @upstream 26.1 network/message/ + network/client/
 * @parity DEGRADED
 */
package com.github.tartaricacid.touhoulittlemaid.network;
