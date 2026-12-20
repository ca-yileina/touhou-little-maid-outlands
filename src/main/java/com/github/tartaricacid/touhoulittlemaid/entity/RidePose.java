package com.github.tartaricacid.touhoulittlemaid.entity;

import java.util.function.Predicate;

/** 只选择资源中存在的骑乘动作。返回 null 时由主控制器选择基础动作。 */
final class RidePose {
    static String select(JoyType joy, boolean boat, boolean player, Predicate<String> available) {
        String special = boat ? "boat" : player ? "vehicle$minecraft:player" : switch (joy) {
            case ON_HOME_MEAL -> "picnic";
            case GOMOKU, CCHESS, WCHESS -> "gomoku";
            case BOOKSHELF -> "bookshelf";
            case COMPUTER -> "computer";
            case KEYBOARD -> "keyboard";
            case null, default -> null;
        };
        if (special != null && available.test(special)) return special;
        if (available.test("chair")) return "chair";
        return available.test("sit") ? "sit" : null;
    }

    private RidePose() {}
}
