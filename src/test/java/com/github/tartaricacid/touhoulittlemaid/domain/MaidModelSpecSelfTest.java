package com.github.tartaricacid.touhoulittlemaid.domain;

import com.github.tartaricacid.touhoulittlemaid.model.MaidModelSpec;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 女仆模型规格自测（零 Minecraft 依赖）。
 *
 * <p>沙箱没有 GPU，看不到渲染画面；但「模型结构是否正确」是可验证的：
 * 几何尺寸、UV 布局（1.12.2 ModelBox 的 {@code 2w+2d × h+d} 规则）、
 * UV 区域互不重叠、8 种姿态（含 v70 乞食 BEG）的关节角、贴图区域导出。
 * 这些断言保证真机上 {@code ModelMaid} 不会渲出花屏或缺部件。
 */
public final class MaidModelSpecSelfTest {

    private static int passed;
    private static int failed;

    private MaidModelSpecSelfTest() {}

    private static void check(boolean condition, String name) {
        if (condition) { passed++; System.out.println("  PASS  " + name); }
        else { failed++; System.out.println("  FAIL  " + name); }
    }

    private static void eq(Object expected, Object actual, String name) {
        boolean ok = expected == null ? actual == null : expected.equals(actual);
        if (!ok) System.out.println("        expected=" + expected + "  actual=" + actual);
        check(ok, name);
    }

    public static int passed() { return passed; }

