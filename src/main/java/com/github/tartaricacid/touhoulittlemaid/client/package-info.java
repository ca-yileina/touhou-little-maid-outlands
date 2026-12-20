/**
 * <b>client</b> —— 对应上游 26.1 <code>{@code client/（gui / renderer / animation）}</code>。
 *
 * <p>GeckoLib 动画交给前置模组；GUI 自绘并按 guiScale 做逻辑像素缩放。*Probe / AutoShot 仅由环境变量启用，正式包不生效。
 *
 * <p>包级映射与追随上游的流程见仓库根目录 <code>UPSTREAM-PARITY-MAP.md</code>；
 * 每次改动后运行 <code>python3 tools/check_project_integrity.py --strict</code>。
 *
 * @upstream 26.1 client/（gui / renderer / animation）
 * @parity DEGRADED
 */
package com.github.tartaricacid.touhoulittlemaid.client;
