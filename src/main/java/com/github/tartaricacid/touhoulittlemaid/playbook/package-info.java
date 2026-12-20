/**
 * <b>playbook</b> —— 对应上游 26.1 <code>{@code config/ + util/（配置与规则数据）}</code>。
 *
 * <p>上游 ConfigData / FavorabilityManager 的常量与规则移植层，如四级血量曲线 20/30/40/80、MaidStoreSpec 的胶片化剔除键。
 *
 * <p>包级映射与追随上游的流程见仓库根目录 <code>UPSTREAM-PARITY-MAP.md</code>；
 * 每次改动后运行 <code>python3 tools/check_project_integrity.py --strict</code>。
 *
 * @upstream 26.1 config/ + util/（配置与规则数据）
 * @parity EQUIVALENT
 */
package com.github.tartaricacid.touhoulittlemaid.playbook;
