package com.github.tartaricacid.touhoulittlemaid.crafting;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 祭坛配方查询纯数据层：过滤、分页与 1.12.2 可读行排版。 */
class AltarRecipeHelpTest {

    private static AltarRecipes.Entry entry(String id, String result, float power) {
        return new AltarRecipes.Entry(id, power, result, "minecraft:item", List.of());
    }

    @Test
    void searchMatchesIdOrResultCaseInsensitivelyAndSortsById() {
        List<AltarRecipes.Entry> all = List.of(
                entry("spawn_box", "maid_spawn_egg", 0.5F),
                entry("black_maid_bed", "black_maid_bed", 0.2F),
                entry("blue_maid_bed", "blue_maid_bed", 0.2F));
        assertEquals(List.of("black_maid_bed", "blue_maid_bed", "spawn_box"),
                AltarRecipeHelp.search(all, "").stream().map(AltarRecipes.Entry::id).toList());
        assertEquals(List.of("black_maid_bed", "blue_maid_bed"),
                AltarRecipeHelp.search(all, "MAID_BED").stream().map(AltarRecipes.Entry::id).toList());
        assertEquals(List.of("spawn_box"),
                AltarRecipeHelp.search(all, "SPAWN").stream().map(AltarRecipes.Entry::id).toList());
        assertTrue(AltarRecipeHelp.search(all, "no_such_recipe").isEmpty());
    }

    @Test
    void pageCountAndClamping() {
        assertEquals(1, AltarRecipeHelp.pageCount(0));
        assertEquals(1, AltarRecipeHelp.pageCount(10));
        assertEquals(2, AltarRecipeHelp.pageCount(11));
        assertEquals(5, AltarRecipeHelp.pageCount(45));
        List<AltarRecipes.Entry> all = AltarRecipeHelp.search(
                java.util.stream.IntStream.range(0, 45)
                        .mapToObj(i -> entry("r%02d".formatted(i), "item", 0.1F)).toList(), "");
        assertEquals(10, AltarRecipeHelp.page(all, 0).size());
        assertEquals("r00", AltarRecipeHelp.page(all, -3).get(0).id());
        assertEquals("r40", AltarRecipeHelp.page(all, 999).get(0).id());
        assertEquals(5, AltarRecipeHelp.page(all, 5).size());
        assertTrue(AltarRecipeHelp.page(List.of(), 1).isEmpty());
    }

    @Test
    void summaryDetailAndFormattingStrip() {
        AltarRecipes.Entry e = entry("spawn_box", "maid_spawn_egg", 0.5F);
        assertEquals("[spawn_box] 召唤女仆 (P: 0.50)",
                AltarRecipeHelp.summary(e, "召唤女仆"));
        List<String> lines = AltarRecipeHelp.detail(e, "召唤女仆", List.of("钻石", "青金石"));
        assertEquals(4, lines.size());
        assertTrue(lines.get(0).contains("spawn_box"));
        assertTrue(lines.get(2).contains("0.50"));
        assertTrue(lines.get(3).contains("钻石、青金石"));
        assertEquals("钻石", AltarRecipeHelp.stripFormatting("§b钻石§r"));
        assertEquals("", AltarRecipeHelp.stripFormatting(null));
    }
}
