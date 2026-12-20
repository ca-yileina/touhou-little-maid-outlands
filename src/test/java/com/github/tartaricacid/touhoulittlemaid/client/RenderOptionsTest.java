package com.github.tartaricacid.touhoulittlemaid.client;

import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RenderOptionsTest {
    @Test
    void launcherSupportsNumericAndBooleanProperties() {
        for (String value : new String[]{"1", "true", "TRUE"}) {
            assertTrue(RenderOptions.enabled(value, null));
        }
        for (String value : new String[]{null, "", "0", "false", "2"}) {
            assertFalse(RenderOptions.enabled(value, null));
            assertTrue(RenderOptions.enabled(value, "1"));
        }
        assertTrue(RenderOptions.enabled("1", "0"));
    }

    @Test
    void modelOverridesCombineBothListsWithoutEmptyEntries() {
        assertEquals(Set.of(), RenderOptions.modelIds(null, ""));
        assertEquals(Set.of("pack:a", "pack:b", "pack:c"),
                RenderOptions.modelIds("pack:a, pack:b,", " ,pack:b, pack:c "));
    }
}
