package com.github.tartaricacid.touhoulittlemaid.item.bauble;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.item.ItemStack;
import net.minecraft.util.DamageSource;

/**
 * <b>女仆饰品效果接口</b> —— 对齐 26.1 {@code api/bauble/IMaidBauble}。
 *
 * <p>上游接口有 onTick / onInjured / onDeath / onPutOn / onTakeOff /
 * onMeleeAttack / onRangedAttack / onMaidEat / onFavorabilityLevelChange 等
 * 十余个回调；1.12.2 侧本轮落地<b>玩法可观测</b>的回调：受击拦截、死亡拦截、
 * 每 tick、静音与好感度等级变化。其余回调依赖未移植的 Brain 任务/吃饭系统，等对应设施补齐再接。
 *
 * <p><b>约定</b>：{@code onInjured} / {@code onDeath} 返回 true 表示「本次事件被
 * 取消」，效果类需自行消耗耐久（{@link AbstractBauble#consume}），manager 不再
 * 重复扣减 —— 与上游每个效果自己调 {@code maid.hurtAndBreak(...)} 的分层一致。
 *
 * @upstream 26.1 api/bauble/IMaidBauble
 * @parity DEGRADED —— 保留受击/死亡/tick/静音/好感度等级变化回调，其余 Brain 相关回调未接
 */
public interface MaidBaubleEffect {

    /** 受伤结算前调用；返回 true 则取消这次伤害，后续饰品不再触发。 */
    boolean onInjured(EntityMaid maid, ItemStack bauble, DamageSource source, float damage);

    /** 致命伤结算前调用；返回 true 则取消死亡（效果类需自行回血）。 */
    boolean onDeath(EntityMaid maid, ItemStack bauble, DamageSource source);

    /** 女仆每 tick 调用（服务端），效果类自行节流。 */
    void onTick(EntityMaid maid, ItemStack bauble);

    /** 是否让女仆静音；任一饰品返回 true 即静音。 */
    boolean mutes(EntityMaid maid, ItemStack bauble);

    /** 好感度等级变化时调用（对齐 26.1 IMaidBauble#onFavorabilityLevelChange）。 */
    default void onFavorabilityLevelChange(EntityMaid maid, ItemStack bauble, int oldLevel, int newLevel) { }
}
