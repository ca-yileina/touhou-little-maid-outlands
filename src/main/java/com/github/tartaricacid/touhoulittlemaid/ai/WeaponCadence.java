package com.github.tartaricacid.touhoulittlemaid.ai;

/**
 * 弩/法杖等非瞬时武器的纯节奏判定（零 Minecraft 依赖，可 JUnit 直测）。
 */
public final class WeaponCadence {

    private WeaponCadence() {}

    // ---------------- 法杖施法结果状态码（WizardryCompat 与执行器共用） ----------------
    /** 法杖冷却尚未结束（临时状态，按冷却 tick 等待）。 */
    public static final int WAND_COOLDOWN = 0;
    /** 蓝量不足（法杖后台回蓝，属于临时状态，间隔重试）。 */
    public static final int WAND_NO_MANA = -1;
    /** 当前法术不可被女仆自动施放（非攻击/弹射法术、持续法术或蓄力法术）。 */
    public static final int WAND_UNSUPPORTED = -2;

    /** 连续未成功施法超过该 tick 数（且非普通冷却）进入近战兜底。 */
    public static final int WAND_FALLBACK_AFTER_TICKS = 20;
    /** 近战兜底期间允许重新尝试施法的间隔（tick）。 */
    public static final int WAND_RETRY_INTERVAL = 100;

    /** 法杖本次返回码是否代表「确实施放成功」之外的临时重试（普通冷却）。 */
    public static boolean wandIsPlainCooldown(int status) {
        return status == WAND_COOLDOWN;
    }

    /**
     * 法杖是否应切换到近战兜底。
     * 普通冷却由 tryCast 直接返回正冷却秒数，不经这里；NO_MANA / UNSUPPORTED / 施法返回 false
     * 累计满窗口后先切近战打出伤害，避免拿法杖对怪空挥手。
     */
    public static boolean wandShouldMeleeFallback(int status, int unproductiveTicks) {
        if (status > 0) return false;
        if (status == WAND_UNSUPPORTED) return true;
        return unproductiveTicks >= WAND_FALLBACK_AFTER_TICKS;
    }

    /** 近战兜底是否到了允许重试施法的时刻。 */
    public static boolean wandShouldRetry(boolean fallbackActive, long now, long lastCastAttemptTick) {
        return fallbackActive && now - lastCastAttemptTick >= WAND_RETRY_INTERVAL;
    }

    // ---------------- FFD 弩节奏 ----------------

    /** 装填途中返回给执行器的短步进（1 tick 后继续调用推进装填）。 */
    public static int crossbowLoadingStep() { return 1; }

    /** 装填刚完成：返回 0，下一 tick 直接击发已装填弩，不再干等 20~39 tick。 */
    public static int crossbowLoadedReadyDelay() { return 0; }

    /** 击发后的射击间隔（与装填过程分开，避免装完还要再等一整轮冷却）。 */
    public static int crossbowShotInterval(int quickCharge) {
        return Math.max(6, 14 - Math.max(0, quickCharge) * 2);
    }

    /** 法杖一次施法尝试的结果：status >0 为成功冷却，负值为原因码；delayTicks 为执行器下次推进延迟。 */
    public record WandCastResult(int status, int delayTicks) {}
}
