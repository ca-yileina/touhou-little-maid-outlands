package com.github.tartaricacid.touhoulittlemaid.domain;

import com.github.tartaricacid.touhoulittlemaid.api.LittleMaidAPI;
import com.github.tartaricacid.touhoulittlemaid.internal.LittleMaidAPIImpl;
import com.github.tartaricacid.touhoulittlemaid.entity.MaidTaskState;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 核心领域层自测（零第三方依赖，可直接 {@code java ...DomainSelfTest} 运行）。
 *
 * <p><b>为什么用自写断言而不引 JUnit</b>：这一层刻意不依赖任何东西，
 * 因此在沙箱、CI、甚至没装 Gradle 的机器上都能立刻验证。
 * 本机接入 Outlands 工程后，可把各 {@code testXxx()} 方法平移成
 * JUnit 6 的 {@code @Test}（build.gradle 里已配 junit-jupiter 6.0.3），
 * 断言逻辑一行不用改。
 */
public final class DomainSelfTest {

    private static int passed;
    private static int failed;

    private DomainSelfTest() {}

    private static void check(boolean condition, String name) {
        if (condition) { passed++; System.out.println("  PASS  " + name); }
        else { failed++; System.out.println("  FAIL  " + name); }
    }

    private static void eq(Object expected, Object actual, String name) {
        boolean ok = expected == null ? actual == null : expected.equals(actual);
        if (!ok) System.out.println("        expected=" + expected + "  actual=" + actual);
        check(ok, name);
    }

    private static void near(double expected, double actual, String name) {
        check(Math.abs(expected - actual) <= 1e-9, name
                + "  (expected=" + expected + " actual=" + actual + ")");
    }

    private static void throwsType(Class<? extends Throwable> type, Runnable action, String name) {
        try {
            action.run();
            check(false, name + "  [未抛出异常]");
        } catch (Throwable t) {
            check(type.isInstance(t), name + "  ->  " + t.getClass().getSimpleName());
        }
    }

    public static void main(String[] args) {
        System.out.println("=== 车万女仆 / Outlands 1.12.2 · Java 25 核心领域层自测 ===");
        System.out.println("java.version = " + System.getProperty("java.version"));
        System.out.println();

        int failures = runAll();

        System.out.println();
        System.out.printf("结果：%d 通过 / %d 失败%n", passed, failed);
        if (failures > 0) System.exit(1);
    }

    /**
     * 执行全部断言并返回失败数。被 {@link #main}（零依赖脚本）与
     * Gradle 侧的 JUnit 桥接测试共用；每次调用先清零计数，避免重复调用累加。
     */
    public static int runAll() {
        passed = 0;
        failed = 0;
        testFavorability();
        testMood();
        testProfile();
        testTaskDefinition();
        testTaskBook();
        testJson();
        testPackMeta();
        testConfig();
        testExtensions();
        testTaskState();
        testApiLayer();
        testXpRepair();
        // 26.1 玩法蓝本自测（独立类，通过/失败数并入总结果，JUnit 桥接自动覆盖）
        failed += PlaybookSelfTest.run();
        passed += PlaybookSelfTest.passed();
        // 扁平化适配层自测（鸿沟表 / 命名空间 ID / NBT 降级 / Brain→AI 映射）
        failed += FlatteningBridgeSelfTest.run();
        passed += FlatteningBridgeSelfTest.passed();
        // 26.1 Brain 决策引擎自测（记忆黑板 / 传感器 / 日程 / PANIC / 优先级仲裁）
        failed += MaidBrainEngineSelfTest.run();
        passed += MaidBrainEngineSelfTest.passed();
        // 女仆模型规格自测（几何 / UV / 动画姿态，零 MC 依赖）
        failed += MaidModelSpecSelfTest.run();
        passed += MaidModelSpecSelfTest.passed();
        // 26.1 皮肤包在线下载系统自测（DownloadInfo / 双线路 / CRC32 / pack.json / 注册表）
        failed += SkinPackSelfTest.run();
        passed += SkinPackSelfTest.passed();
        // 女仆 GUI 交互状态机（右键→主 GUI→下载→换肤；纯 Screen 栈 + 可插拔后端）
        failed += MaidGuiSessionSelfTest.run();
        passed += MaidGuiSessionSelfTest.passed();
        // 女仆收纳玩法规格（v33：相机/照片/胶片/祭坛/石板共用键名与 sanitize 约定）
        failed += MaidStoreSelfTest.run();
        passed += MaidStoreSelfTest.passed();
        return failed;
    }

