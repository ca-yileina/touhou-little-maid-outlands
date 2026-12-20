package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackReader;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SkinAnimationsTest {
    @Test
    void resolvesNamespacesAndKeepsAnimationOverrideOrder() throws IOException {
        String manifest = """
                {"model_list":[{"model_id":"other:test","is_gecko":true,"show_backpack":false,"render_item_scale":1.25,
                    "animation":["shared:animation/base.json","other:animation/extra.json"]}]}
                """;
        var pack = SkinPackReader.parse(Map.of(
                "assets/pack/maid_model.json", manifest.getBytes(StandardCharsets.UTF_8),
                "assets/other/textures/entity/test.png", new byte[]{(byte)137,80,78,71,13,10,26,10},
                "assets/other/models/entity/test.json", new byte[]{1},
                "assets/pack/models/entity/test.json", new byte[]{2},
                "assets/shared/animation/base.json", new byte[]{65},
                "assets/other/animation/extra.json", new byte[]{66}), "test");
        var entry = pack.models().getFirst();
        assertTrue(entry.isGecko());
        assertEquals(1.25F, entry.itemScale());
        assertEquals(1.0F, entry.scale());
        assertFalse(entry.showBackpack());
        assertTrue(entry.showCustomHead());
        assertArrayEquals(new byte[]{1}, entry.geometryJson());
        assertEquals(List.of("A", "B"), entry.animations().stream().map(a -> a.json()).toList());
    }
}
