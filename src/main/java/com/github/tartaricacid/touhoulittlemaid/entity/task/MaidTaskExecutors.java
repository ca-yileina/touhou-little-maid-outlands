package com.github.tartaricacid.touhoulittlemaid.entity.task;

import com.github.tartaricacid.touhoulittlemaid.bridge.FarmersFutureDelight;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidTaskIds;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * <b>任务 id → 执行器工厂</b>。
 *
 * <p>21 个任务里，几个是同一个动作的不同载体，共用同一个实现类：
 * <ul>
 *   <li>5 个攻击任务（{@code attack / crossbow_attack / danmaku_attack /
 *       ranged_attack / trident_attack}）→ {@link AttackTaskExecutor}。
 *       1.12.2 没有弩/三叉戟，远程与近战都退化为「持械靠近并造成伤害」。</li>
 *   <li>5 个耕作任务（{@code farm / grass / melon / sugar_cane / cocoa}）
 *       → {@link FarmTaskExecutor}。</li>
 * </ul>
 *
 * <p><b>为什么是工厂而不是单例</b>：执行器内部有 {@code target} / {@code cooldown}
 * 这类每只女仆独立的状态。若共用单例，A 女仆的攻击冷却会让 B 女仆站着不动。
 * 因此 {@link #create} 每次返回新实例，由 {@code EntityMaid} 按任务 id 缓存。
 *
 * <p>v21 补上 4 个只依赖原生方块/物品的任务：灭火、火把、扫雪、空闲。
 * v30 再补齐「喂主人」与「钓鱼」两个执行器，并把 5 个农活任务拆成独立模式。
 * v42 起 {@code board_games} 也接入了真实执行器（找棋盘 → 坐下 → 好感度）。
 * build213 起 {@code honey} 通过 {@link #registerContentBridges()} 在 FFD 蜂巢
 * 真实注册后接入 {@link HoneyTaskExecutor}（剪刀取蜂巢 / 玻璃瓶取蜂蜜）；
 * FFD 缺席时该 id 依旧不注册，保持「切了任务但不干活」的诚实空实现。
 */
public final class MaidTaskExecutors {

    private static final Map<String, Supplier<MaidTaskExecutor>> FACTORY = new LinkedHashMap<>();
    /** addon id 合法性：namespace:path 或 无命名空间的 legacy 形式（对齐 backport.5）。 */
    private static final Pattern ADDON_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9/._-]+");
    private static final Pattern LEGACY_ID = Pattern.compile("[a-z0-9/._-]+");
    private static final String BUILTIN_PREFIX = "touhou_little_maid:";
    private static boolean bootstrapped;

    private MaidTaskExecutors() { }

    public static synchronized void bootstrap() {
        if (bootstrapped) return;
        bootstrapped = true;

        for (String id : new String[]{
                "attack", "crossbow_attack", "danmaku_attack", "ranged_attack", "trident_attack"}) {
            // v42：把模式 id 传给执行器，远程任务才会用箭矢/弹幕而不是贴脸砍
            FACTORY.put(id, () -> new AttackTaskExecutor(id));
        }
        for (String id : new String[]{"farm", "grass", "melon", "sugar_cane", "cocoa"}) {
            final String mode = id;
            // v30：每个农活任务拿自己的模式实例，扫描/补种判定不再串味
            FACTORY.put(id, () -> new FarmTaskExecutor(mode));
        }
        FACTORY.put("shears", ShearTaskExecutor::new);
        FACTORY.put("milk", MilkTaskExecutor::new);
        // v30：feed 是「喂主人」，此前错挂到喂动物执行器上；fishing 也从空实现补上
        FACTORY.put("feed", FeedOwnerTaskExecutor::new);
        FACTORY.put("feed_animal", FeedAnimalTaskExecutor::new);
        FACTORY.put("fishing", FishingTaskExecutor::new);
        // 以下四项在 v21 补齐：都只依赖 1.12.2 原生方块/物品，不需要未移植的实体
        FACTORY.put("extinguishing", ExtinguishTaskExecutor::new);
        FACTORY.put("torch", TorchTaskExecutor::new);
        FACTORY.put("snow", SnowTaskExecutor::new);
        // 空闲是「设计上不干活」，与「没实现」区分开，所以也注册
        FACTORY.put("idle", IdleTaskExecutor::new);
        // v42：棋盘任务。方块（gomoku / cchess / wchess）本轮已移植，
        // 女仆会自己走到棋盘旁坐下；build211 起落座后与主人对局，应手由棋盘方块实体计算
        // （见 BoardGamesTaskExecutor 与 block/TileEntity*Chess）。
        FACTORY.put("board_games", BoardGamesTaskExecutor::new);
    }

    /**
     * <b>内容桥接注册</b>（build213）—— 在 Forge 物品注册表填充完成后调用
     * （{@code TouhouLittleMaid#onInit}）。部分执行器依赖外部 Mod 的真实注册项，
     * 过早调用会拿不到物品而被误判为「Mod 未安装」。
     *
     * <p>目前接入 FFD 采蜜：只有 {@link FarmersFutureDelight#enableHoneyHarvest()}
     * 确认蜂巢 TileEntity 与 honeycomb/honey_bottle 都可用时才注册 {@code honey}。
     * 幂等——重复调用不会重复注册。
     */
    public static synchronized void registerContentBridges() {
        bootstrap();
        if (FarmersFutureDelight.enableHoneyHarvest() && !FACTORY.containsKey("honey")) {
            FACTORY.put("honey", HoneyTaskExecutor::new);
        }
    }

    /** 为某只女仆新建一个该任务的执行器；未实现的任务返回 {@code null}。 */
    public static MaidTaskExecutor create(String taskId) {
        if (taskId == null) return null;
        bootstrap();
        Supplier<MaidTaskExecutor> supplier = FACTORY.get(taskId);
        return supplier == null ? null : supplier.get();
    }

    /**
     * <b>附属(addon)扩展点</b>：注册一个自定义任务执行器（build192）。
     *
     * <p>上游靠 {@code TaskManager.add/register} 让附属注入新任务；本工程此前
     * {@code FACTORY} 是私有硬编码表，附属无从下手。此方法是最小、安全的开放口：
     * <ul>
     *   <li>允许在 bootstrap 前或后调用（附属多在 {@code postInit} 注册）；</li>
     *   <li>{@code synchronized} 与 {@link #create} 的 bootstrap 互斥，避免并发改写；</li>
     *   <li>内置任务 id 一律拒绝覆盖，附属不能破坏核心功能；</li>
     *   <li>工厂每次返回新实例（见类注释），满足「每只女仆独立状态」契约。</li>
     * </ul>
     *
     * <p>注意：这只是执行器注册。一个新任务要真正可选用，附属还需自行提供
     * 任务图标/本地化键（走上游同款的 registry），并把 {@code taskId} 写进女仆 NBT。
     * 完整的 {@code ILittleMaid} 14 点等价 API 属更大工程，见项目附带的 addon 评估。
     *
     * @return true 注册成功；false 表示 id 非法或与内置任务冲突
     */
    public static synchronized boolean register(String taskId, Supplier<MaidTaskExecutor> factory) {
        if (taskId == null || taskId.length() > 16383 || factory == null) return false;
        // 对齐 backport.5：拒绝合法字符之外的 id，防止 addon 注入畸形 id。
        if (!ADDON_ID.matcher(taskId).matches() && !LEGACY_ID.matcher(taskId).matches()) return false;
        bootstrap();
        // 命名空间归一化：addon 用 touhou_little_maid:attack 也不能绕过内置冲突检测。
        if (FACTORY.containsKey(taskId) || MaidTaskIds.BY_ID.containsKey(canonicalId(taskId))) return false;
        FACTORY.put(taskId, factory);
        return true;
    }

    /** 去掉内置命名空间前缀，返回可用于内置冲突判定的裸 id。 */
    private static String canonicalId(String id) {
        if (id != null && id.startsWith(BUILTIN_PREFIX)) {
            String path = id.substring(BUILTIN_PREFIX.length());
            if (MaidTaskIds.BY_ID.containsKey(path)) return path;
        }
        return id;
    }

    public static boolean has(String taskId) {
        bootstrap();
        return taskId != null && FACTORY.containsKey(taskId);
    }

    public static int count() {
        bootstrap();
        return FACTORY.size();
    }

    public static String oneLine() {
        bootstrap();
        return FACTORY.size() + " 任务执行器";
    }

    /** 供自检使用：某只女仆当前任务是否有执行器。 */
    public static boolean canWork(EntityMaid maid) {
        return maid != null && has(maid.getTaskId());
    }
}