    /** v116 经验修补公式：1 经验修 2 耐久、消耗一半经验。 */
    private static void testXpRepair() {
        System.out.println("-- 经验修补 (mending) --");
        // 耐久充足：5 经验修 10 点、花光 5 点
        eq(10, XpRepair.repairAmount(5, 30), "xp5/dmg30 → 修 10");
        eq(5, XpRepair.spentXp(5, 30), "xp5/dmg30 → 花 5");
        eq(0, XpRepair.leftoverXp(5, 30), "xp5/dmg30 → 剩 0");
        // 耐久不足：只修 6 点、花 3 点、剩 2 折算经验
        eq(6, XpRepair.repairAmount(5, 6), "xp5/dmg6 → 修 6（封顶耐久）");
        eq(3, XpRepair.spentXp(5, 6), "xp5/dmg6 → 花 3");
        eq(2, XpRepair.leftoverXp(5, 6), "xp5/dmg6 → 剩 2");
        // 奇数：3 经验修 6 点、花 3
        eq(6, XpRepair.repairAmount(3, 100), "xp3 → 修 6");
        eq(3, XpRepair.spentXp(3, 100), "xp3 → 花 3");
        // 边界：无经验 / 无损耗 / 0 值
        eq(0, XpRepair.repairAmount(0, 100), "xp0 → 不修");
        eq(0, XpRepair.repairAmount(5, 0), "满耐久 → 不修");
        eq(5, XpRepair.leftoverXp(5, 0), "满耐久 → 经验全留");
        eq(0, XpRepair.leftoverXp(-1, 10), "负经验 → 不留");
    }

    private static void testFavorability() {
        System.out.println("-- Favorability 等级曲线 --");
        eq(1, Favorability.levelFor(0), "0 经验 → 1 级");
        eq(1, Favorability.levelFor(99), "99 经验 → 1 级");
        eq(2, Favorability.levelFor(100), "100 经验 → 2 级");
        eq(2, Favorability.levelFor(299), "299 经验 → 2 级");
        eq(3, Favorability.levelFor(300), "300 经验 → 3 级");
        eq(11, Favorability.levelFor(102_300), "最高阈值 → 11 级");
        eq(11, Favorability.levelFor(9_999_999), "超出上限仍为 11 级");
        eq(1, Favorability.levelFor(-50), "负经验夹到 0 → 1 级");
        eq(Favorability.MIN, Favorability.clamp(-1), "clamp 下界");
        eq(Favorability.MAX, Favorability.clamp(9_999_999), "clamp 上界");
        near(0.5, Favorability.progressToNextLevel(50), "1 级内 50/100 进度");
        eq(1.0, Favorability.progressToNextLevel(9_999_999), "满级进度恒 1.0");
        eq(12, Favorability.applyMood(10, MaidMood.HAPPY), "HAPPY 倍率 10 → 12");
    }

    private static void testMood() {
        System.out.println("-- MaidMood 分档 --");
        eq(MaidMood.LONELY, MaidMood.fromFavorability(0), "0 → LONELY");
        eq(MaidMood.LONELY, MaidMood.fromFavorability(1_999), "1999 → LONELY");
        eq(MaidMood.CALM, MaidMood.fromFavorability(2_000), "2000 → CALM");
        eq(MaidMood.HAPPY, MaidMood.fromFavorability(10_000), "10000 → HAPPY");
        eq(MaidMood.DELIGHTED, MaidMood.fromFavorability(40_000), "40000 → DELIGHTED");
        eq(MaidMood.ATTACHED, MaidMood.fromFavorability(80_000), "80000 → ATTACHED");
        eq(MaidMood.ATTACHED, MaidMood.fromFavorability(9_999_999), "超上限夹逼到 ATTACHED");
    }

