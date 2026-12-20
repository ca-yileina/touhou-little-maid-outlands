/**
 * <b>item</b> —— 对应上游 26.1 <code>{@code item/ + item/bauble/}</code>。
 *
 * <p>1.12.2 无 DataComponent，女仆数据存储统一收敛到 MaidStore（NBT）。注册清单集中在 registry/MaidItems，default 分支会抛异常，新增 id 必须补 case。
 *
 * <p>包级映射与追随上游的流程见仓库根目录 <code>UPSTREAM-PARITY-MAP.md</code>；
 * 每次改动后运行 <code>python3 tools/check_project_integrity.py --strict</code>。
 *
 * @upstream 26.1 item/ + item/bauble/
 * @parity EQUIVALENT
 */
package com.github.tartaricacid.touhoulittlemaid.item;
