// 由 tools/gen_261_playbook.py 从 TouhouLittleMaid/TouhouLittleMaid-26.1 真实源码自动生成。
// 请勿手改：重新运行生成脚本即可与上游同步。
package com.github.tartaricacid.touhoulittlemaid.playbook;

import java.util.List;
import java.util.Map;

/**
 * 26.1 {@code init/InitItems} / {@code InitBlocks} / {@code InitEntities} 的真实注册 id。
 * 这些是后续 P2 逐项实现时的目标清单，不代表当前已注册。
 */
public final class MaidRegistryIds {

    /** 物品 70 个。 */
    public static final List<String> ITEMS = List.of(
            "maid_spawn_egg",
            "fairy_spawn_egg",
            "maid_backpack_small",
            "maid_backpack_middle",
            "maid_backpack_big",
            "hakurei_gohei",
            "sanae_gohei",
            "explosion_protect_bauble",
            "fire_protect_bauble",
            "projectile_protect_bauble",
            "magic_protect_bauble",
            "fall_protect_bauble",
            "drown_protect_bauble",
            "ultramarine_orb_elixir",
            "nimble_fabric",
            "item_magnet_bauble",
            "mute_bauble",
            "smart_slab_init",
            "smart_slab_empty",
            "smart_slab_has_maid",
            "camera",
            "photo",
            "film",
            "red_fox_scroll",
            "white_fox_scroll",
            "servant_bell",
            "trumpet",
            "pink_maid_bed",
            "white_maid_bed",
            "black_maid_bed",
            "yellow_maid_bed",
            "blue_maid_bed",
            "green_maid_bed",
            "purple_maid_bed",
            "chair",
            "picnic_basket",
            "snack_cabinet",
            "scarecrow",
            "maid_beacon",
            "power_point",
            "wireless_io",
            "kappa_compass",
            "extinguisher",
            "entity_id_copy",
            "broom",
            "garage_kit",
            "model_switcher",
            "chair_show",
            "chisel",
            "favorability_tool_add",
            "favorability_tool_reduce",
            "favorability_tool_full",
            "owner_conversion_tool",
            "substitute_jizo",
            "change_chair_model",
            "change_maid_model",
            "maid_100_healthy",
            "kill_100",
            "kill_slime_300",
            "all_netherite_equipment",
            "kill_wither",
            "kill_dragon",
            "tacz_gun_icon",
            "gomoku",
            "cchess",
            "wchess",
            "keyboard",
            "bookshelf",
            "computer",
            "shrine"
    );

    /** 方块 22 个。 */
    public static final List<String> BLOCKS = List.of(
            "pink_maid_bed",
            "white_maid_bed",
            "black_maid_bed",
            "yellow_maid_bed",
            "blue_maid_bed",
            "green_maid_bed",
            "purple_maid_bed",
            "altar",
            "statue",
            "garage_kit",
            "maid_beacon",
            "model_switcher",
            "picnic_mat",
            "gomoku",
            "cchess",
            "wchess",
            "keyboard",
            "bookshelf",
            "computer",
            "shrine",
            "scarecrow",
            "snack_cabinet"
    );

    /** 实体 12 个。 */
    public static final List<String> ENTITIES = List.of(
            "maid",
            "fairy",
            "chair",
            "broom",
            "box",
            "sit",
            "tombstone",
            "fishing_hook",
            "danmaku",
            "extinguishing_agent",
            "power_point",
            "throw_power_point"
    );

    /** 保留 26.1 InitItems 源码里的原始中文分组注释，作为移植批次依据。 */
    public static final Map<String, List<String>> ITEM_GROUPS = Map.ofEntries(
            Map.entry("生物蛋", List.of("maid_spawn_egg", "fairy_spawn_egg")),
            Map.entry("女仆背包", List.of("maid_backpack_small", "maid_backpack_middle", "maid_backpack_big")),
            Map.entry("御币", List.of("hakurei_gohei", "sanae_gohei")),
            Map.entry("有耐久的女仆饰品", List.of("explosion_protect_bauble", "fire_protect_bauble", "projectile_protect_bauble", "magic_protect_bauble", "fall_protect_bauble", "drown_protect_bauble")),
            Map.entry("特殊饰品", List.of("ultramarine_orb_elixir", "nimble_fabric")),
            Map.entry("无耐久的女仆饰品", List.of("item_magnet_bauble", "mute_bauble")),
            Map.entry("女仆存储道具", List.of("smart_slab_init", "smart_slab_empty", "smart_slab_has_maid")),
            Map.entry("相机、照片与胶片", List.of("camera", "photo", "film")),
            Map.entry("寻回道具", List.of("red_fox_scroll", "white_fox_scroll", "servant_bell", "trumpet")),
            Map.entry("女仆床", List.of("pink_maid_bed", "white_maid_bed", "black_maid_bed", "yellow_maid_bed", "blue_maid_bed", "green_maid_bed", "purple_maid_bed")),
            Map.entry("家具", List.of("chair", "picnic_basket", "snack_cabinet", "scarecrow", "maid_beacon")),
            Map.entry("杂项工具", List.of("power_point", "wireless_io", "kappa_compass", "extinguisher", "entity_id_copy", "broom")),
            Map.entry("模型与展示相关", List.of("garage_kit", "model_switcher", "chair_show", "chisel")),
            Map.entry("调试与辅助工具", List.of("favorability_tool_add", "favorability_tool_reduce", "favorability_tool_full", "owner_conversion_tool", "substitute_jizo")),
            Map.entry("成就图标", List.of("change_chair_model", "change_maid_model", "maid_100_healthy", "kill_100", "kill_slime_300", "all_netherite_equipment", "kill_wither", "kill_dragon", "tacz_gun_icon")),
            Map.entry("棋类", List.of("gomoku", "cchess", "wchess")),
            Map.entry("娱乐方块", List.of("keyboard", "bookshelf", "computer")),
            Map.entry("神龛", List.of("shrine"))
    );

    private MaidRegistryIds() {}
}