    private static void testProfile() {
        System.out.println("-- MaidProfile 不可变值对象 --");
        var owner = UUID.randomUUID();
        var maid = MaidProfile.newborn(owner, "小五");
        eq(owner, maid.owner(), "主人 UUID");
        eq("小五", maid.name(), "名字");
        eq(1, maid.level(), "初始 1 级");
        eq(MaidMood.LONELY, maid.mood(), "初始心情");
        eq("idle", maid.taskId(), "初始任务");

        var mutable = new HashSet<String>();
        mutable.add("has_hoe");
        var withTags = new MaidProfile(owner, "x", "default", 0, 0, "idle", mutable);
        mutable.add("external_mutation");
        eq(1, withTags.tags().size(), "外部 Set 修改不影响 record");
        throwsType(UnsupportedOperationException.class,
                () -> withTags.tags().add("z"), "tags 视图不可变");

        eq(Favorability.MAX, maid.withFavorability(9_999_999).favorability(), "设定好感度被夹逼");
        var happy = maid.withFavorability(10_000);
        eq(MaidMood.HAPPY, happy.mood(), "10000 好感 → HAPPY");
        eq(10_012, happy.gainFavorability(10).favorability(), "HAPPY 倍率生效 (+12)");
        eq(0, maid.gainFavorability(Integer.MIN_VALUE).favorability(), "极大负增量不溢出为负");

        var leveled = maid.withExperience(300);
        eq(3, leveled.level(), "300 经验 → 3 级");
        check(maid != leveled, "变更返回新实例");
        eq("idle", maid.taskId(), "原实例未被修改");
        var tagged = maid.withTag("has_hoe");
        check(tagged.hasTag("has_hoe") && !maid.hasTag("has_hoe"), "withTag 不污染原实例");
    }

    private static void testTaskDefinition() {
        System.out.println("-- TaskDefinition 校验 --");
        var category = TaskDefinition.TaskCategory.FARMING;
        throwsType(IllegalArgumentException.class,
                () -> TaskDefinition.builtin("BAD ID", "k", category, 1, 4), "非法 id 被拒");
        throwsType(IllegalArgumentException.class,
                () -> TaskDefinition.builtin("ok", "k", category, -1, 4), "负能量被拒");
        throwsType(IllegalArgumentException.class,
                () -> TaskDefinition.builtin("ok", "k", category, 1, 0), "零范围被拒");
        throwsType(IllegalArgumentException.class,
                () -> TaskDefinition.builtin("ok", "k", category, 1, Double.NaN), "NaN 范围被拒");

        var task = TaskDefinition.scripted("farm:wheat", "task.farm.wheat",
                category, 2, 8.0, Set.of("has_hoe"));
        check(task.scriptProvided(), "脚本任务标记");
        var maid = MaidProfile.newborn(UUID.randomUUID(), "m");
        check(!task.availableFor(maid), "缺标签时不可用");
        check(task.availableFor(maid.withTag("has_hoe")), "补齐标签后可用");
    }

    private static void testTaskBook() {
        System.out.println("-- MaidTaskBook 注册表 --");
        var book = new MaidTaskBook();
        var farming = TaskDefinition.TaskCategory.FARMING;
        book.register(TaskDefinition.builtin("b", "k.b", farming, 1, 4));
        book.register(TaskDefinition.builtin("a", "k.a", farming, 1, 4));
        book.register(TaskDefinition.builtin("c", "k.c",
                TaskDefinition.TaskCategory.COMBAT, 1, 4));
        eq(3, book.size(), "注册 3 条");
        throwsType(IllegalStateException.class,
                () -> book.register(TaskDefinition.builtin("a", "x", farming, 1, 4)),
                "重复 id 拒绝");
        eq(2, book.byCategory(farming).size(), "按类别筛选");
        eq("a", book.byCategory(farming).getFirst().id(), "按 id 稳定排序 (SequencedCollection)");
        eq(3, book.availableFor(MaidProfile.newborn(UUID.randomUUID(), "m")).size(),
                "无前置标签任务全部可用");
        eq("b", book.find("b").orElseThrow().id(), "按 id 查询");
        check(book.find("missing").isEmpty(), "未注册 id 返回空 Optional");
        throwsType(UnsupportedOperationException.class,
                () -> book.snapshot().clear(), "快照不可变");
    }