    public static int run() {
        passed = 0;
        failed = 0;
        System.out.println("-- 女仆模型规格 (model) --");

        // 1) 启动期校验：UV 越界/重叠、部件名重复、姿态缺件都会直接抛
        String summary = MaidModelSpec.validate();
        int parts = MaidModelSpec.partCount(); // 动态取值：新增手/背包后不再写死 12
        check(summary.contains(parts + " 部件"), "validate() 通过并返回摘要: " + summary);
        eq(parts, MaidModelSpec.partCount(), "女仆模型 " + parts + " 个部件");
        eq(parts, MaidModelSpec.boxCount(), parts + " 个 ModelBox");
        check(parts >= 15, "含手×2 + 背包×1（build163）：部件数至少 15");
        eq(8, MaidModelSpec.poseCount(), "26.1 动画语义 7 种 + 乞食 BEG 共 8 种姿态");
        eq(64, MaidModelSpec.TEXTURE_WIDTH, "贴图宽 64");
        eq(64, MaidModelSpec.TEXTURE_HEIGHT, "贴图高 64");

        // 2) 几何与 UV 规则
        var head = MaidModelSpec.part("head");
        check(head != null, "head 部件存在");
        eq(32, head.uvWidth(), "head UV 宽 = 2*8+2*8 = 32");
        eq(16, head.uvHeight(), "head UV 高 = 8+8 = 16");
        var skirt = MaidModelSpec.part("skirt");
        eq(44, skirt.uvWidth(), "skirt UV 宽 = 2*12+2*10 = 44");
        eq(16, skirt.uvHeight(), "skirt UV 高 = 6+10 = 16");
        check(MaidModelSpec.part("不存在") == null, "未知部件返回 null");
        check(MaidModelSpec.part("handL") != null, "build163: handL 手部件存在");
        check(MaidModelSpec.part("handR") != null, "build163: handR 手部件存在");
        check(MaidModelSpec.part("backpack") != null, "build163: backpack 背包部件存在");
        Set<String> names = new HashSet<>();
        boolean unique = true;
        for (var p : MaidModelSpec.PARTS) if (!names.add(p.name())) unique = false;
        eq(parts, names.size(), "部件名全部唯一");
        check(unique, "无重复部件名");
        for (var p : MaidModelSpec.PARTS) {
            check(p.texU() + p.uvWidth() <= 64 && p.texV() + p.uvHeight() <= 64,
                    "UV 在 64x64 内: " + p.name());
        }

        // 3) 贴图区域导出（供 gen_maid_texture.py 生成精确对齐的 PNG）
        var regions = MaidModelSpec.textureRegions();
        eq(parts, regions.size(), "导出 " + parts + " 个贴图区域");
        boolean shapeOk = regions.stream().allMatch(r -> {
            String[] f = r.split(",");
            return f.length == 6 && f[5].matches("#[0-9A-Fa-f]{6}");
        });
        check(shapeOk, "每个区域含 (name,u,v,uvW,uvH,#RRGGBB) 六字段");

        // 4) 姿态 → 1.12.2 关节角
        eq(MaidModelSpec.Pose.WORK, MaidModelSpec.poseOf("WORK"), "poseName WORK → WORK");
        eq(MaidModelSpec.Pose.PANIC, MaidModelSpec.poseOf("PANIC"), "poseName PANIC → PANIC");
        eq(MaidModelSpec.Pose.IDLE, MaidModelSpec.poseOf("不存在的姿态"), "未知姿态回落 IDLE");
        eq(MaidModelSpec.Pose.IDLE, MaidModelSpec.poseOf(null), "null 姿态回落 IDLE");
        for (var pose : MaidModelSpec.Pose.values()) {
            Map<String, MaidModelSpec.Angles> a = MaidModelSpec.poseAngles(pose, 1.0F, 0.5F, 20.0F);
            eq(parts, a.size(), "姿态 " + pose + " 覆盖全部 " + parts + " 部件");
            boolean finite = a.values().stream().allMatch(v ->
                    Float.isFinite(v.x()) && Float.isFinite(v.y()) && Float.isFinite(v.z()));
            check(finite, "姿态 " + pose + " 关节角均为有限值");
            // build163: 手必须跟随同侧手臂角度，否则 WORK/PANIC 时手会脱节。
            eq(a.get("armL"), a.get("handL"), "姿态 " + pose + " 左手跟随左臂");
            eq(a.get("armR"), a.get("handR"), "姿态 " + pose + " 右手跟随右臂");
        }
        check(MaidModelSpec.poseAngles(MaidModelSpec.Pose.WORK, 1, 1, 0)
                .get("armL").x() < -0.5F, "WORK 姿态手臂前伸");
        check(MaidModelSpec.poseAngles(MaidModelSpec.Pose.PANIC, 1, 1, 0)
                .get("armL").x() < -2.0F, "PANIC 姿态双臂上举");
        check(MaidModelSpec.poseAngles(MaidModelSpec.Pose.REST, 0, 0, 0)
                .get("head").x() > 0.3F, "REST 姿态低头");
        check(MaidModelSpec.poseAngles(MaidModelSpec.Pose.REST, 0, 0, 0)
                .get("legL").x() < -0.5F, "REST 姿态坐姿屈腿");
        check(MaidModelSpec.poseAngles(MaidModelSpec.Pose.RIDE, 0, 0, 0)
                .get("legL").x() < -1.0F, "RIDE 姿态腿前伸");
        float walkL = MaidModelSpec.poseAngles(MaidModelSpec.Pose.WALK, 1, 1, 0)
                .get("armL").x();
        float walkR = MaidModelSpec.poseAngles(MaidModelSpec.Pose.WALK, 1, 1, 0)
                .get("armR").x();
        check(walkL * walkR < 0, "WALK 姿态双臂反相摆动");
        check(MaidModelSpec.poseAngles(MaidModelSpec.Pose.JOY, 0, 0, 20)
                .get("skirt").z() != 0, "JOY 姿态裙摆摆动");
        // v70：乞食姿态必须真的解析得到，且与 JOY 有可区分的关节角
        eq(MaidModelSpec.Pose.BEG, MaidModelSpec.poseOf("BEG"), "poseName BEG → BEG");
        check(MaidModelSpec.poseAngles(MaidModelSpec.Pose.BEG, 0, 0, 10)
                .get("armL").x() < -1.0F, "BEG 姿态双臂前伸");
        check(MaidModelSpec.poseAngles(MaidModelSpec.Pose.BEG, 0, 0, 10)
                .get("head").x() < 0, "BEG 姿态抬头看主人");

        System.out.println("  小计: " + passed + " 通过 / " + failed + " 失败");
        return failed;
    }
}
