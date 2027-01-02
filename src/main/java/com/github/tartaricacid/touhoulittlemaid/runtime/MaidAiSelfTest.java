package com.github.tartaricacid.touhoulittlemaid.runtime;

import com.github.tartaricacid.touhoulittlemaid.item.ItemKappaCompass;
import com.github.tartaricacid.touhoulittlemaid.item.ItemFoxScroll;
import com.github.tartaricacid.touhoulittlemaid.world.MaidWorldData;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidMovement;
import com.github.tartaricacid.touhoulittlemaid.ai.CreeperDoctrine;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.monster.EntityCreeper;
import net.minecraft.entity.monster.EntityZombie;
import net.minecraft.entity.passive.EntityAnimal;
import net.minecraft.entity.passive.EntityChicken;
import net.minecraft.entity.passive.EntityCow;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.block.BlockDoor;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.potion.Potion;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.DamageSource;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.NonNullList;
import net.minecraft.world.World;
import net.minecraft.entity.player.EntityPlayerMP;

import net.minecraftforge.common.MinecraftForge;

import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * <b>女仆 AI 真机自检</b> —— 由环境变量 {@code TLM_AI_SELFTEST=1} 触发，
 * 在世界真正跑起来之后，用真实实体、真实导航、真实 Brain tick 跑独立场景。
 *
 * <p>为什么不用纯 Java 单测：这一轮修的全是「决策与世界的交互」——
 * 目标优先级、逃跑落点、传送、苦力怕膨胀。这些用 mock 只能证明分支被走到，
 * 证明不了「女仆真的退开了 4 格」「真的在 30 tick 内传送到主人身边」。
 *
 * <p>场景（顺序执行，每个都有独立 tick 预算）：
 * <ol>
 *   <li><b>combat_priority</b>：两只僵尸，远的先打过女仆 → 必须先打远的，
 *       而不是「谁近打谁」；</li>
 *   <li><b>melee_damage</b>：攻击任务对贴脸僵尸造成真实伤害；</li>
 *   <li><b>creeper_panic</b>：空闲女仆旁边 6 格刷苦力怕 → 进入 PANIC 且真的拉开距离；</li>
 *   <li><b>hurt_reflex</b>：低血量被重击 → 10 tick 内进入恐慌；</li>
 *   <li><b>follow_teleport</b>：主人瞬移 30 格 → 女仆在 30 tick 内出现在主人 10 格内。</li>
 * </ol>
 *
 * <p>结果只写日志，不改存档、不影响正常游戏（不设环境变量时整个类不会被注册）。
 */
public final class MaidAiSelfTest {

    private static final Logger LOG = LogManager.getLogger("TLM-ai-test");

    private static final int ARENA_RADIUS = 10;
    private static final int CASE_COUNT = 107;

    private final MinecraftServer server;
    private final int firstCase;
    private final int lastCase;
    private final List<Entity> spawned = new ArrayList<>();

    private World world;
    private EntityPlayer owner;
    private EntityMaid maid;
    private BlockPos center;

    private int caseIndex = -1;
    private int caseTick;
    private int passed;
    private int failed;
    private volatile boolean finished;

    /**
     * 看门狗：上一次服务端 tick 的墙钟时间。
     *
     * <p>v59 的真机日志里，`follow_teleport` 之后服务端整整 8 分钟没有 tick，
     * 客户端也没有任何输出 —— 跑测试的人只能干等然后杀掉进程，什么也查不到。
     * 现在停滞 6 秒就打印一次线程栈，至少能确定是「卡在渲染/暂停」还是「卡在锁上」。
     */
    private volatile long lastTickMs = System.currentTimeMillis();
    private volatile int stallReports;

    /**
     * 等玩家进服的计时（tick）。
     *
     * <p>{@code onServerStarted} 触发时整合服务端的玩家列表<b>还是空的</b> ——
     * 客户端玩家要再过几十 tick 才 join。v49 初版在这里直接放弃，
     * 于是自检永远「没有玩家，跳过」。现在最多等 2 分钟。
     */
    private int waitTicks;

    private EntityZombie zombieFar;
    private EntityZombie zombieNear;
    private EntityCreeper creeper;
    private EntityCreeper secondBlast;
    private double baseline;
    /** r40 新增战斗用例共享观测字段（每个 setup 显式重置，防跨题串状态）。 */
    private double bandExtremeDist;
    private boolean phaseSeen;
    private int switchCount;
    private int recordedSwitches;
    private net.minecraft.entity.EntityLivingBase auxTarget;
    private net.minecraft.entity.EntityLivingBase urgentTarget;
    /** r41 日常大脑用例观测字段（每个 setup 显式重置）。 */
    private com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid claimHolder;
    private String prevGoalState = "-";
    private long milkCaseT = -1;
    private boolean lastPanicAct;
    private int maxNonHomeStreak;
    private int nonHomeStreak;
    private BlockPos farCakePos;
    private long pathClearStart, pathSearchStart;
    private double sumHealthStart;
    private EntityLivingBase auxSpiderA, auxSpiderB, decoyMob;
    private int followBadTicks, lockStreak, maxLockStreak;
    private final java.util.List<BlockPos> brainExtraBlocks = new java.util.ArrayList<>();
    private BlockPos ownerHome;
    private final List<EntityMaid> lifeMaids = new ArrayList<>();
    private BlockPos lifeCenter;
    private int lifeFoodBefore;

    /** case 6：累计位移，用来证明「待机漫游」真的在走，而不是原地站着。 */
    /** case 5：是否在任一 tick 观察到 FOLLOW 目标（到位后会被工作目标接回，不能只看终点）。 */
    private boolean sawFollow;
    /** case 2：是否曾进入/保持过恐慌（上游 creeper 离开 8 格后 PANIC 会自然结束）。 */
    private boolean sawPanic;
    private EntityItem blockedDrop, wantedDrop;
    private boolean sawPickup;

    /** case 8 放下的床 / case 9 立起的墙与门，用例结束后清理。 */
    private BlockPos testBed;
    private BlockPos testDoor;
    /** case 9 开始时的传送次数：用来排除「靠传送绕过墙」的假通过。 */
    private int teleportsBeforeDoor;
    /** case 9 里门第一次变成「开着」的时刻（-1 = 没观察过）。 */
    private int doorOpenTick = -1;

    private double travelled;
    private double prevX;
    private double prevZ;

    /** 是否已安装自检 / 自检是否跑完（供 AutoShot 等外部探针等待真实结束，而不是猜固定 tick）。 */
    private static volatile boolean installed;
    private static volatile boolean completed;

    /** r38：自检全部 case 跑完（或根本没装）时返回 true；探针据此决定何时截图/关服。 */
    public static boolean isCompleted() {
        return !installed || completed;
    }

    private MaidAiSelfTest(MinecraftServer server, int firstCase, int lastCase) {
        this.server = server;
        this.firstCase = firstCase;
        this.lastCase = lastCase;
    }

    /** 由 {@code TouhouLittleMaid.onServerStarted} 调用；没有环境变量时什么都不做。 */
    public static void installIfRequested(MinecraftServer server) {
        if (!"1".equals(System.getenv("TLM_AI_SELFTEST"))) return;
        int firstCase;
        int lastCase;
        try {
            firstCase = parseCaseBound(System.getenv("TLM_TEST_START"), 0);
            lastCase = parseCaseBound(System.getenv("TLM_TEST_END"), CASE_COUNT - 1);
            if (firstCase > lastCase || lastCase >= CASE_COUNT) throw new IllegalArgumentException();
        } catch (IllegalArgumentException exception) {
            LOG.error("[TLM/ai-test] 无效用例范围：起止序号须位于 0..{} 且起点不大于终点", CASE_COUNT - 1);
            if ("1".equals(System.getenv("TLM_AI_SELFTEST_EXIT"))) server.initiateShutdown();
            return;
        }
        MaidAiSelfTest test = new MaidAiSelfTest(server, firstCase, lastCase);
        completed = false;
        installed = true;
        MinecraftForge.EVENT_BUS.register(test);
        test.startWatchdog();
        LOG.info("[TLM/ai-test] enabled (TLM_AI_SELFTEST=1)");
    }

    private static int parseCaseBound(String raw, int fallback) {
        if (raw == null || raw.isEmpty()) return fallback;
        if (!raw.matches("[0-9]{1,9}")) throw new IllegalArgumentException();
        return Integer.parseInt(raw);
    }

    /**
     * 停滞检测：服务端 tick 断流 6 秒就打印一次相关线程栈。
     *
     * <p>写日志的线程不是服务端线程，因此即使服务端线程真的死锁/暂停，
     * 也一定能留下证据。
     */
    private void startWatchdog() {
        Thread thread = new Thread(() -> {
            while (!finished) {
                try {
                    Thread.sleep(2000L);
                } catch (InterruptedException e) {
                    return;
                }
                long idle = System.currentTimeMillis() - lastTickMs;
                if (idle < 6000L || stallReports >= 3) continue;
                stallReports++;
                LOG.error("[TLM/ai-test] 服务端 tick 停滞 {} ms（case={} tick={}）",
                        idle, caseIndex < 0 ? "准备中" : name(caseIndex), caseTick);
                for (var entry : Thread.getAllStackTraces().entrySet()) {
                    String n = entry.getKey().getName();
                    if (!n.equals("Server thread") && !n.equals("Client thread") && !n.equals("main")) continue;
                    LOG.error("[TLM/ai-test]   thread '{}' state={}", n, entry.getKey().getState());
                    StackTraceElement[] stack = entry.getValue();
                    for (int i = 0; i < Math.min(18, stack.length); i++) {
                        LOG.error("[TLM/ai-test]     at {}", stack[i]);
                    }
                }
            }
        }, "tlm-ai-watchdog");
        thread.setDaemon(true);
        thread.start();
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || finished) return;
        this.lastTickMs = System.currentTimeMillis();
        // build188 真机根因修复：自检把真人玩家当「主人锚点」，moveOwner 会把他
        // 瞬移到场地外（如 center+30）。真机日志里 TLMPort 在这些点「drowned」，
        // owner 一死 getOwner() 返回 null → ownerDistance=Double.MAX_VALUE →
        // 从第 4 个用例起所有依赖主人的目标（FOLLOW/WANDER/REST/door）全部饿死，
        // 6 个 FAIL 里有 5 个是这个连锁反应，而非女仆 AI 本身的问题。
        // 测试期间给主人「供氧保命」：它只是距离锚点，不需要真的会淹死/烧死。
        // 女仆的 AI 照常读它的坐标，行为与真人玩家完全一致。
        if (this.owner != null && !this.owner.isDead) {
            // 1.12.2 的生物最大空气值固定为 300，MCP stable_39 没有 getMaxAir()；
            // 与 DrownProtectBauble 的 setAir(300) 保持同一约定。
            if (this.owner.getAir() < 300) {
                this.owner.setAir(300);
            }
            this.owner.extinguish();
            this.owner.motionY = 0.0D;
        }
        // v49 的写法是 `world == null && !prepare()`，而 prepare() 一进门就
        // `this.world = server.getWorld(0)` —— 玩家还没进服时返回 false，
        // 但 world 已经被赋值，于是下一 tick 直接跳过 prepare，
        // 再被 `maid == null` 挡回去，自检永久卡死（真机日志里确实一条用例都没跑）。
        // 改成「没有女仆就尝试准备」，准备失败就等下一 tick。
        if (this.maid == null || this.maid.isDead) {
            if (!prepare()) return;
        }

        if (caseIndex < 0) {
            nextCase();
            return;
        }