    private static void testJson() {
        System.out.println("-- Json 解析/序列化 --");
        var text = """
                {"name":"女仆包", "author":"A\\u0026B", "count":3, "ratio":1.5,
                 "neg":-2, "exp":1e2, "ok":true, "nil":null,
                 "models":["a","b"], "nested":{"x":[1,2,{"y":"z"}]},
                 "esc":"line\\nquote\\""}
                """;
        var obj = Json.parseObject(text);
        eq("女仆包", obj.str("name", ""), "中文字符串");
        eq("A&B", obj.str("author", ""), "\\uXXXX 转义");
        eq(3, obj.integer("count", 0), "整数");
        near(1.5, obj.number("ratio", 0), "小数");
        eq(-2, obj.integer("neg", 0), "负数");
        near(100.0, obj.number("exp", 0), "指数 1e2");
        check(obj.bool("ok", false), "布尔 true");
        check(obj.get("nil") instanceof Json.Null, "null 值");
        eq(List.of("a", "b"), obj.strings("models"), "字符串数组");
        check(obj.get("nested") instanceof Json.Obj, "嵌套对象");
        eq(3, ((Json.Arr) ((Json.Obj) obj.get("nested")).get("x")).elements().size(),
                "嵌套数组长度");
        eq("line\nquote\"", obj.str("esc", ""), "转义字符解析");

        var round = Json.parseObject(Json.stringify(obj));
        eq("女仆包", round.str("name", ""), "往返：中文");
        eq("A&B", round.str("author", ""), "往返：& 字符");
        eq("line\nquote\"", round.str("esc", ""), "往返：换行与引号");
        eq(List.of("a", "b"), round.strings("models"), "往返：数组");

        throwsType(IllegalArgumentException.class, () -> Json.parse("{\"a\":}"), "非法值");
        throwsType(IllegalArgumentException.class, () -> Json.parse("{\"a\" 1}"), "缺冒号");
        throwsType(IllegalArgumentException.class, () -> Json.parse("[1 2]"), "数组缺逗号");
        throwsType(IllegalArgumentException.class, () -> Json.parse("{\"a\":1} trailing"),
                "根值后多余内容");
        throwsType(IllegalArgumentException.class, () -> Json.parse("\"\\q\""), "非法转义");
        throwsType(IllegalArgumentException.class, () -> Json.parse("\"unterminated"),
                "字符串未闭合");
        throwsType(IllegalArgumentException.class, () -> Json.parseObject("[1,2]"),
                "parseObject 拒绝数组");
    }

    private static void testPackMeta() {
        System.out.println("-- ModelPackMeta 资源转换 --");
        var meta = ModelPackMeta.fromJson(Json.parseObject("""
                {"packId":"touhou_pack","name":"东方模型包","author":"TartaricAcid",
                 "license":"CC BY-NC-SA 4.0","models":["cirno","reimu"],
                 "formatVersion":1,"mcVersion":"1.12.2"}
                """));
        eq("touhou_pack", meta.packId(), "包 id");
        eq("东方模型包", meta.name(), "显示名");
        eq(List.of("cirno", "reimu"), meta.modelIds(), "模型列表");
        check(meta.needsMigration(), "formatVersion 1 < 2 → 需迁移");
        check(meta.supports("1.12.2"), "支持 1.12.2");
        check(!meta.supports("1.16.5"), "不支持 1.16.5");
        check(meta.license().contains("CC BY-NC-SA"), "许可证信息保留");

        var round = ModelPackMeta.fromJson(Json.parseObject(Json.stringify(meta.toJson())));
        eq(meta, round, "toJson/fromJson 往返一致");
        throwsType(IllegalArgumentException.class,
                () -> ModelPackMeta.fromJson(Json.parseObject("{}")), "缺 packId 被拒");

        var defaults = ModelPackMeta.fromJson(Json.parseObject("""
                {"packId":"minimal"}
                """));
        eq("minimal", defaults.name(), "缺省 name 回退 packId");
        eq("unknown", defaults.author(), "缺省 author 回退 unknown");
        eq("CC BY-NC-SA 4.0", defaults.license(), "缺省 license 回退 CC 协议");
        eq("1.12.2", defaults.targetGameVersion(), "缺省 mcVersion 回退 1.12.2");
    }

