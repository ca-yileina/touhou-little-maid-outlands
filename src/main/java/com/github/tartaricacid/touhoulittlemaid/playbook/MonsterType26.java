package com.github.tartaricacid.touhoulittlemaid.playbook;

import java.util.Locale;

/**
 * 攻击目标类型三档 —— 对齐上游 26.1 {@code entity/misc/MonsterType}。
 *
 * <p>每只女仆可为某个实体 id 显式指定一档（{@code attackGroups}），未指定的实体
 * 走 {@code MaidCombatLogic} 的默认 IMob / 反击判定（等价上游
 * {@code DefaultMonsterType.getMonsterType}）。
 */
public enum MonsterType26 {
    /** 友好：无论什么情况都不攻击（即使它是 IMob）。 */
    FRIENDLY,
    /** 中立：只有它先动手 / 主人先动手才反击。 */
    NEUTRAL,
    /** 敌对：主动攻击（即使它不是 IMob，如玩家指定的中立 mod 生物）。 */
    HOSTILE;

    /** 兼容 GUI/命令的大小写输入；非法返回 null。 */
    public static MonsterType26 parse(String raw) {
        if (raw == null) return null;
        try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
