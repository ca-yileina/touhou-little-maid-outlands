package com.github.tartaricacid.touhoulittlemaid.domain;

import com.github.tartaricacid.touhoulittlemaid.playbook.MaidStoreSpec;

/**
 * <b>女仆收纳玩法规格自测（v33）</b> —— 零 MC 依赖、零第三方依赖。
 *
 * <p>验证相机 / 照片 / 胶片 / 祭坛 / 石板五端共用的键名与数值约定不漂移，
 * 以及胶片化 sanitize 会剔除「正在死亡」的临时状态、但保留身份与财产数据。
 * 这些是纯数据契约，能在没有 Gradle / 显卡的环境下独立跑。
 */
public final class MaidStoreSelfTest {

    private static int passed;
    private static int failed;

    private MaidStoreSelfTest() {}

    private static void check(boolean condition, String name) {
        if (condition) { passed++; System.out.println("  PASS  " + name); }
        else { failed++; System.out.println("  FAIL  " + name); }
    }

    private static void eq(Object expected, Object actual, String name) {
        boolean ok = expected == null ? actual == null : expected.equals(actual);
        if (!ok) System.out.println("        expected=" + expected + "  actual=" + actual);
        check(ok, name);
    }

    /** 供 {@link DomainSelfTest#runAll()} 累加。 */
    public static int run() {
        passed = 0;
        failed = 0;
        System.out.println("-- 女仆收纳玩法规格 (v33) --");

        // 键名：主收纳键必须与祭坛 MaidAltarEvents 硬编码读的 MaidInfo 一致
        eq("MaidInfo", MaidStoreSpec.TAG_MAID_INFO, "主收纳键 = MaidInfo（与祭坛读取一致）");
        eq("StoredMaid", MaidStoreSpec.TAG_LEGACY_STORED, "老石板键 = StoredMaid（读取兼容）");
        eq("MaidName", MaidStoreSpec.TAG_MAID_NAME, "显示名键 = MaidName");
        check(MaidStoreSpec.keysDistinct(), "三个键互不相同");
        check(MaidStoreSpec.DISABLE_HOME_ON_STORE, "收纳前关闭 home 模式（对齐上游 saveMaid）");

        // 数值：对齐上游 26.1
        eq(24, MaidStoreSpec.CAMERA_RANGE, "相机射线距离 = 24");
        eq(50, MaidStoreSpec.CAMERA_MAX_DAMAGE, "相机耐久 = 50");
        eq(20, MaidStoreSpec.STORE_COOLDOWN_TICKS, "收纳/放出冷却 = 20 tick");
        eq(12, MaidStoreSpec.SPAWN_PARTICLE_COUNT, "放出粒子数 = 12（与石板一致）");
        eq(false, MaidStoreSpec.DEFAULT_INVULNERABLE, "普通女仆默认非无敌");

        // 胶片 sanitize：剔除临时状态
        for (String key : new String[]{"Pos", "Motion", "HurtTime", "DeathTime", "UUIDMost", "UUIDLeast"}) {
            check(MaidStoreSpec.shouldStrip(key), "胶片化剔除临时状态键 " + key);
        }
        // 但身份与财产数据必须保留，否则复活会丢东西
        for (String key : new String[]{"TLMData", "MaidInventory", "MaidEquipment", "OwnerUUID",
                "CustomName", "BackpackLevel", "MaidName"}) {
            check(!MaidStoreSpec.shouldStrip(key), "胶片化保留身份/财产键 " + key);
        }
        check(!MaidStoreSpec.shouldStrip(null), "null 键不剔除（防御）");
        check(!MaidStoreSpec.shouldStrip("Health"), "Health 不剔除（由 spawn 兜底满血）");

        return failed;
    }

    public static int passed() { return passed; }

    public static void main(String[] args) {
        int f = run();
        System.out.printf("%n结果：%d 通过 / %d 失败%n", passed, failed);
        if (f > 0) System.exit(1);
    }
}