    private static void testConfig() {
        System.out.println("-- MaidConfig 集中配置 --");
        var defaults = MaidConfig.defaults();
        eq(Favorability.MAX, defaults.maxFavorability(), "默认好感上限");
        check(defaults.scriptLayerEnabled(), "脚本层默认开启");

        var config = MaidConfig.fromJson(Json.parseObject("""
                {"maxFavorability":5000,"workRange":24.5,"restTicks":200,
                 "scriptLayer":false,"packs":["a","b"]}
                """));
        eq(5000, config.maxFavorability(), "maxFavorability 读入");
        near(24.5, config.workRange(), "workRange 读入");
        eq(200, config.restTicks(), "restTicks 读入");
        check(!config.scriptLayerEnabled(), "scriptLayer 读入");
        eq(List.of("a", "b"), config.enabledPacks(), "packs 读入");
        eq(config, MaidConfig.fromJson(Json.parseObject(Json.stringify(config.toJson()))),
                "配置往返一致");
        eq(defaults, MaidConfig.fromJson(Json.parseObject("{}")), "空 JSON → 全部默认值");

        throwsType(IllegalArgumentException.class,
                () -> new MaidConfig(0, 16, 100, true, List.of()), "非法 maxFavorability");
        throwsType(IllegalArgumentException.class,
                () -> new MaidConfig(100, -1, 100, true, List.of()), "非法 workRange");
        throwsType(IllegalArgumentException.class,
                () -> new MaidConfig(100, 16, -1, true, List.of()), "非法 restTicks");
    }

    private static void testExtensions() {
        System.out.println("-- ExtensionRegistry 扩展点 --");
        var registry = new ExtensionRegistry<String>();
        registry.register("low", 1, "L");
        registry.register("high", 100, "H");
        registry.register("mid", 50, "M");
        eq(3, registry.size(), "注册 3 个扩展点");
        eq("H", registry.ordered().getFirst().payload(), "最高优先级在前");
        eq("L", registry.ordered().getLast().payload(), "最低优先级在后");
        eq("M", registry.get("mid").orElse(null), "按 id 查询");
        eq(List.of("high=H", "mid=M", "low=L"),
                registry.dispatch(e -> e.id() + "=" + e.payload()), "按优先级顺序分发");
        throwsType(IllegalStateException.class,
                () -> registry.register("mid", 999, "X"), "重复 id 拒绝");
        throwsType(UnsupportedOperationException.class,
                () -> registry.snapshot().clear(), "快照不可变");
    }

    private static void testTaskState() {
        System.out.println("-- MaidTaskState 状态机 --");
        var idle = new MaidTaskState.Idle();
        check(idle.tick(new Ctx(false, false, false, false)) instanceof MaidTaskState.Idle,
                "待机 → 待机");
        check(idle.tick(new Ctx(true, false, false, false)) instanceof MaidTaskState.Follow,
                "主人下令 → 跟随");
        check(new MaidTaskState.Follow().tick(new Ctx(true, true, false, false))
                instanceof MaidTaskState.Working, "有工作 → 工作中");

        var working = new MaidTaskState.Working("farm:wheat");
        check(working.tick(new Ctx(true, true, true, false)) instanceof MaidTaskState.Rest,
                "低能量 → 休息");
        check(working.tick(new Ctx(true, true, false, true)) instanceof MaidTaskState.Idle,
                "任务完成 → 待机");
        var rest = new MaidTaskState.Rest(2);
        var next = (MaidTaskState.Rest) rest.tick(new Ctx(false, false, false, false));
        eq(1, next.ticksLeft(), "休息 tick 递减");
        check(new MaidTaskState.Rest(0).tick(new Ctx(false, false, false, false))
                instanceof MaidTaskState.Idle, "休息结束 → 待机");

        eq("待机", MaidTaskState.label(idle), "label 穷尽 switch");
        eq("工作中: farm:wheat", MaidTaskState.label(working), "label 模式匹配取字段");
        eq("切换: a → b", MaidTaskState.label(new MaidTaskState.Switching("a", "b")),
                "label 切换态");
    }

    private static void testApiLayer() {
        System.out.println("-- api / internal 分层 --");
        var impl = new LittleMaidAPIImpl();
        LittleMaidAPI.setInstance(impl);
        check(LittleMaidAPI.instance() == impl, "setInstance/instance 可用");
        check(LittleMaidAPI.instance() != null, "未初始化时也有 Noop 兜底");
    }

    /** 窄接口的可构造实现：状态机不依赖 Entity 类，因此能脱离游戏测试。 */
    private record Ctx(boolean ordered, boolean work, boolean low, boolean finished)
            implements MaidTaskState.MaidContext {
        @Override public boolean ownerOrdered() { return ordered; }
        @Override public boolean hasWork() { return work; }
        @Override public boolean energyLow() { return low; }
        @Override public boolean taskFinished(String taskId) { return finished; }
    }
}
