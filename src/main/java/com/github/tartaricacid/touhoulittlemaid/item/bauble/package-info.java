/**
 * 女仆饰品效果层 —— 对齐 26.1 {@code item/bauble} 包。
 *
 * <p>包内分层与上游一一对应：
 * <ul>
 *   <li>{@link com.github.tartaricacid.touhoulittlemaid.item.bauble.MaidBaubleEffect}
 *       ← {@code api/bauble/IMaidBauble}</li>
 *   <li>{@link com.github.tartaricacid.touhoulittlemaid.item.bauble.BaubleManager}
 *       ← {@code item/bauble/BaubleManager}</li>
 *   <li>每个 {@code *Bauble} 类 ← 上游同名类（包名一致，便于全局搜索追随重构）</li>
 * </ul>
 *
 * <p>上游效果靠 Baubles/Curios 装备槽生效，1.12.2 无此前置，改为
 * {@code inventory/MaidBaubleInventory}（主容器里的 6 个槽）供玩家装备，
 * 由 {@code EntityMaid} 的受击/死亡/tick/声音四条链路调用本包分发。
 *
 * @upstream 26.1 item/bauble
 * @parity EQUIVALENT —— 效果语义对齐，装备槽与事件接入方式按 1.12.2 重写
 */
package com.github.tartaricacid.touhoulittlemaid.item.bauble;
