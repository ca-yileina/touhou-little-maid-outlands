package com.github.tartaricacid.touhoulittlemaid.item.bauble;

import com.github.tartaricacid.touhoulittlemaid.entity.JoyType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 魔法护符伤害标签与好感度等级边界（纯逻辑，不启动 Minecraft）。
 */
class MagicProtectBaubleTest {

    @Test
    void coversAllWitchResistantDamageSourcesAvailableIn112() {
        assertTrue(MagicProtectBauble.isWitchResistantType(true, "magic"));
        assertTrue(MagicProtectBauble.isWitchResistantType(true, "indirectMagic"));
        assertTrue(MagicProtectBauble.isWitchResistantType(false, "wither"));
        assertTrue(MagicProtectBauble.isWitchResistantType(false, "dragonBreath"));
        assertTrue(MagicProtectBauble.isWitchResistantType(false, "thorns"));
    }

    @Test
    void ignoresPlainPhysicalDamage() {
        assertFalse(MagicProtectBauble.isWitchResistantType(false, null));
        assertFalse(MagicProtectBauble.isWitchResistantType(false, "generic"));
        assertFalse(MagicProtectBauble.isWitchResistantType(false, "inFire"));
        assertFalse(MagicProtectBauble.isWitchResistantType(false, "fall"));
    }

    @Test
    void chessWinAndSittingShareUpstreamCooldownKeys() {
        assertEquals(JoyType.CCHESS_WIN, JoyType.byName("CChessWin"));
        assertEquals(900_000L, JoyType.byName("CChessWin").cooldownMillis());
        assertEquals(4, JoyType.byName("CChessWin").point());
        assertEquals(JoyType.GOMOKU, JoyType.byName("Gomoku"));
        assertEquals(1_200_000L, JoyType.byName("Gomoku").cooldownMillis());
        assertNull(JoyType.byName("WChessWin"));
        assertNull(JoyType.byName("CChess"));
        assertNull(JoyType.byName("WChess"));
    }
}
