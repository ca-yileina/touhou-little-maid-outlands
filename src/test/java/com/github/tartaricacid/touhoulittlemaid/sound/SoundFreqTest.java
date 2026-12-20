package com.github.tartaricacid.touhoulittlemaid.sound;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** r18：女仆语音频率抑制（对齐上游 MaidSoundFreqEvent）的纯判定。 */
class SoundFreqTest {
    @Test
    void ambientEventsAreModeKeysAndAreNotFilteredByFrequency() {
        assertTrue(MaidSoundCatalog.isAmbientEvent(MaidSoundCatalog.MODE_IDLE));
        assertTrue(MaidSoundCatalog.isAmbientEvent(MaidSoundCatalog.MODE_FARM));
        assertTrue(MaidSoundCatalog.isAmbientEvent(MaidSoundCatalog.MODE_BREWING));
        // AI 反馈音 / 环境音不是「模式音」，走概率抑制。
        assertFalse(MaidSoundCatalog.isAmbientEvent(MaidSoundCatalog.AI_HURT));
        assertFalse(MaidSoundCatalog.isAmbientEvent(MaidSoundCatalog.AI_DEATH));
        assertFalse(MaidSoundCatalog.isAmbientEvent(MaidSoundCatalog.AI_TAMED));
        assertFalse(MaidSoundCatalog.isAmbientEvent(MaidSoundCatalog.ENV_RAIN));
        assertFalse(MaidSoundCatalog.isAmbientEvent(null));
    }

    @Test
    void passesFrequencyKeepsRollUnderFreqAndAlwaysHonoursBounds() {
        // 0% 恒不放；100% 恒放（任意 roll）。
        for (int i = 0; i < 100; i++) {
            assertFalse(MaidSoundCatalog.passesFrequency(0, i / 100.0F));
            assertTrue(MaidSoundCatalog.passesFrequency(100, i / 100.0F));
        }
        // 50%：roll ∈ [0, 0.5) 放，[0.5, 1) 不放（上游 Math.random() > 0.5 丢弃）。
        assertTrue(MaidSoundCatalog.passesFrequency(50, 0.0F));
        assertTrue(MaidSoundCatalog.passesFrequency(50, 0.49F));
        assertFalse(MaidSoundCatalog.passesFrequency(50, 0.5F));
        assertFalse(MaidSoundCatalog.passesFrequency(50, 0.99F));
        // 越界频率按 0%/100% 处理。
        assertFalse(MaidSoundCatalog.passesFrequency(-5, 0.0F));
        assertTrue(MaidSoundCatalog.passesFrequency(150, 0.99F));
    }

    @Test
    void passedShareMatchesFrequencyOverManyRolls() {
        int freq = 25;
        int pass = 0;
        for (int i = 0; i < 1000; i++) {
            if (MaidSoundCatalog.passesFrequency(freq, i / 1000.0F)) pass++;
        }
        assertEquals(250, pass);
    }
}
