package com.github.tartaricacid.touhoulittlemaid.playbook;

/** 换气路线的节点跟随规则。 */
public final class BreathSearchPolicy {

    private BreathSearchPolicy() {}

    public static boolean reachedWaypoint(double dx, double dy, double dz) {
        return dx * dx + dz * dz < 0.04D && Math.abs(dy) < 0.3D;
    }

    public static double swimHorizontalSpeed(double delta) {
        return Math.max(-0.18D, Math.min(0.18D, delta * 0.55D));
    }

    public static double swimVerticalSpeed(double heightDelta) {
        return Math.max(-0.16D, Math.min(0.16D, heightDelta * 0.35D + 0.025D));
    }
}