        caseTick++;
        Boolean verdict = check(caseIndex, caseTick);
        if (verdict != null) {
            record(caseIndex, verdict);
            nextCase();
            return;
        }
        if (caseTick > budget(caseIndex)) {
            record(caseIndex, false);
            nextCase();
        }
    }

    // ------------------------------------------------------------------
    // 场地与主体
    // ------------------------------------------------------------------

    private boolean prepare() {
        World w = server.getWorld(0);
        if (w == null) return false;
        var players = server.getPlayerList().getPlayers();
        if (players.isEmpty()) {
            if (++waitTicks == 1) {
                LOG.info("[TLM/ai-test] 世界已就绪，等待玩家进服…");
            }
            if (waitTicks > 2400) {
                LOG.warn("[TLM/ai-test] 等待玩家超时 2 分钟，跳过");
                finished = true;
            }
            return false;
        }
        this.owner = players.get(0);
        // 只有真正要搭场地时才认领世界，避免半初始化状态
        this.world = w;
        this.world.setWorldTime(18000L);      // 夜晚：僵尸不会日晒起火
        this.world.setRainStrength(0.0F);
        // 关掉自然刷怪。场地是 21×21 的石头平台，夜里会自己刷僵尸/骷髅，
        // 女仆在 heal_self / sleep_in_bed 期间被它们吓得切进 FLEE ——
        // v60~v62 三次结果各不相同，全是这个随机刷怪造成的。
        this.world.getGameRules().setOrCreateGameRule("doMobSpawning", "false");

        this.center = buildArena(owner.getPosition().add(0, 0, 8));
        this.ownerHome = owner.getPosition();

        this.maid = new EntityMaid(world);
        this.maid.setPosition(center.getX() + 0.5D, center.getY(), center.getZ() + 0.5D);
        this.maid.setOwnerId(owner.getUniqueID());
        this.maid.setTamed(true);
        this.maid.setCustomNameTag("AI-test");
        this.maid.setFavorability(0);
        this.maid.setTaskId("idle");
        this.world.spawnEntity(maid);
        LOG.info("[TLM/ai-test] arena={} maid={} owner={} seed={} range={}..{}",
                center, maid.getUniqueID(), owner.getName(), world.getSeed(), firstCase, lastCase);
        // 谁在这只女仆身上挂 AI？真机里门会「自己开」，而本项目只有 MaidDoors
        // 会调 toggleDoor —— 说明还有别的 AI 在跑。把任务表打出来，一眼看穿。
        for (net.minecraft.entity.ai.EntityAITasks.EntityAITaskEntry entry : maid.tasks.taskEntries) {
            LOG.info("[TLM/ai-test]   ai task p{} = {}", entry.priority, entry.action.getClass().getName());
        }
        return true;
    }

    /**
     * 移动主人。假玩家不能走 {@code setPositionAndUpdate} —— 那条路径会向
     * 一个没有 channel 的假连接发 S18 包，直接 NPE；真人玩家才需要它来避免回弹。
     */
    private void moveOwner(double x, double y, double z) {
        if (owner == null) return;
        if (owner instanceof EntityPlayerMP mp && !(owner instanceof net.minecraftforge.common.util.FakePlayer)) {
            mp.setPositionAndUpdate(x, y, z);
        } else {
            owner.setPosition(x, y, z);
        }
    }

    /** 把测试场地整成 21×5×21 的空气 + 干燥石地板，避免地形/水影响寻路。
     *
     * <p>build188 真机根因：旧版用 {@code getTopSolidOrLiquidBlock} 取到的 ground
     * 若落在水面（临海/河边出生点），铺的石地板在水下、四周石墙又只有 3 格高，
     * 外部的水会流进场地。女仆站在水里 {@code onGround=false}、Y 一路被上浮逻辑
     * 推高（真机诊断 pos.y 46→62、below=minecraft:water），PathNavigateGround 的
     * {@code canNavigate()} 因此失败 → 所有导航用例恒定 {@code noPath=true}，
     * 6 个 FAIL 全是这一个环境问题，与女仆 AI 逻辑无关。
     *
     * <p>修复：地基统一取「地表最高实体块 + 1」，即在任何水面/地形之上；
     * 场地连同外圈一圈先用石头填实到地基高度（挤出水），再在场地内清出空气；
     * 四周石墙抬到 5 格高并额外加一圈外沿，彻底挡住流动的水。
     */
    private BlockPos buildArena(BlockPos base) {
        // 地面站立层 = ground：女仆脚在 ground，脚下地板是 ground.down()。
        // 取地表最高方块再抬 2 格，保证地板顶面高于任何水面，场地绝对干燥。
        int topBlockY = world.getHeight(base.getX(), base.getZ()) - 1;
        // r38：基准至少抬到 y=5。getHeight 在区块尚未就绪时会返回 0 → 场地落到 y=1，
        // 之后 direct_step_ground_safety 回填 floor.down()（y=-1）会跨出世界底而恒失败
        // （该用例偶发 FAIL 的根因）。不能再抬高到 12：会把主人移到场外平地时
        // 与场地形成 8 格落差，follow_preempts_work 等用例反而失败。
        BlockPos ground = new BlockPos(base.getX(), Math.max(topBlockY + 2, 5), base.getZ());
        int R = ARENA_RADIUS;

        // 1) 场地 + 外圈两圈：从 ground.down() 往下填实石头到 -10，挤出所有水/空洞。
        //    地板顶面就是 ground.down()+1 == ground 的下沿，女仆站在 ground 层。
        for (int dx = -R - 2; dx <= R + 2; dx++) {
            for (int dz = -R - 2; dz <= R + 2; dz++) {
                for (int dy = -1; dy >= -10; dy--) {
                    world.setBlockState(ground.add(dx, dy, dz), Blocks.STONE.getDefaultState(), 3);
                }
            }
        }
        // 2) 场地内部清出 6 格干燥空气（ground 层本身必须是空气，女仆站这里）。
        for (int dx = -R; dx <= R; dx++) {
            for (int dz = -R; dz <= R; dz++) {
                for (int dy = 0; dy <= 6; dy++) {
                    world.setBlockToAir(ground.add(dx, dy, dz));
                }
            }
        }
        // 3) 四周 6 格高石墙（含外沿一圈），把场地和外部水流彻底隔开。
        for (int dx = -R - 1; dx <= R + 1; dx++) {
            for (int dy = 0; dy <= 6; dy++) {
                world.setBlockState(ground.add(dx, dy, -R - 1), Blocks.STONE.getDefaultState(), 3);
                world.setBlockState(ground.add(dx, dy, R + 1), Blocks.STONE.getDefaultState(), 3);
            }
        }
        for (int dz = -R - 1; dz <= R + 1; dz++) {
            for (int dy = 0; dy <= 6; dy++) {
                world.setBlockState(ground.add(-R - 1, dy, dz), Blocks.STONE.getDefaultState(), 3);
                world.setBlockState(ground.add(R + 1, dy, dz), Blocks.STONE.getDefaultState(), 3);
            }
        }
        // 4) 屏障外再挖一圈排水沟，避免外部水体漫过石墙顶（6 格高已足够，这里保险）。
        return ground;
    }

    // ------------------------------------------------------------------
    // 场景
    // ------------------------------------------------------------------

    private void nextCase() {
        caseIndex = caseIndex < 0 ? firstCase : caseIndex + 1;
        caseTick = 0;
        if (caseIndex > lastCase) {
            finish();
            return;
        }
        cleanupMobs();
        sweepHostiles();
        resetMaid();
        if (caseIndex >= 38) {
            maid.brainAi().scheduler().suspend();
            maid.setHomeModeEnable(false);
            maid.setRestrictRadius(8);
            maid.motionX = maid.motionY = maid.motionZ = 0;
            maid.onGround = true;
        }
        if (caseIndex >= 55 && caseIndex < 62) {
            // 新战斗用例默认回到 WORK(ALL) + 夜晚基准时间，避免上一题改日程/时间串场
            maid.setSchedule(com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26.ALL);
            world.setWorldTime(18000L);
        }
        switch (caseIndex) {
            case 48 -> {
                maid.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, ItemStack.EMPTY);
                maid.setHeldItem(net.minecraft.util.EnumHand.OFF_HAND, ItemStack.EMPTY);
                sawMainSwing = sawOffSwing = false;
            }
            case 44, 45, 46, 47 -> setupBlast(caseIndex);
            case 49, 50, 51, 52 -> setupCreeperDoctrine(caseIndex);
            case 53 -> setupEmptyHandNoAttack();
            case 54 -> setupRangedWithSwordMelee();
            case 55 -> setupRangedHoldsIdealBand();
            case 56 -> setupRangedKitesAndShoots();
            case 57 -> setupRangedRejoinsOwner();
            case 58 -> setupNonworkSelfDefenseOnly();
            case 59 -> setupNonworkOwnerDefenseLeavesSit();
            case 60 -> setupTargetStickinessNoPingpong();
            case 61 -> setupLitCreeperRangedReengages();
            case 62 -> setupPickupClaimedNoSpin();
            case 63 -> setupWorkProbeYieldsToPickup();
            case 64 -> setupLockedWorkCooldownNoProbe();
            case 65 -> setupPanicLowWorkrangeFlees();
            case 66 -> setupPanicHomeFenceEscape();
            case 67 -> setupPanicBoundaryHysteresis();
            case 68 -> setupUnreachableHomeBacksOff();
            case 69 -> setupBlockedCakeSkipsToSecond();
            case 70, 71, 72, 73, 74, 75, 76, 77 -> setupR42Gameplay(caseIndex);
            case 78, 79, 80, 81, 82, 83, 84, 85 -> setupR44CombatCase(caseIndex);
            case 86, 88 -> setupCoveredBreathing(caseIndex == 88);
            case 87, 89 -> setupDualBlast(caseIndex == 89);
            case 90, 91, 92, 93, 94, 95 -> setupUnderwaterCase(caseIndex);
            case 96, 97, 98 -> setupLifeCase(caseIndex);
            case 99, 100, 101, 102, 103, 104, 105, 106 -> setupLifeCaseR59(caseIndex);
            case 43 -> {
                for (int z = -2; z <= 2; z++) for (int y = 0; y < 3; y++)
                    world.setBlockState(center.add(3, y, z), Blocks.STONE.getDefaultState());
                teleportsBeforeDoor = maid.teleportCount();
                sawFollow = false;
                moveOwner(center.getX() + 8.5, center.getY(), center.getZ() + 0.5);
            }
            case 25, 26, 27, 28, 29, 30, 31, 32, 33, 34, 35, 36 -> setupTransitions(caseIndex);
            case 0 -> setupCombatPriority();
            case 1 -> setupMelee();
            case 2 -> setupCreeperPanic();
            case 3 -> setupHurtReflex();
            case 4 -> setupFollowTeleport();
            case 5 -> setupFollowPreemptsWork();
            case 6 -> setupIdleWander();
            case 7 -> setupHealSelf();
            case 8 -> setupSleepInBed();
            case 9 -> setupOpenDoor();
            case 10 -> setupAttackHomeOffset();
            case 11, 12 -> setupPickup(caseIndex == 12);
            case 13 -> setupBreathing();
            case 14, 15, 16, 17, 18, 19, 20, 22, 23, 24 -> setupCombatRegression(caseIndex);
            case 21 -> {
                maid.brainAi().scheduler().suspend();
                maid.setHomeModeEnable(false);
                maid.setRestrictRadius(8);
                sawFollow = false;
                teleportsBeforeDoor = maid.teleportCount();
                moveOwner(center.getX() + 8.5D, center.getY(), center.getZ() + 0.5D);
            }
            default -> { }
        }
        LOG.info("[TLM/ai-test] case {} start", name(caseIndex));
    }

    private int budget(int index) {
        return switch (index) {
            case 0 -> 60;
            case 1 -> 420;
            case 2 -> 110;
            case 3 -> 15;
            case 5 -> 80;
            case 6 -> 300;
            case 7 -> 140;
            case 8 -> 220;
            case 9 -> 180;
            case 10 -> 180;
            case 11, 12 -> 110;
            case 13 -> 120;
            case 20 -> 150;
            case 21, 23 -> 90;
            case 43 -> 160;
            case 51 -> 110;
            case 52 -> 80;
            case 53 -> 240;
            case 54 -> 240;
            case 55 -> 110;
            case 56 -> 100;
            case 57 -> 170;
            case 58 -> 80;
            case 59 -> 90;
            case 60 -> 80;
            case 61 -> 110;
            case 62 -> 85;
            case 63 -> 160;
            case 64 -> 110;
            case 65 -> 100;
            case 66 -> 150;
            case 67 -> 110;
            case 68 -> 230;
            case 69 -> 200;
            case 70 -> 120;
            case 71 -> 120;
            case 72 -> 160;
            case 73 -> 90;
            case 74 -> 160;
            case 75 -> 70;
            case 76 -> 120;
            case 77 -> 160;
            case 78 -> 120;
            case 79 -> 150;
            case 80 -> 115;
            case 81 -> 90;
            case 82 -> 110;
            case 83 -> 240;
            case 84 -> 100;
            case 85 -> 120;
            case 86, 88 -> 120;
            case 87, 89 -> 65;
            case 90 -> 180;
            case 91 -> 220;
            case 92 -> 260;
            case 93 -> 140;
            case 94 -> 240;
            case 95 -> 80;
            case 96 -> 90;
            case 97 -> 520;
            case 98 -> 70;
            case 99, 100 -> 80;
            case 101, 102, 103, 104, 105, 106 -> 50;
            default -> 40;
        };
    }

    private String name(int index) {
        return switch (index) {
            case 0 -> "combat_priority";
            case 1 -> "melee_damage";
            case 2 -> "creeper_panic";
            case 3 -> "hurt_reflex";
            case 4 -> "follow_teleport";
            case 5 -> "follow_preempts_work";
            case 6 -> "idle_wander";
            case 7 -> "heal_self";
            case 8 -> "sleep_in_bed";
            case 9 -> "open_door";
            case 10 -> "attack_home_offset";
            case 11 -> "full_inventory_partial_pickup";
            case 12 -> "idle_work_yields_to_pickup";
            case 13 -> "breath_exclusive_and_resume";
            case 14 -> "defend_owner_mid_chase";
            case 15 -> "neutral_override";
            case 16 -> "ranged_close_hit";
            case 17 -> "no_sweep_on_rejected_hit";
            case 18 -> "release_outside_home";
            case 19 -> "blocked_visible_reselect";
            case 20 -> "unreachable_abandon";
            case 21 -> "walk_to_owner_without_teleport";
            case 22 -> "visible_before_hidden_revenge";
            case 23 -> "ranged_cooldown_while_idle";
            case 24 -> "defend_during_scan_interval";
            case 25 -> "near_creeper_before_distant_revenge";
            case 26 -> "owner_is_not_panic_target";
            case 27 -> "combat_rejoin_distant_owner";
            case 28 -> "respect_pickup_delay";
            case 29 -> "species_specific_food";
            case 30 -> "skip_breeding_cooldown";
            case 31 -> "milk_target_leaves_home";
            case 32 -> "milk_full_inventory";
            case 33 -> "work_releases_path_when_sitting";
            case 34 -> "milk_last_bucket_full_inventory";
            case 35 -> "milk_stack_and_cooldown";
            case 36 -> "combat_inside_owner_leash";
            case 37 -> "direct_step_ground_safety";
            case 38 -> "cancel_queued_repath";
            case 39 -> "discard_previous_entity_route";
            case 40 -> "diagonal_magma_corner";
            case 41 -> "teleport_reject_owner_only";
            case 42 -> "teleport_single_water_exit";
            case 43 -> "follow_detour_no_teleport";
            case 44 -> "attack_unlit_creeper";
            case 45 -> "bow_cancel_and_resume_after_fuse";
            case 46 -> "melee_survive_ignited_creeper";
            case 47 -> "melee_survive_charged_creeper";
            case 48 -> "swing_both_hands_and_release";
            case 49 -> "creeper_no_launch";
            case 50 -> "creeper_melee_kill";
            case 51 -> "creeper_ranged_standoff";
            case 52 -> "creeper_wild_terrain";
            case 53 -> "empty_hand_no_attack";
            case 54 -> "ranged_sword_falls_back_to_melee";
            case 55 -> "ranged_holds_ideal_band";
            case 56 -> "ranged_kites_and_shoots";
            case 57 -> "ranged_rejoins_owner";
            case 58 -> "nonwork_self_defense_only";
            case 59 -> "nonwork_owner_defense_leaves_sit";
            case 60 -> "target_stickiness_no_pingpong";
            case 61 -> "lit_creeper_ranged_reengages";
            case 62 -> "pickup_claimed_item_no_spin";
            case 63 -> "work_probe_yields_to_pickup";
            case 64 -> "locked_work_survives_cooldown";
            case 65 -> "panic_low_workrange_still_flees";
            case 66 -> "panic_home_fence_escape_clean_stop";
            case 67 -> "panic_boundary_hysteresis";
            case 68 -> "unreachable_home_post_backs_off";
            case 69 -> "blocked_nearest_cake_skips_to_second";
            case 70 -> "poi_negative_cache_skips_repeat_probe";
            case 71 -> "edible_ore_tag_block_is_stolen";
            case 72 -> "home_meal_falls_back_to_edible_block";
            case 73 -> "beg_extended_temptation_item";
            case 74 -> "snowball_inventory_consumption";
            case 75 -> "ride_idle_threat_reaction_clean";
            case 76 -> "feed_owner_target_lock_no_probe";
            case 77 -> "home_meal_prefers_storage_over_edible";
            case 78 -> "spider_wide_low_reach_hit";
            case 79 -> "spider_knockback_no_treadmill";
            case 80 -> "spider_wall_climber_not_chased_forever";
            case 81 -> "closer_spider_biter_switch";
            case 82 -> "nonwork_reactive_new_attacker_no_decoy";
            case 83 -> "melee_horde_clearpath_and_astar_bounded";
            case 84 -> "melee_close_horde_yields_over_follow";
            case 85 -> "nonwork_biter_not_tunnel_vision";
            case 86 -> "breath_covered_pool_side_exit";
            case 87 -> "dual_lit_creeper_escape";
            case 88 -> "breath_blocked_exit_reroutes";
            case 89 -> "mixed_lit_creeper_escape";
            case 90 -> "underwater_start_stays_at_feet";
            case 91 -> "underwater_follow_vertical_shaft";
            case 92 -> "breath_no_teleport_when_owner_far";
            case 93 -> "breath_drink_water_breathing_potion";
            case 94 -> "underwater_melee_pursuit_swims_to_target";
            case 95 -> "breath_exempt_water_breathing_buff";
            case 96 -> "picnic_mat_place_and_expand";
            case 97 -> "picnic_maid_sit_and_eat";
            case 98 -> "picnic_mat_break_cleanup";
            case 99 -> "schedule_three_slot_switch_and_radius";
            case 100 -> "schedule_far_return_and_safe_teleport";
            case 101 -> "compass_write_three_slots_and_clear";
            case 102 -> "trumpet_teleport_and_cooldown";
            case 103 -> "maid_world_data_and_fox_scroll_merge";
            case 104 -> "fox_scroll_cross_dimension_and_track";
            case 105 -> "wireless_io_filter_and_slot_config";
            case 106 -> "maid_backup_policy_and_photo_snapshot";
            default -> "?";
        };
    }

    /** r57 深水与复杂地形 AI（90–95）共享辅助：把一格登记进清理列表并设为指定方块。 */
    private void putExtraBlock(BlockPos pos, net.minecraft.block.Block block) {
        world.setBlockState(pos, block.getDefaultState(), 3);
        brainExtraBlocks.add(pos);
    }

    /** 在 center 层起（y=0..waterTopDy 为水，直接坐在原石地板上不漏底）搭水池。 */
    private void fillPool(int x0, int x1, int z0, int z1, int waterTopDy, boolean roof) {
        for (int dx = x0 - 1; dx <= x1 + 1; dx++) {
            for (int dz = z0 - 1; dz <= z1 + 1; dz++) {
                boolean border = dx == x0 - 1 || dx == x1 + 1 || dz == z0 - 1 || dz == z1 + 1;
                for (int dy = 0; dy <= waterTopDy + (roof ? 1 : 0); dy++) {
                    BlockPos pos = center.add(dx, dy, dz);
                    if (border) {
                        putExtraBlock(pos, Blocks.GLASS);
                    } else if (dy <= waterTopDy) {
                        putExtraBlock(pos, Blocks.WATER);
                    } else {
                        putExtraBlock(pos, Blocks.GLASS);
                    }
                }
            }
        }
    }

    private void setupUnderwaterCase(int index) {
        brainCaseBase(index == 94 ? "attack" : "idle", false);
        maid.setSchedule(com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26.ALL);
        world.setWorldTime(18000L);
        maid.setAir(300);
        maid.clearActivePotions();
        maid.setWaterSwimming(false);
        teleportsBeforeDoor = maid.teleportCount();
        sawBreath = phaseSeen = false;
        baseline = maid.getHealth();
        sumHealthStart = 0.0D;
        milkCaseT = -1L;

        if (index == 90) {
            // 顶盖下 3 格水的封闭池，侧面留水平水道通往另一间水池中的主人。
            // restrictRadius=10 → startDistance=8、teleportDistance=12，主人距女仆 11 格（触发跟随且不传送）。
            maid.setRestrictRadius(10);
            fillPool(-2, 3, -2, 2, 3, true);
            fillPool(4, 7, -1, 1, 3, true);
            fillPool(8, 11, -2, 2, 3, true);
            for (int x = 3; x <= 9; x++) {
                for (int z = -1; z <= 1; z++) {
                    for (int y = 0; y <= 3; y++) {
                        world.setBlockState(center.add(x, y, z), Blocks.WATER.getDefaultState(), 3);
                    }
                }
            }
            maid.setPosition(center.getX() - 0.5D, center.getY() + 0.5D, center.getZ() + 0.5D);
            moveOwner(center.getX() + 10.5D, center.getY() + 0.5D, center.getZ() + 0.5D);
            owner.setAir(300);
        } else if (index == 91) {
            // restrictRadius=12 → startDistance=10、teleportDistance=14，起点距主人 12 格。
            maid.setRestrictRadius(12);
            fillPool(-4, 11, -2, 2, 5, true);
            // 隔墙 x=2..3 封满 z=-3..3 与 y=2..6（顶盖及侧壁合围），底部留 y=0..1 两格水高水道，迫使女仆下潜穿过。
            for (int x = 2; x <= 3; x++) {
                for (int z = -3; z <= 3; z++) {
                    for (int y = 2; y <= 6; y++) putExtraBlock(center.add(x, y, z), Blocks.GLASS);
                }
            }
            maid.setPosition(center.getX() - 1.5D, center.getY() + 4.2D, center.getZ() + 0.5D);
            moveOwner(center.getX() + 10.5D, center.getY() + 0.5D, center.getZ() + 0.5D);
        } else if (index == 92) {
            for (int dx = -3; dx <= 15; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    for (int dy = 0; dy <= 8; dy++) {
                        BlockPos pos = center.add(dx, dy, dz);
                        boolean sideWall = dx == -3 || Math.abs(dz) == 2;
                        boolean roof = dy == 5 && dx <= 14;
                        if (sideWall || roof) putExtraBlock(pos, Blocks.GLASS);
                        else if (dy <= 4) putExtraBlock(pos, Blocks.WATER);
                        else putExtraBlock(pos, Blocks.AIR);
                    }
                }
            }
            maid.setPosition(center.getX() + 0.5D, center.getY() + 0.5D, center.getZ() + 0.5D);
            maid.setAir(60);
            moveOwner(center.getX() + 40.5D, center.getY(), center.getZ() + 0.5D);
        } else if (index == 93) {
            fillPool(-2, 2, -2, 2, 4, true);
            maid.setPosition(center.getX() + 0.5D, center.getY() + 0.5D, center.getZ() + 0.5D);
            maid.setAir(50);
            moveOwner(center.getX() + 6.5D, center.getY(), center.getZ() + 0.5D);
            maid.getMaidInventory().clear();
            ItemStack potion = net.minecraft.potion.PotionUtils.addPotionToItemStack(
                    new ItemStack(Items.POTIONITEM),
                    net.minecraft.init.PotionTypes.WATER_BREATHING);
            maid.getMaidInventory().setInventorySlotContents(2, potion);
            maid.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        } else if (index == 94) {
            fillPool(-2, 10, -3, 3, 5, true);
            maid.setPosition(center.getX() - 0.5D, center.getY() + 0.5D, center.getZ() + 0.5D);
            moveOwner(center.getX() - 1.5D, center.getY() + 0.5D, center.getZ() - 1.5D);
            maid.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
            zombieNear = new EntityZombie(world);
            zombieNear.setCustomNameTag("underwater_melee_target");
            zombieNear.getEntityAttribute(net.minecraft.entity.SharedMonsterAttributes.MAX_HEALTH).setBaseValue(80.0D);
            zombieNear.setHealth(80.0F);
            zombieNear.tasks.taskEntries.clear();
            zombieNear.targetTasks.taskEntries.clear();
            zombieNear.setPosition(center.getX() + 7.5D, center.getY() + 3.0D, center.getZ() + 0.5D);
            world.spawnEntity(zombieNear);
            spawned.add(zombieNear);
            baseline = zombieNear.getHealth();
        } else if (index == 95) {
            fillPool(-2, 11, -2, 2, 3, true);
            maid.setPosition(center.getX() - 0.5D, center.getY() + 0.5D, center.getZ() + 0.5D);
            Potion waterBreathing = Potion.getPotionFromResourceLocation("water_breathing");
            maid.addPotionEffect(new net.minecraft.potion.PotionEffect(waterBreathing, 600, 0));
            maid.setAir(40);
            maid.setRestrictRadius(2);
            moveOwner(center.getX() + 9.5D, center.getY() + 0.5D, center.getZ() + 0.5D);
        }
        teleportsBeforeDoor = maid.teleportCount();
    }

    /** 案例 0：远处先动手的僵尸，必须优先于近处没惹过我的僵尸。 */
    private void setupCombatPriority() {
        sawFarFirst = false;
        zombieFar = spawnZombie(center.add(5, 0, 0));
        zombieNear = spawnZombie(center.add(0, 0, 2));
        maid.setTaskId("attack");
        // r38：空手不执行攻击任务 —— 近战用例必须给武器（对齐上游 hasAssaultWeapon 前置）
        giveTestSword();
        maid.setRevengeTarget(zombieFar);
    }

    /** r38：给女仆一把铁剑（攻击任务要求主手持适用武器）。 */
    private void giveTestSword() {
        maid.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
    }

    /** 案例 1：贴脸僵尸持续掉血。 */
    private void setupMelee() {
        zombieFar = spawnZombie(center.add(2, 0, 0));
        // build182：把僵尸改成 200 血、零攻击力，专门暴露「持续追击」。
        // 旧的 20 血僵尸 3~4 下就死（约 60 tick），远早于「追怪离主人超过
        // startDistance(6) 触发 FOLLOW 抢占」的窗口，用例一直假通过；
        // build183 日志里正是 t=60 COMBAT ownerD=7.3 → t=80 FOLLOW target=null。
        // 现在要跑满 400 tick，若 COMBAT 全程稳定持有目标、僵尸血量单调下降，
        // 就证明「打一下被拽回主人」的抖动已消除。
        zombieFar.getEntityAttribute(net.minecraft.entity.SharedMonsterAttributes.MAX_HEALTH)
                .setBaseValue(200.0D);
        zombieFar.setHealth(200.0F);
        zombieFar.getEntityAttribute(net.minecraft.entity.SharedMonsterAttributes.ATTACK_DAMAGE)
                .setBaseValue(0.0D);
        maid.setFavorability(384);
        maid.setHealth(maid.getMaxHealth());
        maid.setTaskId("attack");
        giveTestSword();
        baseline = zombieFar.getHealth();
    }

    /**
     * 案例 10：<b>家模式关闭 + 家园点设在很远的地方</b>，攻击任务仍必须攻击。
     *
     * <p>这是 build182 用户实机反馈「选了攻击模式、在工作状态、就在旁边也不攻击」
     * 的直接回归用例。旧版 {@code MaidPerception.withinHome} 只判
     * {@code restrictCenter != ORIGIN}，而刷怪蛋/魂符/号角在生成或安置时就会写入
     * restrictCenter —— 于是默认「家模式关闭」的女仆依然被出生点周围
     * restrictRadius(默认 8) 格锁死，走出 8 格后所有怪都不算「在家园内」，
     * 索敌恒返回 null。
     *
     * <p>上游语义：{@code hasHome() = isHomeModeEnable()}，没开家模式时
     * {@code isWithinHome} 恒 true。这里把家园点放到 40 格外、家模式明确关闭，
     * 若修复生效则应正常打出伤害；旧代码则必然 FAIL。
     */
    private void setupAttackHomeOffset() {
        // 复位上一个睡眠用例改过的日程（DAY + 夜晚 = REST，会让 working() 为 false
        // 而不攻击，导致误判成本用例失败）。这里必须是 ALL（全天 WORK）。
        maid.setSchedule(com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26.ALL);
        zombieFar = spawnZombie(center.add(2, 0, 0));
        maid.setFavorability(384);
        maid.setHealth(maid.getMaxHealth());
        maid.setTaskId("attack");
        giveTestSword();
        maid.setHomeModeEnable(false);
        maid.setRestrictRadius(8);
        maid.setRestrictCenter(center.add(40, 0, 40));
        baseline = zombieFar.getHealth();
        LOG.info("[TLM/ai-test]   homeOffset setup: homeMode=false center={} radius={}",
                maid.getRestrictCenter(), maid.getRestrictRadius());
    }

    /** 案例 2：空闲女仆 + 6 格苦力怕 → 恐慌并退开。 */
    private void setupCreeperPanic() {
        creeper = new EntityCreeper(world);
        creeper.setPosition(center.getX() + 6.5D, center.getY(), center.getZ() + 0.5D);
        world.spawnEntity(creeper);
        spawned.add(creeper);
        maid.setTaskId("idle");
        baseline = maid.getDistance(creeper);
        this.sawPanic = false;
    }

    /** 案例 3：低血量被重击 → 立刻进入恐慌（被打断的反射，不等 Brain 下一轮）。 */
    private void setupHurtReflex() {
        zombieNear = spawnZombie(center.add(2, 0, 0));
        maid.setHealth(9.0F);
        maid.attackEntityFrom(DamageSource.causeMobDamage(zombieNear), 3.0F);
        baseline = maid.getHealth();
    }

    /** 案例 4：主人瞬移 30 格 → 女仆传送跟上。 */
    private void setupFollowTeleport() {
        // r38：把主人放到 20 格（teleportDistance = startDistance(14)+4 = 18 以上），
        // 不再用 30 格 —— 实测服务端在主人离女仆 ~30 格时可能不再 tick 该女仆
        // （ticksExisted 冻结、perception 不刷新），导致 follow_teleport 偶发假失败。
        BlockPos raw = center.add(20, 0, 0);
        BlockPos ground = world.getTopSolidOrLiquidBlock(raw);
        moveOwner(ground.getX() + 0.5D, ground.getY(), ground.getZ() + 0.5D);
        baseline = maid.getDistance(owner);
    }

    /**
     * 案例 5：任务优先级 —— 26.1 里跟随（priority 3）高于任务行为（5~8）。
     *
     * <p>v48 把工作写在跟随之前，主人走出工作半径后女仆还在原地种地。
     * 这里用 farm 任务 + 主人 16 格外，要求调度器切到 FOLLOW 并真的靠近。
     */
    private void setupFollowPreemptsWork() {
        maid.setTaskId("farm");
        BlockPos raw = center.add(16, 0, 0);
        BlockPos ground = world.getTopSolidOrLiquidBlock(raw);
        moveOwner(ground.getX() + 0.5D, ground.getY(), ground.getZ() + 0.5D);
        baseline = maid.getDistance(owner);
    }

    /** 案例 6：空闲女仆在主人附近应该自己溜达，而不是像雕像一样站着。 */
    private void setupIdleWander() {
        maid.brainAi().scheduler().resetIdleGoalCooldowns();
        maid.setTaskId("idle");
        BlockPos raw = center.add(3, 0, 0);
        BlockPos ground = world.getTopSolidOrLiquidBlock(raw);
        moveOwner(ground.getX() + 0.5D, ground.getY(), ground.getZ() + 0.5D);
        this.sawFollow = false;
        this.travelled = 0.0D;
        this.prevX = maid.posX;
        this.prevZ = maid.posZ;
    }

    /**
     * 案例 7：掉血后自己从背包拿食物吃 —— 26.1 {@code MaidHealSelfTask}。
     *
     * <p>主人挪到 2 格内：跟随目标（3）优先级高于自愈（4），
     * 主人站在远处时女仆会先去追随，测不到进食。
     */
    private void setupHealSelf() {
        maid.setTaskId("idle");
        maid.setHealth(8.0F);
        maid.setHunger(10);
        maid.getMaidInventory().setInventorySlotContents(0, new ItemStack(Items.BREAD, 3));
        baseline = maid.getHealth();
        moveOwner(center.getX() + 2.5D, center.getY(), center.getZ() + 0.5D);
    }

    /**
     * 案例 8：夜晚 + 白班日程 → REST → 走到床上睡觉。
     *
     * <p>26.1 的 {@code MaidBedTask} 在 REST 活动下优先于娱乐方块；
     * 这里放一张女仆床，要求女仆真的躺上去（{@code isInBed}），
     * 而不是坐在旁边的书架上。
     */
    private void setupSleepInBed() {
        // 白班 + 夜晚 = 不工作 → REST（MaidActivity.forSchedule 的规则）
        maid.setSchedule(com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26.DAY);
        world.setWorldTime(18000L);
        maid.setTaskId("idle");
        moveOwner(center.getX() + 2.5D, center.getY(), center.getZ() + 0.5D);

        BlockPos bed = center.add(-3, 0, 0);
        net.minecraft.block.Block bedBlock =
                com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.byId("pink_maid_bed");
        world.setBlockState(bed, bedBlock.getDefaultState(), 3);
        // 1.12.2 的 TileEntity 是惰性创建的：不主动取一次，床不会进入
        // loadedTileEntityList，MaidSleeping 按列表找床就永远找不到
        world.getTileEntity(bed);
        this.testBed = bed;
    }

    /**
     * 案例 9：主人在一堵石墙后面，墙中间有一扇关着的木门。
     *
     * <p>1.12.2 的 {@code setEnterDoors(true)} 只让寻路认为门可通行，
     * 物理门还是关的 —— v49 之前女仆会一头撞在门板上。
     * 这里验收两件事：门被打开过（{@code MaidDoors.openedCount}），
     * 且女仆真的到了主人那一侧。
     */
    private void setupOpenDoor() {
        maid.setTaskId("idle");
        BlockPos door = center.add(0, 0, 2);
        // 整堵墙封死，只留一个门洞，避免女仆绕路
        for (int dx = -ARENA_RADIUS; dx <= ARENA_RADIUS; dx++) {
            if (dx == 0) continue;
            for (int dy = 0; dy < 2; dy++) {
                world.setBlockState(door.add(dx, dy, 0), Blocks.STONE.getDefaultState(), 3);
            }
        }
        world.setBlockState(door, Blocks.OAK_DOOR.getDefaultState()
                .withProperty(BlockDoor.HALF, BlockDoor.EnumDoorHalf.LOWER), 3);
        world.setBlockState(door.up(), Blocks.OAK_DOOR.getDefaultState()
                .withProperty(BlockDoor.HALF, BlockDoor.EnumDoorHalf.UPPER), 3);
        LOG.info("[TLM/ai-test]   door placed {} state={} open={} cfgOpen={} range={} start={} teleports={}",
                door, world.getBlockState(door), BlockDoor.isOpen(world, door),
                maid.getConfigData().openDoor(), maid.getWorkRange(),
                String.format("%.1f", com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidGoals.FollowGoal.startDistance(maid)), maid.teleportCount());

        this.testDoor = door;
        this.teleportsBeforeDoor = maid.teleportCount();
        this.doorOpenTick = -1;
        // 跟随的起点是「工作半径 - 2」= 6 格：主人必须在 6 格外才会触发，
        // 但又不能超过 10 格（超过 startDistance+4 会直接传送，绕过门）
        moveOwner(center.getX() + 0.5D, center.getY(), center.getZ() + 8.5D);
        baseline = maid.getDistance(owner);
    }

    /** 满包时应跳过近处不可合并物品，走到远处只收一件。另测没有工具的工作任务。 */
    private void setupPickup(boolean working) {
        maid.setSchedule(com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26.ALL);
        maid.setTaskId(working ? "milk" : "idle");
        maid.setPickup(true);
        maid.setHunger(20);
        maid.setHomeModeEnable(false);
        maid.setRestrictRadius(8);
        maid.brainAi().scheduler().suspend();
        sawPickup = false;
        var inv = maid.getMaidInventory();
        inv.clear();
        if (!working) {
            for (int i = 0; i < inv.capacity(); i++) {
                inv.setInventorySlotContents(i, new ItemStack(Items.STICK, i == 0 ? 63 : 64));
            }
            blockedDrop = dropForPickup(1, new ItemStack(Items.FLINT));
        }
        wantedDrop = dropForPickup(5, new ItemStack(Items.STICK, 3));
    }

    private EntityItem dropForPickup(int distance, ItemStack stack) {
        EntityItem drop = new EntityItem(world, center.getX() + 0.5, center.getY() + 0.1,
                center.getZ() + distance + 0.5, stack);
        drop.motionX = drop.motionY = drop.motionZ = 0;
        world.spawnEntity(drop);
        spawned.add(drop);
        return drop;
    }

    private boolean airPool, sawBreath;
    private void setupBreathing() {
        maid.setPickup(true);
        maid.getMaidInventory().clear();
        maid.brainAi().scheduler().suspend();
        airPool = true;
        for (int y = 0; y < 4; y++) {
            for (var side : net.minecraft.util.EnumFacing.Plane.HORIZONTAL) {
                world.setBlockState(center.up(y).offset(side), Blocks.GLASS.getDefaultState(), 3);
            }
            world.setBlockState(center.up(y), Blocks.WATER.getDefaultState(), 3);
        }
        maid.setAir(70);
    }

    private void drainPool() {
        if (!airPool) return;
        airPool = false;
        for (int y = 3; y >= 0; y--) {
            world.setBlockToAir(center.up(y));
            for (var side : net.minecraft.util.EnumFacing.Plane.HORIZONTAL) {
                world.setBlockToAir(center.up(y).offset(side));
            }
        }
    }

    private void setupCoveredBreathing(boolean reroute) {
        sawBreath = phaseSeen = false;
        moveOwner(center.getX() + 0.5D, center.getY(), center.getZ() + 7.5D);
        maid.setAir(reroute ? 95 : 70);
        baseline = maid.getHealth();
        teleportsBeforeDoor = maid.teleportCount();
        int westWall = reroute ? -6 : -1;
        for (int dx = westWall; dx <= 5; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = 0; dy <= 3; dy++) {
                    if ((dx == 4 || reroute && dx == -5) && dz == 0 && dy == 3) continue;
                    BlockPos pos = center.add(dx, dy, dz);
                    boolean wall = dx == westWall || dx == 5 || dz != 0 || dy == 3;
                    world.setBlockState(pos, (wall ? Blocks.GLASS : Blocks.WATER).getDefaultState(), 3);
                    brainExtraBlocks.add(pos);
                }
            }
        }
    }

    private void setupDualBlast(boolean mixed) {
        maid.setTaskId("idle");
        sawDodge = sawClear = false;
        baseline = maid.getHealth();
        teleportsBeforeDoor = maid.teleportCount();
        creeper = spawnStationaryLitCreeper(-5.75D, false);
        secondBlast = spawnStationaryLitCreeper(mixed ? 10.25D : 5.75D, mixed);
    }

    private EntityCreeper spawnStationaryLitCreeper(double offset, boolean powered) {
        EntityCreeper threat = new EntityCreeper(world);
        if (powered) {
            var tag = new net.minecraft.nbt.NBTTagCompound();
            threat.writeEntityToNBT(tag);
            tag.setBoolean("powered", true);
            threat.readEntityFromNBT(tag);
        }
        threat.tasks.taskEntries.clear();
        threat.targetTasks.taskEntries.clear();
        threat.setPosition(maid.posX + offset, maid.posY, maid.posZ);
        world.spawnEntity(threat);
        spawned.add(threat);
        threat.ignite();
        return threat;
    }

    private boolean sawMainSwing, sawOffSwing;
    private boolean sawDodge;
    /** r38 案例 0：前 20 tick 是否锁定先动手的远处僵尸。 */
    private boolean sawFarFirst;
    private boolean sawClear;

    private void setupBlast(int index) {
        boolean bow = index == 45;
        maid.setSchedule(com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26.ALL);
        maid.setTaskId(bow ? "ranged_attack" : "attack");
        maid.setMeleeCooldown(0);
        maid.setHunger(20);
        maid.resetActiveHand();
        maid.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, new ItemStack(bow ? Items.BOW : Items.IRON_SWORD));
        maid.setHeldItem(net.minecraft.util.EnumHand.OFF_HAND, ItemStack.EMPTY);
        // 让高压测试有足够长的退路。两场爆炸中主人均位于伤害范围外。
        // 每次爆炸从相同的平地开始，以免上一场的弹坑影响下一场寻路。
        if (index >= 46) {
            for (int dx = -ARENA_RADIUS; dx <= ARENA_RADIUS; dx++)
                for (int dz = -ARENA_RADIUS; dz <= ARENA_RADIUS; dz++)
                    world.setBlockState(center.add(dx, -1, dz), Blocks.OBSIDIAN.getDefaultState());
        }
        int x = index == 47 ? 4 : 0;
        maid.setPosition(center.getX() + x + 0.5, center.getY(), center.getZ() + 0.5);
        moveOwner(center.getX() + (index == 47 ? -4.5 : index == 46 ? -6.5 : -1.5), center.getY(), center.getZ() + 2.5);
        creeper = new EntityCreeper(world);
        if (index == 47) {
            var tag = new net.minecraft.nbt.NBTTagCompound();
            creeper.writeEntityToNBT(tag);
            tag.setBoolean("powered", true);
            creeper.readEntityFromNBT(tag);
        }
        creeper.setNoAI(true); // 固定爆心，保留原版引信和爆炸伤害
        creeper.setPosition(maid.posX + (index == 47 ? 4 : 1.5), maid.posY, maid.posZ);
        world.spawnEntity(creeper);
        spawned.add(creeper);
        maid.setAttackTarget(creeper);
        if (bow) {
            maid.setActiveHand(net.minecraft.util.EnumHand.MAIN_HAND);
            creeper.setCreeperState(1);
        }
        if (index >= 46) {
            // 保证测试的是撤出爆炸圈，不能提前击杀来跳过爆炸。
            creeper.getEntityAttribute(net.minecraft.entity.SharedMonsterAttributes.MAX_HEALTH).setBaseValue(200);
            creeper.setHealth(200);
            creeper.ignite();
        }
        baseline = maid.getHealth();
        teleportsBeforeDoor = maid.teleportCount();
        sawDodge = sawClear = false;
    }

    /**
     * r35 苦力怕条令的真机用例（49–52）：
     * <ul>
     *   <li>49 护主踹开：主人与已点燃苦力怕重叠时，近战女仆先把它踹离主人再撤离；</li>
     *   <li>50 补刀：低血已点燃苦力怕被一刀砍死，爆炸不发生；</li>
     *   <li>51 远程退射：弓女仆对 5 格内苦力怕保持距离并命中；</li>
     *   <li>52 自然地形：离开石台，在墙外真实地表（超平坦/普通世界各自的生成地形）撤离引信。</li>
     * </ul>
     */
    /**
     * r38 案例 53：空手不执行攻击任务。
     *
     * <p>前半段（t<60）：主手空、背包空 + 攻击任务 + 贴脸僵尸 —— 不得索敌/不得造成伤害；
     * 到 t=59 把铁剑放进背包，后半段应自动装备并正常打出伤害。
     */
    private void setupEmptyHandNoAttack() {
        maid.brainAi().scheduler().suspend();
        maid.setSchedule(com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26.ALL);
        maid.setHomeModeEnable(false);
        maid.setRestrictRadius(8);
        maid.setMeleeCooldown(0);
        maid.setPickup(false);
        maid.setHunger(20);
        maid.getMaidInventory().clear();
        maid.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, ItemStack.EMPTY);
        maid.setHeldItem(net.minecraft.util.EnumHand.OFF_HAND, ItemStack.EMPTY);
        maid.setTaskId("attack");
        zombieNear = spawnZombie(center.add(0, 0, 2));
        zombieNear.setNoAI(true);
        baseline = zombieNear.getHealth();
    }

    /**
     * r39 回归案例 54：远程任务女仆主手却拿着剑（非本任务武器）时，必须退回近战继续打。
     *
     * <p>r38 的 ensureTaskWeapon 要求主手正拿本任务理想武器（远程必须弓），否则停战 ——
     * 拿剑的远程女仆、弓用坏的女仆全部站桩不动，就是用户反馈的「战斗变差」。
     * r39 修复后：主手有任意物品即允许开战，canShoot=false 走 melee 退路，剑照常造成伤害。
     */
    private void setupRangedWithSwordMelee() {
        maid.brainAi().scheduler().suspend();
        maid.setSchedule(com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26.ALL);
        maid.setHomeModeEnable(false);
        maid.setRestrictRadius(8);
        maid.setMeleeCooldown(0);
        maid.setPickup(false);
        maid.setHunger(20);
        maid.getMaidInventory().clear();  // 背包无弓：不能靠自动换装，必须靠近战退路
        maid.setTaskId("ranged_attack");
        giveTestSword();                  // 主手剑：远程任务不认，但能近战
        maid.setAttackTarget(null);
        zombieNear = spawnZombie(center.add(0, 0, 2));
        zombieNear.setNoAI(true);
        baseline = zombieNear.getHealth();
    }

    // ------------------------------------------------------------------
    // r40 新增 7 个战斗专项用例（55–61）
    // ------------------------------------------------------------------

    /** 弓女仆在 12 格保持带内纯横移射击，不得再被旧比例公式推进 3~7.5 格贴脸区。 */
    private void setupRangedHoldsIdealBand() {
        commonRangedBowSetup();
        maid.setAttackTarget(zombieNear);
    }

    /** 近处 4 格僵尸目标：弓女仆应立即后撤拉开到安全线外并持续射中（边退边打）。 */
    private void setupRangedKitesAndShoots() {
        maid.brainAi().scheduler().suspend();
        maid.setSchedule(com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26.ALL);
        maid.setHomeModeEnable(false);
        maid.setRestrictRadius(8);
        maid.setMeleeCooldown(0);
        maid.setHunger(20);
        maid.getMaidInventory().clear();
        maid.setTaskId("ranged_attack");
        maid.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, new ItemStack(Items.BOW));
        maid.setHeldItem(net.minecraft.util.EnumHand.OFF_HAND, ItemStack.EMPTY);
        maid.setPosition(center.getX() + 0.5D, center.getY(), center.getZ() + 0.5D);
        moveOwner(center.getX() + 0.5D, center.getY(), center.getZ() - 5.5D);
        maid.setAttackTarget(null);
        zombieNear = spawnZombie(center.add(4, 0, 0)); // 与女仆中心距正好 4 格
        zombieNear.setNoAI(true);
        zombieNear.setAttackTarget(null);
        baseline = maid.getDistance(zombieNear);
        bandExtremeDist = baseline;
        maid.setAttackTarget(zombieNear);
    }

    /** 交战中的远程女仆在主人远离到归队线以外时优先步行归队，再回支援圈继续开火。 */
    private void setupRangedRejoinsOwner() {
        maid.brainAi().scheduler().suspend();
        maid.setSchedule(com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26.ALL);
        maid.setHomeModeEnable(false);
        maid.setRestrictRadius(8);
        maid.setHunger(20);
        maid.getMaidInventory().clear();
        maid.setTaskId("ranged_attack");
        maid.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, new ItemStack(Items.BOW));
        maid.setHeldItem(net.minecraft.util.EnumHand.OFF_HAND, ItemStack.EMPTY);
        maid.setPosition(center.getX() - 2.5D, center.getY(), center.getZ() - 2.5D);
        moveOwner(center.getX() + 1.5D, center.getY(), center.getZ() + 1.5D);
        maid.setAttackTarget(null);
        zombieNear = spawnZombie(center.add(2, 0, 2));
        zombieNear.setNoAI(true);
        zombieNear.setAttackTarget(null);
        maid.setAttackTarget(zombieNear);
        teleportsBeforeDoor = maid.teleportCount();
        phaseSeen = false;
        bandExtremeDist = Double.POSITIVE_INFINITY;
    }

    /** 非 WORK(IDLE) 日程：反击打女仆的怪，但不主动攻击同家园内未挑衅的远处怪。 */
    private void setupNonworkSelfDefenseOnly() {
        maid.brainAi().scheduler().suspend();
        maid.setSchedule(com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26.DAY);
        world.setWorldTime(13000L); // DAY 日程 12000..16000 = IDLE
        maid.setHomeModeEnable(false);
        maid.setRestrictRadius(8);
        maid.setMeleeCooldown(0);
        maid.setHunger(20);
        maid.getMaidInventory().clear();
        maid.setTaskId("attack");
        giveTestSword();
        maid.setPosition(center.getX() + 0.5D, center.getY(), center.getZ() + 0.5D);
        moveOwner(center.getX() + 3.5D, center.getY(), center.getZ() + 0.5D);
        maid.setAttackTarget(null);
        maid.setRevengeTarget(null);
        zombieNear = spawnZombie(center.add(0, 0, 2));
        zombieNear.setNoAI(true);
        zombieNear.setAttackTarget(null);
        zombieFar = spawnZombie(center.add(-8, 0, -8));
        zombieFar.setNoAI(true);
        zombieFar.setAttackTarget(null); // 未挑衅诱饵：不打主人也不打女仆
        baseline = zombieNear.getHealth();
        phaseSeen = true; // 复用为「从未锁定诱饵」
    }

    /** 非 WORK(IDLE) 日程：坐着的女仆在主人被打时起坐反击，且不顺手打未挑衅诱饵。 */
    private void setupNonworkOwnerDefenseLeavesSit() {
        maid.brainAi().scheduler().suspend();
        maid.setSchedule(com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26.DAY);
        world.setWorldTime(13000L);
        maid.setHomeModeEnable(false);
        maid.setRestrictRadius(8);
        maid.setMeleeCooldown(0);
        maid.setHunger(20);
        maid.getMaidInventory().clear();
        maid.setTaskId("attack");
        giveTestSword();
        maid.setPosition(center.getX() + 0.5D, center.getY(), center.getZ() + 0.5D);
        moveOwner(center.getX() + 3.0D, center.getY(), center.getZ() + 0.5D);
        maid.setAttackTarget(null);
        maid.setRevengeTarget(null);
        zombieNear = spawnZombie(center.add(1, 0, 1));
        zombieNear.setNoAI(true);
        zombieNear.setAttackTarget(null);
        zombieFar = spawnZombie(center.add(-8, 0, -8));
        zombieFar.setNoAI(true);
        zombieFar.setAttackTarget(null);
        baseline = zombieNear.getHealth();
        maid.setSitting(true);
    }

    /** 交叉火力刷新 revengeTarget 不应让目标来回翻；主人遇袭紧急事件仍可快速切换。 */
    private void setupTargetStickinessNoPingpong() {
        maid.brainAi().scheduler().suspend();
        maid.setSchedule(com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26.ALL);
        maid.setHomeModeEnable(false);
        maid.setRestrictRadius(8);
        maid.setMeleeCooldown(0);
        maid.setHunger(20);
        maid.getMaidInventory().clear();
        maid.setTaskId("attack");
        giveTestSword();
        maid.setPosition(center.getX() + 0.5D, center.getY(), center.getZ() + 0.5D);
        moveOwner(center.getX() + 3.5D, center.getY(), center.getZ() + 0.5D);
        maid.setAttackTarget(null);
        maid.setRevengeTarget(null);
        zombieNear = spawnZombie(center.add(2, 0, 0));
        zombieFar = spawnZombie(center.add(0, 0, -3));
        for (EntityZombie z : new EntityZombie[]{zombieNear, zombieFar}) {
            z.setNoAI(true);
            z.setAttackTarget(null);
            z.getEntityAttribute(net.minecraft.entity.SharedMonsterAttributes.MAX_HEALTH).setBaseValue(500);
            z.setHealth(500);
        }
        switchCount = 0;
        recordedSwitches = 0;
        auxTarget = zombieNear;
        urgentTarget = null;
        maid.setAttackTarget(zombieNear);
        maid.setRevengeTarget(zombieNear);
    }

    /** 弓女仆对点燃苦力怕先撤到 7 格杀伤圈外，随后在引信仍燃烧时恢复拉弓射杀而不是站桩看戏。 */
    private void setupLitCreeperRangedReengages() {
        maid.brainAi().scheduler().suspend();
        maid.setSchedule(com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26.ALL);
        maid.setHomeModeEnable(false);
        maid.setRestrictRadius(8);
        maid.setMeleeCooldown(0);
        maid.setHunger(20);
        maid.resetActiveHand();
        maid.getMaidInventory().clear();
        maid.setTaskId("ranged_attack");
        maid.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, new ItemStack(Items.BOW));
        maid.setHeldItem(net.minecraft.util.EnumHand.OFF_HAND, ItemStack.EMPTY);
        maid.setPosition(center.getX() + 0.5D, center.getY(), center.getZ() + 0.5D);
        // 主人放在圈外远处（距爆心 >13 格），确保 ownerThreat 不抢占，也让主人不受爆炸伤害。
        moveOwner(center.getX() - 8.5D, center.getY(), center.getZ() - 7.5D);
        maid.setAttackTarget(null);
        creeper = new EntityCreeper(world);
        creeper.setNoAI(true);
        creeper.setPosition(center.getX() + 3.5D, center.getY(), center.getZ() + 0.5D);
        net.minecraft.nbt.NBTTagCompound tag = new net.minecraft.nbt.NBTTagCompound();
        creeper.writeEntityToNBT(tag);
        tag.setShort("Fuse", (short) 90); // 拉长引信，给「撤离+重新拉弓」完整窗口
        creeper.readEntityFromNBT(tag);
        creeper.getEntityAttribute(net.minecraft.entity.SharedMonsterAttributes.MAX_HEALTH).setBaseValue(200);
        creeper.setHealth(200);
        world.spawnEntity(creeper);
        spawned.add(creeper);
        creeper.ignite();
        baseline = maid.getHealth();
        sawDodge = false;
        sawClear = false;
        phaseSeen = false;
    }

    /** 弓远程用例公共 setup（供 case 55 复用）。 */
    private void commonRangedBowSetup() {
        maid.brainAi().scheduler().suspend();
        maid.setSchedule(com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26.ALL);
        maid.setHomeModeEnable(false);
        maid.setRestrictRadius(8);
        maid.setMeleeCooldown(0);
        maid.setHunger(20);
        maid.getMaidInventory().clear();
        maid.setTaskId("ranged_attack");
        maid.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, new ItemStack(Items.BOW));
        maid.setHeldItem(net.minecraft.util.EnumHand.OFF_HAND, ItemStack.EMPTY);
        maid.setPosition(center.getX() + 0.5D, center.getY(), center.getZ() + 0.5D);
        // 场地石墙在 ±11，旧值 12 把僵尸放在墙外隔墙：一旦 24 tick 视线宽限耗尽
        // 就会放弃追击并切 FOLLOW 贴身。改在墙内 8 格保持带（7.5..18）内测试纯侧移。
        moveOwner(center.getX() - 4.5D, center.getY(), center.getZ() + 0.5D);
        maid.setAttackTarget(null);
        zombieNear = spawnZombie(center.add(8, 0, 0));
        zombieNear.setNoAI(true);
        zombieNear.setAttackTarget(null);
        baseline = maid.getDistance(zombieNear);
        bandExtremeDist = baseline;
    }

    /** r41 新增大脑用例公共复位：清执行器状态并显式复位 Wander/Rest/Joy 的跨场景冷却。 */
    private void brainCaseBase(String taskId, boolean pickup) {
        maid.brainAi().scheduler().suspend();
        maid.brainAi().scheduler().resetIdleGoalCooldowns();
        maid.brainAi().scheduler().resetMealCooldowns();
        maid.setSchedule(com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26.ALL);
        world.setWorldTime(18000L);
        maid.setHomeModeEnable(false);
        maid.setRestrictCenter(null);
        maid.setRestrictRadius(8);
        maid.setPickup(pickup);
        maid.setMeleeCooldown(0);
        maid.setHunger(20);
        maid.getMaidInventory().clear();
        maid.resetJoyCooldowns();
        maid.setEmote("");
        maid.setTaskId(taskId);
        maid.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, ItemStack.EMPTY);
        maid.setHeldItem(net.minecraft.util.EnumHand.OFF_HAND, ItemStack.EMPTY);
        owner.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, ItemStack.EMPTY);
        owner.setHeldItem(net.minecraft.util.EnumHand.OFF_HAND, ItemStack.EMPTY);
        owner.getFoodStats().setFoodLevel(20);
        maid.setAttackTarget(null);
        maid.setRevengeTarget(null);
        owner.setRevengeTarget(null);
        maid.setSitting(false);
        maid.resetActiveHand();
        maid.motionX = maid.motionY = maid.motionZ = 0.0D;
        claimHolder = null;
        prevGoalState = "-";
        milkCaseT = -1;
        pathClearStart = 0L;
        pathSearchStart = 0L;
        sumHealthStart = 0.0D;
        auxSpiderA = null;
        auxSpiderB = null;
        decoyMob = null;
        followBadTicks = 0;
        lockStreak = 0;
        maxLockStreak = 0;
        lastPanicAct = false;
        maxNonHomeStreak = 0;
        nonHomeStreak = 0;
        recordedSwitches = 0;
        switchCount = 0;
        bandExtremeDist = 0.0D;
        phaseSeen = false;
        sawClear = false;
        sawDodge = false;
        farCakePos = null;
        // 清理旧用例在场地内遗留的空中方块与地面掉落物（场地外墙在 ±11 外、地面在 y+0，均不动），
        // 防止残留石墙/门框挡住新用例的 LOS 或捡拾污染。
        for (int dx = -8; dx <= 8; dx++) {
            for (int dz = -8; dz <= 8; dz++) {
                for (int dy = 1; dy <= 3; dy++) {
                    BlockPos p = new BlockPos(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    if (!world.isAirBlock(p)) world.setBlockToAir(p);
                }
            }
        }
        for (net.minecraft.entity.item.EntityItem item : world.getEntitiesWithinAABB(
                net.minecraft.entity.item.EntityItem.class, new net.minecraft.util.math.AxisAlignedBB(center).grow(24.0D))) {
            item.setDead();
            spawned.remove(item);
        }
        maid.setPosition(center.getX() + 0.5D, center.getY(), center.getZ() + 0.5D);
        moveOwner(center.getX() + 3.5D, center.getY(), center.getZ() + 0.5D);
        maid.brainAi().scheduler().refreshPerception();
        maid.brain().tick(maid.buildBrainContext(maid.brainAi().scheduler().perception()));
    }

    private EntityItem brainDrop(double dx, double dz) {
        net.minecraft.entity.item.EntityItem drop = new net.minecraft.entity.item.EntityItem(
                world, center.getX() + 0.5D + dx, center.getY() + 0.2D, center.getZ() + 0.5D + dz,
                new ItemStack(Items.STICK, 1));
        drop.motionX = drop.motionY = drop.motionZ = 0.0D;
        drop.setPickupDelay(0);
        world.spawnEntity(drop);
        spawned.add(drop);
        return drop;
    }

    private net.minecraft.entity.monster.EntityCreeper brainCreeperAt(double x, double z) {
        net.minecraft.entity.monster.EntityCreeper c = new net.minecraft.entity.monster.EntityCreeper(world);
        c.setNoAI(true);
        c.setPosition(x, maid.posY, z);
        world.spawnEntity(c);
        spawned.add(c);
        c.setAttackTarget(null);
        return c;
    }

    private void sealRingAround(BlockPos blockPos, int halfSpan, int height) {
        for (int dx = -halfSpan; dx <= halfSpan; dx++) {
            for (int dz = -halfSpan; dz <= halfSpan; dz++) {
                if (halfSpan == 1 && dx == 0 && dz == 0) continue;
                for (int dy = 0; dy < height; dy++) {
                    BlockPos p = blockPos.add(dx, dy, dz);
                    world.setBlockState(p, Blocks.STONE.getDefaultState(), 3);
                    brainExtraBlocks.add(p);
                }
            }
        }
    }

    private void setupPickupClaimedNoSpin() {
        brainCaseBase("idle", true);
        maid.getMaidInventory().clear();
        moveOwner(center.getX() + 4.5D, center.getY(), center.getZ() + 4.5D); // 主人在 +X+Z，测试物在 -X-Z 对角远离跟随路线
        claimHolder = new com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid(world);
        wantedDrop = brainDrop(-5.0D, -5.0D);
        com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidTargets.take(claimHolder, wantedDrop);
        phaseSeen = true;
        maid.brainAi().scheduler().perception().invalidate();
    }

    private void setupWorkProbeYieldsToPickup() {
        // farm 任务 + 纯石头竞技场无作物：FarmTaskExecutor 持续无目标返回 false，走空闲探针退避
        brainCaseBase("farm", true);
        moveOwner(center.getX() + 2.5D, center.getY(), center.getZ() - 2.5D);
        wantedDrop = brainDrop(7.0D, 0.0D); // 7 格外可见掉落物（在工作半径 8 的拾取搜索内）
        maid.brainAi().scheduler().perception().invalidate();
        prevGoalState = maid.brainAi().state();
    }

    private void setupLockedWorkCooldownNoProbe() {
        // milk：两个桶，第一桶挤完触发 40 tick nextMilkTick 冷却；验证冷却期不被 WorkGoal 每 10 tick 空探
        brainCaseBase("milk", false);
        maid.getMaidInventory().setInventorySlotContents(0, new ItemStack(Items.BUCKET, 2));
        livestock = new net.minecraft.entity.passive.EntityCow(world);
        livestock.setPosition(center.getX() + 1.5D, center.getY(), center.getZ() + 0.5D);
        livestock.setNoAI(true);
        world.spawnEntity(livestock);
        spawned.add(livestock);
        moveOwner(center.getX() + 2.0D, center.getY(), center.getZ() - 2.5D);
        prevGoalState = maid.brainAi().state();
    }

    private void setupPanicLowWorkrangeFlees() {
        brainCaseBase("idle", false);
        maid.setRestrictRadius(4); // workRange=4 < 恐慌触发半径 8：旧 runAwayFrom 在 6m 处返回 false 僵立
        moveOwner(center.getX() - 2.5D, center.getY(), center.getZ() - 2.5D);
        creeper = brainCreeperAt(maid.posX + 6.0D, maid.posZ);
        baseline = maid.getDistance(creeper);
        bandExtremeDist = baseline;
        maid.brainAi().scheduler().perception().invalidate();
    }

    private void setupPanicHomeFenceEscape() {
        brainCaseBase("idle", false);
        // 家中心在东侧 5.5 格、半径 8 -> 家园西界约在 centerX-2；苦力怕在女仆东侧 3 格 -> 逃跑向 -X 跨家界
        maid.setRestrictCenter(center.add(5, 0, 0));
        maid.setHomeModeEnable(true);
        maid.setRestrictRadius(8);
        moveOwner(center.getX() + 5.5D, center.getY(), center.getZ() + 3.5D);
        creeper = brainCreeperAt(maid.posX + 3.0D, maid.posZ);
        baseline = maid.getDistance(creeper);
        bandExtremeDist = baseline;
        teleportsBeforeDoor = maid.teleportCount();
        maid.brainAi().scheduler().perception().invalidate();
    }

    private void setupPanicBoundaryHysteresis() {
        brainCaseBase("idle", false);
        moveOwner(center.getX(), center.getY(), center.getZ() - 4.5D);
        creeper = brainCreeperAt(maid.posX + 7.7D, maid.posZ);
        baseline = maid.posX;
        lastPanicAct = maid.brain().activity() == com.github.tartaricacid.touhoulittlemaid.ai.MaidActivity.PANIC;
        maid.brainAi().scheduler().perception().invalidate();
    }

    private void setupUnreachableHomeBacksOff() {
        brainCaseBase("idle", false);
        // 家中心放 (center+6, 0, center+6)，r=3（withinHome 要 <3 格）；外围 9×9 高 3 格石壳封死 -> 进不了 r 圈
        BlockPos homeC = center.add(6, 0, 6);
        sealRingAround(homeC, 4, 3);
        maid.setPosition(center.getX() - 3.5D, center.getY(), center.getZ() - 3.5D);
        moveOwner(center.getX() - 1.5D, center.getY(), center.getZ() - 5.5D);
        maid.setRestrictCenter(homeC);
        maid.setHomeModeEnable(true);
        maid.setRestrictRadius(3);
        teleportsBeforeDoor = maid.teleportCount();
        maid.brainAi().scheduler().perception().invalidate();
    }

    private void setupBlockedCakeSkipsToSecond() {
        brainCaseBase("idle", false);
        moveOwner(center.getX() + 2.5D, center.getY(), center.getZ() + 0.5D); // 两块蛋糕都在主人 8m 内
        BlockPos nearCake = center.add(4, 0, 0);
        BlockPos farCake = center.add(-4, 0, 3);
        world.setBlockState(nearCake, Blocks.CAKE.getDefaultState(), 3);
        world.setBlockState(farCake, Blocks.CAKE.getDefaultState(), 3);
        brainExtraBlocks.add(nearCake);
        brainExtraBlocks.add(farCake);
        // 近蛋糕四周 8 邻格全部石墙围住（高 2 格）：走不到邻近站位，canReach 失败
        sealRingAround(nearCake, 1, 2);
        farCakePos = farCake;
        baseline = maid.getHunger();
        phaseSeen = false;
        maid.brainAi().scheduler().perception().invalidate();
    }

    private <T extends net.minecraft.entity.EntityLivingBase> T r44Mob(
            T mob, double dx, double dz, double hp, boolean noAI, boolean attackMaid) {
        mob.setPosition(center.getX() + 0.5D + dx, center.getY(), center.getZ() + 0.5D + dz);
        mob.getEntityAttribute(net.minecraft.entity.SharedMonsterAttributes.MAX_HEALTH).setBaseValue(hp);
        mob.setHealth((float) hp);
        if (mob instanceof net.minecraft.entity.EntityLiving living) {
            living.setNoAI(noAI);
            living.setAttackTarget(attackMaid ? maid : null);
        }
        world.spawnEntity(mob);
        spawned.add(mob);
        return mob;
    }

    private void pinMaidAggro(net.minecraft.entity.EntityLivingBase mob, boolean attack) {
        if (mob instanceof net.minecraft.entity.EntityLiving living && !living.isDead) {
            living.setAttackTarget(attack ? maid : null);
        }
    }

    private double healthOrZero(net.minecraft.entity.EntityLivingBase m) {
        return m == null || m.isDead ? 0.0D : m.getHealth();
    }

    private static double hpSum(net.minecraft.entity.EntityLivingBase a, net.minecraft.entity.EntityLivingBase b) {
        double sa = a == null || a.isDead ? 0.0D : a.getHealth();
        double sb = b == null || b.isDead ? 0.0D : b.getHealth();
        return sa + sb;
    }

    /** r44 群战/蜘蛛用例（78–85）setup。全部把测试实体登记进 spawned。 */
    private void setupR44CombatCase(int index) {
        brainCaseBase("attack", false);
        giveTestSword();
        maid.setFavorability(0);          // 好感 0 = 基础 2.0 近战（测真实低好感宽体/击退）
        maid.setHealth(maid.getMaxHealth());
        switch (index) {
            case 78 -> {
                auxSpiderA = r44Mob(new net.minecraft.entity.monster.EntitySpider(world), 2.3D, 0.0D, 40.0D, true, true);
                baseline = healthOrZero(auxSpiderA);
            }
            case 79 -> {
                auxSpiderA = r44Mob(new net.minecraft.entity.monster.EntitySpider(world), 2.2D, 0.0D, 45.0D, false, true);
                auxSpiderB = r44Mob(new net.minecraft.entity.monster.EntitySpider(world), -2.2D, 0.0D, 45.0D, false, true);
                for (var m : new net.minecraft.entity.EntityLivingBase[]{auxSpiderA, auxSpiderB}) {
                    m.getEntityAttribute(net.minecraft.entity.SharedMonsterAttributes.ATTACK_DAMAGE).setBaseValue(1.0D);
                }
                sumHealthStart = hpSum(auxSpiderA, auxSpiderB);
            }
            case 80 -> {
                for (int y = 0; y <= 4; y++) {
                    BlockPos p = center.add(4, y, 0);
                    world.setBlockState(p, Blocks.STONE.getDefaultState(), 3);
                    brainExtraBlocks.add(p);
                }
                auxSpiderA = r44Mob(new net.minecraft.entity.monster.EntitySpider(world), 3.4D, 0.0D, 50.0D, true, true);
                auxSpiderA.setPosition(center.getX() + 3.4D, center.getY() + 3.2D, center.getZ() + 0.5D);
                zombieNear = r44Mob(new EntityZombie(world), -2.8D, 0.0D, 30.0D, true, true);
                baseline = healthOrZero(zombieNear);
            }
            case 81 -> {
                auxSpiderA = r44Mob(new net.minecraft.entity.monster.EntitySpider(world), 5.0D, 0.0D, 80.0D, true, true);
                maid.setAttackTarget(auxSpiderA);
                maid.setRevengeTarget(auxSpiderA);
                baseline = healthOrZero(auxSpiderA);
            }
            case 82 -> {
                maid.setSchedule(com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26.DAY);
                world.setWorldTime(13000L);
                maid.brainAi().scheduler().refreshPerception();
                maid.brain().tick(maid.buildBrainContext(maid.brainAi().scheduler().perception()));
                auxSpiderA = r44Mob(new net.minecraft.entity.monster.EntitySpider(world), 4.5D, 0.0D, 50.0D, true, true);
                decoyMob = r44Mob(new EntityZombie(world), -5.0D, -5.0D, 60.0D, true, false);
                baseline = healthOrZero(auxSpiderA);
            }
            case 83 -> {
                double[][] ring = {{3.0, 0}, {-3.0, 0}, {0, 3.0}, {0, -3.0}, {2.2, 2.2}, {-2.2, -2.2}};
                sumHealthStart = 0.0D;
                for (int i = 0; i < ring.length; i++) {
                    net.minecraft.entity.EntityLivingBase m = (i % 2 == 0)
                            ? r44Mob(new net.minecraft.entity.monster.EntitySpider(world), ring[i][0], ring[i][1], 35.0D, false, true)
                            : r44Mob(new EntityZombie(world), ring[i][0], ring[i][1], 35.0D, false, true);
                    m.getEntityAttribute(net.minecraft.entity.SharedMonsterAttributes.ATTACK_DAMAGE).setBaseValue(1.0D);
                    sumHealthStart += 35.0D;
                }
                pathClearStart = com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation
                        .MaidPathNavigate.pathClearCount();
                pathSearchStart = com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation
                        .MaidPathNavigate.pathSearchCount();
            }
            case 84 -> {
                maid.forceAttackTargetRescan(null);
                maid.tryRefreshAttackTarget();
                moveOwner(center.getX() + 12.0D, center.getY(), center.getZ() + 0.5D);
                auxSpiderA = r44Mob(new net.minecraft.entity.monster.EntitySpider(world), 2.2D, 0.0D, 60.0D, false, true);
                auxSpiderA.getEntityAttribute(net.minecraft.entity.SharedMonsterAttributes.ATTACK_DAMAGE).setBaseValue(1.0D);
                baseline = healthOrZero(auxSpiderA);
            }
            case 85 -> {
                maid.setSchedule(com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26.DAY);
                world.setWorldTime(13000L);
                maid.brainAi().scheduler().refreshPerception();
                maid.brain().tick(maid.buildBrainContext(maid.brainAi().scheduler().perception()));
                auxSpiderA = r44Mob(new net.minecraft.entity.monster.EntitySpider(world), 7.0D, 0.0D, 60.0D, true, true);
                decoyMob = r44Mob(new EntityZombie(world), -5.0D, -5.0D, 60.0D, true, false);
                maid.setAttackTarget(auxSpiderA);
                maid.setRevengeTarget(auxSpiderA);
            }
            default -> { }
        }
        maid.brainAi().scheduler().perception().invalidate();
        teleportsBeforeDoor = maid.teleportCount();
    }

    /** r42：8 个新玩法用例（70–77）的公共 setup 分发，全部基于 brainCaseBase 隔离场地。 */
    private void setupR42Gameplay(int index) {
        brainCaseBase("idle", false);
        // 放宽跟随起步距离（startDistance=10），避免 FOLLOW(3) 在女仆走向 3~6 格外
        // 餐点/掉落物时抢占 STEAL(13)/HOME_MEAL(19) 的低优先级导航。
        maid.setRestrictRadius(12);
        switch (index) {
            case 70 -> {
                // 封死近蛋糕 + 可达远蛋糕：共享可达性负缓存应记下墙后点并跳过重复 A*。
                BlockPos sealed = center.add(3, 0, 0);
                world.setBlockState(sealed, Blocks.CAKE.getDefaultState(), 3);
                brainExtraBlocks.add(sealed);
                sealRingAround(sealed, 1, 2);
                BlockPos open = center.add(-3, 0, 0);
                world.setBlockState(open, Blocks.CAKE.getDefaultState(), 3);
                brainExtraBlocks.add(open);
                farCakePos = open;
            }
            case 71 -> {
                // 通过 maid_edible 标签注册南瓜为可偷吃方块，突破「只认蛋糕」。
                net.minecraftforge.oredict.OreDictionary.registerOre("maid_edible", new ItemStack(Blocks.PUMPKIN));
                BlockPos pk = center.add(-3, 0, 0);
                world.setBlockState(pk, Blocks.PUMPKIN.getDefaultState(), 3);
                brainExtraBlocks.add(pk);
                farCakePos = pk;
            }
            case 72 -> {
                // 储物箱无食物，饥饿女仆应把 6 格外（超出 STEAL 半径 5）的蛋糕当作家园餐点。
                maid.setHunger(4);
                BlockPos cake = center.add(-6, 0, 0);
                world.setBlockState(cake, Blocks.CAKE.getDefaultState(), 3);
                brainExtraBlocks.add(cake);
                farCakePos = cake;
            }
            case 73 -> {
                // 数据化诱惑食物：面包（旧版硬编码 3 件不含面包）也应触发乞食。
                moveOwner(center.getX() + 3.5D, center.getY(), center.getZ() + 0.5D);
                owner.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, new ItemStack(Items.BREAD));
            }
            case 74 -> {
                // 主人手持雪球触发陪玩，女仆应消耗背包真实雪球而不是凭空造雪球。
                moveOwner(center.getX() + 4.5D, center.getY(), center.getZ() + 0.5D);
                owner.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, new ItemStack(Items.SNOWBALL));
                maid.getMaidInventory().setInventorySlotContents(0, new ItemStack(Items.SNOWBALL, 6));
            }
            case 75 -> {
                // 与主人同乘玩家操控的船（shouldLeaveMountOrSitForDanger=false，不强制下车）：
                // 走 tickPassenger，RIDE_IDLE 遇近处苦力怕应注视并冒受惊表情，不传送。
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        BlockPos wp = new BlockPos(center.getX() + dx, center.getY(), center.getZ() + dz);
                        world.setBlockState(wp, Blocks.WATER.getDefaultState(), 3);
                        brainExtraBlocks.add(wp);
                    }
                }
                moveOwner(center.getX() + 0.5D, center.getY() + 0.3D, center.getZ() + 0.5D);
                net.minecraft.entity.item.EntityBoat boat = new net.minecraft.entity.item.EntityBoat(world,
                        center.getX() + 0.5D, center.getY() + 0.3D, center.getZ() + 0.5D);
                world.spawnEntity(boat);
                spawned.add(boat);
                owner.startRiding(boat, true);
                maid.startRiding(boat, true);
                creeper = brainCreeperAt(maid.posX + 4.0D, maid.posZ);
                teleportsBeforeDoor = maid.teleportCount();
            }
            case 76 -> {
                // 喂主人任务：锁定主人目标、走去喂食，主人饥饿值真实回复。
                maid.setTaskId("feed");
                maid.brainAi().scheduler().resetWorkRetry();
                owner.getFoodStats().setFoodLevel(10);
                maid.getMaidInventory().setInventorySlotContents(0, new ItemStack(Items.BREAD, 3));
            }
            case 77 -> {
                // 饥饿时同时存在野餐篮食物与近处蛋糕：优先吃储物箱食物，蛋糕不动。
                maid.setHunger(4);
                BlockPos basket = center.add(-1, 0, 0);
                world.setBlockState(basket,
                        com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.PICNIC_BASKET.getDefaultState(), 3);
                brainExtraBlocks.add(basket);
                net.minecraft.tileentity.TileEntity te = world.getTileEntity(basket);
                if (te instanceof com.github.tartaricacid.touhoulittlemaid.block.TileEntityMaidStorage storage) {
                    storage.setInventorySlotContents(0, new ItemStack(Items.BREAD, 1));
                }
                BlockPos cake = center.add(-6, 0, 0);
                world.setBlockState(cake, Blocks.CAKE.getDefaultState(), 3);
                brainExtraBlocks.add(cake);
                farCakePos = cake;
            }
            default -> { }
        }
        maid.brainAi().scheduler().perception().invalidate();
    }

    private void setupCreeperDoctrine(int index) {
        maid.setSchedule(com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26.ALL);
        maid.setHomeModeEnable(false);
        maid.setRestrictRadius(8);
        maid.setMeleeCooldown(0);
        maid.setHunger(20);
        maid.resetActiveHand();
        maid.setHeldItem(net.minecraft.util.EnumHand.OFF_HAND, ItemStack.EMPTY);
        maid.brainAi().scheduler().suspend();
        maid.setAttackTarget(null);
        sawDodge = sawClear = false;
        baseline = maid.getHealth();
        switch (index) {
            case 49 -> {
                maid.setTaskId("attack");
                maid.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
                maid.setPosition(center.getX() + 0.5, center.getY(), center.getZ() + 0.5);
                moveOwner(center.getX() + 2.5, center.getY(), center.getZ() - 1.0);
                creeper = new EntityCreeper(world);
                // 不用 setNoAI(true)：清空 AI 任务但保留实体物理，才能验证踹开的 motion 真的生效
                creeper.tasks.taskEntries.clear();
                creeper.targetTasks.taskEntries.clear();
                creeper.setPosition(center.getX() + 2.5, center.getY(), center.getZ() + 0.5);
                creeper.getEntityAttribute(net.minecraft.entity.SharedMonsterAttributes.MAX_HEALTH).setBaseValue(200);
                creeper.setHealth(200);
                world.spawnEntity(creeper);
                spawned.add(creeper);
                creeper.ignite();
                baseline = creeper.getDistance(owner); // 初始苦力怕→主人距离，用于判断踹开
            }
            case 50 -> {
                maid.setTaskId("attack");
                maid.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
                maid.setPosition(center.getX() + 0.5, center.getY(), center.getZ() + 0.5);
                // 主人必须留在近战 8 格攻击 leash 内（旧位置 8.7 格会让 FOLLOW 抢走 COMBAT）
                moveOwner(center.getX() + 3.0, center.getY(), center.getZ() + 3.0);
                creeper = new EntityCreeper(world);
                // 保留物理（受击击退会真的把苦力怕推开），只清 AI 任务避免它自己走位
                creeper.tasks.taskEntries.clear();
                creeper.targetTasks.taskEntries.clear();
                // 满血 20 + 铁剑 8 伤害 = 三刀；放在 2.5 格（基础触及 2 格够不到，苦力怕触及 3 格才行）
                creeper.setPosition(maid.posX + 2.5, maid.posY, maid.posZ);
                world.spawnEntity(creeper);
                spawned.add(creeper);
                creeper.ignite();
                baseline = maid.getHealth();
            }
            case 51 -> {
                maid.setTaskId("ranged_attack");
                maid.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, new ItemStack(Items.BOW));
                maid.setPosition(center.getX() + 0.5, center.getY(), center.getZ() + 0.5);
                moveOwner(center.getX() + 0.5, center.getY(), center.getZ() + 4.5);
                creeper = new EntityCreeper(world);
                creeper.setNoAI(true);
                creeper.setPosition(center.getX() + 5.5, center.getY(), center.getZ() + 0.5);
                world.spawnEntity(creeper);
                spawned.add(creeper);
                baseline = maid.getDistance(creeper);
            }
            case 52 -> {
                maid.setTaskId("attack");
                maid.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
                BlockPos wild = findWildStand(center.add(20, 0, 0));
                if (wild == null) wild = center;
                maid.setPosition(wild.getX() + 0.5, wild.getY(), wild.getZ() + 0.5);
                moveOwner(wild.getX() + 0.5, wild.getY(), wild.getZ() + 4.5);
                creeper = new EntityCreeper(world);
                creeper.setNoAI(true);
                creeper.setPosition(maid.posX + 1.5, maid.posY, maid.posZ);
                creeper.getEntityAttribute(net.minecraft.entity.SharedMonsterAttributes.MAX_HEALTH).setBaseValue(200);
                creeper.setHealth(200);
                world.spawnEntity(creeper);
                spawned.add(creeper);
                creeper.ignite();
                baseline = maid.getHealth();
                LOG.info("[TLM/ai-test] wild terrain pos={} block={}", wild,
                        world.getBlockState(wild.down()).getBlock().getRegistryName());
            }
            default -> { }
        }
        // 同步一次 Brain 活动：正式游戏里活动早已是 WORK，但定向单跑用例时
        // 上一帧可能还是 IDLE，会让 canFinish 的 working 门控把首刀误判成不可补刀。
        maid.brain().tick(maid.buildBrainContext(maid.brainAi().scheduler().perception()));
    }

    /** 在目标点附近找一个可安全站立、头顶有空间且不属于石台内的自然地表点。 */
    private BlockPos findWildStand(BlockPos around) {
        for (int dx = 0; dx <= 8; dx++) {
            for (int dz = 0; dz <= 8; dz++) {
                for (int sx : new int[]{dx, -dx}) {
                    for (int sz : new int[]{dz, -dz}) {
                        BlockPos base = around.add(sx, 0, sz);
                        if (Math.abs(base.getX() - center.getX()) <= ARENA_RADIUS + 2
                                && Math.abs(base.getZ() - center.getZ()) <= ARENA_RADIUS + 2) continue;
                        BlockPos ground = world.getTopSolidOrLiquidBlock(base);
                        // isSafeStand 已检查脚下实心 + 脚/头两格可通行；不能再查 ground.up()（它的脚下是空气）
                        if (!MaidMovement.isSafeStand(world, ground)) continue;
                        return ground;
                    }
                }
            }
        }
        return null;
    }

    private void setupCombatRegression(int index) {
        maid.brainAi().scheduler().suspend();
        maid.setSchedule(com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26.ALL);
        maid.setHomeModeEnable(false);
        maid.setRestrictRadius(8);
        maid.setMeleeCooldown(0);
        maid.setPickup(false);
        maid.getMaidInventory().clear();
        maid.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, ItemStack.EMPTY);
        maid.setHunger(20);
        maid.setTaskId((index == 16 || index == 23) ? "ranged_attack" : "attack");
        // r38：近战用例给铁剑（空手不再执行攻击任务）；弓/弩用例在下方单独给弓。
        if (index != 16 && index != 23) {
            giveTestSword();
        }
        zombieNear = spawnZombie(center.add(0, 0, 2));
        zombieNear.setNoAI(true);
        baseline = zombieNear.getHealth();
        switch (index) {
            case 14 -> {
                zombieFar = spawnZombie(center.add(4, 0, 3));
                zombieFar.setNoAI(true);
                maid.setAttackTarget(zombieNear);
            }
            case 15 -> maid.setAttackType(net.minecraft.entity.EntityList.getEntityString(zombieNear),
                    com.github.tartaricacid.touhoulittlemaid.playbook.MonsterType26.NEUTRAL);
            case 16, 23 -> maid.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, new ItemStack(Items.BOW));
            case 17 -> {
                maid.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
                zombieFar = spawnZombie(center.add(1, 0, 2));
                zombieFar.setNoAI(true);
                zombieNear.setEntityInvulnerable(true);
                maid.setAttackTarget(zombieNear);
            }
            case 18 -> {
                maid.setRestrictCenter(center);
                maid.setRestrictRadius(4);
                maid.setHomeModeEnable(true);
                maid.setAttackTarget(zombieNear);
            }
            case 19, 20, 22 -> {
                if (index == 22) {
                    // 上一项刚结束跟随。清理惯性，固定为正好两格的射程边界。
                    maid.motionX = maid.motionY = maid.motionZ = 0;
                    maid.setMoveStrafing(0);
                    MaidMovement.stopDirectMove(maid);
                }
                if (index == 20) zombieNear.setDead();
                // r44：先清掉盒子周围 5×5×4 的旧墙（如上一题留下的石墙），
                // 防止新旧石盒对角相接产生像素级视线缝导致隔墙误判 LOS。
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        for (int y = 0; y < 4; y++) {
                            world.setBlockToAir(center.add(dx, y, 7 + dz));
                        }
                    }
                }
                zombieFar = spawnZombie(center.add(0, 0, 7));
                zombieFar.setNoAI(true);
                for (int y = 0; y < 4; y++) {
                    // r44：8 邻格全封（含对角）。旧 4 边环留对角缺口，女仆能挤进对角格
                    // 从斜角缝隙看到并打到「盒中」僵尸，case 19/20 的「不可达」前提失真。
                    for (int dx = -1; dx <= 1; dx++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            if (dx == 0 && dz == 0) continue;
                            world.setBlockState(center.add(dx, y, 7 + dz), Blocks.STONE.getDefaultState());
                        }
                    }
                }
                maid.setRevengeTarget(zombieFar);
                if (index != 22) maid.setAttackTarget(zombieFar);
            }
            case 24 -> {
                maid.setAttackType(net.minecraft.entity.EntityList.getEntityString(zombieNear),
                        com.github.tartaricacid.touhoulittlemaid.playbook.MonsterType26.NEUTRAL);
                maid.tryRefreshAttackTarget();
                owner.setRevengeTarget(zombieNear);
            }
        }
    }

    private EntityAnimal livestock;

    private void setupTransitions(int index) {
        maid.brainAi().scheduler().suspend();
        maid.setSchedule(com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26.ALL);
        maid.setHomeModeEnable(false);
        maid.setRestrictRadius(8);
        maid.setPickup(false);
        maid.setHunger(20);
        maid.motionX = maid.motionZ = 0;
        maid.resetInLove();
        var inv = maid.getMaidInventory();
        inv.clear();
        switch (index) {
            case 25 -> {
                setupCreeperPanic();
                creeper.setNoAI(true);
                zombieFar = spawnZombie(center.add(0, 0, 10));
                zombieFar.setNoAI(true);
                maid.setRevengeTarget(zombieFar);
            }
            case 26 -> maid.setRevengeTarget(owner);
            case 27, 36 -> {
                maid.setTaskId("attack");
                giveTestSword();
                maid.setPosition(center.getX() - (index == 27 ? 9.5 : 1.5), center.getY(), center.getZ() + 0.5);
                moveOwner(center.getX() + 10.5, center.getY(), center.getZ() + 0.5);
                zombieNear = spawnZombie(center.add(-5, 0, 0));
                zombieNear.setNoAI(true);
                maid.setAttackTarget(zombieNear);
                teleportsBeforeDoor = maid.teleportCount();
            }
            case 28 -> {
                maid.setPickup(true);
                wantedDrop = dropForPickup(1, new ItemStack(Items.STICK));
                wantedDrop.setPickupDelay(12);
            }
            case 29, 30, 31, 32, 33, 34, 35 -> {
                boolean feed = index <= 30;
                maid.setTaskId(feed ? "feed_animal" : "milk");
                maid.setRestrictCenter(center);
                maid.setHomeModeEnable(true);
                livestock = index == 29 ? new EntityChicken(world) : new EntityCow(world);
                int distance = index == 31 || index == 33 ? 6 : 1;
                livestock.setPosition(center.getX() + 0.5, center.getY(), center.getZ() + 0.5 + distance);
                livestock.setNoAI(true);
                if (index == 30) livestock.setGrowingAge(400);
                world.spawnEntity(livestock);
                spawned.add(livestock);
                inv.setInventorySlotContents(0, new ItemStack(feed ? Items.WHEAT : Items.BUCKET, index == 34 ? 1 : 2));
                if (index == 29) inv.setInventorySlotContents(1, new ItemStack(Items.WHEAT_SEEDS, 2));
                if (index == 32 || index == 34) {
                    for (int i = 1; i < inv.capacity(); i++) inv.setInventorySlotContents(i, new ItemStack(Items.STICK, 64));
                }
            }
        }
    }

    private Boolean check(int index, int t) {
        switch (index) {
            case 0 -> {
                // r38：近战用例配了铁剑，先动手的远处僵尸 20 血 ≈ 3 刀（约 36 tick）就会被打死；
                // 只要前 20 tick 锁的是它、且它确实先挨打/已死，就算优先目标正确。
                if (t <= 20 && maid.getAttackTarget() == zombieFar) {
                    sawFarFirst = true;
                }
                if (t >= 40) {
                    EntityLivingBase target = maid.getAttackTarget();
                    boolean farDead = zombieFar == null || zombieFar.isDead
                            || zombieFar.getHealth() <= 0.0F;
                    boolean ok = target == zombieFar || (sawFarFirst && farDead);
                    LOG.info("[TLM/ai-test]   target={} nearHp={} farHp={} farFirst={} farDead={}",
                            target == null ? "null" : target.getClass().getSimpleName(),
                            zombieNear == null ? "-" : zombieNear.getHealth(),
                            zombieFar == null ? "-" : zombieFar.getHealth(),
                            sawFarFirst, farDead);
                    return ok;
                }
            }
            case 1 -> {
                if (t % 20 == 0) {
                    EntityLivingBase found = com.github.tartaricacid.touhoulittlemaid.entity.ai
                            .MaidCombatLogic.findAttackTarget(maid);
                    LOG.info("[TLM/ai-test]   diag t={} state={} activity={} task={} ownerD={} startD={} target={} zombieD={} found={} seen={} inHome={}",
                            t,
                            maid.brainAi() == null ? "?" : maid.brainAi().state(),
                            maid.getActivityName(),
                            maid.getTaskId(),
                            owner == null ? "-" : String.format("%.1f", maid.getDistance(owner)),
                            String.format("%.1f",
                                    com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidGoals
                                            .FollowGoal.startDistance(maid)),
                            maid.getAttackTarget() == null ? "null"
                                    : maid.getAttackTarget().getClass().getSimpleName(),
                            zombieFar == null ? "-" : String.format("%.1f", maid.getDistance(zombieFar)),
                            found == null ? "null" : found.getClass().getSimpleName(),
                            zombieFar != null && maid.canEntityBeSeen(zombieFar),
                            zombieFar != null && com.github.tartaricacid.touhoulittlemaid.entity.ai
                                    .MaidPerception.withinHome(maid, zombieFar.getPosition()));
                }
                if (t == 90) {
                    LOG.info("[TLM/ai-test]   combat target={} dist={} state={} meleeReady={}",
                            maid.getAttackTarget() == null ? "null"
                                    : maid.getAttackTarget().getClass().getSimpleName(),
                            String.format("%.1f", zombieFar == null ? -1.0 : maid.getDistance(zombieFar)),
                            maid.brainAi() == null ? "?" : maid.brainAi().state(),
                            maid.isMeleeReady());
                }
                if (t >= 400) {
                    boolean ok = zombieFar == null || zombieFar.isDead
                            || zombieFar.getHealth() < baseline;
                    LOG.info("[TLM/ai-test]   zombieHealth {} -> {}", baseline,
                            zombieFar == null ? "-" : zombieFar.getHealth());
                    return ok;
                }
            }
            case 2 -> {
                if (maid.isRenderPanicking() || "FLEE".equals(maid.brainAi().state())) {
                    this.sawPanic = true;
                }
                if (t == 30 && !maid.isRenderPanicking()) {
                    var p = maid.brainAi().scheduler().perception();
                    LOG.info("[TLM/ai-test]   panic 未触发（activity={} threat={} dist={} near={} creeper={} alive={} d={}）",
                            maid.getActivityName(),
                            p.threat() == null ? "null" : p.threat().getClass().getSimpleName(),
                            String.format("%.1f", p.threat() == null ? -1.0 : maid.getDistance(p.threat())),
                            p.threatNear(),
                            creeper == null ? "null" : creeper.getClass().getSimpleName(),
                            creeper != null && creeper.isEntityAlive(),
                            creeper == null ? -1.0 : maid.getDistance(creeper));
                }
                if (t >= 90) {
                    double dist = maid.getDistance(creeper);
                    LOG.info("[TLM/ai-test]   distance {} -> {} panicking={} sawPanic={} {}",
                            String.format("%.1f", baseline), String.format("%.1f", dist),
                            maid.isRenderPanicking(), sawPanic, navDiag(maid));
                    return sawPanic && dist > baseline + 1.0D;
                }
            }
            case 3 -> {
                if (t >= 10) {
                    LOG.info("[TLM/ai-test]   hp={} panicTicks={} panicking={}",
                            maid.getHealth(), maid.panicTicks(), maid.isRenderPanicking());
                    return maid.panicTicks() > 0 && maid.isRenderPanicking();
                }
            }
            case 5 -> {
                if (maid.brainAi() != null && "FOLLOW".equals(maid.brainAi().state())) {
                    sawFollow = true;
                }
                if (t >= 60) {
                    double dist = maid.getDistance(owner);
                    String state = maid.brainAi() == null ? "?" : maid.brainAi().state();
                    LOG.info("[TLM/ai-test]   state={} distance {} -> {} (task=farm) {}",
                            state, String.format("%.1f", baseline), String.format("%.1f", dist),
                            navDiag(maid));
                    // 到位后 FollowGoal 会让位给工作目标，所以按「曾经 FOLLOW 过」判定，
                    // 真正的验收点是距离确实缩短
                    return sawFollow && dist < baseline - 1.0D;
                }
            }
            case 6 -> {
                travelled += Math.abs(maid.posX - prevX) + Math.abs(maid.posZ - prevZ);
                prevX = maid.posX;
                prevZ = maid.posZ;
                if (t >= 280) {
                    String state = maid.brainAi() == null ? "?" : maid.brainAi().state();
                    LOG.info("[TLM/ai-test]   state={} travelled={} 格 {}", state,
                            String.format("%.2f", travelled), navDiag(maid));
                    return travelled > 1.5D;
                }
            }
            case 7 -> {
                if (t >= 120) {
                    String state = maid.brainAi() == null ? "?" : maid.brainAi().state();
                    LOG.info("[TLM/ai-test]   hp {} -> {} hunger={} state={}",
                            String.format("%.1f", baseline),
                            String.format("%.1f", maid.getHealth()), maid.getHunger(), state);
                    return maid.getHealth() > baseline;
                }
            }
            case 8 -> {
                if (t >= 200) {
                    String state = maid.brainAi() == null ? "?" : maid.brainAi().state();
                    LOG.info("[TLM/ai-test]   activity={} inBed={} state={} bed={} distSq={} noPath={} riding={} te={}",
                            maid.getActivityName(), maid.isInBed(), state, testBed,
                            testBed == null ? "-" : String.format("%.1f", maid.getDistanceSqToCenter(testBed)),
                            maid.getNavigator().noPath(), maid.isRiding(),
                            testBed == null ? "-" : world.getTileEntity(testBed) == null ? "null"
                                    : world.getTileEntity(testBed).getClass().getSimpleName());
                    LOG.info("[TLM/ai-test]   ai trace: {}", maid.aiTrace());
                    return maid.isInBed();
                }
            }
            case 9 -> {
                if (testDoor != null && doorOpenTick < 0 && BlockDoor.isOpen(world, testDoor)) {
                    doorOpenTick = t;
                    LOG.info("[TLM/ai-test]   door became OPEN at t={} count={} maidZ={} coll={}",
                            t, maid.brainAi() == null ? -1 : maid.brainAi().doors().openedCount(),
                            String.format("%.1f", maid.posZ), maid.collidedHorizontally);
                }
                if (t >= 160) {
                    double dist = maid.getDistance(owner);
                    int opened = maid.brainAi() == null ? -1 : maid.brainAi().doors().openedCount();
                    LOG.info("[TLM/ai-test]   distance {} -> {} doorsOpened={} doorOpen={} block={} collided={} z={} doorZ={}",
                            String.format("%.1f", baseline), String.format("%.1f", dist),
                            opened, testDoor == null ? "-" : BlockDoor.isOpen(world, testDoor),
                            testDoor == null ? "-" : world.getBlockState(testDoor).getBlock().getRegistryName(),
                            maid.collidedHorizontally,
                            String.format("%.1f", maid.posZ),
                            testDoor == null ? "-" : testDoor.getZ());
                    LOG.info("[TLM/ai-test]   doors trace: {}", maid.brainAi() == null ? "-" : maid.brainAi().doors().trace());
                    LOG.info("[TLM/ai-test]   teleports={}", maid.teleportCount());
                    // 真正的验收：门被打开过，且女仆站到了墙的另一侧
                    // （之前只看 dist<7，女仆站在墙这边也可能「通过」，等于没测）。
                    // 另外要求这一段没有发生传送：传送能绕过墙，会让用例假通过。
                    return opened > 0 && testDoor != null
                            && maid.posZ > testDoor.getZ() + 0.5D
                            && maid.teleportCount() == teleportsBeforeDoor;
                }
            }
            case 4 -> {
                if (t >= 30) {
                    double dist = maid.getDistance(owner);
                    LOG.info("[TLM/ai-test]   distance {} -> {} ownerAlive={} state={}",
                            String.format("%.1f", baseline), String.format("%.1f", dist),
                            owner != null && !owner.isDead,
                            maid.brainAi() == null ? "?" : maid.brainAi().state());
                    return dist <= 10.0D;
                }
            }
            case 10 -> {
                if (t == 90 && zombieFar != null) {
                    LOG.info("[TLM/ai-test]   homeOffset: withinHome={} state={} target={} dist={}",
                            com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception
                                    .withinHome(maid, zombieFar.getPosition()),
                            maid.brainAi() == null ? "?" : maid.brainAi().state(),
                            maid.getAttackTarget() == null ? "null"
                                    : maid.getAttackTarget().getClass().getSimpleName(),
                            String.format("%.1f", maid.getDistance(zombieFar)));
                }
                if (t >= 140) {
                    boolean ok = zombieFar == null || zombieFar.isDead
                            || zombieFar.getHealth() < baseline;
                    LOG.info("[TLM/ai-test]   homeOffset zombieHealth {} -> {}", baseline,
                            zombieFar == null ? "-" : zombieFar.getHealth());
                    return ok;
                }
            }
            case 11, 12 -> {
                var inv = maid.getMaidInventory();
                if ("PICKUP".equals(maid.brainAi().state())) sawPickup = true;
                boolean partial = index == 11;
                boolean ok = sawPickup && inv.getStackInSlot(0).getItem() == Items.STICK
                        && (partial ? !blockedDrop.isDead && !wantedDrop.isDead
                            && wantedDrop.getItem().getCount() == 2 && inv.getStackInSlot(0).getCount() == 64
                            : wantedDrop.isDead && inv.getStackInSlot(0).getCount() == 3);
                if (ok || t >= 100) {
                    LOG.info("[TLM/ai-test]   sawPickup={} stack={} remaining={} {}",
                            sawPickup, inv.getStackInSlot(0), wantedDrop.isDead ? 0 : wantedDrop.getItem().getCount(), navDiag(maid));
                    return ok;
                }
            }
            case 13 -> {
                if (airPool) {
                    if ("BREATH".equals(maid.brainAi().state())) {
                        if (maid.brainAi().scheduler().running() != null) return false;
                        sawBreath = true;
                    }
                    if (sawBreath && maid.getAir() >= 100) {
                        LOG.info("[TLM/ai-test] surfaced at {} ticks, air={}", t, maid.getAir());
                        drainPool();
                        wantedDrop = dropForPickup(5, new ItemStack(Items.STICK));
                    }
                } else if ("PICKUP".equals(maid.brainAi().state())) {
                    return true;
                }
            }
            case 14 -> {
                if (t == 3) {
                    if (maid.getAttackTarget() != zombieNear) {
                        LOG.info("[TLM/ai-test]   case14 t3 mismatch target={} state={} act={} leashNear={} validNear={}",
                                maid.getAttackTarget(), maid.brainAi().state(), maid.brain().activity(),
                                com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidCombatLogic.withinAttackLeash(maid, zombieNear), com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidCombatLogic.isValidTarget(maid, zombieNear));
                        return false;
                    }
                    owner.setRevengeTarget(zombieFar);
                }
                if (t >= 6) {
                    owner.setRevengeTarget(null);
                    boolean ok14 = maid.getAttackTarget() == zombieFar;
                    if (!ok14) {
                        LOG.info("[TLM/ai-test]   case14 t{} mismatch after ownerRevenge target={} farValid={} farLeash={} farVis={} pin={} aband={} state={} act={}",
                                t, maid.getAttackTarget(), com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidCombatLogic.isValidTarget(maid, zombieFar),
                                com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidCombatLogic.withinAttackLeash(maid, zombieFar), maid.canEntityBeSeen(zombieFar),
                                maid.isCreeperTargetPinned(), maid.isAbandonedTarget(zombieFar),
                                maid.brainAi().state(), maid.brain().activity());
                    }
                    return ok14;
                }
            }
            case 15 -> {
                if (t == 10) {
                    if (maid.getAttackTarget() != null || zombieNear.getHealth() != baseline) return false;
                    maid.setRevengeTarget(zombieNear);
                }
                if (t >= 20) return maid.getAttackTarget() == zombieNear && zombieNear.getHealth() < baseline;
            }
            case 16 -> {
                // 弓对齐上游 MaidShootTargetTask：先蓄力 20 tick 再射出，给 10 tick 余量。
                if (t >= 30) return zombieNear.getHealth() < baseline
                        && maid.getHeldItemMainhand().getItemDamage() > 0;
            }
            case 17 -> {
                if (t >= 10) return !maid.isMeleeReady() && zombieFar.getHealth() == baseline
                        && maid.getHeldItemMainhand().getItemDamage() == 0;
            }
            case 18 -> {
                if (t == 3) {
                    if (maid.getAttackTarget() != zombieNear) return false;
                    zombieNear.setPosition(center.getX() + 0.5, center.getY(), center.getZ() + 5.5);
                }
                if (t >= 7) return maid.getAttackTarget() == null;
            }
            case 19, 20 -> {
                if (t == 2 && maid.getAttackTarget() != zombieFar) return false;
                if (t % 10 == 0) LOG.info("[TLM/ai-test] t={} farDistance={} nearHp={} target={} abandoned={} {}",
                        t, maid.getDistance(zombieFar), zombieNear.getHealth(),
                        maid.getAttackTarget() == zombieFar ? "far" : maid.getAttackTarget() == zombieNear ? "near" : "-",
                        maid.isAbandonedTarget(zombieFar), navDiag(maid));
                if (zombieFar.getHealth() < baseline) {
                    LOG.info("[TLM/ai-test]   case20 unexpected hit on far: t={} farPos=({},{},{}) maidPos=({},{},{}) los={} strike={} target={}",
                            t, zombieFar.posX, zombieFar.posY, zombieFar.posZ, maid.posX, maid.posY, maid.posZ,
                            maid.canEntityBeSeen(zombieFar),
                            com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidCombatLogic.meleeInStrikeRange(maid, zombieFar),
                            maid.getAttackTarget() == zombieFar ? "far" : String.valueOf(maid.getAttackTarget()));
                    return false;
                }
                if (index == 19 && maid.getAttackTarget() == zombieNear && zombieNear.getHealth() < baseline) return true;
                if (index == 20 && maid.isAbandonedTarget(zombieFar) && maid.getAttackTarget() == null) return true;
            }
            case 21 -> {
                if ("FOLLOW".equals(maid.brainAi().state())) sawFollow = true;
                if (maid.teleportCount() != teleportsBeforeDoor) return false;
                if (sawFollow && !"FOLLOW".equals(maid.brainAi().state())) {
                    LOG.info("[TLM/ai-test] arrived t={} distance={}", t, maid.getDistance(owner));
                    return maid.getDistance(owner) <= 2.25D;
                }
            }
            case 22 -> {
                // 第 2 tick 必须已经选中可见目标。近战严格要求距离 < 2，需留出起步时间。
                boolean picked = maid.getAttackTarget() == zombieNear;
                boolean hit = zombieNear.getHealth() < baseline;
                LOG.info("[TLM/ai-test] visible t={} near={} hit={} distance={} hiddenHp={}",
                        t, picked, hit, maid.getDistance(zombieNear), zombieFar.getHealth());
                if (maid.getAttackTarget() == zombieFar || zombieFar.getHealth() < zombieFar.getMaxHealth()) return false;
                if (t >= 2 && (!picked || hit || t >= 5)) return picked && hit;
            }
            case 23 -> {
                if (t == 24) {
                    if (maid.getHeldItemMainhand().getItemDamage() != 1) return false;
                    zombieNear.setDead();
                }
                if (t == 38) {
                    if ("COMBAT".equals(maid.brainAi().state())) return false;
                    zombieFar = spawnZombie(maid.getPosition().add(0, 0, 2));
                    zombieFar.setNoAI(true);
                    maid.setAttackTarget(zombieFar);
                }
                if (t >= 61) return maid.getHeldItemMainhand().getItemDamage() == 2;
            }
            case 24 -> {
                if (t >= 2) {
                    owner.setRevengeTarget(null);
                    return maid.getAttackTarget() == zombieNear && zombieNear.getHealth() < baseline;
                }
            }
            case 25 -> {
                if (t >= 2) return "FLEE".equals(maid.brainAi().state())
                        && maid.brainAi().scheduler().perception().threat() == creeper;
            }
            case 26 -> {
                if (t >= 2) return !"FLEE".equals(maid.brainAi().state()) && !maid.isRenderPanicking();
            }
            case 27 -> {
                if (t >= 2) return maid.teleportCount() > teleportsBeforeDoor && maid.getDistance(owner) < 6;
            }
            case 28 -> {
                // 场上可能还留有之前击杀产生的战利品，只检查本用例的延迟掉落物。
                var target = maid.brainAi().scheduler().perception().pickup();
                if (t < 12 && "PICKUP".equals(maid.brainAi().state())) {
                    LOG.info("[TLM/ai-test] pickup t={} wanted={} target={} delayed={}", t,
                            wantedDrop.getEntityId(), target == null ? -1 : target.getEntityId(), wantedDrop.cannotPickup());
                }
                if (t < 12 && (wantedDrop.isDead || target == wantedDrop
                        || maid.getMaidInventory().has(Items.STICK))) return false;
                if (t >= 12 && wantedDrop.isDead) return maid.getMaidInventory().has(Items.STICK);
            }
            case 29 -> {
                if (t >= 3) {
                    var inv = maid.getMaidInventory();
                    LOG.info("[TLM/ai-test] chicken love={} wheat={} seeds={}", livestock.isInLove(),
                            inv.getStackInSlot(0).getCount(), inv.getStackInSlot(1).getCount());
                    return livestock.isInLove() && !maid.isInLove()
                            && inv.getStackInSlot(0).getItem() == Items.WHEAT && inv.getStackInSlot(0).getCount() == 2
                            && inv.getStackInSlot(1).getItem() == Items.WHEAT_SEEDS && inv.getStackInSlot(1).getCount() == 1;
                }
            }
            case 30, 32 -> {
                if (t >= 3) return !livestock.isInLove() && maid.getMaidInventory().getStackInSlot(0).getCount() == 2
                        && !maid.isWorking();
            }
            case 31, 33 -> {
                if (t == 3) {
                    LOG.info("[TLM/ai-test] {} t={} working={} path={} state={}", name(index), t,
                            maid.isWorking(), !maid.getNavigator().noPath(), maid.brainAi().state());
                    if (!maid.isWorking() || maid.getNavigator().noPath()) return false;
                    if (index == 31) livestock.setPosition(center.getX() + 0.5, center.getY(), center.getZ() + 10.5);
                    else maid.setSitting(true);
                }
                if (index == 31) {
                    // r42：牛移出家后 WORK 正常停止并释放工作路径；低优先级 WANDER 可能同 tick
                    // 接管并设自己的漫游路径。只校验工作确实停了、桶未被消耗，不要求全场 noPath。
                    if (t >= 5 && !maid.isWorking() && !"WORK".equals(maid.brainAi().state())
                            && maid.getMaidInventory().getStackInSlot(0).getCount() == 2) return true;
                    if (t >= 30) return false;
                    return null;
                }
                if (t >= 5) return !maid.isWorking() && maid.getNavigator().noPath()
                        && maid.getMaidInventory().getStackInSlot(0).getCount() == 2;
            }
            case 34 -> {
                if (t >= 3) return maid.getMaidInventory().getStackInSlot(0).getItem() == Items.MILK_BUCKET;
            }
            case 35 -> {
                if (t >= 25) {
                    var inv = maid.getMaidInventory();
                    return inv.getStackInSlot(0).getItem() == Items.BUCKET && inv.getStackInSlot(0).getCount() == 1
                            && inv.getStackInSlot(1).getItem() == Items.MILK_BUCKET && !maid.isWorking();
                }
            }
            case 38 -> {
                if (!maid.onGround) return null; // 等物理更新确认落地，腾空时地面导航不会建路
                var nav = maid.getNavigator();
                boolean started = nav.tryMoveToEntityLiving(owner, 1.0);
                LOG.info("[TLM/ai-test] nav index={} start={} onGround={} maid={} owner={}", index, started, maid.onGround, maid.getPosition(), owner.getPosition());
                if (!started) return false;
                nav.updatePath();
                nav.updatePath(); // 20 tick 内第二次重算应排队
                boolean queued = nav.canUpdatePathOnTimeout();
                nav.clearPath();
                LOG.info("[TLM/ai-test] pending={} cleared={}", queued, !nav.canUpdatePathOnTimeout());
                return queued && nav.noPath() && !nav.canUpdatePathOnTimeout();
            }
            case 39 -> {
                if (!maid.onGround) return null; // 等物理更新确认落地，腾空时地面导航不会建路
                var nav = maid.getNavigator();
                boolean started = nav.tryMoveToEntityLiving(owner, 1.0);
                LOG.info("[TLM/ai-test] nav index={} start={} onGround={} maid={} owner={}", index, started, maid.onGround, maid.getPosition(), owner.getPosition());
                if (!started) return false;
                // 同格新目标无需导航。旧路线不能因新路线为空而继续执行。
                EntityZombie nearby = new EntityZombie(world);
                nearby.setPosition(maid.posX, maid.posY, maid.posZ);
                nav.tryMoveToEntityLiving(nearby, 1.0);
                return nav.noPath();
            }
            case 40 -> {
                var floor = center.east().down();
                try {
                    world.setBlockState(floor, Blocks.MAGMA.getDefaultState());
                    maid.setPosition(center.getX()+0.5, center.getY(), center.getZ()+0.5);
                    return !MaidMovement.safeDirectStep(maid, maid.posX+3, maid.posZ+3)
                            && MaidMovement.safeDirectStep(maid, maid.posX-3, maid.posZ+3);
                } finally {
                    world.setBlockState(floor, Blocks.STONE.getDefaultState());
                }
            }
            case 41, 42 -> {
                BlockPos base = center.east(3);
                BlockPos water = base.south(3);
                try {
                    for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) {
                        if (dx == 0 && dz == 0) continue;
                        world.setBlockState(base.add(dx,-1,dz), Blocks.MAGMA.getDefaultState());
                    }
                    if (index == 42) {
                        world.setBlockState(water.down(), Blocks.STONE.getDefaultState());
                        world.setBlockState(water, Blocks.WATER.getDefaultState());
                    }
                    maid.getMoveHelper().setMoveTo(maid.posX - 5, maid.posY, maid.posZ, 1);
                    boolean moved = MaidMovement.teleportToOwner(maid);
                    LOG.info("[TLM/ai-test] teleport index={} moved={} owner={} expected={} actual={} x={} moveX={} noPath={}",
                            index, moved, owner.getPosition(), water, maid.getPosition(), maid.posX, maid.getMoveHelper().getX(), maid.getNavigator().noPath());
                    if (index == 41) return !moved;
                    return moved && maid.getPosition().equals(water) && maid.getNavigator().noPath()
                            && maid.getMoveHelper().getX() == maid.posX;
                } finally {
                    world.setBlockToAir(water);
                    for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++)
                        world.setBlockState(base.add(dx,-1,dz), Blocks.STONE.getDefaultState());
                }
            }
            case 49 -> {
                if (t == 2) sawDodge = maid.brainAi().blastSource() == creeper;
                if (t >= 8) {
                    double moved = creeper.getDistance(owner) - baseline;
                    LOG.info("[TLM/ai-test] no-launch ownerDist {} -> {} moved={} dodge={} hp={}",
                            baseline, creeper.getDistance(owner), moved, sawDodge, maid.getHealth());
                    // 条令不得给苦力怕直接加速度（曾用 2.0 冲量踹飞 → 视觉瞬移）
                    return Math.abs(moved) < 0.5 && sawDodge && maid.isEntityAlive() && maid.getHealth() >= 19.0F;
                }
            }
            case 50 -> {
                if (t == 1) sawDodge = maid.brainAi().blastSource() == creeper;
                if (t >= 26) {
                    boolean dead = !creeper.isEntityAlive() || creeper.getHealth() <= 0.0F;
                    LOG.info("[TLM/ai-test] melee kill dead={} hp={} creeperHp={} blastSource={} evading={}",
                            dead, maid.getHealth(), creeper.getHealth(),
                            maid.brainAi().blastSource(), maid.brainAi().evadingBlast());
                    return dead && maid.getHealth() >= 19.0F && !maid.brainAi().evadingBlast();
                }
            }
            case 51 -> {
                if (t >= 90) {
                    double moved = maid.getDistance(creeper) - baseline;
                    LOG.info("[TLM/ai-test] standoff dist {} -> {} moved={} creeperHp={}",
                            baseline, maid.getDistance(creeper), moved, creeper.getHealth());
                    return moved > 0.5 && creeper.getHealth() < creeper.getMaxHealth();
                }
            }
            case 52 -> {
                if (t == 2) sawDodge = maid.brainAi().blastSource() == creeper;
                double d = maid.getDistance(creeper);
                // 爆炸在 t=30 发生；之后女仆会重新跟随主人（可能走回爆心方向），
                // 所以「是否到过 6 格安全线」要在整段撤离过程中累计，而不是只看 t=35。
                if (d >= 6.0) sawClear = true;
                if (t >= 32) {
                    LOG.info("[TLM/ai-test] wild escape d={} dodge={} clear={} hp={} state={}",
                            d, sawDodge, sawClear, maid.getHealth(), maid.brainAi().state());
                    return sawDodge && sawClear && maid.isEntityAlive() && maid.getHealth() >= baseline;
                }
            }
            case 53 -> {
                if (t < 60) {
                    // 空手阶段：不得锁定目标、不得造成任何伤害
                    if (maid.getAttackTarget() != null) {
                        LOG.info("[TLM/ai-test]   empty-hand 非法锁定目标 t={} target={}", t,
                                maid.getAttackTarget().getClass().getSimpleName());
                        return false;
                    }
                    if (zombieNear.getHealth() != baseline) {
                        LOG.info("[TLM/ai-test]   empty-hand 仍造成伤害 t={} hp={}", t,
                                zombieNear.getHealth());
                        return false;
                    }
                    if (t == 59) {
                        maid.getMaidInventory().setInventorySlotContents(0,
                                new ItemStack(Items.IRON_SWORD));
                    }
                }
                if (t >= 220) {
                    LOG.info("[TLM/ai-test]   empty_hand_no_attack: zombieHp {} -> {} main={} target={}",
                            baseline, zombieNear.getHealth(), maid.getHeldItemMainhand(),
                            maid.getAttackTarget() == null ? "null"
                                    : maid.getAttackTarget().getClass().getSimpleName());
                    return zombieNear.getHealth() < baseline;
                }
            }
            case 54 -> {
                // r39 回归：拿剑的远程女仆必须靠近战退路打伤僵尸（r38 会站桩不动）
                if (t >= 200) {
                    LOG.info("[TLM/ai-test]   ranged_sword_falls_back_to_melee: zombieHp {} -> {} main={} target={}",
                            baseline, zombieNear.getHealth(), maid.getHeldItemMainhand(),
                            maid.getAttackTarget() == null ? "null"
                                    : maid.getAttackTarget().getClass().getSimpleName());
                    return zombieNear.getHealth() < baseline;
                }
            }
            case 55 -> {
                double d = maid.getDistance(zombieNear);
                if (d < bandExtremeDist) bandExtremeDist = d;
                if (t >= 85) {
                    LOG.info("[TLM/ai-test]   ranged_holds_ideal_band: initD={} minD={} nowD={} hp={} bowDmg={}",
                            String.format("%.2f", baseline), String.format("%.2f", bandExtremeDist),
                            String.format("%.2f", d), zombieNear.getHealth(),
                            maid.getHeldItemMainhand().getItemDamage());
                    return bandExtremeDist >= 7.5D && maid.getDistance(zombieNear) <= 20.0D
                            && zombieNear.getHealth() < zombieNear.getMaxHealth()
                            && maid.getHeldItemMainhand().getItemDamage() >= 1;
                }
            }
            case 56 -> {
                double d = maid.getDistance(zombieNear);
                if (d > bandExtremeDist) bandExtremeDist = d;
                if (t >= 88) {
                    LOG.info("[TLM/ai-test]   ranged_kites_and_shoots: initD={} maxD={} nowD={} hp={} bowDmg={}",
                            String.format("%.2f", baseline), String.format("%.2f", bandExtremeDist),
                            String.format("%.2f", d), zombieNear.getHealth(),
                            maid.getHeldItemMainhand().getItemDamage());
                    return bandExtremeDist > baseline + 2.0D && d >= 7.0D
                            && zombieNear.getHealth() < zombieNear.getMaxHealth();
                }
            }
            case 57 -> {
                if (t == 20) {
                    // 固定把双方摆到场地对角（maid≈(-4,-4), owner≈(+9,+9)），主人-女仆距约 19.8 > 归队线 14
                    maid.setPosition(center.getX() - 4.5D, center.getY(), center.getZ() - 4.5D);
                    maid.motionX = maid.motionZ = 0.0D;
                    maid.getNavigator().clearPath();
                    moveOwner(center.getX() + 9.5D, center.getY(), center.getZ() + 9.5D);
                }
                double ownerD = maid.getDistance(owner);
                if ("FOLLOW".equals(maid.brainAi().state()) && ownerD >= 14.0D) phaseSeen = true;
                if (phaseSeen && ownerD < bandExtremeDist) bandExtremeDist = ownerD;
                if (t % 20 == 0) {
                    LOG.info("[TLM/ai-test]   ranged_rejoins_owner t={} state={} ownerD={} minAfter={} teleports={}",
                            t, maid.brainAi().state(), String.format("%.2f", ownerD),
                            String.format("%.2f", bandExtremeDist), maid.teleportCount());
                }
                if (t >= 140) {
                    return phaseSeen && bandExtremeDist <= 9.5D
                            && maid.teleportCount() == teleportsBeforeDoor
                            && zombieNear.getHealth() < zombieNear.getMaxHealth();
                }
            }
            case 58 -> {
                if (maid.getAttackTarget() == zombieFar) return false;
                if (t == 1 && maid.brain().activity() != com.github.tartaricacid.touhoulittlemaid.ai.MaidActivity.IDLE) {
                    LOG.info("[TLM/ai-test]   nonwork_self_defense expected IDLE but activity={}", maid.brain().activity());
                    return false;
                }
                if (t == 3) maid.setRevengeTarget(zombieNear);
                if (t >= 45) {
                    LOG.info("[TLM/ai-test]   nonwork_self_defense_only: activity={} target={} attackerHp={} farHp={} main={}",
                            maid.brain().activity(), maid.getAttackTarget() == zombieNear ? "near" : "?",
                            zombieNear.getHealth(), zombieFar.getHealth(), maid.getHeldItemMainhand());
                    return maid.brain().activity() == com.github.tartaricacid.touhoulittlemaid.ai.MaidActivity.IDLE
                            && zombieNear.getHealth() < baseline && zombieFar.getHealth() == zombieFar.getMaxHealth();
                }
            }
            case 59 -> {
                if (maid.getAttackTarget() == zombieFar) return false;
                if (t == 1 && maid.brain().activity() != com.github.tartaricacid.touhoulittlemaid.ai.MaidActivity.IDLE
                        && maid.brain().activity() != com.github.tartaricacid.touhoulittlemaid.ai.MaidActivity.RIDE_IDLE) {
                    LOG.info("[TLM/ai-test]   nonwork_owner_defense expected IDLE/RIDE_IDLE but activity={}", maid.brain().activity());
                    return false;
                }
                if (t == 2) {
                    if (!maid.isSitting()) return false;
                    owner.setRevengeTarget(zombieNear);
                    zombieNear.setAttackTarget(owner);
                }
                if (t >= 4 && !maid.isSitting() && maid.getAttackTarget() == zombieNear
                        && zombieNear.getHealth() < baseline) {
                    LOG.info("[TLM/ai-test]   nonwork_owner_defense_leaves_sit: t={} sit={} hp={} farHp={} state={}",
                            t, maid.isSitting(), zombieNear.getHealth(), zombieFar.getHealth(), maid.brainAi().state());
                    return zombieFar.getHealth() == zombieFar.getMaxHealth();
                }
            }
            case 60 -> {
                net.minecraft.entity.EntityLivingBase cur = maid.getAttackTarget();
                if (cur != null && cur != auxTarget) {
                    switchCount++;
                    auxTarget = cur;
                }
                if (t >= 2 && t <= 32 && t % 4 == 0) {
                    maid.setRevengeTarget((t / 4) % 2 == 0 ? zombieFar : zombieNear);
                }
                if (t == 33) {
                    recordedSwitches = switchCount;
                    maid.setRevengeTarget(null);
                    urgentTarget = zombieFar;
                    owner.setRevengeTarget(zombieFar);
                }
                if (t >= 42) {
                    LOG.info("[TLM/ai-test]   target_stickiness_no_pingpong: crossfireSwitches={} now={} urgentOk={}",
                            recordedSwitches, maid.getAttackTarget() == zombieNear ? "near"
                                    : maid.getAttackTarget() == zombieFar ? "far" : "other",
                            maid.getAttackTarget() == urgentTarget);
                    return recordedSwitches <= 2 && maid.getAttackTarget() == urgentTarget;
                }
            }
            case 61 -> {
                double d = maid.getDistance(creeper);
                if (maid.brainAi().evadingBlast() || maid.brainAi().blastSource() != null) sawDodge = true;
                if (d >= 7.5D) sawClear = true;
                if (sawClear && !maid.brainAi().evadingBlast()
                        && creeper.isEntityAlive() && creeper.getCreeperState() > 0) {
                    phaseSeen = true; // 撤出圈后且引信还在烧时已交还正常战斗
                }
                if (!creeper.isEntityAlive()) {
                    LOG.info("[TLM/ai-test]   lit_creeper_ranged_reengages creeper exploded early t={} maidHp={}", t, maid.getHealth());
                    return false;
                }
                if (sawDodge && phaseSeen && creeper.getHealth() < creeper.getMaxHealth()
                        && maid.getHealth() >= baseline && d >= 6.0D) {
                    LOG.info("[TLM/ai-test]   lit_creeper_ranged_reengages PASS t={} dist={} creeperHp={} maidHp={} fuseState={}",
                            t, String.format("%.2f", d), creeper.getHealth(), maid.getHealth(), creeper.getCreeperState());
                    return true;
                }
            }
            case 62 -> {
                if (t % 10 == 0 && wantedDrop != null && !wantedDrop.isDead) {
                    com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidTargets.take(claimHolder, wantedDrop);
                }
                String st = maid.brainAi().state();
                if ("PICKUP".equals(st)) recordedSwitches++;
                boolean cachedClaimed = maid.brainAi().scheduler().perception().pickup() == wantedDrop;
                if (cachedClaimed) switchCount++; // 复用 switchCount 记录感知缓存命中被预约物品的次数
                boolean absorbed = wantedDrop == null || wantedDrop.isDead || maid.getMaidInventory().has(Items.STICK);
                // PickupGoal 不得因该物品反复进出：要求 PICKUP 状态总时长也极短（≤1 tick 容差）
                if (t >= 65) {
                    LOG.info("[TLM/ai-test]   pickup_claimed_item_no_spin: pickupTicks={} claimedCacheHits={} absorbed={} state={}",
                            recordedSwitches, switchCount, absorbed, st);
                    return !absorbed && recordedSwitches <= 2 && switchCount == 0 && phaseSeen;
                }
            }
            case 63 -> {
                String st = maid.brainAi().state();
                if ("PICKUP".equals(prevGoalState) && "WORK".equals(st)) recordedSwitches++;
                prevGoalState = st;
                boolean gotItem = maid.getMaidInventory().has(Items.STICK) || (wantedDrop != null && wantedDrop.isDead);
                if (gotItem && t >= 20) {
                    phaseSeen = true;
                }
                if (phaseSeen || t >= 130) {
                    LOG.info("[TLM/ai-test]   work_probe_yields_to_pickup: picked={} pickupToWorkFlips={} t={} state={} hasStick={} dropAlive={}",
                            phaseSeen, recordedSwitches, t, st, maid.getMaidInventory().has(Items.STICK),
                            wantedDrop != null && !wantedDrop.isDead);
                    return phaseSeen && recordedSwitches <= 1;
                }
            }
            case 64 -> {
                String st = maid.brainAi().state();
                if (milkCaseT < 0 && maid.getMaidInventory().has(Items.MILK_BUCKET)) {
                    milkCaseT = t;
                    LOG.info("[TLM/ai-test]   locked_work milked at t={}", t);
                }
                if (milkCaseT > 0 && t > milkCaseT + 1 && t < milkCaseT + 37) {
                    if ("WORK".equals(st) && !"WORK".equals(prevGoalState)) recordedSwitches++;
                }
                prevGoalState = st;
                if (t >= 75) {
                    LOG.info("[TLM/ai-test]   locked_work_survives_cooldown: milkedT={} workReentriesInCooldown={} state={} milkCount={}",
                            milkCaseT, recordedSwitches, st, maid.getMaidInventory().has(Items.MILK_BUCKET));
                    return milkCaseT > 0 && recordedSwitches <= 1;
                }
            }
            case 65 -> {
                double d = maid.getDistance(creeper);
                if (d > bandExtremeDist) bandExtremeDist = d;
                String st = maid.brainAi().state();
                if ("FLEE".equals(st)) phaseSeen = true;
                if (t >= 60) {
                    LOG.info("[TLM/ai-test]   panic_low_workrange_still_flees: sawFlee={} initD={} maxD={} nowD={} workRange={} maidHp={}",
                            phaseSeen, String.format("%.2f", baseline), String.format("%.2f", bandExtremeDist),
                            String.format("%.2f", d), maid.getWorkRange(), maid.getHealth());
                    return phaseSeen && bandExtremeDist > baseline + 2.0D && maid.getHealth() >= 20.0F;
                }
            }
            case 66 -> {
                double d = maid.getDistance(creeper);
                if (d > bandExtremeDist) bandExtremeDist = d;
                if (!com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception.withinHome(maid, maid.getPosition())) {
                    sawClear = true; // 曾越过家园围栏走出去（没瞬移）
                }
                if (t == 88) {
                    LOG.info("[TLM/ai-test]   panic_home_fence pre-clean maxD={} crossedHome={} state={} teleports={}",
                            String.format("%.2f", bandExtremeDist), sawClear, maid.brainAi().state(), maid.teleportCount());
                    creeper.setDead();
                    maid.setRevengeTarget(null);
                    maid.brainAi().scheduler().perception().invalidate();
                }
                if (t >= 126) {
                    LOG.info("[TLM/ai-test]   panic_home_fence_escape_clean_stop: maxD={} crossHome={} endD={} state={} panicAct={} renderPanic={} moveHelper={} teleports={}",
                            String.format("%.2f", bandExtremeDist), sawClear, String.format("%.2f", maid.getDistance(creeper)),
                            maid.brainAi().state(), maid.brain().activity(), maid.isRenderPanicking(),
                            maid.getMoveHelper().isUpdating(), maid.teleportCount());
                    return bandExtremeDist >= 9.5D && sawClear && maid.brain().activity()
                            != com.github.tartaricacid.touhoulittlemaid.ai.MaidActivity.PANIC
                            && !maid.isRenderPanicking() && !"FLEE".equals(maid.brainAi().state())
                            && maid.teleportCount() == teleportsBeforeDoor && maid.getHealth() >= 20.0F;
                }
            }
            case 67 -> {
                if (t >= 2 && t <= 44 && t % 5 == 0) {
                    boolean near = (t / 5) % 2 == 0;
                    creeper.setPosition(maid.posX + (near ? 7.3D : 8.3D), maid.posY, maid.posZ);
                }
                if (t == 46) creeper.setPosition(maid.posX + 18.0D, maid.posY, maid.posZ);
                boolean isPanicAct = maid.brain().activity() == com.github.tartaricacid.touhoulittlemaid.ai.MaidActivity.PANIC;
                if (isPanicAct != lastPanicAct) {
                    recordedSwitches++;
                    lastPanicAct = isPanicAct;
                }
                if (t % 10 == 0) {
                    LOG.info("[TLM/ai-test]   panic_boundary t={} act={} flips={} d={} state={}",
                            t, maid.brain().activity(), recordedSwitches, String.format("%.2f", maid.getDistance(creeper)), maid.brainAi().state());
                }
                if (t >= 84) {
                    LOG.info("[TLM/ai-test]   panic_boundary_hysteresis: flips={} endAct={} renderPanic={} state={}",
                            recordedSwitches, maid.brain().activity(), maid.isRenderPanicking(), maid.brainAi().state());
                    return recordedSwitches <= 2 && maid.brain().activity() != com.github.tartaricacid.touhoulittlemaid.ai.MaidActivity.PANIC
                            && !maid.isRenderPanicking() && !"FLEE".equals(maid.brainAi().state());
                }
            }
            case 68 -> {
                String st = maid.brainAi().state();
                boolean isHome = "HOME".equals(st);
                if (isHome) phaseSeen = true;
                if (phaseSeen) {
                    if (isHome) nonHomeStreak = 0;
                    else {
                        nonHomeStreak++;
                        if (nonHomeStreak > maxNonHomeStreak) maxNonHomeStreak = nonHomeStreak;
                    }
                }
                if (t % 20 == 0) {
                    LOG.info("[TLM/ai-test]   home_backoff t={} state={} sawHome={} maxNonHomeStreak={} teleports={} maidPos=({},{},{})",
                            t, st, phaseSeen, maxNonHomeStreak, maid.teleportCount() - teleportsBeforeDoor,
                            String.format("%.1f", maid.posX), String.format("%.1f", maid.posY), String.format("%.1f", maid.posZ));
                }
                if (t >= 180) {
                    return phaseSeen && maxNonHomeStreak >= 25 && maid.teleportCount() == teleportsBeforeDoor;
                }
            }
            case 78 -> {
                if (auxSpiderA != null) {
                    pinMaidAggro(auxSpiderA, true);
                    if (com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidCombatLogic
                            .meleeInStrikeRange(maid, auxSpiderA)) phaseSeen = true;
                }
                if (t >= 8 && healthOrZero(auxSpiderA) < baseline && phaseSeen) {
                    LOG.info("[TLM/ai-test]   spider_wide_reach: t={} spiderHp={} maidHp={}",
                            t, healthOrZero(auxSpiderA), maid.getHealth());
                    return true;
                }
                if (t >= 100) {
                    LOG.info("[TLM/ai-test]   spider_wide_reach FAIL-DIAG: spiderHp={} state={} inStrike={} d={}",
                            healthOrZero(auxSpiderA), maid.brainAi().state(), phaseSeen,
                            auxSpiderA == null ? -1 : maid.getDistance(auxSpiderA));
                    return false;
                }
            }
            case 79 -> {
                pinMaidAggro(auxSpiderA, true);
                pinMaidAggro(auxSpiderB, true);
                double dealt = sumHealthStart - hpSum(auxSpiderA, auxSpiderB);
                if ((t >= 45 && dealt >= 50.0D) || t >= 120) {
                    LOG.info("[TLM/ai-test]   spider_kb_metrics: t={} dmg={} maidHp={} state={} teleports={}",
                            t, String.format("%.1f", dealt), String.format("%.1f", maid.getHealth()),
                            maid.brainAi().state(), maid.teleportCount() - teleportsBeforeDoor);
                    return dealt >= 45.0D && maid.getHealth() >= 8.0F
                            && maid.teleportCount() == teleportsBeforeDoor;
                }
            }
            case 80 -> {
                if (maid.getAttackTarget() == auxSpiderA) lockStreak++; else lockStreak = 0;
                if (lockStreak > maxLockStreak) maxLockStreak = lockStreak;
                boolean groundHurt = healthOrZero(zombieNear) < baseline || zombieNear == null || zombieNear.isDead;
                if (t >= 50) {
                    LOG.info("[TLM/ai-test]   wall_climber: groundHurt={} maxWallLockStreak={} teleports={} maidHp={}",
                            groundHurt, maxLockStreak, maid.teleportCount() - teleportsBeforeDoor, maid.getHealth());
                    return groundHurt && maxLockStreak <= 10
                            && maid.teleportCount() == teleportsBeforeDoor;
                }
            }
            case 81 -> {
                pinMaidAggro(auxSpiderA, true);
                if (t == 10) {
                    auxSpiderB = r44Mob(new net.minecraft.entity.monster.EntitySpider(world), 1.4D, 0.0D, 50.0D, true, true);
                    baseline = healthOrZero(auxSpiderB);
                }
                if (t >= 10) pinMaidAggro(auxSpiderB, true);
                if (auxSpiderB != null) {
                    if (maid.getAttackTarget() == auxSpiderB && milkCaseT < 0) milkCaseT = t;
                    if (milkCaseT > 0 && healthOrZero(auxSpiderB) < baseline) {
                        LOG.info("[TLM/ai-test]   closer_biter: switchedAt={} delta={} bHp={}",
                                milkCaseT, milkCaseT - 10L, healthOrZero(auxSpiderB));
                        return milkCaseT - 10L <= 8L;
                    }
                }
                if (t >= 80) {
                    LOG.info("[TLM/ai-test]   closer_biter FAIL-DIAG: target={} milkCaseT={} bHp={}",
                            maid.getAttackTarget() == auxSpiderB ? "B" : (maid.getAttackTarget() == auxSpiderA ? "A" : "other"),
                            milkCaseT, healthOrZero(auxSpiderB));
                    return false;
                }
            }
            case 82 -> {
                if (maid.getAttackTarget() == decoyMob) {
                    LOG.warn("[TLM/ai-test]   case 82 targeted passive decoy!");
                    return false;
                }
                if (t == 2) maid.setRevengeTarget(auxSpiderA);
                pinMaidAggro(auxSpiderA, true);
                if (t == 20) {
                    auxSpiderB = r44Mob(new net.minecraft.entity.monster.EntitySpider(world), -1.8D, 0.0D, 50.0D, true, true);
                }
                if (auxSpiderB != null) pinMaidAggro(auxSpiderB, true);
                if (t >= 85) {
                    double dealtA = baseline - healthOrZero(auxSpiderA);
                    boolean fought = dealtA > 0.0D || healthOrZero(auxSpiderB) < 50.0D || auxSpiderA == null || auxSpiderA.isDead;
                    LOG.info("[TLM/ai-test]   nonwork_reactive: fought={} decoyHp={} act={} state={}",
                            fought, healthOrZero(decoyMob), maid.brain().activity(), maid.brainAi().state());
                    return fought && healthOrZero(decoyMob) >= 60.0F;
                }
            }
            case 83 -> {
                double curSum = 0.0D;
                int alive = 0;
                for (net.minecraft.entity.EntityLivingBase e : world.getEntitiesWithinAABB(
                        net.minecraft.entity.EntityLivingBase.class, new net.minecraft.util.math.AxisAlignedBB(center).grow(12.0D))) {
                    if (e == maid || e == owner || e instanceof com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid) continue;
                    if (e.isEntityAlive()) { curSum += e.getHealth(); alive++; }
                }
                long clears = com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidPathNavigate.pathClearCount() - pathClearStart;
                long searches = com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidPathNavigate.pathSearchCount() - pathSearchStart;
                double dmg = sumHealthStart - curSum;
                if ((dmg >= 70.0D && t >= 90) || t >= 225) {
                    LOG.info("[TLM/ai-test]   horde_metrics: t={} clears={} (per100t={}) searches={} (per100t={}) dmg={} aliveMobs={} maidHp={} teleports={}",
                            t, clears, String.format("%.1f", clears * 100.0D / Math.max(1, t)),
                            searches, String.format("%.1f", searches * 100.0D / Math.max(1, t)),
                            String.format("%.1f", dmg), alive,
                            String.format("%.1f", maid.getHealth()), maid.teleportCount() - teleportsBeforeDoor);
                    return clears <= 55L && searches <= 95L && dmg >= 60.0D
                            && maid.isEntityAlive() && maid.getHealth() >= 5.0F
                            && maid.teleportCount() == teleportsBeforeDoor;
                }
            }
            case 84 -> {
                pinMaidAggro(auxSpiderA, true);
                if (t == 1 || (maid.teleportCount() != teleportsBeforeDoor && !phaseSeen)) {
                    phaseSeen = maid.teleportCount() != teleportsBeforeDoor;
                    LOG.info("[TLM/ai-test]   close_yield_first: t={} state={} target={} ownerDist={} spiderDist={} teleported={}",
                            t, maid.brainAi().state(), maid.getAttackTarget(), maid.getDistance(owner),
                            maid.getDistance(auxSpiderA), phaseSeen);
                }
                boolean spiderThreatClose = auxSpiderA != null && !auxSpiderA.isDead
                        && maid.getDistance(auxSpiderA) <= 6.5D
                        && auxSpiderA.getHealth() > 15.0F;
                if ("FOLLOW".equals(maid.brainAi().state()) && spiderThreatClose) followBadTicks++;
                if (t >= 80) {
                    LOG.info("[TLM/ai-test]   close_yield_follow: followBadTicks={} spiderHp={} state={} teleports={}",
                            followBadTicks, healthOrZero(auxSpiderA), maid.brainAi().state(),
                            maid.teleportCount() - teleportsBeforeDoor);
                    return followBadTicks <= 3 && healthOrZero(auxSpiderA) < baseline
                            && maid.teleportCount() == teleportsBeforeDoor;
                }
            }
            case 85 -> {
                if (maid.getAttackTarget() == decoyMob) {
                    LOG.warn("[TLM/ai-test]   case 85 targeted passive decoy!");
                    return false;
                }
                pinMaidAggro(auxSpiderA, true);
                if (t == 16) {
                    // 按此刻女仆实际站位在 1.4m 处生成 B（不能按初始 center 生成——女仆已向 A 前进了几格）
                    var sp = new net.minecraft.entity.monster.EntitySpider(world);
                    sp.setPosition(maid.posX + 1.4D, maid.posY, maid.posZ);
                    sp.getEntityAttribute(net.minecraft.entity.SharedMonsterAttributes.MAX_HEALTH).setBaseValue(50.0D);
                    sp.setHealth(50.0F);
                    sp.setNoAI(true);
                    sp.setAttackTarget(maid);
                    world.spawnEntity(sp);
                    spawned.add(sp);
                    auxSpiderB = sp;
                    baseline = healthOrZero(auxSpiderB);
                }
                if (auxSpiderB != null) pinMaidAggro(auxSpiderB, true);
                if (t >= 16 && auxSpiderB != null) {
                    if (maid.getAttackTarget() == auxSpiderB && milkCaseT < 0) milkCaseT = t;
                    if (milkCaseT > 0 && (healthOrZero(auxSpiderB) < baseline || auxSpiderB.isDead)) {
                        LOG.info("[TLM/ai-test]   nonwork_biter: switchedAt={} delta={} bHp={} decoyHp={}",
                                milkCaseT, milkCaseT - 16L, healthOrZero(auxSpiderB), healthOrZero(decoyMob));
                        return milkCaseT - 16L <= 20L && healthOrZero(decoyMob) >= 60.0F;
                    }
                }
                if (t >= 105) {
                    LOG.info("[TLM/ai-test]   nonwork_biter FAIL-DIAG: milkCaseT={} bHp={} state={} act={}",
                            milkCaseT, healthOrZero(auxSpiderB), maid.brainAi().state(), maid.brain().activity());
                    return false;
                }
            }
            case 86, 88 -> {
                boolean reroute = index == 88;
                if ("BREATH".equals(maid.brainAi().state())) {
                    if (maid.brainAi().scheduler().running() != null) return false;
                    sawBreath = true;
                    if (reroute && !phaseSeen && maid.posX >= center.getX() + 1.0D) {
                        phaseSeen = true;
                        for (int height = 0; height < 3; height++) {
                            world.setBlockState(center.add(2, height, 0), Blocks.GLASS.getDefaultState(), 3);
                        }
                        LOG.info("[TLM/ai-test]   blocked_breath: t={} pos={}", t, maid.getPosition());
                    }
                }
                if ((sawBreath && maid.getAir() >= 100) || t >= 115) {
                    LOG.info("[TLM/ai-test]   covered_breath t={} air={} reroute={} blocked={} {}",
                            t, maid.getAir(), reroute, phaseSeen, navDiag(maid));
                    boolean reachedExit = reroute ? phaseSeen && maid.posX <= center.getX() - 4.0D
                            : maid.posX >= center.getX() + 3.9D;
                    return sawBreath && maid.getAir() >= 100 && reachedExit
                            && maid.getHealth() >= baseline && maid.teleportCount() == teleportsBeforeDoor;
                }
            }
            case 87, 89 -> {
                sawDodge |= maid.brainAi().evadingBlast();
                double first = maid.getDistance(creeper);
                double second = maid.getDistance(secondBlast);
                boolean mixed = index == 89;
                if (!creeper.isDead && !secondBlast.isDead) {
                    boolean clear = first >= CreeperDoctrine.blastRadius(false)
                            && second >= CreeperDoctrine.blastRadius(mixed);
                    sawClear = mixed ? clear : sawClear || clear;
                }
                if ((creeper.isDead && secondBlast.isDead) || t >= 60) {
                    LOG.info("[TLM/ai-test]   dual_blast t={} first={} second={} powered={} clear={} hp={} {}",
                            t, first, second, secondBlast.getPowered(), sawClear, maid.getHealth(), navDiag(maid));
                    return creeper.isDead && secondBlast.isDead && secondBlast.getPowered() == mixed && sawDodge && sawClear
                            && maid.getHealth() >= baseline && maid.teleportCount() == teleportsBeforeDoor;
                }
            }
            case 90 -> {
                maid.setAir(300);
                moveOwner(center.getX() + 10.5D, center.getY() + 0.5D, center.getZ() + 0.5D);
                owner.motionY = 0.0D;
                boolean navDriven = maid.getNavigator() instanceof com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidPathNavigate wnav
                        && wnav.isWaterFollowMode();
                if (navDriven && maid.isWaterSwimming()) sawBreath = true;
                double dx = maid.posX - owner.posX, dy = maid.posY - owner.posY, dz = maid.posZ - owner.posZ;
                double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (dist <= 4.0D || t >= 175) {
                    LOG.info("[TLM/ai-test]   underwater_start t={} dist={} waterDrivenSeen={} swim={} minY={} {}",
                            t, String.format("%.2f", dist), sawBreath, maid.isWaterSwimming(),
                            String.format("%.2f", maid.getEntityBoundingBox().minY), navDiag(maid));
                    return sawBreath && dist <= 4.5D && maid.getEntityBoundingBox().minY <= center.getY() + 3.2D
                            && maid.teleportCount() == teleportsBeforeDoor;
                }
            }
            case 91 -> {
                maid.setAir(300);
                moveOwner(center.getX() + 10.5D, center.getY() + 1.5D, center.getZ() + 0.5D);
                owner.motionY = 0.0D;
                boolean navDriven = maid.getNavigator() instanceof com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidPathNavigate wnav
                        && wnav.isWaterFollowMode();
                if (navDriven) phaseSeen = true;
                if (maid.getEntityBoundingBox().minY < center.getY() + 1.6D && maid.posX > center.getX() + 4.0D && maid.posX < center.getX() + 9.0D) {
                    // 已下潜穿过隔墙底洞
                    sawBreath = true;
                }
                double dist = maid.getDistance(owner);
                if (dist <= 4.0D || t >= 215) {
                    LOG.info("[TLM/ai-test]   underwater_shaft t={} dist={} waterDriven={} doveUnder={} pos={}",
                            t, String.format("%.2f", dist), phaseSeen, sawBreath, maid.getPosition());
                    return phaseSeen && sawBreath && dist <= 4.5D
                            && maid.teleportCount() == teleportsBeforeDoor;
                }
            }
            case 92 -> {
                if (maid.brainAi().isSeekingAir()) {
                    sawBreath = true;
                    if (maid.teleportCount() != teleportsBeforeDoor) {
                        // 换气接管期间绝不允许被跟随传送拉走；记录到 milkCaseT 供最终判定失败。
                        milkCaseT = 1L;
                    }
                }
                if (maid.getAir() >= 140 && sawBreath) phaseSeen = true;
                if ((phaseSeen && !maid.brainAi().isSeekingAir()) || t >= 255) {
                    LOG.info("[TLM/ai-test]   breath_no_tp t={} air={} sawBreath={} released={} tpDuringBreath={} pos={}",
                            t, maid.getAir(), sawBreath, phaseSeen, milkCaseT > 0, maid.getPosition());
                    return sawBreath && phaseSeen && !maid.brainAi().isSeekingAir()
                            && milkCaseT < 0;
                }
            }
            case 93 -> {
                boolean hasBuff = maid.isPotionActive(Potion.getPotionFromResourceLocation("water_breathing"));
                boolean potionGoneFromSlot = !com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidBreathPolicy
                        .isWaterBreathingPotion(maid.getMaidInventory().getStackInSlot(2));
                int potionCount = 0;
                int bottleCount = maid.getHeldItemMainhand().getItem() == Items.GLASS_BOTTLE ? 1 : 0;
                for (int i = 0; i < maid.getMaidInventory().getSizeInventory(); i++) {
                    ItemStack st = maid.getMaidInventory().getStackInSlot(i);
                    if (com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidBreathPolicy.isWaterBreathingPotion(st)) potionCount += st.getCount();
                    if (st.getItem() == Items.GLASS_BOTTLE) bottleCount += st.getCount();
                }
                boolean swordInHand = maid.getHeldItemMainhand().getItem() == Items.IRON_SWORD;
                if ((hasBuff && swordInHand && potionCount == 0 && bottleCount == 1 && !maid.brainAi().isSeekingAir()) || t >= 135) {
                    LOG.info("[TLM/ai-test]   drink_potion t={} air={} buff={} sword={} potions={} bottles={} state={}",
                            t, maid.getAir(), hasBuff, swordInHand, potionCount, bottleCount, maid.brainAi().state());
                    return hasBuff && swordInHand && potionGoneFromSlot && potionCount == 0 && bottleCount == 1
                            && !maid.brainAi().isSeekingAir() && maid.teleportCount() == teleportsBeforeDoor;
                }
            }
            case 94 -> {
                maid.setAir(300);
                if (zombieNear == null) return false;
                // 固定目标在中层水中（模拟水下悬停目标），避免僵尸自己游走或沉底混淆三维追击断言。
                if (t < 30 && !zombieNear.isDead) {
                    zombieNear.setPosition(center.getX() + 7.5D, center.getY() + 3.0D, center.getZ() + 0.5D);
                    zombieNear.motionY = 0.0D;
                }
                if (zombieNear.getHealth() < baseline) sumHealthStart = maid.getEntityBoundingBox().minY;
                boolean maidReachedMidDepth = maid.getEntityBoundingBox().minY >= center.getY() + 1.8D;
                boolean hurt = zombieNear.getHealth() < baseline || zombieNear.isDead;
                if (hurt && maidReachedMidDepth || t >= 235) {
                    LOG.info("[TLM/ai-test]   underwater_melee t={} targetHp={}/{} maidMinY={} midDepth={} hurt={} {}",
                            t, zombieNear.getHealth(), baseline, String.format("%.2f", maid.getEntityBoundingBox().minY),
                            maidReachedMidDepth, hurt, navDiag(maid));
                    return hurt && maidReachedMidDepth && maid.teleportCount() == teleportsBeforeDoor;
                }
            }
            case 96 -> {
                return lifeCase96(t);
            }
            case 97 -> {
                return lifeCase97(t);
            }
            case 98 -> {
                return lifeCase98(t);
            }
            case 99 -> { return lifeCase102(t); }
            case 100 -> { return lifeCase103(t); }
            case 101 -> { return lifeCase104(t); }
            case 102 -> { return lifeCase105(t); }
            case 103 -> { return lifeCase106(t); }
            case 104 -> { return lifeCase107(t); }
            case 105 -> { return lifeCase108(t); }
            case 106 -> { return lifeCase109(t); }
            case 95 -> {
                if (maid.brainAi().isSeekingAir()) phaseSeen = true;
                if (t % 10 == 0) maid.setAir(40);
                double dist = maid.getDistance(owner);
                if (t >= 75) {
                    LOG.info("[TLM/ai-test]   breath_exempt t={} air={} enteredBreath={} dist={} {}",
                            t, maid.getAir(), phaseSeen, String.format("%.2f", dist), navDiag(maid));
                    return !phaseSeen && dist < 10.0D && maid.teleportCount() == teleportsBeforeDoor;
                }
            }
            case 70 -> {
                String st = maid.brainAi().state();
                if ("STEAL".equals(st)) phaseSeen = true;
                if (t >= 110) {
                    var p = maid.brainAi().scheduler().perception();
                    boolean ateOpen = world.getBlockState(farCakePos).getBlock() != Blocks.CAKE
                            || world.getBlockState(farCakePos).getValue(net.minecraft.block.BlockCake.BITES) > 0;
                    boolean sealedIntact = world.getBlockState(center.add(3, 0, 0)).getBlock() == Blocks.CAKE;
                    int cached = p.reachableCacheSize();
                    LOG.info("[TLM/ai-test]   poi_cache: ateOpen={} sealedIntact={} cached={} state={}",
                            ateOpen, sealedIntact, cached, st);
                    return ateOpen && sealedIntact && cached >= 1
                            && cached <= com.github.tartaricacid.touhoulittlemaid.ai.ReachabilityPolicy.MAX_ENTRIES;
                }
            }
            case 71 -> {
                if ("STEAL".equals(maid.brainAi().state())) phaseSeen = true;
                if (t >= 110) {
                    boolean gone = world.isAirBlock(farCakePos);
                    LOG.info("[TLM/ai-test]   edible_ore: gone={} hunger={} state={}",
                            gone, maid.getHunger(), maid.brainAi().state());
                    return phaseSeen && gone && maid.getHunger() >= 20;
                }
            }
            case 72 -> {
                if ("HOME_MEAL".equals(maid.brainAi().state())) phaseSeen = true;
                if (t >= 150) {
                    boolean bitten = world.getBlockState(farCakePos).getBlock() != Blocks.CAKE
                            || world.getBlockState(farCakePos).getValue(net.minecraft.block.BlockCake.BITES) > 0;
                    LOG.info("[TLM/ai-test]   home_meal_fallback: sawHomeMeal={} bitten={} hunger={} state={}",
                            phaseSeen, bitten, maid.getHunger(), maid.brainAi().state());
                    // r43：饥饿自然衰减会让 t=150 时比刚吃完低 1 点，>=5 仍能证明「啃过可食方块」
                    // （起始 4 且不进食只会在 150 tick 内 ≤4），同时避免计时漂移误判。
                    return phaseSeen && bitten && maid.getHunger() >= 5;
                }
            }
            case 73 -> {
                if ("BEG".equals(maid.brainAi().state()) || maid.isBegging()) phaseSeen = true;
                if (t >= 80) {
                    LOG.info("[TLM/ai-test]   beg_bread: sawBeg={} hunger={} state={}",
                            phaseSeen, maid.getHunger(), maid.brainAi().state());
                    return phaseSeen;
                }
            }
            case 74 -> {
                if ("SNOWBALL".equals(maid.brainAi().state())) phaseSeen = true;
                if (t >= 150) {
                    int left = 0;
                    var inv = maid.getMaidInventory();
                    for (int i = 0; i < inv.getSizeInventory(); i++) {
                        ItemStack st = inv.getStackInSlot(i);
                        if (!st.isEmpty() && st.getItem() == Items.SNOWBALL) left += st.getCount();
                    }
                    boolean handsClean = maid.getHeldItemMainhand().isEmpty() && maid.getHeldItemOffhand().isEmpty();
                    LOG.info("[TLM/ai-test]   snowball_stock: sawSnowball={} left={} handsClean={} state={}",
                            phaseSeen, left, handsClean, maid.brainAi().state());
                    return phaseSeen && left < 6 && left >= 1;
                }
            }
            case 75 -> {
                if (t >= 50) {
                    boolean emote = !maid.getEmote().isEmpty();
                    LOG.info("[TLM/ai-test]   ride_threat: riding={} emote={} teleports={} state={} act={}",
                            maid.isRiding(), emote, maid.teleportCount() - teleportsBeforeDoor,
                            maid.brainAi().state(), maid.brain().activity());
                    // 真实载具骑乘态由 tickPassenger 处理威胁注视与表情，不打断载具跟随。
                    return maid.isRiding() && emote && maid.teleportCount() == teleportsBeforeDoor;
                }
            }
            case 76 -> {
                if (t >= 110) {
                    int food = owner.getFoodStats().getFoodLevel();
                    LOG.info("[TLM/ai-test]   feed_owner: food={} state={}", food, maid.brainAi().state());
                    return food > 10 && maid.getTaskId().equals("feed");
                }
            }
            case 77 -> {
                if ("HOME_MEAL".equals(maid.brainAi().state())) phaseSeen = true;
                if (t >= 150) {
                    net.minecraft.tileentity.TileEntity te = world.getTileEntity(center.add(-1, 0, 0));
                    boolean basketEmpty = !(te instanceof com.github.tartaricacid.touhoulittlemaid.block.TileEntityMaidStorage storage)
                            || storage.getStackInSlot(0).isEmpty();
                    boolean cakeIntact = world.getBlockState(farCakePos).getBlock() == Blocks.CAKE
                            && world.getBlockState(farCakePos).getValue(net.minecraft.block.BlockCake.BITES) == 0;
                    LOG.info("[TLM/ai-test]   meal_priority: basketEmpty={} cakeIntact={} hunger={} state={}",
                            basketEmpty, cakeIntact, maid.getHunger(), maid.brainAi().state());
                    return basketEmpty && cakeIntact && maid.getHunger() >= 6;
                }
            }
            case 69 -> {
                boolean ateFar = false;
                if (farCakePos != null) {
                    net.minecraft.block.state.IBlockState s = world.getBlockState(farCakePos);
                    if (!(s.getBlock() instanceof net.minecraft.block.BlockCake)) ateFar = true;
                    else ateFar = s.getValue(net.minecraft.block.BlockCake.BITES) > 0;
                }
                BlockPos nearPos = center.add(4, 0, 0);
                net.minecraft.block.state.IBlockState ns = world.getBlockState(nearPos);
                boolean nearUntouched = ns.getBlock() instanceof net.minecraft.block.BlockCake
                        && ns.getValue(net.minecraft.block.BlockCake.BITES) == 0;
                if (ateFar || t >= 175) {
                    LOG.info("[TLM/ai-test]   blocked_nearest_cake_skips_to_second: ateFar={} nearUntouched={} t={} state={} farBlock={} pos={}",
                            ateFar, nearUntouched, t, maid.brainAi().state(),
                            world.getBlockState(farCakePos).getBlock().getRegistryName(), navDiag(maid));
                    return ateFar && nearUntouched;
                }
            }
            case 48 -> {
                if (t == 8) maid.swingArm(net.minecraft.util.EnumHand.MAIN_HAND);
                if (t == 17) maid.swingArm(net.minecraft.util.EnumHand.OFF_HAND);
                if (maid.swingProgress > 0 && maid.isSwingInProgress) {
                    if (t > 8 && t < 17 && maid.swingingHand == net.minecraft.util.EnumHand.MAIN_HAND) sawMainSwing = true;
                    if (t > 17 && maid.swingingHand == net.minecraft.util.EnumHand.OFF_HAND) sawOffSwing = true;
                }
                if (t == 26) {
                    LOG.info("[TLM/ai-test] swing main={} off={} active={} progress={} sprint={}",
                            sawMainSwing, sawOffSwing, maid.isSwingInProgress, maid.swingProgress, maid.isSprinting());
                    return sawMainSwing && sawOffSwing && !maid.isSwingInProgress && maid.swingProgress == 0
                            && !maid.isSprinting() && maid.brainAi().blastSource() == null;
                }
            }
            case 44 -> {
                if (maid.brainAi().blastSource() != null) return false;
                if (creeper.getHealth() < creeper.getMaxHealth()) return true;
            }
            case 45 -> {
                if (t == 2) sawDodge = maid.brainAi().blastSource() == creeper && !maid.isHandActive();
                if (t == 6) creeper.setCreeperState(-1);
                if (t >= 8 && maid.brainAi().blastSource() == null && maid.isHandActive()) return sawDodge;
            }
            case 46, 47 -> {
                double distance = maid.getDistance(creeper);
                double radius = index == 47 ? 12 : 6;
                if (t == 2) sawDodge = maid.brainAi().blastSource() == creeper;
                if (sawClear && distance < radius) return false;
                if (!creeper.isDead && t > 1 && maid.brainAi().blastSource() != creeper) sawDodge = false;
                if (distance >= radius) sawClear = true;
                if (creeper.isDead || t % 10 == 0) {
                    LOG.info("[TLM/ai-test] escape {} motion=({}, {})", navDiag(maid), maid.motionX, maid.motionZ);
                    LOG.info("[TLM/ai-test] blast t={} powered={} dead={} dodge={} distance={} hp={} -> {} teleports={}",
                            t, creeper.getPowered(), creeper.isDead, sawDodge, distance, baseline, maid.getHealth(),
                            maid.teleportCount() - teleportsBeforeDoor);
                }
                if (creeper.isDead) return t >= 30 && creeper.getPowered() == (index == 47) && sawDodge && sawClear
                        && maid.isEntityAlive() && maid.getHealth() >= baseline && maid.teleportCount() == teleportsBeforeDoor;
            }
            case 43 -> {
                if ("FOLLOW".equals(maid.brainAi().state())) sawFollow = true;
                if (maid.getDistance(owner) <= 2.1 || t >= budget(index)) {
                    for (int z = -2; z <= 2; z++) for (int y = 0; y < 3; y++)
                        world.setBlockToAir(center.add(3, y, z));
                    LOG.info("[TLM/ai-test] detour ticks={} distance={} teleports={}",
                            t, maid.getDistance(owner), maid.teleportCount() - teleportsBeforeDoor);
                    return sawFollow && maid.teleportCount() == teleportsBeforeDoor && maid.getDistance(owner) <= 2.1;
                }
            }
            case 37 -> {
                // 从同一落点依次探测平地、岩浆块、四格落差与单级台阶。
                // r38：x 取 +0.25 而不是 +0.5 —— 前探点 dx*fraction 数学上恰好落在
                // cx+1.0 的方块边界上，浮点舍入会随机取到 cx 或 cx+1 两个列，
                // 偶尔测不到岩浆/深坑所在的列（本用例偶发 FAIL 的根因）。
                maid.setPosition(center.getX() + 0.25D, center.getY(), center.getZ() + 0.5D);
                BlockPos floor = center.east().down();
                double x = maid.posX + 4;
                boolean safeFlat = false, safeMagma = true, safePit = true, safeRefill = false;
                try {
                    safeFlat = MaidMovement.safeDirectStep(maid, x, maid.posZ);
                    world.setBlockState(floor, Blocks.MAGMA.getDefaultState());
                    safeMagma = MaidMovement.safeDirectStep(maid, x, maid.posZ);
                    for (int i = 0; i < 8; i++) world.setBlockToAir(floor.down(i));
                    safePit = MaidMovement.safeDirectStep(maid, x, maid.posZ);
                    world.setBlockState(floor.down(), Blocks.STONE.getDefaultState());
                    safeRefill = MaidMovement.safeDirectStep(maid, x, maid.posZ);
                } finally {
                    for (int i = 0; i < 8; i++) world.setBlockState(floor.down(i), Blocks.STONE.getDefaultState());
                }
                LOG.info("[TLM/ai-test]   direct_step flat={} magma={} pit={} refill={} maid=({},{},{}) floor={} feetBlock={} floorBlock={} colE={}",
                        safeFlat, safeMagma, safePit, safeRefill,
                        String.format("%.3f", maid.posX), String.format("%.3f", maid.posY), String.format("%.3f", maid.posZ),
                        floor, world.getBlockState(new BlockPos(maid.posX, maid.posY, maid.posZ)),
                        world.getBlockState(floor), world.getBlockState(center.east()));
                return safeFlat && !safeMagma && !safePit && safeRefill;
            }
            case 36 -> {
                if (t >= 2) return maid.teleportCount() == teleportsBeforeDoor && maid.getAttackTarget() == zombieNear
                        && "COMBAT".equals(maid.brainAi().state());
            }
            default -> { }
        }
        return null;
    }

    private void record(int index, boolean ok) {
        if (ok) passed++; else failed++;
        LOG.info("[TLM/ai-test] case {} {}", name(index), ok ? "PASS" : "FAIL");
    }

    private void finish() {
        finished = true;
        completed = true;
        LOG.info("[TLM/ai-test] RESULT {}/{} passed, {} failed",
                passed, passed + failed, failed);
        cleanupMobs();
        if (maid != null) {
            maid.setTaskId("idle");
            maid.setCustomNameTag("");
            maid.setHealth(maid.getMaxHealth());
        }
        if (owner != null && ownerHome != null) {
            moveOwner(ownerHome.getX() + 0.5D, ownerHome.getY(), ownerHome.getZ() + 0.5D);
        }
        // 无头模式：跑完就申请关服，否则 gradle runServer 会一直挂着
        if ("1".equals(System.getenv("TLM_AI_SELFTEST_EXIT"))) {
            LOG.info("[TLM/ai-test] 自检结束，请求关闭服务端");
            server.initiateShutdown();
        }
    }

    // ------------------------------------------------------------------
    // 工具
    // ------------------------------------------------------------------

    private EntityZombie spawnZombie(BlockPos pos) {
        EntityZombie zombie = new EntityZombie(world);
        zombie.setPosition(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D);
        zombie.setAttackTarget(maid);
        world.spawnEntity(zombie);
        spawned.add(zombie);
        return zombie;
    }


    // ------------------------------------------------------------------
    // r58：野餐、凿子雕像与火烤手办闭环（第 96–101 题）
    // ------------------------------------------------------------------

    private net.minecraft.item.Item regItem(String id) {
        return net.minecraft.item.Item.REGISTRY.getObject(
                new net.minecraft.util.ResourceLocation("touhou_little_maid", id));
    }

    private void setupLifeCase(int index) {
        brainCaseBase("idle", false);
        maid.setSchedule(com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26.ALL);
        maid.setHunger(20);
        maid.setFavorability(0);
        maid.resetJoyCooldowns();
        maid.brainAi().scheduler().suspend();
        lifeCenter = center.add(0, 0, -2);
        lifeFoodBefore = 0;
        teleportsBeforeDoor = maid.teleportCount();
        for (int dx = -10; dx <= 10; dx++) {
            for (int dz = -10; dz <= 10; dz++) {
                BlockPos ground = lifeCenter.add(dx, -1, dz);
                world.setBlockState(ground, Blocks.STONE.getDefaultState(), 3);
                for (int dy = 0; dy <= 8; dy++) {
                    BlockPos p = lifeCenter.add(dx, dy, dz);
                    net.minecraft.block.Block b = world.getBlockState(p).getBlock();
                    world.setBlockToAir(p);
                }
            }
        }
        moveOwner(lifeCenter.getX() + 14.5D, lifeCenter.getY(), lifeCenter.getZ() + 14.5D);
        maid.setPosition(lifeCenter.getX() + 0.5D, lifeCenter.getY(), lifeCenter.getZ() + 0.5D);
        owner.setGameType(net.minecraft.world.GameType.SURVIVAL);

        if (index == 96) {
            NonNullList<ItemStack> foods = com.github.tartaricacid.touhoulittlemaid.block.PicnicMatNbt.createStacks();
            foods.set(0, new ItemStack(Items.BREAD, 6));
            foods.set(4, new ItemStack(Items.COOKED_PORKCHOP, 3));
            ItemStack basket = new ItemStack(com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.PICNIC_BASKET);
            com.github.tartaricacid.touhoulittlemaid.item.ItemPicnicBasket.setItems(basket, foods);
            owner.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, basket);
            boolean basketItemHeld = basket.getItem() instanceof com.github.tartaricacid.touhoulittlemaid.item.ItemPicnicBasket;
            // 右键空气：服务端直接走 GUI 逻辑入口校验返回类型；再右键地面铺 5×5
            net.minecraft.util.ActionResult<ItemStack> airResult =
                    basket.getItem().onItemRightClick(world, owner, net.minecraft.util.EnumHand.MAIN_HAND);
            owner.inventory.currentItem = 0;
            boolean placed = ((com.github.tartaricacid.touhoulittlemaid.item.ItemPicnicBasket) basket.getItem())
                    .onItemUse(owner, world, lifeCenter.down(),
                            net.minecraft.util.EnumHand.MAIN_HAND, net.minecraft.util.EnumFacing.UP,
                            0.5F, 1.0F, 0.5F) == net.minecraft.util.EnumActionResult.SUCCESS;
            lifeFoodBefore = basketItemHeld && placed ? 1 : 0;
            owner.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, ItemStack.EMPTY);
        } else if (index == 97) {
            NonNullList<ItemStack> foods = com.github.tartaricacid.touhoulittlemaid.block.PicnicMatNbt.createStacks();
            foods.set(2, new ItemStack(Items.BREAD, 4));
            com.github.tartaricacid.touhoulittlemaid.block.BlockPicnicMat.placeMat(world, lifeCenter,
                    net.minecraft.util.EnumFacing.NORTH, foods);
            lifeFoodBefore = 4;
            maid.setHunger(8);
            maid.setTaskId("idle");
            maid.setHomeModeEnable(true);
            maid.setRestrictCenter(lifeCenter);
            maid.setRestrictRadius(16);
            maid.setPosition(lifeCenter.getX() + 4.5D, lifeCenter.getY(), lifeCenter.getZ() + 0.5D);
            maid.brainAi().scheduler().resetMealCooldowns();
            world.setWorldTime(6000L);
            moveOwner(lifeCenter.getX() - 0.5D, lifeCenter.getY(), lifeCenter.getZ() - 5.5D);
        } else if (index == 98) {
            NonNullList<ItemStack> foods = com.github.tartaricacid.touhoulittlemaid.block.PicnicMatNbt.createStacks();
            foods.set(1, new ItemStack(Items.BREAD, 5));
            com.github.tartaricacid.touhoulittlemaid.block.BlockPicnicMat.placeMat(world, lifeCenter,
                    net.minecraft.util.EnumFacing.NORTH, foods);
            int[] indices = {0, 1, 2, 3};
            for (int i = 0; i < 4; i++) {
                EntityMaid m = new EntityMaid(world);
                m.setTamed(true);
                m.setOwnerId(owner.getUniqueID());
                m.setPosition(lifeCenter.getX() + 0.5D + (indices[i] % 2 == 0 ? 2 : -2), lifeCenter.getY(),
                        lifeCenter.getZ() + 0.5D + (indices[i] < 2 ? 2 : -2));
                m.brainAi().scheduler().suspend();
                world.spawnEntity(m);
                spawned.add(m);
                lifeMaids.add(m);
                com.github.tartaricacid.touhoulittlemaid.block.BlockPicnicMat.startMaidSit(m, lifeCenter, indices[i]);
            }
            owner.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, ItemStack.EMPTY);
            // 破坏非中心一格（dx=2, dz=1）
            BlockPos breakPos = lifeCenter.add(2, 0, 1);
            net.minecraft.block.state.IBlockState breakState = world.getBlockState(breakPos);
            breakState.getBlock().removedByPlayer(breakState, world, breakPos, owner, false);
        }
    }


    private void setupLifeCaseR59(int index) {
        setupLifeCase(96);
        cleanupMobs();
        maid.getSchedulePos().clearAll();
        maid.setHomeModeEnable(false);
        maid.setSchedule(MaidSchedule26.DAY);
        maid.setAttackTarget(null);
        world.setWorldTime(6000L);
        if (index == 99) {
            BlockPos w = lifeCenter;
            BlockPos i = lifeCenter.add(8, 0, 0);
            BlockPos r = lifeCenter.add(0, 0, 8);
            ItemStack compass = compassWith(w, i, r);
            ((ItemKappaCompass) compass.getItem()).applyTo(maid, owner, compass);
            com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidScheduleHome.applyCurrentTarget(maid);
            world.setWorldTime(6000L);
        } else if (index == 100) {
            BlockPos w = lifeCenter.add(-30, 0, 0);
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    world.setBlockState(w.add(dx, -1, dz), Blocks.STONE.getDefaultState(), 3);
                }
            }
            ItemStack compass = compassWith(w, lifeCenter, lifeCenter);
            ((ItemKappaCompass) compass.getItem()).applyTo(maid, owner, compass);
            maid.setPosition(lifeCenter.getX() + 0.5D, lifeCenter.getY(), lifeCenter.getZ() + 0.5D);
            com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidScheduleHome.applyCurrentTarget(maid);
            maid.brainAi().scheduler().suspend();
            lifeFoodBefore = maid.teleportCount();
        } else if (index == 101) {
            ItemStack compass = compassWith(lifeCenter.add(2, 0, 0), lifeCenter.add(5, 0, 0), lifeCenter.add(-3, 0, 0));
            ((ItemKappaCompass) compass.getItem()).applyTo(maid, owner, compass);
        } else if (index == 102) {
            owner.getCooldownTracker().removeCooldown(com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.TRUMPET);
            maid.setHomeModeEnable(true);
            maid.getSchedulePos().writeFromCompass(lifeCenter, lifeCenter, lifeCenter, maid.dimension);
            maid.setPosition(lifeCenter.getX() + 24.5D, lifeCenter.getY(), lifeCenter.getZ() + 0.5D);
            owner.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND,
                    new ItemStack(com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.TRUMPET));
            owner.setGameType(net.minecraft.world.GameType.CREATIVE);
        } else if (index == 103) {
            maid.getSchedulePos().clearAll();
            maid.setHomeModeEnable(false);
        }
    }

    private ItemStack compassWith(BlockPos w, BlockPos i, BlockPos r) {
        ItemStack stack = new ItemStack(regItem("kappa_compass"));
        ItemKappaCompass.putSlotForTest(stack, 0, w);
        ItemKappaCompass.putSlotForTest(stack, 1, i);
        ItemKappaCompass.putSlotForTest(stack, 2, r);
        return stack;
    }

    private Boolean lifeCase102(int t) {
        BlockPos c = maid.getRestrictCenter();
        int r = maid.getRestrictRadius();
        boolean workOk = maid.isHomeModeEnable() && r == 12 && c.equals(lifeCenter);
        if (workOk && t == 5) world.setWorldTime(18000L); // DAY 下切 REST
        boolean restOk = r == 6 && c.equals(lifeCenter.add(0, 0, 8));
        if (t >= 10) {
            LOG.info("[TLM/ai-test]   r59_102 workOk={} restOk={} center={} radius={}", workOk, restOk, c, r);
            return workOk && restOk;
        }
        return null;
    }

    private Boolean lifeCase103(int t) {
        BlockPos c = maid.getRestrictCenter();
        double dist = Math.sqrt(maid.getDistanceSqToCenter(c));
        if (t >= 45) {
            LOG.info("[TLM/ai-test]   r59_103 center={} radius={} dist={}", c, maid.getRestrictRadius(), String.format("%.2f", dist));
            return c.equals(lifeCenter.add(-30, 0, 0)) && maid.getRestrictRadius() == 12
                    && (dist < 29.0D || !maid.getNavigator().noPath());
        }
        return null;
    }

    private Boolean lifeCase104(int t) {
        if (t == 3) {
            boolean written = maid.getSchedulePos().isConfigured() && maid.isHomeModeEnable();
            // 模拟玩家潜行右键清配置的核心动作（与 applyTo 中 player.isSneaking() 分支一致的 API）
            maid.getSchedulePos().clearAll();
            maid.setRestrictCenter(BlockPos.ORIGIN);
            maid.setHomeModeEnable(false);
            lifeFoodBefore = (written && !maid.getSchedulePos().isConfigured() && !maid.isHomeModeEnable()
                    && maid.getRestrictCenter().equals(BlockPos.ORIGIN)) ? 1 : 0;
        }
        return t >= 6 ? lifeFoodBefore == 1 : null;
    }

    private Boolean lifeCase105(int t) {
        if (t == 3) {
            ItemStack trump = new ItemStack(com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.TRUMPET);
            ((com.github.tartaricacid.touhoulittlemaid.item.ItemTrumpet) trump.getItem())
                    .onItemUseFinish(trump, world, owner);
            lifeFoodBefore = !maid.isHomeModeEnable() && maid.getDistance(owner) < 10.0D ? 1 : 0;
        }
        if (t == 4) {
            BlockPos before = maid.getPosition();
            ItemStack trump = new ItemStack(com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.TRUMPET);
            trump.getItem().onItemUseFinish(trump, world, owner);
            lifeFoodBefore += owner.getCooldownTracker().hasCooldown(trump.getItem()) && before.equals(maid.getPosition()) ? 10 : 0;
        }
        return t >= 8 ? lifeFoodBefore >= 10 : null;
    }

    private Boolean lifeCase106(int t) {
        if (t == 2) {
            maid.getMaidInventory().setInventorySlotContents(0, new ItemStack(Items.BREAD, 3));
            com.github.tartaricacid.touhoulittlemaid.entity.EntityTombstone tomb = com.github.tartaricacid.touhoulittlemaid.entity.MaidTombstones.build(maid, owner.getUniqueID());
            tomb.setMaidName(new net.minecraft.util.text.TextComponentString("r59-tomb"));
            world.spawnEntity(tomb);
            spawned.add(tomb);
            MaidWorldData data = MaidWorldData.get(world.getMinecraftServer());
            data.putMaid(owner.getUniqueID(), new MaidWorldData.Record(
                    maid.getUniqueID(), maid.dimension, lifeCenter.getX(), lifeCenter.getY(), lifeCenter.getZ(), maid.getName(), 1L));
            data.putTomb(owner.getUniqueID(), new MaidWorldData.Record(
                    tomb.getUniqueID(), tomb.dimension, lifeCenter.getX(), lifeCenter.getY(), lifeCenter.getZ(), "r59-tomb", 1L));
            // 墓碑取走/销毁时走 onRemovedFromWorld 清档
            tomb.setDead();
            world.removeEntity(tomb);
            maid.onRemovedFromWorld(); // 模拟区块卸载（未死亡时登记）
            List<MaidWorldData.Record> maids = data.mergedMaids(world.getMinecraftServer(), owner.getUniqueID(), owner.posX, owner.posZ);
            List<MaidWorldData.Record> tombs = data.mergedTombs(world.getMinecraftServer(), owner.getUniqueID(), owner.posX, owner.posZ);
            // 女仆仍在世界加载中，merge 会用实时位置覆盖；墓碑被取走则不应再出现
            boolean maidPresent = maids.stream().anyMatch(r -> r.uuid.equals(maid.getUniqueID()));
            boolean tombGone = tombs.stream().noneMatch(r -> r.uuid.equals(tomb.getUniqueID()));
            lifeFoodBefore = maidPresent && tombGone ? 1 : 0;
            LOG.info("[TLM/ai-test]   r59_106 maidPresent={} tombGone={} maids={} tombs={}",
                    maidPresent, tombGone, maids.size(), tombs.size());
        }
        return t >= 5 ? lifeFoodBefore == 1 : null;
    }

    private Boolean lifeCase107(int t) {
        if (t == 2) {
            ItemStack scroll = new ItemStack(regItem("red_fox_scroll"));
            // 跨维度追踪写入测试：在维度 0 的卷轴里写入维度 -1（下界）的坐标
            ItemFoxScroll.setTrackDimension(scroll, -1, 120, 64, -80);
            net.minecraft.nbt.NBTTagCompound tag = ItemFoxScroll.getTrackInfo(scroll);
            boolean crossDim = tag != null && tag.getInteger("dim") == -1
                    && tag.getInteger("x") == 120 && tag.getInteger("y") == 64 && tag.getInteger("z") == -80;
            // 右键服务端打开 GUI 包发送逻辑（独立验证不会抛异常）
            ItemFoxScroll.sendFoxScrollGui(world, owner, false);
            lifeFoodBefore = crossDim ? 1 : 0;
            LOG.info("[TLM/ai-test]   r59_107 crossDimTrack={} dim={}", crossDim, tag == null ? -99 : tag.getInteger("dim"));
        }
        return t >= 6 ? lifeFoodBefore == 1 : null;
    }

    private Boolean lifeCase108(int t) {
        if (t == 2) {
            ItemStack io = new ItemStack(regItem("wireless_io"));
            ItemStack bread = new ItemStack(net.minecraft.init.Items.BREAD);
            ItemStack apple = new ItemStack(net.minecraft.init.Items.APPLE);
            boolean legacyPass = com.github.tartaricacid.touhoulittlemaid.item.ItemWirelessIO
                    .allowsMove(bread, io);
            ItemStack oneBread = bread.copy();
            oneBread.setCount(1);
            com.github.tartaricacid.touhoulittlemaid.item.ItemWirelessIO.setFilter(io, 0, oneBread);
            com.github.tartaricacid.touhoulittlemaid.item.ItemWirelessIO.setFilterConfigured(io, true);
            boolean whitePass = com.github.tartaricacid.touhoulittlemaid.item.ItemWirelessIO
                    .allowsMove(bread, io);
            boolean whiteBlock = com.github.tartaricacid.touhoulittlemaid.item.ItemWirelessIO
                    .allowsMove(apple, io);
            com.github.tartaricacid.touhoulittlemaid.item.ItemWirelessIO.setBlacklist(io, true);
            boolean blackBlock = com.github.tartaricacid.touhoulittlemaid.item.ItemWirelessIO
                    .allowsMove(bread, io);
            boolean blackPass = com.github.tartaricacid.touhoulittlemaid.item.ItemWirelessIO
                    .allowsMove(apple, io);
            boolean[] config = new boolean[36];
            config[3] = true;
            com.github.tartaricacid.touhoulittlemaid.item.ItemWirelessIO.setSlotConfig(io, config);
            boolean[] roundTrip = com.github.tartaricacid.touhoulittlemaid.item.ItemWirelessIO
                    .getSlotConfig(io);
            boolean slotOk = roundTrip.length == 36 && roundTrip[3] && !roundTrip[4];
            boolean ok = legacyPass && whitePass && !whiteBlock && !blackBlock && blackPass && slotOk;
            lifeFoodBefore = ok ? 1 : 0;
            LOG.info("[TLM/ai-test]   r60_108 legacyPass={} whitePass={} whiteBlock={} blackBlock={} blackPass={} slotOk={}",
                    legacyPass, whitePass, whiteBlock, blackBlock, blackPass, slotOk);
        }
        return t >= 5 ? lifeFoodBefore == 1 : null;
    }

    /**
     * r61：备份规则与照片净化链路。纯内存检查，不启动世界线程或真实磁盘任务；
     * 自动备份的 NBT / 原子文件行为分别由 JUnit 与服务层门禁覆盖。
     */
    private Boolean lifeCase109(int t) {
        if (t < 5) return null;
        UUID id = UUID.fromString("61000000-0000-0000-0000-000000000109");
        int ticks = com.github.tartaricacid.touhoulittlemaid.playbook.MaidBackupPolicy
                .intervalTicks(5);
        int offset = Math.floorMod(id.hashCode(), ticks);
        boolean due = com.github.tartaricacid.touhoulittlemaid.playbook.MaidBackupPolicy
                .isDue(ticks + offset, id, 5);

        NBTTagCompound source = new NBTTagCompound();
        source.setLong("UUIDMost", 7L);
        source.setString("Pos", "runtime-position");
        source.setString("OwnerUUID", owner.getUniqueID().toString());
        source.setFloat("Health", 17.0F);
        ItemStack photo = com.github.tartaricacid.touhoulittlemaid.item.MaidStore
                .createFromBackupSnapshot(com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.PHOTO,
                        source, "backup-self-test");
        NBTTagCompound stored = com.github.tartaricacid.touhoulittlemaid.item.MaidStore.readStored(photo);
        boolean clean = stored != null && !stored.hasKey("UUIDMost") && !stored.hasKey("Pos")
                && owner.getUniqueID().toString().equals(stored.getString("OwnerUUID"))
                && stored.getFloat("Health") == 17.0F;
        boolean name = "backup-self-test".equals(
                com.github.tartaricacid.touhoulittlemaid.item.MaidStore.maidName(photo));
        LOG.info("[TLM/ai-test]   maid_backup due={} clean={} name={}", due, clean, name);
        return due && clean && name;
    }

    private int countLifeBlocks(BlockPos c, net.minecraft.block.Block target, int r) {
        int n = 0;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int dy = -1; dy <= 8; dy++) {
                    if (world.getBlockState(c.add(dx, dy, dz)).getBlock() == target) n++;
                }
            }
        }
        return n;
    }

    private int droppedBasketCount(BlockPos around) {
        int n = 0;
        for (EntityItem item : world.getEntitiesWithinAABB(EntityItem.class,
                new net.minecraft.util.math.AxisAlignedBB(around).grow(8.0D))) {
            ItemStack s = item.getItem();
            if (!item.isDead && s.getItem()
                    == com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.PICNIC_BASKET) {
                n++;
            }
        }
        return n;
    }

    private Boolean lifeCase96(int t) {
        if (t < 5) return null;
        BlockPos placedCenter = lifeCenter; // facing=UP → center = pos.up() = lifeCenter
        int count = countLifeBlocks(placedCenter, com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.PICNIC_MAT, 2);
        com.github.tartaricacid.touhoulittlemaid.block.TileEntityPicnicMat mat =
                com.github.tartaricacid.touhoulittlemaid.block.BlockPicnicMat.centerTile(world, placedCenter);
        ItemStack s0 = mat != null ? mat.getStackInSlot(0) : ItemStack.EMPTY;
        ItemStack s4 = mat != null ? mat.getStackInSlot(4) : ItemStack.EMPTY;
        boolean centerFlag = world.getBlockState(placedCenter).getValue(
                com.github.tartaricacid.touhoulittlemaid.block.BlockPicnicMat.CENTER);
        boolean ok = lifeFoodBefore == 1 && count == 25 && mat != null && centerFlag
                && s0.getCount() == 6 && s4.getCount() == 3
                && owner.getHeldItemMainhand().isEmpty();
        LOG.info("[TLM/ai-test]   picnic_place count={} food0={} food4={} center={} basketLeft={}",
                count, s0.getCount(), s4.getCount(), centerFlag, owner.getHeldItemMainhand().getCount());
        return ok;
    }

    private Boolean lifeCase97(int t) {
        BlockPos anchor = maid.getRidingEntity() instanceof com.github.tartaricacid.touhoulittlemaid.entity.EntitySit sit
                ? sit.getAssociatedPos() : null;
        boolean onPicnicSit = maid.isRiding() && anchor != null && maid.getRidingEntity()
                instanceof com.github.tartaricacid.touhoulittlemaid.entity.EntitySit es
                && com.github.tartaricacid.touhoulittlemaid.entity.JoyType.ON_HOME_MEAL.typeName()
                .equals(es.getJoyType());
        if (onPicnicSit) phaseSeen = true;
        if (phaseSeen && !maid.isRiding()) sawBreath = true;
        if ((sawBreath && t > 30) || t >= 515) {
            com.github.tartaricacid.touhoulittlemaid.block.TileEntityPicnicMat mat =
                    com.github.tartaricacid.touhoulittlemaid.block.BlockPicnicMat.centerTile(world, lifeCenter);
            int left = 0;
            if (mat != null) for (ItemStack st : mat.getStacks()) left += st.getCount();
            boolean emptySeats = mat != null && allSeatIdsEmpty(mat);
            int liveSits = world.getEntitiesWithinAABB(com.github.tartaricacid.touhoulittlemaid.entity.EntitySit.class,
                    new net.minecraft.util.math.AxisAlignedBB(lifeCenter).grow(8.0D)).size();
            int aliveSeatUuids = mat == null ? 0 : PicnicSeatPolicyAliveCount.count(mat);
            LOG.info("[TLM/ai-test]   picnic_meal sawSit={} dismounted={} foodLeft={}/4 hunger={} seatsEmpty={} liveSits={}",
                    phaseSeen, sawBreath, left, maid.getHunger(), emptySeats, liveSits);
            return phaseSeen && sawBreath && left < 4 && maid.getHunger() >= 10
                    && emptySeats && liveSits == 0 && aliveSeatUuids == 0 && maid.teleportCount() == teleportsBeforeDoor;
        }
        return null;
    }

    private static boolean allSeatIdsEmpty(com.github.tartaricacid.touhoulittlemaid.block.TileEntityPicnicMat mat) {
        return PicnicSeatPolicyAliveCount.count(mat) == 0;
    }

    private static final class PicnicSeatPolicyAliveCount {
        static int count(com.github.tartaricacid.touhoulittlemaid.block.TileEntityPicnicMat mat) {
            int n = 0;
            for (java.util.UUID id : mat.getSeatIds()) if (id != null) n++;
            return n;
        }
    }

    private Boolean lifeCase98(int t) {
        if (t < 6) return null;
        int remainingMat = countLifeBlocks(lifeCenter, com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.PICNIC_MAT, 2);
        boolean seatsGone = world.getEntitiesWithinAABB(com.github.tartaricacid.touhoulittlemaid.entity.EntitySit.class,
                new net.minecraft.util.math.AxisAlignedBB(lifeCenter).grow(8.0D)).isEmpty();
        int baskets = droppedBasketCount(lifeCenter);
        ItemStack basket = null;
        for (EntityItem item : world.getEntitiesWithinAABB(EntityItem.class,
                new net.minecraft.util.math.AxisAlignedBB(lifeCenter).grow(8.0D))) {
            if (item.getItem().getItem() == com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.PICNIC_BASKET) {
                basket = item.getItem();
            }
        }
        int foodCount = basket != null
                ? com.github.tartaricacid.touhoulittlemaid.item.ItemPicnicBasket.getItems(basket).stream()
                .mapToInt(ItemStack::getCount).sum() : 0;
        LOG.info("[TLM/ai-test]   picnic_break matLeft={} seatsGone={} baskets={} basketFood={}",
                remainingMat, seatsGone, baskets, foodCount);
        return remainingMat == 0 && seatsGone && baskets == 1 && foodCount >= 4;
    }

    private void resetMaid() {
        if (maid == null) return;
        // 上一个用例可能让女仆躺在床上：必须先下车、清标记，否则下一个用例动不了
        if (maid.getRidingEntity() != null) {
            maid.dismountRidingEntity();
        }
        maid.setInBed(false);
        maid.setHealth(maid.getMaxHealth());
        maid.setPosition(center.getX() + 0.5D, center.getY(), center.getZ() + 0.5D);
        // 主人也要归位：上一用例可能把他挪到 30 格外，若不复位，
        // 女仆一开局就触发「跟随传送」，直接飞出场地 —— v58 的 melee_damage
        // 就是这么失败的（僵尸 2 格，女仆被传送到 20 格外，target=null）。
        moveOwner(center.getX() + 3.5D, center.getY(), center.getZ() + 0.5D);
        maid.getNavigator().clearPath();
        maid.setAttackTarget(null);
        maid.setRevengeTarget(null);
        maid.setSitting(false);
        maid.clearPanic();
        if (maid.brainAi() != null) maid.brainAi().scheduler().suspend();
        maid.setFavorability(0);
        maid.setHealth(maid.getMaxHealth());
        maid.setTaskId("idle");
        maid.clearActivePotions();
        // 上一个用例缓存过的床位可能已经被拆掉：不清掉的话下一次扫描要等 20 tick
        maid.clearBedCache();
        maid.clearAiTrace();
    }

    /**
     * 清掉场地周围的敌对生物。
     *
     * <p>即使关掉了自然刷怪，上一轮 spawn 的僵尸/苦力怕也可能活到下一轮
     * （{@link #cleanupMobs()} 只清理本类 spawn 的实例）。用一次范围扫描兜底，
     * 保证每个用例的初始条件完全一致 —— 否则同一个用例昨天 PASS 今天 FAIL，
     * 根本分不清是代码问题还是环境问题。
     */
    private void sweepHostiles() {
        if (center == null) return;
        net.minecraft.util.math.AxisAlignedBB box =
                new net.minecraft.util.math.AxisAlignedBB(center).grow(24.0D);
        // 不只清怪物：村民也会走路、也会开门（vanilla EntityAIOpenDoor）。
        // 真机 case open_door 里门「自己开了、计数还是 0」，就是一只被围墙困住的
        // 村民抢在女仆前面把门推开 —— 用例就此失去意义。整个场地清空，
        // 只留女仆和主人，初始条件才是确定的。
        for (net.minecraft.entity.EntityLivingBase living :
                world.getEntitiesWithinAABB(net.minecraft.entity.EntityLivingBase.class, box)) {
            if (living == maid || living == owner) continue;
            living.setDead();
        }
    }

    /**
     * build188：一行导航诊断，挂在所有「位移类」失败用例的日志上。
     * 目标是区分三类根因：目标根本没锁定（state/noPath）、锁定了但没下达移动命令
     * （moveHelper）、以及下达了但主人引用失效（ownerAlive，真机淹死就栽在这）。
     */
    private String navDiag(EntityMaid m) {
        net.minecraft.entity.EntityLivingBase o = m.getOwner();
        net.minecraft.util.math.BlockPos feet = new net.minecraft.util.math.BlockPos(
                m.posX, m.posY, m.posZ);
        String below = world == null ? "?"
                : world.getBlockState(feet.down()).getBlock().getRegistryName().toString();
        return String.format("state=%s noPath=%s moveHelper=%s onGround=%s "
                        + "pos=(%.1f,%.1f,%.1f) below=%s sit=%s home=%s ownerAlive=%s owner=(%s) canBrainMove=%s",
                m.brainAi() == null ? "?" : m.brainAi().state(),
                m.getNavigator() == null || m.getNavigator().noPath(),
                m.getMoveHelper() == null ? "?" : m.getMoveHelper().isUpdating(),
                m.onGround,
                m.posX, m.posY, m.posZ, below, m.isSitting(), m.isHomeModeEnable(),
                o != null && !o.isDead,
                o == null ? "null" : String.format("%.1f,%.1f,%.1f", o.posX, o.posY, o.posZ),
                com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidGoals.canBrainMoving(m));
    }

    private void cleanupMobs() {
        for (EntityMaid extra : lifeMaids) {
            if (extra != null && !extra.isDead) {
                if (extra.getRidingEntity() != null) extra.dismountRidingEntity();
                extra.setDead();
            }
        }
        lifeMaids.clear();
        for (Entity sit : world.getEntitiesWithinAABB(com.github.tartaricacid.touhoulittlemaid.entity.EntitySit.class,
                new net.minecraft.util.math.AxisAlignedBB(center).grow(24.0D))) {
            if (sit.isDead) continue;
            for (Entity passenger : new ArrayList<>(sit.getPassengers())) passenger.dismountRidingEntity();
            sit.setDead();
        }
        if (lifeCenter != null) {
            for (EntityItem item : new ArrayList<>(world.getEntitiesWithinAABB(EntityItem.class,
                    new net.minecraft.util.math.AxisAlignedBB(lifeCenter).grow(22.0D)))) {
                item.setDead();
            }
            for (int dx = -12; dx <= 12; dx++) {
                for (int dz = -12; dz <= 12; dz++) {
                    for (int dy = -1; dy <= 8; dy++) {
                        BlockPos bp = lifeCenter.add(dx, dy, dz);
                        net.minecraft.block.Block b = world.getBlockState(bp).getBlock();
                        if (b == com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.PICNIC_MAT
                                || b == Blocks.FIRE || b == Blocks.CLAY) {
                            world.setBlockToAir(bp);
                        } else if (bp.getY() == lifeCenter.getY() - 1
                                && b != Blocks.STONE) {
                            world.setBlockState(bp, Blocks.STONE.getDefaultState(), 2);
                        }
                    }
                }
            }
            lifeCenter = null;
        }
        drainPool();
        if (zombieNear != null && maid != null) {
            maid.setAttackType(net.minecraft.entity.EntityList.getEntityString(zombieNear), null);
        }
        if (caseIndex > 19 && zombieFar != null) {
            for (int y = 0; y < 4; y++) {
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        world.setBlockToAir(center.add(dx, y, 7 + dz));
                    }
                }
            }
        }
        for (Entity entity : spawned) {
            if (entity != null && !entity.isDead) entity.setDead();
        }
        spawned.clear();
        if (testBed != null) {
            // 床拆掉后睡姿坐垫（EntitySit）不会自己消失，留着会污染下一轮的娱乐方块扫描
            for (Entity sit : world.getEntitiesWithinAABB(
                    com.github.tartaricacid.touhoulittlemaid.entity.EntitySit.class,
                    new net.minecraft.util.math.AxisAlignedBB(testBed).grow(1.5D))) {
                sit.setDead();
            }
            world.setBlockToAir(testBed);
            testBed = null;
        }
        if (testDoor != null) {
            // 拆掉门与整堵墙，避免重跑自检时残留地形
            for (int dx = -ARENA_RADIUS; dx <= ARENA_RADIUS; dx++) {
                for (int dy = 0; dy < 2; dy++) {
                    world.setBlockToAir(testDoor.add(dx, dy, 0));
                }
            }
            testDoor = null;
        }
        for (BlockPos p : brainExtraBlocks) {
            if (world != null && world.getBlockState(p).getBlock() != Blocks.AIR) world.setBlockToAir(p);
        }
        brainExtraBlocks.clear();
        zombieFar = null;
        zombieNear = null;
        creeper = null;
    }
}
