package com.github.tartaricacid.touhoulittlemaid.ai;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;

/** r16 护主加权：正在攻击主人 / 同主人女仆的怪优先，但只在距离相近时改变选择。 */
class TargetScoreTest {

    private final UUID me = UUID.randomUUID();
    private final UUID stranger = UUID.randomUUID();

    @Test void hostileBonusKeepsLegacyValue() {
        assertEquals(4.0D, TargetScore.HOSTILE_BONUS, 1.0E-9D);
        assertEquals(12.0D, TargetScore.score(16.0D, true, false), 1.0E-9D);
        assertEquals(16.0D, TargetScore.score(16.0D, false, false), 1.0E-9D);
    }

    @Test void creeperProactiveBonusIsSix() {
        // r35：未点燃苦力怕先手加权 6（约 2.4 格），与敌对/护主加权叠加。
        assertEquals(6.0D, TargetScore.CREEPER_BONUS, 1.0E-9D);
    }

    @Test void attackerOfOwnerWinsOnlyWhenDistancesAreComparable() {
        // 骷髅 5 格外在瞄准主人（25-4-9=12）对 4 格外的路怪（16-4=12）：平手 → 不再吃亏
        assertEquals(TargetScore.score(16.0D, true, false), TargetScore.score(25.0D, true, true), 1.0E-9D);
        // 4.9 格（24.01）：护主目标胜出
        assertTrue(TargetScore.score(24.01D, true, true) < TargetScore.score(16.0D, true, false));
        // 2 格内贴脸的怪（4-4=0）：仍然优先于 5 格外打主人的怪（12）
        assertTrue(TargetScore.score(4.0D, true, false) < TargetScore.score(25.0D, true, true));
    }

    @Test void bonusesStack() {
        assertEquals(12.0D, TargetScore.score(25.0D, true, true), 1.0E-9D);
        assertEquals(16.0D, TargetScore.score(25.0D, false, true), 1.0E-9D);
    }

    @Test void ownerIsAlwaysAnAlly() {
        assertTrue(TargetScore.threatensAlly(true, null, null));
        assertTrue(TargetScore.threatensAlly(true, stranger, me));
    }

    @Test void maidOfSameOwnerIsAnAllyButStrangersAreNot() {
        assertTrue(TargetScore.threatensAlly(false, me, me));
        assertFalse(TargetScore.threatensAlly(false, stranger, me));
        assertFalse(TargetScore.threatensAlly(false, null, me), "攻击目标不是女仆");
        assertFalse(TargetScore.threatensAlly(false, me, null), "未驯服的女仆谈不上护主");
    }

    @Test void noVictimIsNeverAThreat() {
        assertFalse(TargetScore.threatensAlly(false, null, null));
    }
}
