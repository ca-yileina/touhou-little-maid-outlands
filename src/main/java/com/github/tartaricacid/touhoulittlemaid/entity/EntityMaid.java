package com.github.tartaricacid.touhoulittlemaid.entity;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidTargets;
import com.github.tartaricacid.touhoulittlemaid.ai.BrainMemory;
import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.ai.BrainContext;
import com.github.tartaricacid.touhoulittlemaid.ai.BrainDecision;
import com.github.tartaricacid.touhoulittlemaid.ai.MaidActivity;
import com.github.tartaricacid.touhoulittlemaid.ai.MaidBrainEngine;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidPathNavigate;
import com.github.tartaricacid.touhoulittlemaid.entity.task.MaidTaskExecutor;
import com.github.tartaricacid.touhoulittlemaid.entity.task.MaidTaskExecutors;
import com.github.tartaricacid.touhoulittlemaid.inventory.MaidBaubleInventory;
import com.github.tartaricacid.touhoulittlemaid.inventory.MaidInventory;
import com.github.tartaricacid.touhoulittlemaid.item.bauble.BaubleManager;
import com.github.tartaricacid.touhoulittlemaid.network.MaidGuiOpenPacket;
import com.github.tartaricacid.touhoulittlemaid.network.MaidSkinNetwork;
import com.github.tartaricacid.touhoulittlemaid.playbook.FavorabilityTiers26;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidTaskIds;
import com.github.tartaricacid.touhoulittlemaid.playbook.ProfileData26;
import com.github.tartaricacid.touhoulittlemaid.playbook.TaskData26;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityAgeable;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;

import net.minecraft.entity.passive.EntityTameable;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.ItemFishingRod;
import net.minecraft.item.ItemShield;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.datasync.DataParameter;
import net.minecraft.network.datasync.DataSerializers;
import net.minecraft.network.datasync.EntityDataManager;
import net.minecraft.pathfinding.PathNavigate;
import net.minecraft.pathfinding.PathNodeType;
import net.minecraft.item.ItemStack;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EnumHand;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import software.bernie.geckolib3.core.PlayState;
import software.bernie.geckolib3.core.builder.AnimationBuilder;
import software.bernie.geckolib3.core.controller.AnimationController;
import software.bernie.geckolib3.core.event.predicate.AnimationEvent;
import software.bernie.geckolib3.core.manager.AnimationData;

/**
 * <b>工程里第一个真实可生成、可见、带 26.1 决策 AI 的女仆实体</b> ——
 * 全部按 1.12.2 契约重写，不是 26.1 源码的搬运。
 *
 * <p>26.1 的 {@code EntityMaid} 是 {@code MaidManagerHost + Brain +
 * ValueInput/ValueOutput + SynchedEntityData + GeckoLib3} 体系；
 * 1.12.2 一个都没有。等价重写：
 * <table border="1">
 *   <tr><th>26.1 契约</th><th>本类落点</th></tr>
 *   <tr><td>{@code SynchedEntityData} / {@code EntityDataAccessor}</td>
 *       <td>{@code EntityDataManager} + 8 个 {@code DataParameter}</td></tr>
 *   <tr><td>{@code Brain} / {@code Activity} / {@code MemoryModuleType}</td>
 *       <td>{@link MaidBrainEngine}（记忆黑板 + 传感器 + 8 活动 + 优先级仲裁）
 *           + {@link MaidBrainAi} 单一执行器</td></tr>
 *   <tr><td>{@code GeoModel} / Molang 动画</td>
 *       <td>{@code client/ModelMaid} + {@code model/MaidModelSpec} 的 8 种姿态（含乞食 BEG）</td></tr>
 *   <tr><td>{@code ValueInput} / {@code ValueOutput} / Codec</td>
 *       <td>{@code writeEntityToNBT} / {@code readEntityFromNBT} + {@link MaidNbt}</td></tr>
 *   <tr><td>{@code Attributes.MAX_HEALTH}（1.16+）</td>
 *       <td>{@code SharedMonsterAttributes.MAX_HEALTH}</td></tr>
 * </table>
 *
 * <p><b>与上一版的关键差别</b>：旧的 4 个散装 {@code EntityAIBase}
 * （游泳/跟随/看玩家/发呆）已全部移除。现在 AI 由
 * {@link #buildBrainContext()} 采集世界 → {@link MaidBrainEngine#tick} 决策 →
 * {@link MaidBrainAi} 执行，决策产生的 {@code ACTIVITY}/{@code PANICKING}
 * 通过 dataManager 同步到客户端，驱动模型姿态（工作前伸手臂、休息低头、
 * 慌乱举臂）。<b>渲染与 AI 是联动的</b>。
 *
 * <p>体型 0.6×1.5 对齐 26.1 的 {@code sized(0.6f, 1.5f)}；
 * 好感度→血量曲线复用 {@link FavorabilityTiers26#healthFor(int)}。
 *
 * <p><b>边界</b>：背包 GUI、方块与容器、21 个任务的真实方块交互、
 * 配方仍待移植；客户端画面需有 GPU 的环境验证（沙箱无 EGL）。
 */
public final class EntityMaid extends EntityTameable
        implements software.bernie.geckolib3.core.IAnimatable {

    // 26.1 用 SynchedEntityData；1.12.2 用 EntityDataManager.createKey 定义同步参数
    private static final DataParameter<String> MODEL_ID =
            EntityDataManager.createKey(EntityMaid.class, DataSerializers.STRING);
    private static final DataParameter<String> TASK_ID =
            EntityDataManager.createKey(EntityMaid.class, DataSerializers.STRING);
    private static final DataParameter<String> SCHEDULE =
            EntityDataManager.createKey(EntityMaid.class, DataSerializers.STRING);
    private static final DataParameter<Integer> FAVORABILITY =
            EntityDataManager.createKey(EntityMaid.class, DataSerializers.VARINT);
    /**
     * 饥饿值（0~20，对齐 1.12.2 玩家的食物条）—— 26.1 没有公开的饥饿面板，
     * 食物在那边只影响「工作餐 / 偷吃」两类好感度事件。这里做成显式数值，
     * 目的是让「会饿、要吃饭、饿久了掉血」成为可观察的行为，而不是隐藏计时器。
     */
    private static final DataParameter<Integer> HUNGER =
            EntityDataManager.createKey(EntityMaid.class, DataSerializers.VARINT);
    /** 26.1 {@code EntityMaid#getExperience()}：工作产出的累计经验，每 120 点一级。 */
    private static final DataParameter<Integer> EXPERIENCE =
            EntityDataManager.createKey(EntityMaid.class, DataSerializers.VARINT);
    private static final DataParameter<Integer> RESTRICT_RADIUS =
            EntityDataManager.createKey(EntityMaid.class, DataSerializers.VARINT);
    /** r45：攻击目标配置的同步槽（{@code AttackGroupsCodec} 字符串），供任务配置页读取。 */
    private static final DataParameter<String> ATTACK_GROUPS =
            EntityDataManager.createKey(EntityMaid.class, DataSerializers.STRING);
    private static final DataParameter<Boolean> WORKING =
            EntityDataManager.createKey(EntityMaid.class, DataSerializers.BOOLEAN);
    /** Brain 决策出的当前活动，服务端写、客户端读 → 驱动模型姿态。 */
    private static final DataParameter<String> ACTIVITY =
            EntityDataManager.createKey(EntityMaid.class, DataSerializers.STRING);
    /** 是否慌乱，驱动 PANIC 姿态。 */
    private static final DataParameter<Boolean> PANICKING =
            EntityDataManager.createKey(EntityMaid.class, DataSerializers.BOOLEAN);
    /**
     * 是否正在主动横渡水域（对齐 26.1 MaidSwimManager.wantToSwim）。
     * 服务端由 {@link MaidWater} 每 tick 维护，客户端用它决定 swim / swim_stand
     * 与整体游姿权重：浮在水面踩水不算主动游泳，不能整只横躺。
     */
    private static final DataParameter<Boolean> WATER_SWIMMING =
            EntityDataManager.createKey(EntityMaid.class, DataSerializers.BOOLEAN);
    /**
     * 是否正在向主人乞食。对齐 26.1 {@code EntityMaid#setBegging(boolean)}：
     * 由 {@code BegGoal} 在服务端写，客户端 {@link #getRenderPose()} 读它
     * 切到 {@code BEG} 姿态。<b>不是没人消费的标志位</b> —— 渲染链路真实接通。
     */
    private static final DataParameter<Boolean> BEGGING =
            EntityDataManager.createKey(EntityMaid.class, DataSerializers.BOOLEAN);
    /**
     * 是否躺在床上。驱动睡姿与夜间回血，客户端也读它决定模型姿态。
     *
     * <p>不能复用 {@code ACTIVITY=REST}：白天在书架上坐着也是 REST，
     * 但那是娱乐，不是在床上睡觉。
     */
    private static final DataParameter<Boolean> SLEEPING =
            EntityDataManager.createKey(EntityMaid.class, DataSerializers.BOOLEAN);

    // --- 26.1 主界面三个开关按钮的状态（MaidConfigPackage 的四个字段） ---
    /** 对齐 26.1 {@code EntityMaid.isHomeModeEnable()}（家模式：不离开岗位）。 */
    private static final DataParameter<Boolean> HOME_MODE =
            EntityDataManager.createKey(EntityMaid.class, DataSerializers.BOOLEAN);
    /** 对齐 26.1 {@code EntityMaid.isPickup()}（拾取掉落物）。 */
    private static final DataParameter<Boolean> PICKUP =
            EntityDataManager.createKey(EntityMaid.class, DataSerializers.BOOLEAN);
    /** 对齐 26.1 {@code EntityMaid.isRideable()}（可骑乘）。 */
    private static final DataParameter<Boolean> RIDEABLE =
            EntityDataManager.createKey(EntityMaid.class, DataSerializers.BOOLEAN);
    /**
     * 当前语音包 id（{@code touhou_little_maid} / {@code littlemaid_peco} / 自定义包）。
     *
     * <p>必须走 dataManager：服务端 {@code /tlm sound set} 改完要立刻同步给客户端，
     * 否则客户端播放时还在用旧包 —— 1.12.2 的 {@code EntityDataManager} 会自动
     * 把字符串同步下去，比再写一个专用包简单且不会漏。
     */
    private static final DataParameter<String> SOUND_PACK_ID =
            EntityDataManager.createKey(EntityMaid.class, DataSerializers.STRING);

    // --- v32 女仆子配置（对齐 26.1 ConfigData，仅落地 1.12.2 能真生效的三项） ---
    /** 环境音频率百分比 0–100。 */
    private static final DataParameter<Integer> SOUND_FREQ =
            EntityDataManager.createKey(EntityMaid.class, DataSerializers.VARINT);
    /** 拾取类型序号，见 {@code MaidConfigData26.PickType}。 */
    private static final DataParameter<Integer> PICK_TYPE =
            EntityDataManager.createKey(EntityMaid.class, DataSerializers.VARINT);
    /** 寻路是否可开门。 */
    private static final DataParameter<Boolean> OPEN_DOOR =
            EntityDataManager.createKey(EntityMaid.class, DataSerializers.BOOLEAN);
    /** 显示与移动选项位掩码，见 MaidConfigData26.Flag。 */
    private static final DataParameter<Integer> DISPLAY_AND_MOVEMENT_FLAGS =
            EntityDataManager.createKey(EntityMaid.class, DataSerializers.VARINT);

    /**
     * v33 替身地藏：无敌状态。对齐 26.1 {@code DATA_SYNC_INVULNERABLE}。
     *
     * <p>走 dataManager 而不只是一个普通字段：服务端设置后要同步给客户端
     * （无敌粒子 / 状态显示），并且 {@link #attackEntityFrom} 在双端都能据它拦截伤害。
     * 另在 NBT 里以 {@link #NBT_INVULNERABLE} 持久化，重启 / 收纳放出后仍生效。
     */
    private static final DataParameter<Boolean> INVULNERABLE =
            EntityDataManager.createKey(EntityMaid.class, DataSerializers.BOOLEAN);

    /**
     * <b>背包等级（v92 容器崩溃的根因修复）</b>。
     *
     * <p>它决定女仆背包的真实格数（6 / 12 / 24 / 36），而容器
     * {@code ContainerMaidBackpack} 的槽数又直接等于这个格数。1.12.2 打开容器时，
     * 服务端发 {@code SPacketWindowItems}，客户端 {@code Container.setAll(list)}
     * 按<b>服务端槽数</b>逐槽 {@code getSlot(i).putStack(...)} —— 没有任何边界检查。
     *
     * <p>v92 之前这个等级只是普通字段、<b>从不跨端同步</b>：服务端 36 格、客户端 6 格，
     * 于是服务端 78 槽的清单被灌进客户端 48 槽容器 —— 玩家背包前 30 格先被女仆背包
     * 数据覆盖，第 48 项起直接 {@code IndexOutOfBoundsException}。实机表现就是
     * 「打开女仆界面后有些物品消失」。真机探针已复现：客户端丢失=30。
     *
     * <p>放进 dataManager 后，服务端换包装/卸包时客户端会立刻收到新等级并
     * resize 本地槽数组（见 {@link #notifyDataManagerChange}），两端槽数恒等。
     */
    private static final DataParameter<Integer> BACKPACK_LEVEL =
            EntityDataManager.createKey(EntityMaid.class, DataSerializers.VARINT);

    /**
     * 表情气泡（对齐 26.1 ChatBubbleManager + RandomEmoji）。单字符串编码
     * {@code "类型|内容|到期tick"}，空串为无气泡；dataManager 自动同步给客户端，
     * 见 {@link com.github.tartaricacid.touhoulittlemaid.emote.MaidEmote}。
     */
    private static final DataParameter<String> EMOTE =
            EntityDataManager.createKey(EntityMaid.class, DataSerializers.STRING);

    /** 无敌状态的 NBT 键（独立键，避免与 1.12.2 原版实体的 Invulnerable 语义混淆）。 */
    private static final String NBT_INVULNERABLE = "TLMInvulnerable";
    /** 玩家配置的攻击目标类型子标签（每个键是实体 registry id，值是档位名）。 */
    private static final String NBT_ATTACK_GROUPS = "TLMAttackGroups";

    /** 26.1 TaskData 的 restrictCenter；1.12.2 存进 NBT 的 int[3]，不进 dataManager。 */
    private BlockPos restrictCenter = BlockPos.ORIGIN;
    /** r59：三槽岗位点（WORK / IDLE / REST），独立子标签持久化，不改旧 MaidData record。 */
    private final SchedulePosState schedulePos = new SchedulePosState();
    private String soundPackId = ProfileData26.DEFAULT_SOUND_PACK_ID;

    /**
     * 娱乐方块好感度的冷却表：type 名 → 上次结算的毫秒时间戳。
     *
     * <p>刻意<b>不写进 NBT</b>：这是「防连点」的节流器，重启后清零最多让玩家多拿
     * 一次 2 点好感度，比在存档里引入一个新字段、还得处理老存档缺字段要划算。
     */
    private final java.util.Map<String, Long> joyCooldowns = new java.util.HashMap<>();

    /**
     * 娱乐方块的搜索缓存（供 {@link JoySeating} 使用）。
     *
     * <p>每 tick 遍历 {@code loadedTileEntityList} 成本太高，改成 1 秒扫一次。
     * 这两个字段是纯运行时状态，不进 NBT。
     */
    final BrainMemory<BlockPos> joyMemory = new BrainMemory<>();

    /** 找床的缓存（与娱乐方块分开，避免晚上缓存到书架、白天缓存到床）。 */
    final BrainMemory<BlockPos> bedMemory = new BrainMemory<>();

    /** 每只女仆一份独立的 26.1 Brain 决策引擎（记忆黑板 / 活动 / 仲裁状态）。 */
    private final MaidBrainEngine brain = new MaidBrainEngine();

    /** 女仆背包（基础 6 格，随身上背包等级扩到 12 / 24）。1.12.2 用 IInventory。 */
    private final MaidInventory maidInventory = new MaidInventory();

    /**
     * v78 女仆饰品栏 —— 对齐 26.1 {@code BaubleItemHandler}。
     * 独立 IInventory，白名单只收 {@code BaubleManager} 认可的物品；装备后
     * 由 {@link BaubleManager} 在受击 / 死亡 / 每 tick / 语音四条链路上分发效果。
     */
    private final MaidBaubleInventory baubleInv = new MaidBaubleInventory();

    /**
     * 女仆装备栏（4 格护甲 + 主手 + 副手）。
     *
     * <p>这东西是<b>唯一数据源</b>：{@link #getItemStackFromSlot} 与
     * {@link #setItemStackToSlot} 都读写它，因此「容器里看到的」「手上渲染出来的」
     * 「攻击时用的」永远是同一份物品。早期版本用 {@code EntityLivingBase}
     * 自带的 equipment 数组，那套既不进 NBT 也没有槽位，导致主手放了剑、
     * 界面上却什么都看不到 —— 这里彻底换掉。
     */
    private final com.github.tartaricacid.touhoulittlemaid.inventory.MaidEquipmentInventory equipmentInv =
            new com.github.tartaricacid.touhoulittlemaid.inventory.MaidEquipmentInventory(this);

    /**
     * 背包等级：0=无包（6 格）、1=小包、2=中包、3=大包。
     *
     * <p><b>v92 起改由 {@link #BACKPACK_LEVEL} 提供</b>，不再是普通字段 ——
     * 它决定容器槽数，必须跨端同步，否则两端槽数不等会把玩家背包写错位
     * （见 {@link #BACKPACK_LEVEL} 的详细说明）。这里保留 getter/setter 作为
     * 唯一读写入口，内部转调 dataManager，调用点无需改动。<b>不要</b>再加回
     * 一个同名普通字段，那会重新引入「服务端改了、客户端没收到」的分裂状态。
     */

    /**
     * 背包等级对应的格数：无包 6 / 小包 12 / 中包 24 / 大包 36。
     *
     * <p><b>v36 修正</b>：此前写成 0/1 → 6、2 → 12、3 → 24，比上游少整整一档 ——
     * 装上小背包等于没装（还是 6 格），中包只给 12 格，大包只给 24 格。
     * 上游 {@code Empty/Small/Middle/BigBackpackContainer} 的槽位表是
     * 6 + 6 + 12 + 12 = 36，语言文件里的 tooltip 也一直写着 12/24/36，
     * 只有这个函数没跟上，属于「文案对、实现错」的典型。
     */
    public static int capacityFor(int level) {
        // 严格照上游四个容器类的 addSlot 总数：
        //   EmptyBackpackContainer   默认 6                    → 6
        //   SmallBackpackContainer   默认 6 + 1 行×6            → 12
        //   MiddleBackpackContainer  默认 6 + 3 行×6            → 24
        //   BigBackpackContainer     默认 6 + 5 行×6            → 36
        // v92 修：此前中包写成 18，比上游少 6 格，但语言文案和 UI 的
        // TIER_CAPACITY 都按 24 画，导致「说好 24 格，实际只给 18 格」。
        return switch (level) {
            case 1 -> 12;
            case 2 -> 24;
            case 3 -> 36;
            default -> MaidInventory.SIZE;
        };
    }

    /** 任务 id → 执行器实例（每只女仆独立，避免冷却/目标互相串）。 */
    private final java.util.Map<String, MaidTaskExecutor> executors = new java.util.HashMap<>();

    /** SauriaLib (GeckoLib 3) 的动画工厂；女仆本体渲染器 GeoRenderMaid 需要它。 */
    private final MaidAnimationFactory animationFactory = new MaidAnimationFactory(this);
    /** 当前模型定义；换皮肤/热加载后用于丢弃旧动画控制器、骨骼引用与初始姿态。 */
    private Object animationDefinition;
    /** 每个并行动画层当前选中的片段，避免 predicate 每帧重复 setAnimation。 */
    private final java.util.Map<String, String> layerClips = new java.util.HashMap<>();

    /**
     * 近战冷却（tick）。由 {@code MaidCombatLogic.meleeTick} 读写。
     *
     * <p>不放进 dataManager：这是服务端纯逻辑状态，客户端不需要知道；
     * 挥臂动作本身由 {@code swingArm} 同步。
     */
    private int meleeCooldown;

    /**
     * 统一的主动索敌时间戳（tick，build181）—— 对齐上游 26.1
     * {@code StartAttacking} 的单一索敌入口。
     *
     * <p>过去索敌被拆成三套各自取模的节流（FollowGoal 10 tick、CombatGoal
     * 10 tick、AttackTaskExecutor 20~39 tick），任何一处因 acquire() 短路没被调用
     * 就错过该轮的取模窗口、要多等一整个周期 —— 这正是"攻击欲望低"的根因。
     * 现在三处共用 {@link #tryRefreshAttackTarget()} 一个入口，用「距上次扫描
     * 的 tick 差 ≥ 间隔」判定而非绝对取模：即使某 tick 被短路跳过，下一次被
     * 调用时只要已过期就立即补扫，绝不空等窗口。
     *
     * <p>服务端纯逻辑状态，不同步、不持久化；换任务时由 {@code tryRefreshAttackTarget}
     * 的目标失效分支自然重扫，无需显式复位。
     */
    private long lastTargetScanTick = Long.MIN_VALUE / 2;

    /**
     * build192：短期「已放弃目标」黑名单 —— 防止不可达目标的死循环重锁。
     *
     * <p>攻击执行器对持续算不出路径的目标会在 60 tick 后放弃并强制重扫
     * （{@link #forceAttackTargetRescan()}）。但 {@code MaidCombatLogic.scanNearestVisible}
     * 的退化路径是「返回最近的可见合法目标」—— 刚放弃的那只往往仍是最近的，
     * 于是下一 tick 原样重锁，「尝试 60 tick→放弃→立刻重锁」无限循环，永远换不了目标。
     * 上游没有「显式放弃」这个动作（StopAttackingIfTargetInvalid 擦掉记忆后由传感器
     * 独立重选），本地补一段短期记忆表达同等语义：被放弃的目标短时间内不再参与扫描，
     * 让女仆转向旁边可达的怪；10 秒后自动过期，怪移动位置后仍可重新成为目标。
     *
     * <p>服务端纯逻辑状态，不同步、不持久化；条目按 tick 惰性清理，数量上界为
     * 10 秒内放弃过的目标数（通常个位数），无泄漏风险。
     */
    private final java.util.Map<java.util.UUID, Long> abandonedTargets = new java.util.HashMap<>();
    /** 放弃目标的屏蔽时长（tick）：10 秒，与执行器的放弃节奏拉开量级。 */
    public static final int ABANDON_BLACKLIST_TICKS = 200;

    /**
     * 玩家为每只女仆显式配置的攻击目标类型（实体 registry id → 档位），对齐上游
     * {@code AttackListData.attackGroups}。未配置的实体走默认 IMob/反击判定。
     * 服务端逻辑状态 + NBT 持久化（{@link #NBT_ATTACK_GROUPS}）。
     */
    private final java.util.Map<String, com.github.tartaricacid.touhoulittlemaid.playbook.MonsterType26>
            attackGroups = new java.util.HashMap<>();

    public com.github.tartaricacid.touhoulittlemaid.playbook.MonsterType26 attackTypeOf(String entityId) {
        return entityId == null ? null : attackGroups.get(entityId);
    }

    /** 设置某实体的攻击档位；type 为 null 表示移除该配置。 */
    public void setAttackType(String entityId,
                              com.github.tartaricacid.touhoulittlemaid.playbook.MonsterType26 type) {
        if (entityId == null) return;
        if (type == null) attackGroups.remove(entityId);
        else attackGroups.put(entityId, type);
        // 设为 FRIENDLY 时正在追的同类目标立刻放弃（并短期屏蔽避免马上重锁）；
        // 设为 HOSTILE/NEUTRAL 只强制重扫，不拉黑，让新目标尽快纳入索敌。
        if (type == com.github.tartaricacid.touhoulittlemaid.playbook.MonsterType26.FRIENDLY) {
            EntityLivingBase cur = this.getAttackTarget();
            if (cur != null && entityId.equals(net.minecraft.entity.EntityList.getEntityString(cur))) {
                this.setAttackTarget(null);
            }
        }
        // 只清扫描时间戳、不拉黑当前目标（与「放弃不可达目标」语义不同）。
        this.lastTargetScanTick = this.ticksExisted - TARGET_SCAN_INTERVAL;
        // r45：同步给客户端的任务配置页（字符串槽由 EntityDataManager 自动下发）
        this.dataManager.set(ATTACK_GROUPS,
                com.github.tartaricacid.touhoulittlemaid.playbook.AttackGroupsCodec.encode(attackGroups));
    }

    /** 当前显式配置的条目快照（只读），供命令/GUI 展示。 */
    public java.util.Map<String, com.github.tartaricacid.touhoulittlemaid.playbook.MonsterType26>
            attackGroups() { return java.util.Map.copyOf(attackGroups); }

    /** r45：同步到客户端的配置表（任务配置页用）；服务端上与 {@link #attackGroups()} 一致。 */
    public java.util.Map<String, com.github.tartaricacid.touhoulittlemaid.playbook.MonsterType26>
            syncedAttackGroups() {
        return com.github.tartaricacid.touhoulittlemaid.playbook.AttackGroupsCodec.decode(
                this.dataManager.get(ATTACK_GROUPS));
    }

    public EntityMaid(World worldIn) {
        super(worldIn);
        this.setSize(0.6F, 1.5F);

        // v73 寻路（对齐 26.1 MaidPathNavigation + MaidSwimManager）。
        // 1) 1.12.2 的 PathNodeType.WATER 默认代价是 8.0F/格，A* 宁可绕远也
        //    不进水，宽水域等于不可通行；上游 MaidSwimManager 把它设为 0。
        //    注意 WalkNodeProcessor.init() 会读这个值当 avoidsWater，
        //    postProcess() 又会原样写回，所以一次设置即长期生效。
        this.setPathPriority(PathNodeType.WATER, 0.0F);
        // 2) A* 本来就生成 y+1 的跳节点（findPathOptions 用
        //    floor(max(1.0F, stepHeight))），但原版生物 stepHeight 只有
        //    0.6F，只能上半砖，物理上迈不上 1 格整方块 —— 路径存在却卡在
        //    障碍前。提到 1.0F 让两者对齐（1.12.2 等价上游 MoveControl 的跳）。
        this.stepHeight = 1.0F;
    }

    /**
     * 换上 {@link MaidPathNavigate}。
     *
     * <p>本方法在 {@code EntityLiving} 构造函数里被调用（早于本类字段初始化），
     * 所以只能 new 一个不读女仆状态的对象；开门配置由
     * {@code ensureDoorConfigApplied()} 在首个 tick 补上。
     */
    @Override
    protected PathNavigate createNavigator(World worldIn) {
        return new MaidPathNavigate(this, worldIn);
    }

    /**
     * <b>骨骼动画控制器</b>（v48 建立，v99 扩充状态）。
     *
     * <p>上游 26.1.2 的 {@code geckolib:*} 模型动画文件里有 219 个动画名，
     * v98 只用到了 {@code idle / walk / sit / attacked / death} 5 个。v99 按
     * 1.12.2 实体状态补齐 {@code run / jump / sleep / beg / swim_stand /
     * boat / use_mainhand / use_offhand} —— 前提是骨骼注册已修好
     * （见 {@code MaidGeoModel#registerBones}），否则控制器根本不会被驱动。
     *
     * <p>客户端按目录里的模型类型启用控制器，下载包也能使用自己的命名空间。
     * BEDROCK 仍由脚本引擎驱动。
     *
     * <p>上游 27 个动画文件不是每份都含全部动画名，所以每次选名字前先用
     * {@link #GECKO_ANIMATION_CHECK} 校验（由 ClientProxy 注入
     * {@code MaidModelCatalog#hasAnimation}），避免让 AnimationController
     * 拿着空壳 Animation 跑。
     */
    public static volatile java.util.function.Predicate<String> GECKO_MODEL_CHECK = id -> false;

    /** v99：客户端注入的「该模型是否支持这个 GeckoLib 动画名」校验；默认放行。 */
    public static volatile java.util.function.BiPredicate<String, String> GECKO_ANIMATION_CHECK =
            (modelId, name) -> true;

    /** v118 诊断：swing_hand 被 swing 控制器 setAnimation 的次数（真机探针读取）。 */
    public static final java.util.concurrent.atomic.AtomicInteger SWING_HAND_PLAY_COUNT =
            new java.util.concurrent.atomic.AtomicInteger();
    /** v118 诊断：swing 控制器 predicate 被调用的总次数。 */
    public static final java.util.concurrent.atomic.AtomicInteger SWING_PREDICATE_TICK =
            new java.util.concurrent.atomic.AtomicInteger();
    /** v121 诊断：poseController 每帧选中的动画名与 event.isMoving()（定位"走路纸板"）。 */
    public static final java.util.concurrent.atomic.AtomicReference<String> POSE_LAST_WANT =
            new java.util.concurrent.atomic.AtomicReference<>("");
    public static final java.util.concurrent.atomic.AtomicInteger POSE_MOVING_TICKS =
            new java.util.concurrent.atomic.AtomicInteger();
    public static final java.util.concurrent.atomic.AtomicInteger POSE_SETANIM_TICKS =
            new java.util.concurrent.atomic.AtomicInteger();
    /**
     * v121 根因修复：poseController 上次请求的动画名。
     *
     * <p>不能用 {@code controller.getCurrentAnimation()} 判重 —— SauriaLib 的
     * AnimationController 在 Transitioning（transitionLengthTicks=3）期间
     * {@code currentAnimation} 为 null，若据此判重会每帧重新 setAnimation，
     * 每次 new 的 AnimationBuilder 都不 equals 上一个，导致 transition 每帧重置、
     * tick 永远归零，动画永远卡在首帧 —— 表现就是女仆走路"像纸板"。
     * 这里用实体本地字段记住"我想要哪个动画"，只在它真正变化时才下发。
     */
    private String poseRequestedAnim = "";
    /** v121：swing 控制器同理，记录上次下发的挥手动画状态（"swing_hand" 或 ""）。 */
    private String swingRequestedAnim = "";
    private int swingSequence;
    private int playedSwingSequence;

    @Override
    public void swingArm(EnumHand hand) {
        // 原版允许前一挥尚未结束时开始下一挥。只记录真正被接受的挥击，
        // 避免依赖渲染帧恰好采样到 swingProgress == 0。
        super.swingArm(hand);
        if (isSwingInProgress && swingProgressInt == -1 && swingingHand == hand) swingSequence++;
    }

    /**
     * <b>动画状态权重</b>（v146）：把「坐 / 骑 / 乞食 / 睡 / 举物」从布尔量
     * 升级成 0..1 的连续量，每 tick 朝目标逼近一步。
     *
     * <p><b>为什么需要它</b>：{@code BedrockAnimation} 的姿态脚本原来按布尔
     * 直接写角度 —— 坐下 = 两条腿一步跨到 -1.134 rad，乞食 = 头一步歪 8°。
     * 20 tick/s 下玩家看到的就是姿势「啪」地跳过去，这是「动画僵硬」最直接
     * 的体感来源（不是帧率问题，也不是插值缺失）。
     *
     * <p><b>为什么放在实体上</b>：GeckoLib 的 {@code GeoModel} 是进程内共享的
     * （{@code MaidGeoModel.MODEL_CACHE} 为 static），骨骼对象没有 per-entity
     * 状态；过渡量只能挂在实体自己身上，渲染时按 {@code partialTicks} 取。
     *
     * <p>只在客户端 tick 更新：纯视觉，不同步、不参与 AI，也不写进存档。
     */
    private float animSit, prevAnimSit;
    private float animRide, prevAnimRide;
    private float animBeg, prevAnimBeg;
    private float animSleep, prevAnimSleep;
    // 主副手分别收势。resetActiveHand 后原版 getActiveHand() 立即回到主手。
    private float animUse, prevAnimUse;
    private float animOffUse, prevAnimOffUse;
    /** build248：游泳整体姿态权重（上游 SwimAnimation 的 swimAmount）。 */
    private float animSwim, prevAnimSwim;

    /** 权重每 tick 的步长：0.25 → 4 tick（200 ms）完成一次完整过渡。 */
    private static final float ANIM_WEIGHT_STEP = 0.25F;

    /** 首次 tick 直接对齐当前状态，避免加载存档时所有坐着的女仆「弹一下」。 */
    private boolean animWeightsInit;

    private void tickAnimWeights() {
        // 去床边/去棋盘的途中仍是站立或行走，只有真正入座后才切坐姿。
        boolean awake = !isInBed();
        boolean sittingPose = awake && (isSitting() || "REST".equals(getRenderPose()));
        float targetSit = sittingPose ? 1.0F : 0.0F;
        float targetRide = awake && isRiding() ? 1.0F : 0.0F;
        float targetBeg = isBegging() ? 1.0F : 0.0F;
        float targetSleep = isInBed() ? 1.0F : 0.0F;
        float targetUse = isHandActive() && getActiveHand() == EnumHand.MAIN_HAND ? 1.0F : 0.0F;
        float targetOffUse = isHandActive() && getActiveHand() == EnumHand.OFF_HAND ? 1.0F : 0.0F;
        // 对齐 26.1 MaidSwimManager.updatePose：只有 wantToSwim && !onGround
        // 才是真正的游泳姿态；浮在水面踩水/浅水行走保持 swim_stand。
        // 与 BedrockAnimation.Ctx.visuallySwimming 的判据逐字一致。
        boolean visuallySwimming = awake && !isRiding() && isWaterSwimming()
                && isInWater() && !onGround;
        float targetSwim = visuallySwimming ? 1.0F : 0.0F;

        if (!animWeightsInit) {
            // 首次 tick 直接对齐：刚加载存档时，坐着的女仆不该先站一下再坐下。
            animWeightsInit = true;
            prevAnimSit = animSit = targetSit;
            prevAnimRide = animRide = targetRide;
            prevAnimBeg = animBeg = targetBeg;
            prevAnimSleep = animSleep = targetSleep;
            prevAnimUse = animUse = targetUse;
            prevAnimOffUse = animOffUse = targetOffUse;
            prevAnimSwim = animSwim = targetSwim;
            return;
        }

        prevAnimSit = animSit;
        prevAnimRide = animRide;
        prevAnimBeg = animBeg;
        prevAnimSleep = animSleep;
        prevAnimUse = animUse;
        prevAnimOffUse = animOffUse;
        prevAnimSwim = animSwim;
        animSit = approach(animSit, targetSit, ANIM_WEIGHT_STEP);
        animRide = approach(animRide, targetRide, ANIM_WEIGHT_STEP);
        animBeg = approach(animBeg, targetBeg, ANIM_WEIGHT_STEP);
        animSleep = approach(animSleep, targetSleep, ANIM_WEIGHT_STEP);
        animUse = approach(animUse, targetUse, ANIM_WEIGHT_STEP);
        animOffUse = approach(animOffUse, targetOffUse, ANIM_WEIGHT_STEP);
        animSwim = approach(animSwim, targetSwim, ANIM_WEIGHT_STEP);
    }

    /** 朝目标逼近一步，不越过目标（避免在目标附近抖动）。实现在 playbook，可单测。 */
    private static float approach(float current, float target, float step) {
        return com.github.tartaricacid.touhoulittlemaid.playbook.AnimWeights
                .approach(current, target, step);
    }

    public float animSitWeight(float partial) { return lerpWeight(prevAnimSit, animSit, partial); }
    public float animRideWeight(float partial) { return lerpWeight(prevAnimRide, animRide, partial); }
    public float animBegWeight(float partial) { return lerpWeight(prevAnimBeg, animBeg, partial); }
    public float animSleepWeight(float partial) { return lerpWeight(prevAnimSleep, animSleep, partial); }
    public float animUseWeight(float partial) {
        return Math.max(animMainUseWeight(partial), animOffUseWeight(partial));
    }
    public float animMainUseWeight(float partial) { return lerpWeight(prevAnimUse, animUse, partial); }
    public float animOffUseWeight(float partial) { return lerpWeight(prevAnimOffUse, animOffUse, partial); }
    public float animSwimWeight(float partial) { return lerpWeight(prevAnimSwim, animSwim, partial); }

    private static float lerpWeight(float prev, float cur, float partial) {
        return com.github.tartaricacid.touhoulittlemaid.playbook.AnimWeights
                .lerp(prev, cur, partial);
    }

    @Override
    public void registerControllers(AnimationData data) {
        // build212：恢复上游 pre/body/hold/use/post 的确定执行顺序。
        // MaidAnimationFactory 使用 LinkedHashMap，避免 SauriaLib 默认 HashMap
        // 让后注册的 pre/post 层随机覆盖主动作。公共片段由 MaidGeoModel 合并加载。
        layerClips.clear();
        poseRequestedAnim = "";
        swingRequestedAnim = "";
        if (!GECKO_MODEL_CHECK.test(getModelId())) return;
        for (int i = 0; i < 8; i++) registerLoop(data, "pre_parallel" + i);
        data.addAnimationController(new AnimationController<>(this, "maid_pose", 3, this::poseController));
        data.addAnimationController(new AnimationController<>(this, "hold_offhand", 0, e -> heldPose(e, net.minecraft.util.EnumHand.OFF_HAND)));
        data.addAnimationController(new AnimationController<>(this, "hold_mainhand", 0, e -> heldPose(e, net.minecraft.util.EnumHand.MAIN_HAND)));
        data.addAnimationController(new AnimationController<>(this, "maid_use", 0, this::usePose));
        for (int i = 0; i < 8; i++) registerLoop(data, "parallel" + i);
        data.addAnimationController(new AnimationController<>(this, "maid_swing", 0, this::swingController));
    }

    private void registerLoop(AnimationData data, String clip) {
        if (!GECKO_ANIMATION_CHECK.test(getModelId(), clip)) return;
        data.addAnimationController(new AnimationController<>(this, clip, 0, e -> playLoop(e, clip)));
    }

    /** 换模型或热加载后立即丢弃旧控制器；下一帧按新模型重新注册。 */
    public void refreshAnimationModel(Object definition) {
        if (animationDefinition != definition) {
            animationDefinition = definition;
            animationFactory.selectDefinition(definition);
            layerClips.clear();
            poseRequestedAnim = "";
            swingRequestedAnim = "";
        }
    }

    private PlayState playLoop(AnimationEvent<EntityMaid> event, String clip) {
        AnimationController<?> controller = event.getController();
        String layer = controller.getName();
        if (clip == null || !GECKO_ANIMATION_CHECK.test(getModelId(), clip)) {
            if (layerClips.remove(layer) != null) controller.markNeedsReload();
            return PlayState.STOP;
        }
        if (!clip.equals(layerClips.get(layer))) {
            layerClips.put(layer, clip);
            controller.markNeedsReload();
            controller.setAnimation(new AnimationBuilder().loop(clip));
        }
        return PlayState.CONTINUE;
    }

    private PlayState heldPose(AnimationEvent<EntityMaid> event, net.minecraft.util.EnumHand hand) {
        EntityMaid maid = event.getAnimatable();
        if ((maid.isSwingInProgress && maid.swingingHand == hand)
                || (maid.isHandActive() && maid.getActiveHand() == hand)) {
            return playLoop(event, null);
        }
        ItemStack stack = maid.getHeldItem(hand);
        // build213：持握动画用独立的 hold 后缀映射（资源里的 hold: 集合与 use: 完全不同），
        // 修复此前复用 useAnimationSuffix 导致剑/镐/斧等一律播 hold:empty（空手姿势）的错误。
        String suffix = holdAnimationSuffix(stack);
        String prefix = hand == net.minecraft.util.EnumHand.MAIN_HAND ? "hold_mainhand:" : "hold_offhand:";
        // 资源里 hold:fishing_rod 实际名为 hold:fishing，这里已在映射中归一；
        // clip 缺失时 playLoop 会安全 STOP，交由上层 pose 动画接管。
        return playLoop(event, prefix + suffix);
    }

    private PlayState usePose(AnimationEvent<EntityMaid> event) {
        EntityMaid maid = event.getAnimatable();
        if (!maid.isHandActive()) return playLoop(event, null);
        String base = maid.getActiveHand() == net.minecraft.util.EnumHand.MAIN_HAND ? "use_mainhand" : "use_offhand";
        String clip = base + ":" + useAnimationSuffix(maid.getActiveItemStack(), getModelId(), true);
        return playLoop(event, GECKO_ANIMATION_CHECK.test(getModelId(), clip) ? clip : base);
    }

    /** 主手/副手各自按真实挥动手播放，结束即释放骨骼。 */
    private PlayState swingController(AnimationEvent<EntityMaid> event) {
        EntityMaid maid = event.getAnimatable();
        AnimationController<?> controller = event.getController();
        if (maid.swingingHand != net.minecraft.util.EnumHand.MAIN_HAND
                && maid.swingingHand != net.minecraft.util.EnumHand.OFF_HAND) {
            if (!maid.swingRequestedAnim.isEmpty()) {
                maid.swingRequestedAnim = "";
                controller.markNeedsReload();
            }
            return PlayState.STOP;
        }
        SWING_PREDICATE_TICK.incrementAndGet();
        float swing = maid.getSwingProgress(event.getPartialTick());
        boolean offhand = maid.swingingHand == net.minecraft.util.EnumHand.OFF_HAND;
        String suffix = swingAnimationSuffix(offhand ? maid.getHeldItemOffhand() : maid.getHeldItemMainhand());
        String base = offhand ? "swing_offhand" : "swing_hand";
        String anim = "swing_hand".equals(suffix)
                ? pickAnimation(maid.getModelId(), base)
                : pickAnimation(maid.getModelId(), (offhand ? "swing_offhand:" : "swing:") + suffix, base);
        if ((swing > 0.0F || maid.isSwingInProgress) && GECKO_ANIMATION_CHECK.test(maid.getModelId(), anim)) {
            if (!anim.equals(maid.swingRequestedAnim) || maid.playedSwingSequence != maid.swingSequence) {
                maid.playedSwingSequence = maid.swingSequence;
                maid.swingRequestedAnim = anim;
                controller.markNeedsReload();
                controller.setAnimation(new AnimationBuilder().playOnce(anim));
                SWING_HAND_PLAY_COUNT.incrementAndGet();
            }
            return PlayState.CONTINUE;
        }
        if (!maid.swingRequestedAnim.isEmpty()) {
            maid.swingRequestedAnim = "";
            controller.markNeedsReload();
        }
        return PlayState.STOP;
    }

    private PlayState poseController(AnimationEvent<EntityMaid> event) {
        EntityMaid maid = event.getAnimatable();
        String modelId = maid.getModelId();
        // 切换模型时重新检查类型
        if (!GECKO_MODEL_CHECK.test(modelId)) {
            return PlayState.STOP;
        }

        AnimationController<?> controller = event.getController();
        String want;
        boolean loop = true;
        if (maid.deathTime > 0) {
            want = "death";
            loop = false;
        } else if (maid.isInBed()) {
            // 上游 sleep 是 HIGHEST：睡姿必须压住 attacked，不能被一次伤害打断。
            want = "sleep";
        } else if (maid.isBegging()) {
            want = "beg";
        } else if (maid.isRiding()) {
            // RIDE_REST 也会返回 REST，先按实际载具选姿势。
            var vehicle = maid.getRidingEntity();
            JoyType joy = vehicle instanceof EntitySit sit ? JoyType.byName(sit.getJoyType()) : null;
            want = RidePose.select(joy, vehicle instanceof net.minecraft.entity.item.EntityBoat,
                    vehicle instanceof net.minecraft.entity.player.EntityPlayer,
                    clip -> GECKO_ANIMATION_CHECK.test(modelId, clip));
        } else if (maid.isOnLadder()) {
            double dy = maid.posY - maid.prevPosY;
            want = dy > 0.01 ? "ladder_up" : dy < -0.01 ? "ladder_down" : "ladder_stillness";
        } else if (maid.isSitting() || "REST".equals(maid.getRenderPose())) {
            want = "sit";
        } else if (maid.isInWater()) {
            // 上游只有真正沿水路游动且离地时才用 swim；浮水/浅水用 swim_stand，
            // 否则整段水平游泳姿态非常出戏。判据与 tickAnimWeights 的 visuallySwimming 一致。
            boolean visuallySwimming = !maid.isRiding() && maid.isWaterSwimming() && !maid.onGround;
            want = visuallySwimming
                    ? pickAnimation(modelId, "swim", "swim_stand")
                    : pickAnimation(modelId, "swim_stand", "swim");
        } else if (maid.hurtTime > 0 && GECKO_ANIMATION_CHECK.test(modelId, "attacked")) {
            // attacked 是 NORMAL：排在 sleep / ladder / sit / swim 之后。
            want = "attacked";
            loop = false;
        } else if (!maid.onGround && GECKO_ANIMATION_CHECK.test(modelId, "jump")) {
            want = "jump";
        } else if (event.getLimbSwingAmount() > 0.05F || event.isMoving()) {
            POSE_MOVING_TICKS.incrementAndGet();
            want = maid.isSprinting() ? pickAnimation(modelId, "run", "walk") : "walk";
        } else {
            want = "idle";
        }

        // 该文件没有这个动画名时退到基础动画，避免播不存在的动画
        if (want == null || !GECKO_ANIMATION_CHECK.test(modelId, want)) {
            want = pickAnimation(modelId, "idle", "walk", "sit");
            loop = true;
            if (!GECKO_ANIMATION_CHECK.test(modelId, want)) {
                poseRequestedAnim = "";
                return PlayState.STOP;
            }
        }
        POSE_LAST_WANT.set(want);

        // v121 根因修复：用本地字段判重，绝不用 controller.getCurrentAnimation()。
        // 后者在 Transitioning 期为 null，会导致每帧 setAnimation -> transition 永远
        // 重置 -> 动画卡首帧（女仆走路纸板）。只有动画名真的变了才下发一次。
        if (!want.equals(this.poseRequestedAnim)) {
            this.poseRequestedAnim = want;
            controller.markNeedsReload();
            controller.setAnimation(loop
                    ? new AnimationBuilder().loop(want)
                    : new AnimationBuilder().playOnce(want));
            POSE_SETANIM_TICKS.incrementAndGet();
        }
        return PlayState.CONTINUE;
    }

    /** 返回第一个当前模型真正支持的动画名；都不支持时返回最后一个兜底。 */
    private static String pickAnimation(String modelId, String... candidates) {
        for (String name : candidates) {
            if (GECKO_ANIMATION_CHECK.test(modelId, name)) return name;
        }
        return candidates[candidates.length - 1];
    }

    /**
     * build180：把手持物品映射成上游动画后缀（对齐 26.1 {@code InnerClassify}）。
     *
     * <p>返回的字符串用于拼 {@code use_mainhand:<suffix>} / {@code swing:<suffix>}。
     * 拿不到物品或类型不认识时返回 {@code "empty"}（模型里普遍存在该基础动作）。
     * 御币单列 —— 这是本模组弹幕任务的标志物，14 个模型都有 {@code use_mainhand:gohei}。
     */
    private static String useAnimationSuffix(net.minecraft.item.ItemStack stack, String modelId,
                                             boolean useVariant) {
        if (stack == null || stack.isEmpty()) return "empty";
        if (com.github.tartaricacid.touhoulittlemaid.item.ItemGohei.isGohei(stack)) return "gohei";
        // build213：资源里 use: 支持 crossbow / spear / spyglass（此前投入使用的专属动作
        // 永远播不到）。均为纯 RegistryName 判定，无外部 Mod 硬依赖。
        if (com.github.tartaricacid.touhoulittlemaid.compat.WeaponKinds.isCrossbow(stack)) return "crossbow";
        if (com.github.tartaricacid.touhoulittlemaid.compat.WeaponKinds.isSpear(stack)) return "spear";
        if (com.github.tartaricacid.touhoulittlemaid.compat.WeaponKinds.isSpyglass(stack)) return "spyglass";
        net.minecraft.item.Item item = stack.getItem();
        if (item == net.minecraft.init.Items.BOW) return "bow";
        if (item instanceof net.minecraft.item.ItemShield) return "shield";
        if (item instanceof net.minecraft.item.ItemPotion) return "drink";
        if (item instanceof net.minecraft.item.ItemFood) return "eat";
        return "empty";
    }

    /**
     * build213：<b>持握动画后缀</b>，对齐资源里 {@code hold_mainhand:*} / {@code hold_offhand:*}
     * 的真实集合。此前 heldPose 误用 {@link #useAnimationSuffix}（use: 集合），
     * 导致剑/镐/斧/铲/锄/弩/矛一律落到 {@code hold:empty}（空手姿势）——
     * 这是 backport.5 build198 修好的同一类错误。
     *
     * <p>资源里持鱼竿的 clip 名为 {@code hold:fishing}（不是 fishing_rod），已归一。
     * 御币无专属 hold clip，回退 {@code hold:sword} 持械姿势。
     */
    private static String holdAnimationSuffix(net.minecraft.item.ItemStack stack) {
        if (stack == null || stack.isEmpty()) return "empty";
        if (com.github.tartaricacid.touhoulittlemaid.compat.WeaponKinds.isCrossbow(stack)) return "crossbow";
        if (com.github.tartaricacid.touhoulittlemaid.compat.WeaponKinds.isSpear(stack)) return "spear";
        net.minecraft.item.Item item = stack.getItem();
        if (item == net.minecraft.init.Items.BOW) return "bow";
        if (item instanceof net.minecraft.item.ItemShield) return "shield";
        if (item instanceof net.minecraft.item.ItemFishingRod) return "fishing";
        if (item instanceof net.minecraft.item.ItemPotion) return "throwable_potion";
        if (item instanceof net.minecraft.item.ItemSword
                || com.github.tartaricacid.touhoulittlemaid.item.ItemGohei.isGohei(stack)) return "sword";
        if (item instanceof net.minecraft.item.ItemAxe) return "axe";
        if (item instanceof net.minecraft.item.ItemPickaxe) return "pickaxe";
        if (item instanceof net.minecraft.item.ItemSpade) return "shovel";
        if (item instanceof net.minecraft.item.ItemHoe) return "hoe";
        return "empty";
    }

    /** 挥击动画后缀：剑/长矛/斧/镐/铲有专属 swing 动作，其余回退通用 swing_hand。 */
    private static String swingAnimationSuffix(net.minecraft.item.ItemStack stack) {
        if (stack == null || stack.isEmpty()) return "swing_hand";
        net.minecraft.item.Item item = stack.getItem();
        if (item instanceof net.minecraft.item.ItemSword
                || com.github.tartaricacid.touhoulittlemaid.item.ItemGohei.isGohei(stack)) return "sword";
        if (item instanceof net.minecraft.item.ItemAxe) return "axe";
        if (item instanceof net.minecraft.item.ItemShield) return "shield";
        if (item instanceof net.minecraft.item.ItemFishingRod) return "fishing_rod";
        if (item instanceof net.minecraft.item.ItemPotion) return "throwable_potion";
        return "swing_hand";
    }

    @Override
    public software.bernie.geckolib3.core.manager.AnimationFactory getFactory() {
        return this.animationFactory;
    }

    /**
     * 1.12.2 的 {@code EntityTameable} 继承 {@code EntityAgeable}，强制实现
     * {@code createChild}；26.1 的女仆没有繁殖机制，这里显式返回 {@code null}。
     */
    @Override
    public EntityAgeable createChild(EntityAgeable ageable) {
        return null;
    }

    /**
     * 骑在玩家身上时的垂直偏移。
     *
     * <p>1.12.2 的乘客位置由载具的 {@code updatePassenger} 计算：
     * {@code vehicle.posY + vehicle.getMountedYOffset() + passenger.getYOffset()}。
     * {@code EntityPlayer} 的 {@code getMountedYOffset()} 是 0，所以把偏移加在
     * 乘客自己身上 —— 这样不需要 mixin 改玩家类。
     *
     * <p>1.15 是「脚踩在肩线」的经验值：玩家眼高 1.62，女仆高 1.5。
     * 若实机看是悬空/穿模，只改这一个常量即可。
     */
    @Override
    public double getYOffset() {
        return this.getRidingEntity() instanceof EntityPlayer ? 1.15D : 0.0D;
    }

    /**
     * 骑乘状态每 tick 回调（1.12.2 的 {@code rideTick} 等价物）。
     *
     * <p>做两件事：①主人潜行 → 主动下来（对应上游
     * {@code message.touhou_little_maid.saddle.how_to_eject} 的操作方式）；
     * ②朝向与主人一致，否则骑在肩上还在左右张望会很怪。
     */
    /** 对齐 26.1 isPushedByFluid：主动游泳时不受水流推挤，避免被冲回原点。 */
    @Override
    public boolean isPushedByWater() {
        return !this.isWaterSwimming();
    }

    /**
     * 若女仆和玩家同乘一辆由玩家控制的载具（船 / 扫帚等），遇险时不强行下车。
     * 对应 26.1 {@code MaidMiscManager.shouldLeaveMountOrSitForDanger()}。
     */
    public boolean shouldLeaveMountOrSitForDanger() {
        Entity vehicle = this.getRidingEntity();
        if (vehicle != null && vehicle.getControllingPassenger() instanceof EntityPlayer) return false;
        return true;
    }

    @Override
    public void updateRidden() {
        super.updateRidden();
        Entity vehicle = this.getRidingEntity();
        if (vehicle == null) return;
        // build245：对齐上游 rideTick:222-231——朝向对所有坐骑同步（船/矿车/扫帚/椅子
        // 都会转向），不再只对玩家。旧代码 instanceof EntityPlayer 门控会让女仆骑船
        // 跟随时身体/头部朝向与载具脱节。
        if (vehicle instanceof EntityPlayer player && player.isSneaking()) {
            // 仅玩家坐骑保留「潜行主动下来」的操作方式
            this.dismountRidingEntity();
            return;
        }
        this.rotationYaw = vehicle.rotationYaw;
        this.rotationYawHead = vehicle.rotationYaw;
        this.renderYawOffset = vehicle.rotationYaw;
    }

    /**
     * <b>右键女仆 → 打开女仆主 GUI</b>（v15）。
     *
     * <p>对齐 26.1 {@code MaidMiscManager.mobInteract → openMaidGui(player)}：
     * 主人、空手、未潜行、8 格内、存活时，服务端发 {@link MaidGuiOpenPacket}
     * 让客户端 {@code displayGuiScreen} 打开主 GUI。
     *
     * <p><b>v29 起主界面走 {@code player.openGui / IGuiHandler / GuiContainer}</b>：
     * 26.1 的换肤页与下载页是纯客户端 {@code Screen}
     * （{@code ScreenUtil.setScreen}），本来就不走容器；1.12.2 的老容器契约
     * 反而会强绑 {@code Container/IInventory}。潜行时交回 super，仍可切换坐下。
     */
    /** 好感度上限：26.1 四级曲线的顶点。 */
    public static final int MAX_FAVORABILITY = 384;
    /** 饥饿上限，与 1.12.2 玩家食物条一致。 */
    public static final int MAX_HUNGER = 20;
    /** 生物学结算间隔（tick）：每 20 秒判定一次，避免每 tick 随机数开销。 */
    private static final int BIOLOGY_INTERVAL = 400;
    private int biologyTimer;
    /**
     * 自动进食检查间隔（tick）：对齐上游 {@code MaidHealSelfTask.MAX_DELAY_TIME = 50}。
     *
     * <p>独立于 Goal 仲裁运行 —— 上游的自愈/工作餐是并行 Brain task，不会因为
     * 「跟随主人」这类更高优先级行为正在跑而被抢占。1.12.2 的 Goal 是互斥的，
     * 若把进食留在 {@code HealGoal} 里，主人一走远（Follow 抢占）受伤女仆就永远
     * 吃不到背包食物。这里把「吃」本身收归后台 tick，HealGoal 只保留站立表现。
     */
    private static final int MEAL_CHECK_INTERVAL = 50;
    /** 两次进食之间的最短间隔（tick），统一节流，避免多个入口一 tick 吃多份。 */
    private static final int MEAL_COOLDOWN = 60;
    /** 最近一次成功进食的绝对 tick（ticksExisted 时间轴）。 */
    private int lastMealTick = -MEAL_COOLDOWN;
    /**
     * 被投射物命中后的被动举盾剩余 tick（v120，对齐上游
     * {@code MaidCombatManager.hurtServer} 的 100 tick 被动格挡）。
     */
    private int passiveShieldTicks;
    /** r40：当前攻击目标开始持有 tick、苦力怕条令目标钉住截止 tick、普通重评分与换武器节流。 */
    private int attackTargetSinceTick;
    private int lastTrackedTargetId = -1;
    private long creeperTargetPinUntil;
    private int lastOrdinaryTargetScanTick = -100;
    private int lastWeaponUpgradeTick = -100;
    private int weaponHintCacheTick = -1;
    private boolean weaponHintCacheValue;
    /** 受伤恐慌剩余 tick：低血量被打时触发逃跑（Citadel/Alex's Mobs 的 panic 思路）。 */
    private int panicTicks;

    /** 是否已被雷劈过：每只女仆仅首次雷击提升 20 点基础最大生命（对齐 26.1 MaidMiscManager#thunderHit）。 */
    private boolean struckByLightning;

    @Override
    public boolean processInteract(EntityPlayer player, EnumHand hand) {
        ItemStack held = player.getHeldItem(hand);

        // 持铃点女仆时两端都消费交互，避免客户端继续发空气使用包，误触召回。
        if (!held.isEmpty() && held.getItem() instanceof com.github.tartaricacid.touhoulittlemaid.item.ItemServantBell bell) {
            if (hand == EnumHand.MAIN_HAND && !this.world.isRemote) bell.bind(this, player, held);
            return true;
        }

        // -1) 主人转换工具：这是唯一必须【绕过 isOwnedBy 门控】的物品 ——
        //     它的用途就是把「无主 / 别人的」女仆转给当前玩家。若放进下面的
        //     applyHeldItem（那里要求 isOwnedBy），无主和他主女仆根本进不来，
        //     工具永远无效（v120 修复：用户实测「做了但压根没效果」）。
        if (!this.world.isRemote && !held.isEmpty()
                && held.getItem() instanceof com.github.tartaricacid.touhoulittlemaid.item.ItemOwnerConversionTool tool
                && player.isSneaking()) {
            if (tool.convert(this, player)) {
                if (!player.capabilities.isCreativeMode) held.damageItem(1, player);
            }
            return true; // 无论成功与否都消费交互，避免落到喂食/坐下/GUI
        }

        // 0) 手持物品 → 交给物品自己结算（好感度工具 / 背包 / 智慧石板 / ID 复制）
        //    为什么挂在实体而不是物品：1.12.2 物品回调拿不到「被右键的实体」。
        if (!this.world.isRemote && this.isTamed() && this.isOwnedBy(player)
                && !held.isEmpty() && this.applyHeldItem(player, held, hand)) {
            return true;
        }

        // 1) 手持食物 → 喂食。26.1 里这是 MaidFeedTask 的反向（主人喂女仆），
        //    走的是「食物 → 回血 + 好感度 + 经验」三段结算。
        if (!this.world.isRemote && this.isTamed() && this.isOwner(player)
                && !held.isEmpty() && feedWith(player, held)) {
            return true;
        }

        // 2) 潜行 + 空手 → 坐下 / 站起（26.1 是 Shift 右键切换 Sit）
        if (!this.world.isRemote && this.isTamed() && this.isOwner(player)
                && player.isSneaking() && held.isEmpty()) {
            this.setSitting(!this.isSitting());
            // 对齐 backport.5：坐下时清掉攻击目标，避免女仆坐下后仍追着怪打。
            if (this.isSitting()) this.setAttackTarget(null);
            this.getNavigator().clearPath();
            this.setWorking(false);
            return true;
        }

        // 3) 原版交互优先：命名牌、拴绳等必须先拿到机会，
        //    否则「手持命名牌右键」会变成打开界面。
        if (super.processInteract(player, hand)) {
            return true;
        }

        // 4) 任意手持物 → 主 GUI（对齐上游：物品交互未消费后打开界面）。
        //    旧版要求 held.isEmpty()，导致拿方块 / 剑 / 工具右键自家女仆毫无反应，
        //    玩家会以为界面坏了；真正被物品消费的交互已在前面的分支 return。
        if (!this.world.isRemote
                && player instanceof EntityPlayerMP mp
                && this.isTamed()
                && this.isOwner(player)
                && !player.isSneaking()
                && !this.isDead
                && this.getDistanceSq(player) <= 64.0D) {
            // 主界面是容器屏（护甲/主手/副手/背包槽都在里面），必须走 openGui。
            // 统一走 MaidGuiOpener：客户端还没同步到这只女仆时开容器会让
            // 下一包 windowItems 越界崩溃（v79 实机踩到）。
            com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiOpener.open(
                    mp,
                    com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiHandler.GUI_MAID_MAIN,
                    this);
            return true;
        }
        return false;
    }

    /**
     * 手持物品右键女仆的结算入口（仅服务端调用）。
     *
     * <p>对应 26.1 {@code MaidMiscManager#mobInteract} 里的一串
     * {@code if (stack.is(InitItems.X))} 分支。1.12.2 没有 {@code ItemStack#is}，
     * 用 {@code instanceof} 按物品类分派 —— 反而比 id 字符串比较更不容易写错。
     *
     * @return true 表示这次交互已被物品消费，不再继续走喂食 / 坐下 / 开 GUI
     */
    private boolean applyHeldItem(EntityPlayer player, ItemStack held, EnumHand hand) {
        net.minecraft.item.Item item = held.getItem();

        // build214：潜行持木棍右键 → 调整主/副手拔刀剑的鞘偏移 NBT。
        // 只有女仆真的持有拔刀剑时才消费交互，否则不拦截（避免抢走木棍的其它用途）。
        if (item == net.minecraft.init.Items.STICK && player.isSneaking()
                && (com.github.tartaricacid.touhoulittlemaid.compat.SlashBladeCompat.isBlade(
                        this.getHeldItemMainhand())
                    || com.github.tartaricacid.touhoulittlemaid.compat.SlashBladeCompat.isBlade(
                        this.getHeldItemOffhand()))) {
            return com.github.tartaricacid.touhoulittlemaid.compat.SlashBladeCompat.adjustSheaths(
                    this, player, held);
        }

        // --- 鞍：女仆骑到主人身上（对齐 26.1 SaddleMaidEvent）
        //     上游是「女仆骑玩家」而不是「玩家骑女仆」：右键把小人扛到肩上，
        //     再右键 / 主人潜行让她下来。1.12.2 的 EntityPlayer 可以作为载具，
        //     乘客位置由载具的 updatePassenger 决定，偏移量在 getYOffset() 里给。
        if (item instanceof net.minecraft.item.ItemSaddle) {
            if (this.isRiding() || !this.getPassengers().isEmpty()) return false;
            if (!player.getPassengers().isEmpty()) {
                player.removePassengers();
                return true;
            }
            if (this.startRiding(player, true)) {
                // 家模式会让 AI 一直往岗位点走，扛在肩上时先关掉
                if (this.isHomeModeEnable()) this.setHomeModeEnable(false);
                this.getNavigator().clearPath();
                com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.trigger(
                        player, com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.PICKUP_MAID);
                player.sendStatusMessage(new net.minecraft.util.text.TextComponentTranslation(
                        "message.touhou_little_maid.saddle.pickup"), true);
                return true;
            }
            return true;
        }

        // --- 好感度工具：+10 / -10 / 拉满 ---
        if (item instanceof com.github.tartaricacid.touhoulittlemaid.item.ItemFavorabilityTool tool) {
            return tool.apply(this, player);
        }

        // --- 药水 / 牛奶 / 金苹果：潜行右键（对齐 26.1 ApplyPotionEffectEvent / ApplyGoldenAppleEvent）---
        if (player.isSneaking() && item == net.minecraft.init.Items.MILK_BUCKET) {
            this.clearActivePotions();
            if (!player.capabilities.isCreativeMode) {
                held.shrink(1);
                givePlayerItem(player, net.minecraft.init.Items.BUCKET);
            }
            this.playSound(net.minecraft.init.SoundEvents.ENTITY_GENERIC_DRINK, 0.6F,
                    0.8F + this.rand.nextFloat() * 0.4F);
            com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.trigger(
                    player, com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.CLEAR_MAID_EFFECTS);
            return true;
        }
        if (player.isSneaking() && item instanceof net.minecraft.item.ItemPotion
                && !(item instanceof net.minecraft.item.ItemSplashPotion)
                && !(item instanceof net.minecraft.item.ItemLingeringPotion)) {
            for (net.minecraft.potion.PotionEffect effect
                    : net.minecraft.potion.PotionUtils.getEffectsFromStack(held)) {
                if (effect.getPotion().isInstant()) {
                    effect.getPotion().affectEntity(player, player, this, effect.getAmplifier(), 1.0D);
                } else {
                    this.addPotionEffect(new net.minecraft.potion.PotionEffect(effect));
                }
            }
            if (!player.capabilities.isCreativeMode) {
                held.shrink(1);
                givePlayerItem(player, net.minecraft.init.Items.GLASS_BOTTLE);
            }
            this.playSound(net.minecraft.init.SoundEvents.ENTITY_GENERIC_DRINK, 0.6F,
                    0.8F + this.rand.nextFloat() * 0.4F);
            return true;
        }
        if (player.isSneaking() && item == net.minecraft.init.Items.GOLDEN_APPLE) {
            boolean enchanted = held.getMetadata() > 0;
            if (!player.capabilities.isCreativeMode) held.shrink(1);
            this.heal(2.0F);
            this.setHunger(this.getHunger() + 4);
            this.applyJoy("WorkMeal");
            if (enchanted) {
                this.addPotionEffect(new net.minecraft.potion.PotionEffect(
                        net.minecraft.init.MobEffects.REGENERATION, 400, 1));
                this.addPotionEffect(new net.minecraft.potion.PotionEffect(
                        net.minecraft.init.MobEffects.RESISTANCE, 6000, 0));
                this.addPotionEffect(new net.minecraft.potion.PotionEffect(
                        net.minecraft.init.MobEffects.FIRE_RESISTANCE, 6000, 0));
                this.addPotionEffect(new net.minecraft.potion.PotionEffect(
                        net.minecraft.init.MobEffects.ABSORPTION, 2400, 3));
                com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.trigger(
                        player, com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.EAT_ENCHANTED_GOLDEN_APPLE);
            } else {
                this.addPotionEffect(new net.minecraft.potion.PotionEffect(
                        net.minecraft.init.MobEffects.REGENERATION, 100, 1));
                this.addPotionEffect(new net.minecraft.potion.PotionEffect(
                        net.minecraft.init.MobEffects.ABSORPTION, 2400, 0));
            }
            this.playSound(net.minecraft.init.SoundEvents.ENTITY_GENERIC_EAT, 0.6F, 1.0F);
            return true;
        }

        // --- 空玻璃瓶兑换附魔之瓶（backport.5 修复，对齐 26.1 GetExpBottleEvent）---
        // 每 12 点女仆经验换 1 瓶：普通点击换 1 瓶，潜行点击一次兑换手上所有瓶数
        // （受经验上限约束）。产物掉在玩家身边，避免直接塞满背包。
        final int experiencePerBottle = 12;
        if (item == net.minecraft.init.Items.GLASS_BOTTLE
                && this.getMaidExperience() >= experiencePerBottle) {
            int bottles = player.isSneaking()
                    ? Math.min(held.getCount(), this.getMaidExperience() / experiencePerBottle) : 1;
            this.setMaidExperience(this.getMaidExperience() - bottles * experiencePerBottle);
            held.shrink(bottles);
            net.minecraft.inventory.InventoryHelper.spawnItemStack(this.world,
                    player.posX, player.posY, player.posZ,
                    new net.minecraft.item.ItemStack(net.minecraft.init.Items.EXPERIENCE_BOTTLE, bottles));
            this.playSound(net.minecraft.init.SoundEvents.ENTITY_ITEM_PICKUP, 0.2F,
                    (this.rand.nextFloat() - this.rand.nextFloat()) * 0.7F + 1.4F);
            com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.trigger(
                    player, com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.TAKE_MAID_XP);
            return true;
        }

        // --- 女仆背包：潜行=装备，直接右键=打开背包 ---
        if (item instanceof com.github.tartaricacid.touhoulittlemaid.item.ItemMaidBackpack backpack) {
            if (player.isSneaking()) {
                return equipBackpack(player, held, backpack);
            }
            if (player instanceof EntityPlayerMP mp) {
                com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiOpener.open(
                        mp,
                        com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiHandler.GUI_MAID_BACKPACK,
                        this);
            }
            return true;
        }

        // --- 智慧石板：把女仆装进石板（只有 EMPTY 能收纳；INIT 是开局召唤券）---
        // 上游 SlabClickEvent 只认 SMART_SLAB_EMPTY。旧条件把 INIT 也放进来，
        // 新玩家拿开局魂符右键自己的女仆会被消耗并变成「装着女仆的石板」。
        if (item instanceof com.github.tartaricacid.touhoulittlemaid.item.ItemSmartSlab slab
                && slab.type() == com.github.tartaricacid.touhoulittlemaid.item.ItemSmartSlab.Type.EMPTY) {
            ItemStack captured = com.github.tartaricacid.touhoulittlemaid.item.ItemSmartSlab.capture(
                    this, held, com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.SMART_SLAB_HAS_MAID);
            if (!player.capabilities.isCreativeMode) {
                held.shrink(1);
                if (!player.inventory.addItemStackToInventory(captured)) {
                    player.dropItem(captured, false);
                }
            } else {
                player.setHeldItem(hand, captured);
            }
            player.sendStatusMessage(new net.minecraft.util.text.TextComponentTranslation(
                    "message.touhou_little_maid.smart_slab.captured"), true);
            // 移除实体：先清导航再 setDead，避免 AI 在移除当 tick 继续寻路
            this.getNavigator().clearPath();
            this.setDead();
            return true;
        }

        // --- 主人转换工具已移到 processInteract 的 -1 分支（必须绕过 isOwnedBy 门控，
        //     否则无主/他主女仆进不来，工具永远无效）。这里不再重复处理。

        // --- 河童罗盘：右键自己的女仆设岗位中心（v120）---
        //     上游 interactLivingEntity 在 1.12.2 不透传，itemInteractionForEntity
        //     那条回调永不触发；这里显式转调，让「右键女仆设岗位」真正生效。
        if (item instanceof com.github.tartaricacid.touhoulittlemaid.item.ItemKappaCompass compass) {
            return compass.applyTo(this, player, held);
        }

        // --- 寻回卷轴：右键自己的女仆记录追踪坐标（v126，对齐上游 TrackInfo）---
        if (item instanceof com.github.tartaricacid.touhoulittlemaid.item.ItemFoxScroll scroll) {
            return scroll.applyTo(this, player, held);
        }

        // --- 实体 ID 复制器：把 id/UUID/类型打到聊天栏 ---
        if (item instanceof com.github.tartaricacid.touhoulittlemaid.item.ItemEntityIdCopy copier) {
            return copier.copyInfo(this, player);
        }

        // --- v33 相机：右键女仆拍照（对齐上游 interactLivingEntity，阻止打开 GUI） ---
        //     无论如何都消费这次交互：相机在手就不该再落到「空手开主界面」分支。
        if (item instanceof com.github.tartaricacid.touhoulittlemaid.item.ItemCamera camera) {
            boolean captured = camera.capture(this.world, player, hand, this);
            if (captured) {
                com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.trigger(
                        player, com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.PHOTO_MAID);
            }
            return true;
        }

        // --- v33 替身地藏：右键女仆设无敌 ---
        if (item instanceof com.github.tartaricacid.touhoulittlemaid.item.ItemSubstituteJizo jizo) {
            return jizo.apply(this, player, held);
        }

        return false;
    }

    /**
     * 装备背包。旧背包会退回玩家背包；容量缩小时溢出的物品掉在脚下。
     * <p>等级相同时不重复消耗，只提示一句。
     */
    private boolean equipBackpack(EntityPlayer player, ItemStack held,
                                  com.github.tartaricacid.touhoulittlemaid.item.ItemMaidBackpack backpack) {
        if (getBackpackLevel() == backpack.level()) {
            player.sendStatusMessage(new net.minecraft.util.text.TextComponentTranslation(
                    "message.touhou_little_maid.backpack.already_equipped"), true);
            return true;
        }

        int oldLevel = getBackpackLevel();
        this.setBackpackLevel(backpack.level());
        com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.trigger(
                player, com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.MAID_BACKPACK);
        if (!player.capabilities.isCreativeMode) held.shrink(1);
        if (oldLevel > 0) {
            ItemStack old = oldBackpackItem(oldLevel);
            if (!old.isEmpty() && !player.inventory.addItemStackToInventory(old)) {
                player.dropItem(old, false);
            }
        }
        player.sendStatusMessage(new net.minecraft.util.text.TextComponentTranslation(
                "message.touhou_little_maid.backpack.equipped",
                this.maidInventory.getSizeInventory()), true);
        return true;
    }

    private static void givePlayerItem(EntityPlayer player, net.minecraft.item.Item item) {
        ItemStack stack = new ItemStack(item);
        if (!player.inventory.addItemStackToInventory(stack)) {
            player.dropItem(stack, false);
        }
    }

    private static ItemStack oldBackpackItem(int level) {
        return switch (level) {
            case 1 -> new ItemStack(com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.MAID_BACKPACK_SMALL);
            case 2 -> new ItemStack(com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.MAID_BACKPACK_MIDDLE);
            case 3 -> new ItemStack(com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.MAID_BACKPACK_BIG);
            default -> ItemStack.EMPTY;
        };
    }

    /**
     * 喂食：食物回 2 点血、+1 好感度、+1 经验；满血且好感度封顶时不再消耗物品。
     * 创造模式不扣物品。
     */
    private boolean feedWith(EntityPlayer player, ItemStack stack) {
        if (!(stack.getItem() instanceof net.minecraft.item.ItemFood)) return false;
        boolean fullHealth = this.getHealth() >= this.getMaxHealth();
        boolean fullFavor = this.getFavorability() >= MAX_FAVORABILITY;
        if (fullHealth && fullFavor) return false;

        if (!player.capabilities.isCreativeMode) stack.shrink(1);
        this.heal(2.0F);
        // 1.12.2 附魔金苹果 = GOLDEN_APPLE + metadata 1（无独立物品）
        if (stack.getItem() == net.minecraft.init.Items.GOLDEN_APPLE && stack.getMetadata() == 1) {
            com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.trigger(
                    player, com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.EAT_ENCHANTED_GOLDEN_APPLE);
        }
        // v42：玩家喂食同时补饥饿（4 点），否则「喂了还饿」很反直觉
        this.setHunger(this.getHunger() + 4);
        // v86 真机修复：applyJoy("WorkMeal") 内部已经 +1 好感 / +1 经验，
        // 且带 180s 冷却与上限保护。原代码在它之后又显式加了一次，
        // 结果是「喂一次 +2 好感 +2 经验」，并且冷却期间仍能无限刷好感
        // （好感决定血量上限与伤害档位，等于可无限刷强度）。这里只保留一次结算。
        this.applyJoy("WorkMeal");
        this.playSound(net.minecraft.init.SoundEvents.ENTITY_GENERIC_EAT, 0.6F, 1.0F);
        return true;
    }

    @Override
    protected void entityInit() {
        super.entityInit();
        // 新生成女仆默认就用内置目录第一个可渲染的 geckolib 模型，
        // 保证「魂符放出女仆」立刻有正确几何/贴图，而不是靠渲染层兜底。
        this.dataManager.register(MODEL_ID,
                com.github.tartaricacid.touhoulittlemaid.skin.BuiltinModelPack.defaultId());
        this.dataManager.register(TASK_ID, MaidTaskIds.DEFAULT_TASK_ID);
        this.dataManager.register(SCHEDULE, MaidSchedule26.ALL.serializedName());
        this.dataManager.register(FAVORABILITY, 0);
        this.dataManager.register(HUNGER, MAX_HUNGER);
        this.dataManager.register(EXPERIENCE, 0);
        this.dataManager.register(RESTRICT_RADIUS, TaskData26.DEFAULT_RESTRICT_RADIUS);
        this.dataManager.register(ATTACK_GROUPS, "");
        this.dataManager.register(WORKING, false);
        this.dataManager.register(ACTIVITY, MaidActivity.IDLE.name());
        this.dataManager.register(PANICKING, false);
        this.dataManager.register(WATER_SWIMMING, false);
        this.dataManager.register(BEGGING, false);
        this.dataManager.register(SLEEPING, false);
        this.dataManager.register(HOME_MODE, false);  // 上游 26.1：宅家默认关
        // build222：对齐上游 26.1 ConfigData.DEFAULT_BOOLEAN_VALUE——pickup/rideable
        // 默认开（女仆自动捡物、可骑乘是核心玩法）。老档已有键不受影响，仅新女仆取此默认。
        this.dataManager.register(PICKUP, true);
        this.dataManager.register(RIDEABLE, true);
        this.dataManager.register(SOUND_PACK_ID, ProfileData26.DEFAULT_SOUND_PACK_ID);
        this.dataManager.register(SOUND_FREQ,
                com.github.tartaricacid.touhoulittlemaid.playbook.MaidConfigData26.DEFAULT_SOUND_FREQ);
        this.dataManager.register(PICK_TYPE, 0);
        // 26.1 ConfigData 默认开门开栅栏；这里保持同一默认值
        this.dataManager.register(OPEN_DOOR, true);
        this.dataManager.register(DISPLAY_AND_MOVEMENT_FLAGS,
                com.github.tartaricacid.touhoulittlemaid.playbook.MaidConfigData26.DEFAULT_FLAGS);
        this.dataManager.register(INVULNERABLE,
                com.github.tartaricacid.touhoulittlemaid.playbook.MaidStoreSpec.DEFAULT_INVULNERABLE);
        // 背包等级必须走 dataManager：客户端 ContainerMaidBackpack 的槽数由它决定。
        // 不同步的话服务端 6+36+36=78 槽 / 客户端 6+6+36=48 槽，
        // SPacketWindowItems 的 setAll 会把前 48 项写进错误的槽位（= 物品消失）。
        this.dataManager.register(BACKPACK_LEVEL, 0);
        // 表情气泡：默认空（无气泡），服务端 MaidEmote.tick 按配置与权重写入。
        this.dataManager.register(EMOTE,
                com.github.tartaricacid.touhoulittlemaid.emote.MaidEmote.NONE);
    }

    @Override
    protected void applyEntityAttributes() {
        super.applyEntityAttributes();
        this.getEntityAttribute(SharedMonsterAttributes.MAX_HEALTH)
                .setBaseValue(FavorabilityTiers26.healthFor(0));
        this.getEntityAttribute(SharedMonsterAttributes.MOVEMENT_SPEED).setBaseValue(0.3D);
        this.getEntityAttribute(SharedMonsterAttributes.FOLLOW_RANGE).setBaseValue(32.0D);
    }

    /**
     * 26.1 由 {@code Brain} + 8 个 {@code Activity} 调度；1.12.2 只挂
     * <b>一个</b>统一执行器，由它每 tick 驱动决策引擎。旧的 4 个散装 AI 已移除。
     */
    /** 唯一的 AI 执行器；测试/调试需要读它的状态名。 */
    private MaidBrainAi brainAi;

    @Override
    protected void initEntityAI() {
        this.brainAi = new MaidBrainAi(this);
        this.tasks.addTask(1, this.brainAi);
    }

    public MaidBrainAi brainAi() { return this.brainAi; }

    // ------------------------------------------------------------------
    // Brain 决策引擎接线：世界快照 → 决策 → 实体 / 渲染
    // ------------------------------------------------------------------

    public MaidBrainEngine brain() { return brain; }

    public BrainDecision lastDecision() { return brain.lastDecision(); }

    /**
     * 采集 1.12.2 的世界/实体状态，打包成引擎唯一输入的纯 Java 快照。
     * 26.1 里这些信息由 {@code Sensor.doTick} 直接读 {@code ServerLevel}；
     * 这里显式采集，保持引擎零 MC 依赖、可单测。
     */
    /**
     * 组装本 tick 的活动判定上下文。
     *
     * <p>实体扫描（威胁/掉落物）已移到 {@code MaidPerception} 并按 5 tick 缓存，
     * 这里只读 O(1) 的字段，避免 v48 那种「每 tick 两次 AABB 扫描、扫完只输出布尔」。
     */
    public BrainContext buildBrainContext(com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception perception) {
        World w = this.world;
        long totalTick = w == null ? 0L : w.getTotalWorldTime();
        boolean isDay = w != null && w.isDaytime();
        // v100：26.1 的 timeline 用 getDayTime()（0..24000 循环）取关键帧，
        // 与节流用的 getGameTime()（单调递增）是两个不同的时钟。1.12.2 的
        // World#getWorldTime() 正是前者；/time set 也能改它，phaseAt 内部
        // 会 floorMod 归一，负值与超大值都安全。
        long dayTime = w == null ? com.github.tartaricacid.touhoulittlemaid.ai.BrainContext.NO_DAY_TIME
                : w.getWorldTime();

        // 26.1 IMaidTask.enablePanic：攻击与灭火任务不进入恐慌。
        // v71：统一走 MaidCombatLogic.panicAllowed，与 PanicGoal / 受伤反射共用一份判定。
        boolean panicEnabled = com.github.tartaricacid.touhoulittlemaid.entity.ai
                .MaidCombatLogic.panicAllowed(this);

        return new BrainContext(totalTick, isDay,
                MaidSchedule26.fromSerialized(this.dataManager.get(SCHEDULE)),
                this.isSitting(), this.isRiding(),
                panicEnabled, this.panicTicks > 0, perception.threatNear(), dayTime);
    }

    /** 把 Brain 决策写进 dataManager：服务端写，客户端自动同步给渲染层。 */
    public void applyBrainDecision(BrainDecision decision) {
        this.dataManager.set(ACTIVITY, decision.activity().name());
        this.dataManager.set(PANICKING, decision.panicking());
        // WORKING 由具体目标（WorkGoal/CombatGoal）设置；这里只保证「非工作活动不亮工作灯」
        if (!decision.work()) this.dataManager.set(WORKING, false);
    }

    // ------------------------------------------------------------------
    // 渲染层读取的活动状态（客户端 ModelMaid 通过 dataManager 拿到同步值）
    // ------------------------------------------------------------------

    public String getActivityName() { return this.dataManager.get(ACTIVITY); }

    public boolean isRenderPanicking() { return this.dataManager.get(PANICKING); }

    /** 26.1 {@code isBegging()}：乞食姿态开关，由 BegGoal 驱动。 */
    public boolean isBegging() { return this.dataManager.get(BEGGING); }

    public void setBegging(boolean begging) { this.dataManager.set(BEGGING, begging); }

    /** 主人主手是否拿着会引来女仆的食物（供 BegGoal / 命令自检读取）。 */
    public boolean ownerHoldsTemptation() {
        EntityLivingBase owner = this.getOwner();
        return owner != null
                && com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception
                .isTemptation(owner.getHeldItemMainhand());
    }

    /**
     * 直接改写「慌乱」的同步位。
     * 受伤反射（{@link #triggerPanic}）比 Brain 的调度快一拍，
     * 需要立刻让客户端模型切到 PANIC 姿态，而不等下一次 Brain 决策。
     */
    public void setPanicking(boolean panicking) { this.dataManager.set(PANICKING, panicking); }

    /** 活动 → {@code MaidModelSpec.Pose} 名，供 {@code ModelMaid.applyPose} 使用。 */
    public String getRenderPose() {
        if (isRenderPanicking()) return "PANIC";
        // 26.1 MaidBegTask：主人拿着蛋糕时女仆双手前伸、抬头看主人。
        // 慌乱优先于乞食，其余活动姿态不变。
        if (isBegging()) return "BEG";
        return switch (getActivityName()) {
            case "WORK", "RIDE_WORK" -> "WORK";
            case "REST", "RIDE_REST" ->
                    // build218：对齐大佬版——REST 日程包含「走向床/座位」的过程，
                    // 途中女仆还在走路，只有真正坐下/骑乘才用 REST 睡姿。
                    // 旧代码无条件 REST，导致「坐着走路」的滑稽姿态。
                    (this.isSitting() || this.isRiding()) ? "REST" : "IDLE";
            case "RIDE_IDLE" -> "RIDE";
            default -> "IDLE";
        };
    }

    // ------------------------------------------------------------------
    // 真实 NBT 存档：v11 的 NbtCodec 在这里接上 NBTTagCompound
    // ------------------------------------------------------------------

    @Override
    public void writeEntityToNBT(NBTTagCompound compound) {
        super.writeEntityToNBT(compound);
        MaidNbt.attach(compound, snapshot());
        compound.setInteger("BackpackLevel", getBackpackLevel());
        compound.setInteger("Hunger", getHunger());
        compound.setBoolean("StruckByLightning", this.struckByLightning);
        // v32 子配置：独立子标签，老存档没有即回落默认值
        var cfg = new net.minecraft.nbt.NBTTagCompound();
        cfg.setInteger("soundFreq", this.dataManager.get(SOUND_FREQ));
        cfg.setInteger("pickType", this.dataManager.get(PICK_TYPE));
        cfg.setBoolean("openDoor", this.dataManager.get(OPEN_DOOR));
        cfg.setInteger("displayAndMovement", this.dataManager.get(DISPLAY_AND_MOVEMENT_FLAGS));
        compound.setTag(NBT_CONFIG, cfg);
        compound.setTag(MaidInventory.NBT_KEY, this.maidInventory.writeToNBT());
        // v78 饰品栏：随存档持久化，重启 / 胶片复活后装备仍在
        compound.setTag(MaidBaubleInventory.NBT_KEY, this.baubleInv.writeToNBT());
        compound.setTag(com.github.tartaricacid.touhoulittlemaid.inventory.MaidEquipmentInventory.NBT_KEY,
                this.equipmentInv.writeToNBT());
        this.schedulePos.writeToNBT(compound);
        // v33 替身地藏：无敌状态随存档 / 收纳 NBT 一起持久化
        compound.setBoolean(NBT_INVULNERABLE, this.dataManager.get(INVULNERABLE));
        // 玩家配置的攻击目标类型（对齐上游 AttackListData 的持久化）
        if (!attackGroups.isEmpty()) {
            var groups = new net.minecraft.nbt.NBTTagCompound();
            attackGroups.forEach((id, type) -> groups.setString(id, type.name()));
            compound.setTag(NBT_ATTACK_GROUPS, groups);
        }
    }

    @Override
    public void readEntityFromNBT(NBTTagCompound compound) {
        super.readEntityFromNBT(compound);
        this.struckByLightning = compound.getBoolean("StruckByLightning");
        apply(MaidNbt.extractMigrated(compound));
        setHunger(compound.hasKey("Hunger") ? compound.getInteger("Hunger") : MAX_HUNGER);
        // v33 无敌：有则读、无则默认 false（老存档不带此键）
        this.dataManager.set(INVULNERABLE, compound.hasKey(NBT_INVULNERABLE)
                && compound.getBoolean(NBT_INVULNERABLE));
        // 玩家配置的攻击目标类型：老存档无此键，保持空表（走默认判定）
        this.attackGroups.clear();
        if (compound.hasKey(NBT_ATTACK_GROUPS, 10)) {
            var groups = compound.getCompoundTag(NBT_ATTACK_GROUPS);
            for (String key : groups.getKeySet()) {
                var type = com.github.tartaricacid.touhoulittlemaid.playbook.MonsterType26
                        .parse(groups.getString(key));
                if (type != null) this.attackGroups.put(key, type);
            }
        }
        // r45：读档后把配置表写进同步槽，客户端的任务配置页才看得到已有配置
        this.dataManager.set(ATTACK_GROUPS,
                com.github.tartaricacid.touhoulittlemaid.playbook.AttackGroupsCodec.encode(attackGroups));
        // v32 子配置：有则读、无则默认，读档后立刻把开门开关接回寻路
        if (compound.hasKey(NBT_CONFIG)) {
            var cfg = compound.getCompoundTag(NBT_CONFIG);
            int freq = cfg.hasKey("soundFreq") ? cfg.getInteger("soundFreq")
                    : com.github.tartaricacid.touhoulittlemaid.playbook.MaidConfigData26.DEFAULT_SOUND_FREQ;
            int pick = cfg.hasKey("pickType") ? cfg.getInteger("pickType") : 0;
            boolean door = !cfg.hasKey("openDoor") || cfg.getBoolean("openDoor");
            int flags = cfg.hasKey("displayAndMovement") ? cfg.getInteger("displayAndMovement")
                    : com.github.tartaricacid.touhoulittlemaid.playbook.MaidConfigData26.DEFAULT_FLAGS;
            applyConfig(com.github.tartaricacid.touhoulittlemaid.playbook.MaidConfigData26
                    .of(freq, pick, door).withFlags(flags));
        }
        this.schedulePos.readFromNBT(compound);
        // 先定容量再读格子
        // 等级同样走 dataManager（直接 set 而不是 setBackpackLevel，避免读档时触发掉落逻辑）
        int level = compound.hasKey("BackpackLevel")
                ? Math.max(0, Math.min(3, compound.getInteger("BackpackLevel"))) : 0;
        this.dataManager.set(BACKPACK_LEVEL, level);
        this.maidInventory.resize(capacityFor(level));
        this.maidInventory.readFromNBT(compound.getTagList(
                MaidInventory.NBT_KEY, net.minecraftforge.common.util.Constants.NBT.TAG_COMPOUND));
        this.baubleInv.readFromNBT(compound.getTagList(
                MaidBaubleInventory.NBT_KEY, net.minecraftforge.common.util.Constants.NBT.TAG_COMPOUND));
        this.equipmentInv.readFromNBT(compound.getTagList(
                com.github.tartaricacid.touhoulittlemaid.inventory.MaidEquipmentInventory.NBT_KEY,
                net.minecraftforge.common.util.Constants.NBT.TAG_COMPOUND));
        // v75：胶片是在女仆死亡瞬间写出的，NBT 里 Health=0；老存档也可能带 0/负值。
        // 读档后补满，避免女仆以 0 血或半颗心出现在世界里。
        if (this.getHealth() <= 0.0F) this.setHealth(this.getMaxHealth());
    }

    /** 当前背包等级（0=无、1=小、2=中、3=大）。从 dataManager 读，两端恒等。 */
    public int getBackpackLevel() { return this.dataManager.get(BACKPACK_LEVEL); }

    /**
     * 装备/卸下背包。容量变化时把溢出的物品掉在脚下，
     * 而不是静默删除 —— 换小包丢东西是最容易招骂的一类 bug。
     *
     * <p><b>v92</b>：等级写进 dataManager 触发客户端同步；客户端收到后用
     * {@link #notifyDataManagerChange} 把本地背包数组 resize 到同一格数，
     * 保证 {@code ContainerMaidBackpack} 在两端加出完全相同的槽数。
     * <p>只有服务端会真的掉物品：客户端背包内容本来就会被容器同步覆盖，
     * 在客户端 drop 会造成「同一件物品掉两份」。
     */
    public void setBackpackLevel(int level) {
        int target = Math.max(0, Math.min(3, level));
        if (target == getBackpackLevel()) return;
        // 先改 dataManager：客户端可能与本方法在同 tick 收到同步并自行 resize。
        this.dataManager.set(BACKPACK_LEVEL, target);
        if (this.world != null && !this.world.isRemote) {
            var spilled = this.maidInventory.resize(capacityFor(target));
            for (ItemStack stack : spilled) {
                if (!stack.isEmpty()) this.entityDropItem(stack, 0.0F);
            }
        }
    }

    /**
     * <b>背包等级同步的客户端落地点（v92）</b>。
     *
     * <p>服务端换包 → {@code dataManager.set(BACKPACK_LEVEL)} → 1.12.2 自动把
     * 该参数同步到追踪该实体的客户端 → 本方法在客户端被调 → 把本地背包数组
     * resize 到同一格数。这样 {@code ContainerMaidBackpack} 构造时两端
     * {@code getSizeInventory()} 必然相等，{@code SPacketWindowItems.setAll()}
     * 不会再越界，也不会把女仆背包数据写进玩家背包格。
     *
     * <p>客户端 resize 只扩/缩数组本身，不 drop（见
     * {@link #setBackpackLevel(int)} 的说明）。
     */
    @Override
    public void notifyDataManagerChange(DataParameter<?> key) {
        super.notifyDataManagerChange(key);
        if (BACKPACK_LEVEL.equals(key) && this.world != null && this.world.isRemote) {
            this.maidInventory.resize(capacityFor(getBackpackLevel()));
        }
    }

    /**
     * <b>槽数兜底（v92 第二道保险）</b>。
     *
     * <p>dataManager 同步是「实体包」驱动，报文顺序不保证一定早于
     * {@code SPacketWindowItems}；万一它晚到一 tick，客户端构造容器时就还是
     * 旧的 6 格，照样越界。所以服务端在 {@code openGui} 的 {@code y} 参数里
     * 额外带一份「本容器的女仆侧格数」，客户端构造容器前先按它把本地数组
     * 对齐 —— 槽数就与会话严格绑定、不再依赖同步时序。
     *
     * <p>只扩/缩本地数组，不动内容：真正的槽位内容随后由
     * {@code SPacketWindowItems} 全量覆盖。仅客户端调用。
     *
     * @param capacity 服务端容器实际使用的女仆背包格数；{@code <= 0} 表示旧版
     *                 服务端没带这个参数，退回 dataManager 的值
     */
    public void alignClientBackpackCapacity(int capacity) {
        if (this.world == null || !this.world.isRemote) return;
        if (capacity > 0 && this.maidInventory.getSizeInventory() != capacity) {
            this.maidInventory.resize(capacity);
        }
    }

    public MaidNbt.MaidData snapshot() {
        return new MaidNbt.MaidData(
                this.dataManager.get(TASK_ID),
                this.dataManager.get(SCHEDULE),
                this.dataManager.get(MODEL_ID),
                this.soundPackId,
                this.dataManager.get(FAVORABILITY),
                this.dataManager.get(EXPERIENCE),
                this.dataManager.get(RESTRICT_RADIUS),
                new int[]{restrictCenter.getX(), restrictCenter.getY(), restrictCenter.getZ()},
                this.dataManager.get(WORKING),
                this.dataManager.get(HOME_MODE),
                this.dataManager.get(PICKUP),
                this.dataManager.get(RIDEABLE));
    }

    /** 读档后把数据回填到 dataManager / 字段 / 属性。 */
    public void apply(MaidNbt.MaidData data) {
        this.dataManager.set(TASK_ID, data.taskId());
        this.dataManager.set(SCHEDULE, data.schedule());
        // 旧皮肤问题根治：早期这里把默认 id（touhou_little_maid:hakurei_reimu）
        // 无条件改写成 winefox，理由是"灵梦非 GeckoLib 无法渲染"。但该结论早已过时：
        // MaidGeoModel 自 v93 起支持 BEDROCK/legacy 模型， hakurei_reimu 的
        // geo+texture 齐全（kind=BEDROCK），完全可正常渲染。无条件改写会导致
        // 老存档的默认灵梦皮肤丢失、玩家每次进游戏都被换成酒狐。
        // 现在：归一旧写法后，只要是能解析到的皮肤就保留；仅真正解析不到时回落。
        String restored = com.github.tartaricacid.touhoulittlemaid.skin.LegacySkinId.normalize(data.modelId());
        if (restored == null) {
            restored = com.github.tartaricacid.touhoulittlemaid.skin.BuiltinModelPack.defaultId();
        }
        this.dataManager.set(MODEL_ID, restored);
        setSoundPackId(data.soundPackId());
        this.dataManager.set(RESTRICT_RADIUS, data.restrictRadius());
        this.dataManager.set(WORKING, data.working());
        this.dataManager.set(HOME_MODE, data.homeMode());
        this.dataManager.set(PICKUP, data.pickup());
        this.dataManager.set(RIDEABLE, data.rideable());
        int[] c = data.restrictCenter();
        this.restrictCenter = new BlockPos(c[0], c[1], c[2]);
        setFavorability(data.favorability());
        setMaidExperience(data.experience());
    }

    // ------------------------------------------------------------------
    // 玩法入口：任务 / 日程 / 好感度 / 外观
    // ------------------------------------------------------------------

    /**
     * 当前任务 id。<b>空值或未知 id 一律回落 {@code idle}</b>。
     *
     * <p>26.1 的 {@code MaidTaskManager} 在反序列化旧存档 / 任务被移除时会
     * 把任务切回空闲 —— 玩家看到的永远是「有一个任务」，不会出现空字符串
     * 导致 GUI 任务区空白、AI 也不干活。这里在读取侧做同样的兜底，
     * 覆盖 NBT、网络包、命令三条入口。
     */
    /**
     * build221：任务 id 合法性判据统一为「内置蓝本 OR 已注册执行器」。
     * 此前 getTaskId/setTaskId 只看 BY_ID（21 个固定蓝本），而 taskExecutor() 看
     * MaidTaskExecutors.has（含 addon），三处判据分裂——导致门禁 F7 背书的
     * register() 扩展点注册的自定义任务无法 setTaskId、读 NBT 也被清空。
     */
    public static boolean validTaskId(String id) {
        return id != null && !id.isBlank()
                && (MaidTaskIds.BY_ID.containsKey(id) || MaidTaskExecutors.has(id));
    }

    public String getTaskId() {
        String raw = this.dataManager.get(TASK_ID);
        return validTaskId(raw) ? raw : MaidTaskIds.DEFAULT_TASK_ID;
    }

    public void setTaskId(String id) {
        String next = validTaskId(id) ? id : MaidTaskIds.DEFAULT_TASK_ID;
        if (next.equals(this.dataManager.get(TASK_ID))) return;
        // 清理下沉到 setter 本身（对齐 backport.5）：NBT/网络包/命令三条入口
        // 都经过这里，保证任何切任务路径都会清掉旧目标、旧路径和蓄力态。
        if (this.world != null && !this.world.isRemote) {
            resetTaskExecutors();
            getNavigator().clearPath();
            setWorking(false);
        }
        this.dataManager.set(TASK_ID, next);
    }

    public String getSchedule() { return this.dataManager.get(SCHEDULE); }

    /** 表情气泡原始编码串（空串=无）。渲染层用 {@code MaidEmote.decode} 解析。 */
    public String getEmote() { return this.dataManager.get(EMOTE); }

    public void setEmote(String encoded) {
        this.dataManager.set(EMOTE, encoded == null
                ? com.github.tartaricacid.touhoulittlemaid.emote.MaidEmote.NONE : encoded);
    }

    /** 解析成枚举，脏数据回落 {@link MaidSchedule26#ALL}（不抛异常）。 */
    public MaidSchedule26 getScheduleMode() {
        try {
            return MaidSchedule26.fromSerialized(this.dataManager.get(SCHEDULE));
        } catch (IllegalArgumentException e) {
            return MaidSchedule26.ALL;
        }
    }

    public void setSchedule(MaidSchedule26 schedule) {
        this.dataManager.set(SCHEDULE,
                (schedule == null ? MaidSchedule26.ALL : schedule).serializedName());
    }

    /** 服务端下发/网络包用的字符串入口，同样做合法性收敛。 */
    public void setScheduleSerialized(String raw) {
        MaidSchedule26 mode;
        try {
            mode = MaidSchedule26.fromSerialized(raw == null ? "" : raw);
        } catch (IllegalArgumentException e) {
            mode = MaidSchedule26.ALL;
        }
        setSchedule(mode);
    }

    // --- 26.1 MaidConfigPackage 的三个布尔开关 ---

    public boolean isHomeModeEnable() { return this.dataManager.get(HOME_MODE); }

    public void setHomeModeEnable(boolean value) {
        if (!value && this.world != null && !this.world.isRemote) {
            com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidScheduleHome.scheduleCleared(this);
        }
        // 对齐 26.1 SchedulePos：玩家首次开启家模式时若还没有岗位中心（ORIGIN），
        // 以女仆当前位置作为中心；否则 withinHome 永远按 (0,0,0) 计算，家模式形同虚设。
        if (value && BlockPos.ORIGIN.equals(this.restrictCenter)) {
            this.restrictCenter = new BlockPos(this.posX, this.posY, this.posZ);
        }
        if (value && !this.schedulePos.isConfigured() && !this.world.isRemote) {
            BlockPos base = BlockPos.ORIGIN.equals(this.restrictCenter)
                    ? new BlockPos(this.posX, this.posY, this.posZ) : this.restrictCenter;
            this.schedulePos.writeFromCompass(base, base, base, this.dimension);
        }
        if (value && !this.world.isRemote) {
            com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidScheduleHome.applyCurrentTarget(this);
        }
        this.dataManager.set(HOME_MODE, value);
    }

    public SchedulePosState getSchedulePos() { return this.schedulePos; }

    public int getEntityTick() { return this.ticksExisted; }

    public boolean canBrainMovingForSchedule() {
        return !this.isSitting() && !this.isRiding() && !this.isInBed() && !this.getLeashed();
    }

    public java.util.UUID getOwnerIdSafe() {
        if (this.getOwner() != null) return this.getOwner().getUniqueID();
        return null;
    }

    public void syncSchedulePosTo(net.minecraft.entity.player.EntityPlayerMP player) {
        if (player != null && !this.world.isRemote) {
            com.github.tartaricacid.touhoulittlemaid.network.MaidSkinNetwork.CHANNEL.sendTo(
                    new com.github.tartaricacid.touhoulittlemaid.network.SchedulePosSyncPacket(this), player);
        }
    }

    public boolean isPickup() { return this.dataManager.get(PICKUP); }

    public void setPickup(boolean value) { this.dataManager.set(PICKUP, value); }

    public boolean isRideable() { return this.dataManager.get(RIDEABLE); }

    public void setRideable(boolean value) { this.dataManager.set(RIDEABLE, value); }

    public String getModelId() { return this.dataManager.get(MODEL_ID); }

    public void setModelId(String id) {
        // 空值兜底到内置目录第一个可渲染模型。v93 起上游 207 个 SIMPLE_BEDROCK
        // 模型（含 touhou_little_maid:hakurei_reimu）已经真正打包并能渲染，
        // 所以这里不再需要把任何非 geckolib 的 id 改写成 geckolib:*。
        // 旧皮肤修复：命令/NBT/网络包写入的旧写法（tlm:*、带 .png、大写等）先归一，
        // 保证 setModelId 与 readEntityFromNBT 走同一套 id 规范。
        String normalized = com.github.tartaricacid.touhoulittlemaid.skin.LegacySkinId.normalize(id);
        this.dataManager.set(MODEL_ID,
                (normalized == null)
                        ? com.github.tartaricacid.touhoulittlemaid.skin.BuiltinModelPack.defaultId()
                        : normalized);
    }

    public String getSoundPackId() {
        String id = this.dataManager.get(SOUND_PACK_ID);
        return (id == null || id.isBlank()) ? ProfileData26.DEFAULT_SOUND_PACK_ID : id;
    }

    public void setSoundPackId(String id) {
        String pack = (id == null || id.isBlank())
                ? ProfileData26.DEFAULT_SOUND_PACK_ID : id;
        // 双写：字段给 snapshot()/服务端逻辑读，dataManager 负责同步给客户端
        this.soundPackId = pack;
        this.dataManager.set(SOUND_PACK_ID, pack);
    }

    public BlockPos getRestrictCenter() { return this.restrictCenter; }

    public void setRestrictCenter(BlockPos pos) {
        this.restrictCenter = pos == null ? BlockPos.ORIGIN : pos;
    }

    public int getRestrictRadius() { return this.dataManager.get(RESTRICT_RADIUS); }

    public void setRestrictRadius(int radius) {
        this.dataManager.set(RESTRICT_RADIUS,
                com.github.tartaricacid.touhoulittlemaid.playbook.WorkRange26.clamp(radius));
    }

    /**
     * v32：夹到合法区间的有效工作半径，供家模式等统一使用。
     * 任务执行器各自用 {@code WorkRange26.effective(configured, taskDefault)}
     * 以保留「没改过时沿用各任务自带半径」的默认行为。
     */
    public int getWorkRange() {
        return com.github.tartaricacid.touhoulittlemaid.playbook.WorkRange26
                .clamp(getRestrictRadius());
    }

    // ------------------------------------------------------------------
    // v32 女仆子配置：DataParameter 同步 + 独立 NBT 键（不动 MaidData record）
    // ------------------------------------------------------------------

    /** 独立 NBT 键，避免改动 {@link MaidNbt.MaidData} 的 12 处构造点。 */
    private static final String NBT_CONFIG = "TLMConfig";

    public com.github.tartaricacid.touhoulittlemaid.playbook.MaidConfigData26 getConfigData() {
        var data = new com.github.tartaricacid.touhoulittlemaid.playbook.MaidConfigData26(
                this.dataManager.get(SOUND_FREQ),
                com.github.tartaricacid.touhoulittlemaid.playbook.MaidConfigData26.PickType
                        .of(this.dataManager.get(PICK_TYPE)),
                this.dataManager.get(OPEN_DOOR),
                this.dataManager.get(DISPLAY_AND_MOVEMENT_FLAGS));
        return data;
    }

    /** 服务端收到 {@code MaidSubConfigPacket} 后调用；同时把渲染/AI 侧真正接上。 */
    public void applyConfig(com.github.tartaricacid.touhoulittlemaid.playbook.MaidConfigData26 data) {
        this.dataManager.set(SOUND_FREQ, data.soundFreq());
        this.dataManager.set(PICK_TYPE, data.pickType().ordinal());
        this.dataManager.set(OPEN_DOOR, data.openDoor());
        this.dataManager.set(DISPLAY_AND_MOVEMENT_FLAGS, data.flags());
        applyOpenDoor(data);
    }

    /**
     * 把「开门」配置下发到寻路层。
     *
     * <p><b>v145 修复：两个开关缺一不可。</b>1.12.2 的命名极具误导性：
     * <ul>
     *   <li>{@code setEnterDoors(true)} → {@code nodeProcessor.setCanEnterDoors}，
     *       只表示「门洞不是墙」；</li>
     *   <li>{@code setBreakDoors(true)} → {@code nodeProcessor.setCanOpenDoors}，
     *       才是「允许穿过<b>关闭</b>的门板」的真开关（原版僵尸/村民用它）。</li>
     * </ul>
     * v144 及之前只调了前者。于是 A* 从一开始就把关闭的门判成
     * {@code BLOCKED}，路径永远不经过门格，{@code MaidDoors} 的开门逻辑
     * （以及 {@code openedCount} 自检）从来没有执行机会 —— 真机表现就是
     * 「门开着配置，女仆还是绕着房子走 / 贴墙发呆」。
     *
     * <p>栅栏门使用独立配置位，在 setEnterDoors 之后覆盖，避免木门开关
     * 连带改变栅栏门行为。配置通过网络包与 NBT 同步并持久化。
     */
    private void applyOpenDoor(com.github.tartaricacid.touhoulittlemaid.playbook.MaidConfigData26 settings) {
        if (this.getNavigator() instanceof net.minecraft.pathfinding.PathNavigateGround ground) {
            // build169 修：canEnterDoors 必须恒 true。1.12.2 的 getPathNodeType 里
            // DOOR_OPEN 在 !canEnterDoors 时被判 BLOCKED —— 若把"开门"配置下发到
            // setEnterDoors(false)，连本来就敞开的门/门洞都变成不可通行，女仆在
            // 开着的门口徘徊。上游 MaidPathNavigation 恒 setCanPassDoors(true)，
            // 配置只控制能否开/穿过"关闭的门板"（setBreakDoors → canOpenDoors）。
            ground.setEnterDoors(true);
            ground.setBreakDoors(settings.openDoor());
            if (ground instanceof com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidPathNavigate maidNav) {
                maidNav.setOpenFenceGate(settings.enabled(
                        com.github.tartaricacid.touhoulittlemaid.playbook.MaidConfigData26.Flag.FENCE_GATE));
            }
        }
    }

    /**
     * 开门配置是否已经应用到导航器。
     *
     * <p>不能放在 {@code entityInit()} 里：{@code EntityCreature} 是先调
     * {@code super(world)}（触发 entityInit）再创建 navigator 的，
     * 那时 {@code getNavigator()} 还是 null，设置会静默失效 —— 结果就是
     * 「配置里明明开着门，女仆的寻路却把门当成实心方块」，永远走不到门边，
     * 也就永远不会去开门（真机 case open_door 的 doorsOpened=0）。
     */
    private boolean doorConfigApplied;

    private void ensureDoorConfigApplied() {
        if (this.doorConfigApplied) return;
        this.doorConfigApplied = true;
        applyOpenDoor(this.getConfigData());
    }

    public boolean isWorking() { return this.dataManager.get(WORKING); }

    public void setWorking(boolean working) { this.dataManager.set(WORKING, working); }

    public int getHunger() { return this.dataManager.get(HUNGER); }

    public void setHunger(int value) {
        this.dataManager.set(HUNGER, net.minecraft.util.math.MathHelper.clamp(value, 0, MAX_HUNGER));
    }

    /** 是否处于「饿」的状态（低于 8 点会主动翻背包找吃的）。 */
    public boolean isHungry() { return getHunger() < 8; }

    /** 恐慌剩余 tick；>0 时 Brain 会优先逃跑。 */
    public int panicTicks() { return this.panicTicks; }

    public void triggerPanic(int ticks) { this.panicTicks = Math.max(this.panicTicks, ticks); }

    /** 提前收尾恐慌：只把剩余计时压到上限，不会延长（威胁消失时用）。 */
    public void triggerPanicStopTo(int maxTicks) {
        if (this.panicTicks > maxTicks) this.panicTicks = maxTicks;
    }

    /** 清除恐慌（自检/调试用；正常游戏由计时器自然结束）。 */
    public void clearPanic() {
        this.panicTicks = 0;
        this.setPanicking(false);
        if (this.brain() != null) this.brain().resetPanicHold();
        // 活动会由下一次 MaidBrainEngine.tick 依据日程自动回退，无需在这里硬改
    }

    /**
     * 从女仆背包里找一个食物吃掉。
     *
     * <p>26.1 的 {@code MaidStealEdibleBlockTask} 是「偷吃附近方块食物」；
     * 1.12.2 没有可偷吃的方块食物语义，改成消耗自己背包里的食物 ——
     * 玩家把面包放进背包，女仆饿了会自己吃，这个闭环更直观。
     *
     * @return 真的吃掉了一个
     */
    /**
     * 对齐 26.1 {@code DefaultMaidHealSelfMeal.isHealMeal} / {@code DefaultMaidWorkMeal} /
     * {@code DefaultMaidHomeMeal} 的默认黑名单：腐肉、蜘蛛眼、毒马铃薯、河豚不作为女仆正餐。
     */
    public static boolean isMaidMeal(net.minecraft.item.ItemStack stack) {
        if (stack == null || stack.isEmpty()
                || !(stack.getItem() instanceof net.minecraft.item.ItemFood)) return false;
        net.minecraft.item.Item item = stack.getItem();
        if (item == Items.ROTTEN_FLESH || item == Items.SPIDER_EYE
                || item == Items.POISONOUS_POTATO) return false;
        return !(item == Items.FISH && stack.getMetadata() == 3);
    }

    /** 工作餐 / 在家餐额外排除紫颂果（对齐上游 MaidWorkMealsBlockList / MaidHomeMealsBlockList）。 */
    public static boolean isMaidWorkMeal(net.minecraft.item.ItemStack stack) {
        return isMaidMeal(stack) && stack.getItem() != Items.CHORUS_FRUIT;
    }

    /** 任务是否允许自动进食（对齐 26.1 IMaidTask.enableEating；默认 true）。 */
    public boolean taskEnableEating() {
        MaidTaskExecutor task = this.taskExecutor();
        return task == null || task.enableEating(this);
    }

    public boolean eatFromBackpack() {
        if (this.world == null || this.world.isRemote) return false;
        // 统一节流：HealGoal / 后台 tick / 玩家喂食等多个入口共用，避免一 tick 吃多份
        if (this.ticksExisted - this.lastMealTick < MEAL_COOLDOWN) return false;
        // build239：对齐上游 MaidWorkMealTask.canAdd 门控 —— 工作餐好感冷却中
        // 直接不吃。旧代码先 shrink 食物再 applyJoy，冷却中 applyJoy 返回 false，
        // 食物白耗却不涨好感/经验。与 HomeMealGoal 的 canApplyJoy 判定一致。
        if (!this.canApplyJoy("WorkMeal")) return false;
        for (int i = 0; i < this.maidInventory.getSizeInventory(); i++) {
            net.minecraft.item.ItemStack stack = this.maidInventory.getStackInSlot(i);
            if (stack.isEmpty() || !isMaidWorkMeal(stack)) continue;
            stack.shrink(1);
            // v120：shrink 后必须回写 + markDirty，否则客户端背包仍显示那一格有食物
            this.maidInventory.setInventorySlotContents(i, stack.isEmpty()
                    ? net.minecraft.item.ItemStack.EMPTY : stack);
            this.lastMealTick = this.ticksExisted;
            setHunger(getHunger() + 6);
            heal(1.0F);
            this.applyJoy("WorkMeal");
            playSound(net.minecraft.init.SoundEvents.ENTITY_GENERIC_EAT, 0.6F, 1.0F);
            return true;
        }
        return false;
    }

    /**
     * 生物学 tick：饥饿消耗、吃饱回血、自动进食。
     *
     * <p>build239：完全对齐上游 26.1 —— 上游的 hunger 是死数据、女仆永不因饥饿
     * 掉血，故移除 v75 自建的「饥饿归零 → STARVE 掉血」惩罚闭环。饥饿值仅作为
     * 「需要进食」的驱动（由 tickAutoMeal 吃背包食物补足），不再造成任何伤害。
     *
     * <p>参数按「每 20 秒一次判定」标定：
     * <ul>
     *   <li>工作时 50% 掉 1 点 → 约 10 分钟吃完 20 点；空闲 20% → 约 33 分钟。</li>
     *   <li>饥饿 ≥ 16 且未满血时 30% 回 1 血。</li>
     *   <li>饥饿 &lt; 8 时由 tickAutoMeal 尝试吃背包食物（见下方独立高频 tick）。</li>
     * </ul>
     */
    /**
     * 躺在床上时缓慢回血：每 3 秒 1 点，直到满血。
     *
     * <p>26.1 的 {@code MaidBedTask} 本身不回血，它只是让女仆睡下；回血来自
     * 「睡觉跳过夜晚」这一原版机制。1.12.2 没有这套机制，所以显式给一个
     * 温和的恢复速度 —— 比站着自然回血（饱食 ≥16 每 4 秒 1 点）略快，
     * 又不至于让床变成治疗仪。
     */
    private void tickSleepHeal() {
        if (!isInBed()) {
            this.sleepHealTimer = 0;
            return;
        }
        if (++this.sleepHealTimer < 60) return;
        this.sleepHealTimer = 0;
        com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.triggerForOwner(
                this, com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.MAID_SLEEP);
        if (this.getHealth() < this.getMaxHealth()) {
            this.heal(1.0F);
        }
    }

    /** 睡眠回血计时（tick）。 */
    private int sleepHealTimer;

    private void tickBiology() {
        if (this.world.isRemote) return;
        if (++this.biologyTimer < BIOLOGY_INTERVAL) return;
        this.biologyTimer = 0;

        int hunger = getHunger();
        boolean working = isWorking() || getAttackTarget() != null;

        if (hunger > 0 && this.world.rand.nextInt(10) < (working ? 5 : 2)) {
            setHunger(hunger - 1);
            hunger--;
        }

        // build239：对齐上游 26.1 —— 饥饿归零不再掉血。上游 hunger 是死数据、
        // 女仆永不因饥饿 STARVE；v75 自建的扣血惩罚已移除。饥饿值仅驱动
        // tickAutoMeal 吃背包食物，家中/随身有食物即可自然补足。
        if (hunger >= 16 && this.getHealth() < this.getMaxHealth()
                && this.world.rand.nextInt(10) < 3) {
            this.heal(1.0F);
        }
        // v120：进食移出 tickBiology，改由独立的 tickAutoMeal 高频驱动。
        // 旧逻辑每 400 tick 且要 hunger<8 才吃，饥饿下降极慢，背包食物几乎永不触发。
    }

    /**
     * 后台自动进食 —— 对齐上游 {@code MaidHealSelfTask} / {@code MaidWorkMealTask}。
     *
     * <p><b>关键：独立于 Goal 仲裁运行。</b>上游的自愈进食是并行 Brain task，不因
     * 「跟随主人」等更高优先级行为正在跑而被抢占。1.12.2 的 Goal 是互斥的，
     * 若把「吃」留在 {@code HealGoal.start()} 里，主人一走远（Follow 抢占）受伤女仆
     * 就永远吃不到背包食物 —— 这正是「食物放背包却不回血」的根因。故把实际的
     * 消耗与回血收归此后台 tick，HealGoal 退化为「站立进食」的表现层。
     *
     * <p>优先级：缺血优先（HEAL_MEAL，回血）→ 其次饥饿（WORK_MEAL，补饥饿+好感）。
     * 统一由 {@link #lastMealTick} 节流，多个入口也不会一 tick 吃多份。
     */
    private void tickAutoMeal() {
        if (this.world.isRemote) return;
        if (this.ticksExisted % MEAL_CHECK_INTERVAL != 0) return;
        // build236 真机修复：对齐上游 MaidWorkMealTask/MaidHealSelfTask 的
        // checkExtraStartConditions —— 上游只排除 isSleeping()（=我们的 isInBed），
        // 不排除坐着/骑乘。旧代码把 isSitting()||isRiding() 也跳过，导致坐下（如下棋、
        // 玩家下令休息）的女仆永远吃不到背包食物 → 饥饿归零 → STARVE 掉血，
        // 正是真机反馈「背包有食物还总饥饿掉血，上游不会这样」的根因。
        // 坐着/骑乘时进食在 1.12.2 无副作用（仅 consume stack + hunger/heal + 表情），
        // 故只保留睡觉跳过（睡觉由 tickSleepHeal 单独处理回血）。
        if (this.isInBed()) return;
        // 对齐 26.1 MaidHealSelfTask / MaidWorkMealTask：任务可 disable enableEating
        if (!this.taskEnableEating()) return;
        if (this.ticksExisted - this.lastMealTick < MEAL_COOLDOWN) return;

        // 1) 缺血 ≥ 2 → 治疗餐（上游 MAX_CHECK_MISSING_HEATH = 2）
        if (this.getMaxHealth() - this.getHealth() >= 2.0F && this.hasHealFood()) {
            this.eatHealFood();
            return;
        }
        // 2) 饥饿 → 工作餐（上游 WORK_MEAL：工作中吃背包食物）
        if (this.isHungry() && !this.maidInventory.isEmpty()) {
            this.eatFromBackpack();
        }
    }

    public int getFavorability() { return this.dataManager.get(FAVORABILITY); }

    /** 26.1 {@code getExperience()}；名字加 Maid 前缀避免与 1.12.2 父类潜在同名方法冲突。 */
    public int getMaidExperience() { return this.dataManager.get(EXPERIENCE); }

    public void setMaidExperience(int value) {
        this.dataManager.set(EXPERIENCE, Math.max(0, Math.min(Integer.MAX_VALUE - 1, value)));
    }

    public void addMaidExperience(int delta) {
        if (delta != 0) setMaidExperience(getMaidExperience() + delta);
    }

    /**
     * <b>娱乐方块的好感度结算</b>——对齐 26.1 {@code FavorabilityManager#apply(String)}。
     *
     * <p>坐垫实体每 20 tick 调一次。冷却按<b>真实毫秒</b>记在女仆身上（不是坐垫上），
     * 否则玩家「右键坐下 → 站起来 → 再坐下」就能无限刷好感度：
     * 坐垫每次重建都是新实体，只有挂在乘客身上跨实例才有效。
     *
     * @param typeName 上游的 type 名字（{@code BookShelf} / {@code Computer} / ...）
     * @return 本次真的加了好感度则返回 {@code true}
     */
    public boolean applyJoy(String typeName) {
        JoyType type = JoyType.byName(typeName);
        if (type == null) {
            return false;
        }
        long now = System.currentTimeMillis();
        Long last = this.joyCooldowns.get(type.typeName());
        if (last != null && now - last < type.cooldownMillis()) {
            return false;
        }
        if (this.getFavorability() >= MAX_FAVORABILITY) {
            return false;
        }
        this.joyCooldowns.put(type.typeName(), now);
        this.addFavorability(type.point());
        this.addMaidExperience(1);
        return true;
    }

    /** 好感度增加（对齐 26.1 FavorabilityManager#add）：仅跨级时触发成就与等级事件。 */
    public void addFavorability(int point) {
        int before = this.getFavorability();
        int after = Math.max(0, Math.min(MAX_FAVORABILITY, before + point));
        int levelBefore = FavorabilityTiers26.tierFor(before).level();
        this.setFavorability(after);
        int levelAfter = FavorabilityTiers26.tierFor(after).level();
        if (levelBefore < levelAfter) {
            if (this.world != null && !this.world.isRemote) {
                com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.triggerForOwner(
                        this, com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.FAVORABILITY_INCREASED);
                if (levelAfter >= FavorabilityTiers26.TIERS.get(FavorabilityTiers26.TIERS.size() - 1).level()) {
                    com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.triggerForOwner(
                            this, com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.FAVORABILITY_INCREASED_MAX);
                }
            }
            this.onFavorabilityLevelChange(levelBefore, levelAfter);
        }
    }

    /** 好感度扣减（对齐 26.1 FavorabilityManager#reduceWithoutLevel）：允许降级并触发等级事件。 */
    public void reduceFavorability(int point) {
        int before = this.getFavorability();
        int after = Math.max(0, Math.min(MAX_FAVORABILITY, before - point));
        int levelBefore = FavorabilityTiers26.tierFor(before).level();
        this.setFavorability(after);
        int levelAfter = FavorabilityTiers26.tierFor(after).level();
        if (levelBefore > levelAfter) {
            this.onFavorabilityLevelChange(levelBefore, levelAfter);
        }
    }

    /** 好感度等级变化：回收超出解锁行的饰品，并通知饰品回调（对齐 26.1 MaidDropBaubleEvent）。 */
    public void onFavorabilityLevelChange(int oldLevel, int newLevel) {
        if (this.world == null || this.world.isRemote) return;
        if (newLevel < 3) {
            int start = newLevel <= 1 ? 10 : 20;
            for (int i = start; i < this.baubleInv.getSizeInventory(); i++) {
                ItemStack stack = this.baubleInv.getStackInSlot(i);
                if (!stack.isEmpty()) {
                    this.baubleInv.setInventorySlotContents(i, ItemStack.EMPTY);
                    this.entityDropItem(stack, 0.0F);
                }
            }
        }
        BaubleManager.onFavorabilityLevelChange(this, oldLevel, newLevel);
    }

    /**
     * 某类好感度事件当前是否可加（冷却已过且未满级）。
     *
     * <p>对齐 26.1 {@code FavorabilityManager#canAdd(String)}：
     * {@code MaidHomeMealTask.checkExtraStartConditions} 用它避免「冷却中仍走过去
     * 白吃一份食物」。本地 {@link #applyJoy(String)} 把冷却记在私有表里，这里只做纯读判定，
     * 不写任何状态 —— 符合 Goal 的 canUse 必须纯读的约定。
     */
    /** 自检 / 场景复位用：清空好感度事件冷却，避免跨用例串味（不影响正常游玩）。 */
    public void resetJoyCooldowns() { this.joyCooldowns.clear(); }

    public boolean canApplyJoy(String typeName) {
        if (this.getFavorability() >= MAX_FAVORABILITY) return false;
        JoyType type = JoyType.byName(typeName);
        if (type == null) return false;
        Long last = this.joyCooldowns.get(type.typeName());
        return last == null || System.currentTimeMillis() - last >= type.cooldownMillis();
    }

    /**
     * 好感度变化同时按 26.1 的四级曲线更新最大生命值。
     *
     * <p><b>v75 真机修复</b>：旧实现只在「上限降低」时压血量，上限升高时完全不管，
     * 于是女仆一涨好感度就变成「20/30」「20/80」，GUI 血条瞬间缩到 0.67 / 0.25，
     * 玩家看到的就是「血量太少、绝对没有 20」。现在上限升高时把新增的上限
     * 等量补到当前血量（保持原本的满血程度），上限降低时仍按上游语义 clamp。
     */
    public void setFavorability(int value) {
        int clamped = Math.max(0, value);
        this.dataManager.set(FAVORABILITY, clamped);
        double oldMax = this.getEntityAttribute(SharedMonsterAttributes.MAX_HEALTH).getBaseValue();
        double health = FavorabilityTiers26.healthFor(clamped)
                + (this.struckByLightning ? 20.0D : 0.0D);
        this.getEntityAttribute(SharedMonsterAttributes.MAX_HEALTH).setBaseValue(health);
        if (health > oldMax && this.getHealth() > 0.0F) {
            // 上限提高：按提高量补血，别让血条看起来「掉血」
            this.setHealth((float) Math.min(health, this.getHealth() + (health - oldMax)));
        } else if (this.getHealth() > (float) health) {
            // 上限降低：沿用上游 FavorabilityManager 的 clamp 语义
            this.setHealth((float) health);
        }
        if (health >= 100.0D && !this.world.isRemote) {
            com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.triggerForOwner(
                    this, com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.MAID_100_HEALTHY);
        }
    }

    /**
     * 死亡扣好感——对齐 26.1 {@code FavorabilityManager#reduce(int)}（build245）。
     *
     * <p>上游 {@code Type.DEATH} 是 {@code isReduce=true, point=-2, cooldown=12000}，
     * 走 {@code reduce()}：下限钳制在<b>当前等级起点</b>，即死亡只扣本级好感、
     * <b>不掉级</b>。旧实现 {@code Math.max(0, favorability-2)} 是直接从大佬版抄来的，
     * 会让 192→190、64→62 这类跨级掉落，血量/攻击/横扫档位跟着降且复活后仍保留。
     *
     * <p>冷却沿用 {@link #joyCooldowns}（上游同一 counter 表），12000 tick × 50 = 600000 ms。
     */
    public void reduceFavorabilityOnDeath() {
        var death = com.github.tartaricacid.touhoulittlemaid.playbook.FavorabilityTiers26.TYPES.stream()
                .filter(t -> "Death".equals(t.name()))
                .findFirst().orElse(null);
        int penalty = death == null ? 2 : Math.abs(death.point());
        long cooldownMs = death == null ? 600_000L : (long) death.cooldown() * 50L;
        long now = System.currentTimeMillis();
        Long last = this.joyCooldowns.get("Death");
        if (last != null && now - last < cooldownMs) return;
        this.joyCooldowns.put("Death", now);
        int floor = com.github.tartaricacid.touhoulittlemaid.playbook.FavorabilityTiers26
                .tierFor(this.getFavorability()).points();
        // Mth.clamp(favorability - penalty, pointByLevel, MAX_FAVORABILITY)
        this.setFavorability(Math.max(floor, this.getFavorability() - penalty));
    }

    /** 生成一只已驯服、归属于指定玩家的女仆（供生成蛋调用）。 */
    public static EntityMaid createTamed(World world, EntityPlayer owner) {
        var maid = new EntityMaid(world);
        if (owner != null) {
            maid.setOwnerId(owner.getUniqueID());
            maid.setTamed(true);
        }
        // 岗位中心默认为出生点：不然开「家模式」时会往 (0,0,0) 跑
        maid.setRestrictCenter(new BlockPos(maid.posX, maid.posY, maid.posZ));
        return maid;
    }

    public MaidInventory getMaidInventory() { return this.maidInventory; }

    /** v78 饰品栏：容器加槽、BaubleManager 分发、NBT 持久化都从这里取。 */
    public MaidBaubleInventory getMaidBauble() { return this.baubleInv; }

    public com.github.tartaricacid.touhoulittlemaid.inventory.MaidEquipmentInventory getMaidEquipment() {
        return this.equipmentInv;
    }

    // ------------------------------------------------------------------
    // 装备槽：把 EntityLivingBase 的六格装备重定向到 equipmentInv
    // ------------------------------------------------------------------

    /**
     * 1.12.2 的渲染层、{@code getHeldItem}、护甲减伤都经由这个方法取物品。覆写它以后：
     * <ul>
     *   <li>主手放了剑 → {@code RenderLivingBase} 自动把它画在手上；</li>
     *   <li>护甲槽放了头盔 → 自动套在模型头上；</li>
     *   <li>{@code AttackTaskExecutor} 里的 {@code getHeldItemMainhand()} 拿到的
     *       就是界面上那一格，武器附魔/伤害加成随物品走。</li>
     * </ul>
     *
     * <p><b>死亡掉落不在这条链上</b>（早期注释写「{@code dropEquipment} 遍历六个槽，
     * 装备自然掉出来」，是错的）：{@code EntityLivingBase.dropEquipment} 只遍历它自己的
     * {@code inventoryEquipment / inventoryArmor} 私有数组，而这套装备存在
     * {@link #equipmentInv} 里，那两个数组恒为空。所以女仆死亡时装备<b>不会</b>
     * 掉到地上，而是随 {@code ItemFilm} 的完整 NBT 一起进胶片，复活后原样回来 ——
     * 这也是「装备不会复制」的原因。若哪天真要让装备掉出来，得自己遍历
     * {@code equipmentInv}，并同步从胶片语义里排除，否则会变成两处都有。
     */
    @Override
    public ItemStack getItemStackFromSlot(net.minecraft.inventory.EntityEquipmentSlot slot) {
        int index = com.github.tartaricacid.touhoulittlemaid.inventory.MaidEquipmentInventory
                .indexOf(slot);
        return index < 0 ? ItemStack.EMPTY : this.equipmentInv.getStackInSlot(index);
    }

    @Override
    public void setItemStackToSlot(net.minecraft.inventory.EntityEquipmentSlot slot, ItemStack stack) {
        int index = com.github.tartaricacid.touhoulittlemaid.inventory.MaidEquipmentInventory
                .indexOf(slot);
        if (index < 0) return;
        this.equipmentInv.setInventorySlotContents(index,
                stack == null ? ItemStack.EMPTY : stack);
    }

    /**
     * 护甲值必须自己算：原版实现遍历的是 {@code inventoryArmor} 数组，
     * 而我们的护甲在 {@code equipmentInv} 里，数组恒为空 ——
     * 不覆写的话穿了钻石甲也按 0 减伤。
     */
    @Override
    public int getTotalArmorValue() {
        int total = 0;
        for (int i = com.github.tartaricacid.touhoulittlemaid.inventory.MaidEquipmentInventory.SLOT_HEAD;
             i <= com.github.tartaricacid.touhoulittlemaid.inventory.MaidEquipmentInventory.SLOT_FEET; i++) {
            ItemStack stack = this.equipmentInv.getStackInSlot(i);
            if (!stack.isEmpty() && stack.getItem() instanceof net.minecraft.item.ItemArmor armor) {
                total += armor.damageReduceAmount;
            }
        }
        return total;
    }

    /**
     * 护甲耐久损耗 —— 1.12.2 的默认实现遍历 {@code EntityLivingBase#inventoryArmor}
     * 那四个私有槽，而女仆的护甲在 {@code equipmentInv} 里，那个数组恒为空，
     * 于是「穿了钻石甲挨打」永远不掉耐久。这里按同样的公式自己扣：
     * 每 4 点伤害磨损 1 点耐久，至少 1 点。
     */
    @Override
    protected void damageArmor(float damage) {
        if (damage <= 0.0F) return;
        int amount = Math.max(1, (int) (damage / 4.0F));
        boolean changed = false;
        for (int i = com.github.tartaricacid.touhoulittlemaid.inventory.MaidEquipmentInventory.SLOT_HEAD;
             i <= com.github.tartaricacid.touhoulittlemaid.inventory.MaidEquipmentInventory.SLOT_FEET; i++) {
            ItemStack stack = this.equipmentInv.getStackInSlot(i);
            if (stack.isEmpty() || !(stack.getItem() instanceof net.minecraft.item.ItemArmor)) continue;
            stack.damageItem(amount, this);
            changed = true;
        }
        if (changed) this.equipmentInv.markDirty();
    }

    /**
     * <b>从背包取一件物品装备到主手</b> —— 对齐 26.1
     * {@code TaskEquipUtil#tryEquipFromBackpack}。
     *
     * <p>为什么需要它：上游的灭火、插火把、钓鱼、射箭任务都以
     * 「主手拿着对应工具」为前提（{@code getMainHandItem().getItem() == ...}）。
     * 女仆在 26.1 有完整的 {@code setItemSlot} 体系，1.12.2 的
     * {@code EntityLivingBase#setHeldItem} 同样可用，缺的只是「从背包取」这一步。
     *
     * <p>原主手物品会塞回背包，所以切任务不会吞掉玩家给她的东西。
     *
     * @param filter 物品筛选条件
     * @return 主手现在是否拿着符合条件的物品
     */
    public boolean equipFromBackpack(java.util.function.Predicate<ItemStack> filter) {
        ItemStack main = this.getHeldItemMainhand();
        if (!main.isEmpty() && filter.test(main)) return true;
        // 先确认背包里真有匹配物，再收起主手。旧实现先 absorb+清空主手才找目标，
        // 没有匹配物时会把玩家给她的武器/工具直接收进背包，表现为「切任务后手里空了」。
        int slot = -1;
        for (int i = 0; i < this.maidInventory.getSizeInventory(); i++) {
            ItemStack stack = this.maidInventory.getStackInSlot(i);
            if (!stack.isEmpty() && filter.test(stack)) {
                slot = i;
                break;
            }
        }
        if (slot < 0) return false;
        if (!main.isEmpty()) {
            // 主手拿着不相关的物品：先收起，别直接丢。
            // build169 修物品复制：absorb(main) 只返回"没装下的剩余数量"且不改 main，
            // 旧版在部分装下时 entityDropItem(main) 丢的是整叠 —— 已入包的那部分凭空复制。
            // 正确做法是只丢剩余量的一份副本。
            int notAbsorbed = this.maidInventory.absorb(main);
            if (notAbsorbed > 0) {
                ItemStack rest = main.copy();
                rest.setCount(notAbsorbed);
                this.entityDropItem(rest, 0.0F);
            }
            this.setHeldItem(EnumHand.MAIN_HAND, ItemStack.EMPTY);
        }
        ItemStack stack = this.maidInventory.getStackInSlot(slot);
        if (stack.isEmpty() || !filter.test(stack)) return false;
        ItemStack taken = stack.splitStack(1);
        this.maidInventory.setInventorySlotContents(slot, stack.isEmpty() ? ItemStack.EMPTY : stack);
        this.setHeldItem(EnumHand.MAIN_HAND, taken);
        return true;
    }

    /** 消耗主手 1 个物品（火把、雪球这类非耐久物）。 */
    public void consumeMainHand() {
        ItemStack main = this.getHeldItemMainhand();
        if (main.isEmpty()) return;
        main.shrink(1);
        if (main.isEmpty()) this.setHeldItem(EnumHand.MAIN_HAND, ItemStack.EMPTY);
    }

    /** 主手物品损耗 1 点耐久（灭火器这类）。 */
    public void damageMainHand(int amount) {
        ItemStack main = this.getHeldItemMainhand();
        if (main.isEmpty() || !main.isItemStackDamageable()) return;
        main.damageItem(amount, this);
        if (main.isEmpty()) this.setHeldItem(EnumHand.MAIN_HAND, ItemStack.EMPTY);
    }

    /**
     * 当前任务的执行器，按任务 id 惰性创建并缓存。
     *
     * <p>每只女仆<b>各持一份</b>：执行器内部有目标引用与攻击冷却，
     * 共享单例会让多只女仆互相干扰。
     */
    public MaidTaskExecutor taskExecutor() {
        String id = getTaskId();
        if (!MaidTaskExecutors.has(id)) return null;
        return this.executors.computeIfAbsent(id, MaidTaskExecutors::create);
    }

    /** 切任务时把旧执行器的目标/冷却清掉。 */
    public void resetTaskExecutors() {
        MaidTargets.release(this);
        // 先取消正在进行的远程蓄力，否则从 ranged 切走时 activeHand 残留在拉弓姿态。
        com.github.tartaricacid.touhoulittlemaid.entity.task.AttackTaskExecutor.cancelDraw(this);
        if (brainAi != null) brainAi.scheduler().resetWorkRetry();
        for (MaidTaskExecutor executor : this.executors.values()) executor.reset();
        // build182：CombatGoal.stop 现在会保留「仍然有效」的攻击目标（防跟随抖动），
        // 所以切任务必须在这里显式清掉，否则从 attack 切到 farm 的女仆会一直背着
        // 旧目标，FollowGoal.busyFighting 也会误判「在战斗」而拒绝跟随。
        this.setAttackTarget(null);
    }

    /**
     * 未驯服女仆死亡时把背包里的东西掉出来。
     *
     * <p><b>已驯服的女仆必须跳过这一步</b>：{@link #onDeath} 先调
     * {@code ItemFilm.maidToFilm(this)}（内部是完整的 {@code writeToNBT}，
     * 背包整个写进胶片），<b>之后</b>才 {@code super.onDeath(cause)} ——
     * 而 {@code EntityLivingBase.onDeath} 会走 {@code dropLoot → dropFewItems}。
     * 两处都执行 = 背包既在胶片里、又掉在地上，用胶片复活后物品还在，
     * 等于一只女仆可以无限刷出她背包里的东西。
     *
     * <p>为什么是「按驯服状态分」而不是「干脆不掉」：未驯服女仆不会掉胶片
     * （{@link #onDeath} 里有 {@code isTamed()} 判定），她身上的东西没有任何
     * 其它去处，掉了才不会凭空消失。
     *
     * <p>装备（{@code equipmentInv}）与饰品（{@code baubleInv}）不受影响：
     * 原版 {@code dropEquipment} 只遍历 {@code EntityLivingBase} 自带的
     * {@code inventoryEquipment / inventoryArmor} 数组，而女仆的装备在自定义
     * 库存里，只能靠胶片带走 —— 这里不需要额外排除。
     */
    @Override
    protected void dropFewItems(boolean wasRecentlyHit, int lootingModifier) {
        if (this.isTamed()) {
            return;
        }
        for (int i = 0; i < this.maidInventory.getSizeInventory(); i++) {
            ItemStack stack = this.maidInventory.getStackInSlot(i);
            if (!stack.isEmpty()) this.entityDropItem(stack, 0.0F);
        }
        this.maidInventory.clear();
    }

    /** 对齐 26.1 的骑乘/主人判定，供后续任务行为复用。 */
    public boolean isOwnedBy(Entity entity) {
        return entity instanceof EntityLivingBase living
                && this.getOwnerId() != null
                && this.getOwnerId().equals(living.getUniqueID());
    }

    // ------------------------------------------------------------------
    // 语音（对齐 26.1 MaidSoundManager）
    // ------------------------------------------------------------------

    /**
     * 播放一条女仆语音。
     *
     * <p>客户端直接本地播（听到的就是自己选的语音包）；服务端只把
     * 「实体 id + 事件键」发给 16 格内的玩家，由他们各自按自己的语音包解析。
     * 这和上游 {@code MaidSoundManager.playSound} 的分工完全一致 ——
     * 服务端从来不知道 ogg 路径。
     */
    public void playMaidSound(String key) {
        if (key == null || this.world == null) {
            return;
        }
        // v78 静音护符：装备后一条语音都不发（对齐 26.1 MuteBauble 的事件拦截）
        if (BaubleManager.isMuted(this)) {
            return;
        }
        if (this.world.isRemote) {
            TouhouLittleMaid.PROXY.playMaidSound(this, key);
        } else {
            com.github.tartaricacid.touhoulittlemaid.network.MaidSkinNetwork.sendToNearby(
                    new com.github.tartaricacid.touhoulittlemaid.network.MaidSoundPacket(
                            this.getEntityId(), key),
                    this, 16.0D);
        }
    }

    /** 按当前任务挑一条环境音事件；语音包没有对应前缀时会自动静音。 */
    private String ambientSoundKey() {
        String task = getTaskId();
        if (task == null) {
            return com.github.tartaricacid.touhoulittlemaid.sound.MaidSounds.MODE_IDLE;
        }
        return switch (task) {
            case "farm", "cocoa", "grass", "melon", "snow", "sugar_cane" ->
                    com.github.tartaricacid.touhoulittlemaid.sound.MaidSounds.MODE_FARM;
            case "feed" -> com.github.tartaricacid.touhoulittlemaid.sound.MaidSounds.MODE_FEED;
            case "torch" -> com.github.tartaricacid.touhoulittlemaid.sound.MaidSounds.MODE_TORCH;
            case "attack" -> com.github.tartaricacid.touhoulittlemaid.sound.MaidSounds.MODE_ATTACK;
            // build220：补齐 trident_attack——它已注册为远程组任务，缺此项会落 default
            // 播待机音。对齐大佬版 EntityMaid.ambientSoundKey 的 case "trident_attack"。
            case "ranged_attack", "crossbow_attack", "danmaku_attack", "trident_attack" ->
                    com.github.tartaricacid.touhoulittlemaid.sound.MaidSounds.MODE_RANGE_ATTACK;
            default -> com.github.tartaricacid.touhoulittlemaid.sound.MaidSounds.MODE_IDLE;
        };
    }

    /** 环境音冷却（tick）。上游由任务的 getAmbientSound 频率控制，这里用计时器等价。 */
    private int maidSoundCooldown = 300;

    @Override
    public void onLivingUpdate() {
        // 1.12.2 的 EntityTameable 继承链没有像 EntityMob 那样推进挥臂。
        // 服务端计时决定何时允许下一击，客户端的 swingProgress 驱动第三方骨架。
        updateArmSwingProgress();
        super.onLivingUpdate();
        if (this.world == null) return;
        if (this.world.isRemote) {
            // v146：姿态权重只在客户端推进（纯视觉，不同步）
            tickAnimWeights();
            tickAmbientSound();
            return;
        }
        com.github.tartaricacid.touhoulittlemaid.world.backups.MaidBackupsManager.tick(
                this.world.getMinecraftServer(), this);
        ensureDoorConfigApplied();
        // 旧存档家模式已开但岗位中心仍是 ORIGIN：补一次中心，避免家模式失效。
        if (this.isHomeModeEnable() && BlockPos.ORIGIN.equals(this.restrictCenter)) {
            this.restrictCenter = new BlockPos(this.posX, this.posY, this.posZ);
        }

        // v78 饰品：每 tick 分发（物品磁铁 / 无线 IO 自动搬运，各自内部节流）
        BaubleManager.onTick(this);

        // build214：推进手持 Wizardry 法杖的法术槽冷却（Mod 缺席时零开销）
        com.github.tartaricacid.touhoulittlemaid.compat.WizardryCompat.tickHeldWand(this);

        // 服务端：饥饿 / 回血 / 自动进食；同时推进恐慌计时
        if (this.panicTicks > 0) this.panicTicks--;

        // 睡觉状态必须与「真的坐在 Sleep 坐垫上」双向一致（backport.5 修复）：
        // - 床被拆、被抱起、活动切到 WORK → 坐垫消失/下车，要清掉 SLEEPING；
        // - 读档或坐垫已在座但 SLEEPING 未置位 → 要补上 SLEEPING，否则女仆
        //   坐在床上却一直保持站立动画，永不进入睡姿。
        boolean ridingBed = com.github.tartaricacid.touhoulittlemaid.entity.MaidSleeping.isInBed(this);
        if (isInBed() != ridingBed) {
            setInBed(ridingBed);
        }
        tickSleepHeal();
        tickBiology();
        tickAutoMeal();
        // 表情气泡：对齐 26.1 ChatBubbleManager.tick → RandomEmoji.tick。
        // 服务端写 dataManager，客户端自动收到并在女仆头顶渲染。
        com.github.tartaricacid.touhoulittlemaid.emote.MaidEmote.tick(this,
                com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid.ENABLE_EMOTE,
                com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid.EMOJI_CHECK_RATE,
                com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid.EMOJI_SYMBOL_WEIGHT);
    }

    private void tickAmbientSound() {
        if (--this.maidSoundCooldown > 0) {
            return;
        }
        // v32：频率 0% 直接静音；其余按倍数拉长/缩短 20~50 秒的基础间隔
        double multiplier = getConfigData().ambientIntervalMultiplier();
        if (multiplier < 0) {
            this.maidSoundCooldown = 400 + this.getRNG().nextInt(600);
            return;
        }
        int base = 400 + this.getRNG().nextInt(600);
        this.maidSoundCooldown = Math.max(20, (int) (base * multiplier));
        playMaidSound(ambientSoundKey());
    }

    /** 是否正在主动横渡水域（服务端计算、客户端渲染共用）。 */
    public boolean isWaterSwimming() { return this.dataManager.get(WATER_SWIMMING); }

    /** 服务端更新主动游泳标志；值未变时不触发 dataManager 同步。 */
    public void setWaterSwimming(boolean value) {
        if (this.world != null && this.world.isRemote) return;
        if (this.dataManager.get(WATER_SWIMMING) != value) {
            this.dataManager.set(WATER_SWIMMING, value);
        }
    }

    /** 是否躺在床上。 */
    public boolean isInBed() { return this.dataManager.get(SLEEPING); }

    public void setInBed(boolean inBed) { this.dataManager.set(SLEEPING, inBed); }

    /** 清空床位缓存：床被拆掉或搬到别处后，下一次 tick 立刻重扫而不是等 20 tick。 */
    public void clearBedCache() {
        this.bedMemory.forget();
    }

    /**
     * 跟随传送次数。
     *
     * <p>既是自检的观测点（「女仆是靠走的还是靠传送过去的」会改变用例含义），
     * 也方便以后做调试界面。只在服务端累加。
     */
    private int teleportCount;

    public int teleportCount() { return this.teleportCount; }

    public void noteTeleport() { this.teleportCount++; }

    /**
     * AI 决策轨迹（最近 16 条，连续重复自动合并）。
     *
     * <p>女仆的行为是「感知 → 活动 → 目标」三层叠出来的，出问题时日志里只看到
     * 「没上床」「没开门」这种结论，看不到是哪一层放弃的。各层把关键判断写进来，
     * 自检失败时一次性打印，比逐个加 println 快得多。正常游戏里不输出，开销可忽略。
     */
    private final java.util.ArrayDeque<String> aiTrace = new java.util.ArrayDeque<>();

    public void traceAi(String event) {
        if (!this.aiTrace.isEmpty() && this.aiTrace.peekLast().equals(event)) return;
        if (this.aiTrace.size() >= 16) this.aiTrace.removeFirst();
        this.aiTrace.addLast(event);
    }

    public String aiTrace() { return String.join(" | ", this.aiTrace); }

    public void clearAiTrace() { this.aiTrace.clear(); }

    /**
     * 吃一份「治疗食物」：从背包里挑第一个食物吃掉，按营养值回血。
     *
     * <p>对齐 26.1 {@code DefaultMaidHealSelfMeal}：那边按
     * {@code nutrition + saturation} 算出总营养，再以 1/5 的概率回血；
     * 1.12.2 的 {@code ItemFood#getHealAmount} 本身就是「鸡腿数」，
     * 这里直接把它当作治疗量（面包 5 → 回 2.5 颗心），并同步补饥饿值。
     *
     * <p>返回 {@code false} 表示背包里没有食物，调用方不要再空转。
     */
    public boolean eatHealFood() {
        if (this.world == null || this.world.isRemote) return false;
        // 统一节流，与 eatFromBackpack / 后台 tick 共用同一条时间轴
        if (this.ticksExisted - this.lastMealTick < MEAL_COOLDOWN) return false;
        // v116：对齐上游 MaidHealSelfTask 的取物顺序 —— 主手 → 副手 → 背包。
        // 手里正好拿着食物就原地吃，不必先塞回背包再翻出来。
        if (consumeHealFood(this.getHeldItemMainhand())) { this.lastMealTick = this.ticksExisted; return true; }
        if (consumeHealFood(this.getHeldItemOffhand())) { this.lastMealTick = this.ticksExisted; return true; }
        for (int i = 0; i < this.maidInventory.getSizeInventory(); i++) {
            net.minecraft.item.ItemStack stack = this.maidInventory.getStackInSlot(i);
            if (stack.isEmpty() || !isMaidMeal(stack)) continue;
            if (consumeHealFood(stack)) {
                // v120：背包槽位 shrink 后回写 + markDirty，客户端才会同步减少
                this.maidInventory.setInventorySlotContents(i, stack.isEmpty()
                        ? net.minecraft.item.ItemStack.EMPTY : stack);
                this.maidInventory.markDirty();
                this.lastMealTick = this.ticksExisted;
                return true;
            }
        }
        return false;
    }

    /**
     * 吃掉一堆食物并结算治疗/饥饿，返回是否真的消耗了。
     * 传进来的必须是 {@code equipmentInv} / {@code maidInventory} 里的真实堆引用，
     * shrink 会直接反映到那一格；吃完清空时通过 {@code setItemStackToSlot} 归位。
     */
    private boolean consumeHealFood(net.minecraft.item.ItemStack stack) {
        if (stack.isEmpty() || !isMaidMeal(stack)) return false;
        net.minecraft.item.ItemFood food = (net.minecraft.item.ItemFood) stack.getItem();
        int nutrition = food.getHealAmount(stack);
        stack.shrink(1);
        // 治疗量：营养值的一半（至少 1 点），饱食度按营养补给
        this.heal(Math.max(1.0F, nutrition / 2.0F));
        setHunger(getHunger() + nutrition);
        this.playSound(net.minecraft.init.SoundEvents.ENTITY_GENERIC_EAT, 0.6F, 1.0F);
        this.equipmentInv.markDirty();
        return true;
    }

    /** 是否 anywhere 有可吃的食物（自愈目标用）：主手/副手/背包。 */
    public boolean hasHealFood() {
        if (isMaidMeal(this.getHeldItemMainhand())) return true;
        if (isMaidMeal(this.getHeldItemOffhand())) return true;
        for (int i = 0; i < this.maidInventory.getSizeInventory(); i++) {
            if (isMaidMeal(this.maidInventory.getStackInSlot(i))) return true;
        }
        return false;
    }

    /** 近战是否已经冷却完毕。 */
    public boolean isMeleeReady() { return this.meleeCooldown <= 0; }

    /** 近战冷却剩余 tick（r16：引爆规避的「能秒杀就不跑」判定读取）。 */
    public int meleeCooldownTicks() { return this.meleeCooldown; }

    /** 设置近战冷却（tick）。 */
    public void setMeleeCooldown(int ticks) { this.meleeCooldown = Math.max(0, ticks); }

    /** 每 tick 递减近战冷却，由 {@code MaidBrainAi} 统一驱动。 */
    public void tickMeleeCooldown() { if (this.meleeCooldown > 0) this.meleeCooldown--; }

    /**
     * 主动索敌的<b>唯一入口</b>（build181）—— 对齐上游 {@code StartAttacking}。
     *
     * <p>三处调用者（CombatGoal.canUse、FollowGoal.busyFighting、AttackTaskExecutor）
     * 共用本方法与同一个时间戳，因此整只女仆每 {@value #TARGET_SCAN_INTERVAL} tick
     * 最多做一次完整 AABB+BFS 扫描，成本可控。关键改进：判据是「距上次扫描已过
     * 间隔」而非绝对 tick 取模，所以即使某 tick 因调度器短路没走到这里，下一次
     * 被调用时会立即补扫，而不是傻等下一个取模窗口。
     *
     * @return 当前是否持有一个合法攻击目标（无论本 tick 是否真的扫描了）
     */
    @Override
    public void setAttackTarget(net.minecraft.entity.EntityLivingBase target) {
        super.setAttackTarget(target);
        int id = target == null ? -1 : target.getEntityId();
        if (id != this.lastTrackedTargetId) {
            this.lastTrackedTargetId = id;
            this.attackTargetSinceTick = this.ticksExisted;
        }
    }

    /** 当前目标已持有的 tick 数（用于同档紧急事件切换承诺，防交叉火力来回换目标）。 */
    public int getAttackTargetSinceTick() { return this.attackTargetSinceTick; }

    /** 苦力怕条令钉住目标：避免同一 tick 后面的 priorityTarget 把补刀/护主目标又改写掉。 */
    public void pinCreeperTarget(net.minecraft.entity.monster.EntityCreeper creeper) {
        this.creeperTargetPinUntil = (long) this.ticksExisted + 8L;
        this.setAttackTarget(creeper);
    }

    public boolean isCreeperTargetPinned() {
        return this.creeperTargetPinUntil > this.ticksExisted
                && this.getAttackTarget() instanceof net.minecraft.entity.monster.EntityCreeper;
    }

    public void clearCreeperTargetPin() { this.creeperTargetPinUntil = 0L; }

    public int getLastOrdinaryTargetScanTick() { return this.lastOrdinaryTargetScanTick; }
    public void setLastOrdinaryTargetScanTick(int tick) { this.lastOrdinaryTargetScanTick = tick; }
    public int getLastWeaponUpgradeTick() { return this.lastWeaponUpgradeTick; }
    public void setLastWeaponUpgradeTick(int tick) { this.lastWeaponUpgradeTick = tick; }
    public int getWeaponHintCacheTick() { return this.weaponHintCacheTick; }
    public boolean getWeaponHintCacheValue() { return this.weaponHintCacheValue; }
    public void setWeaponHintCache(int tick, boolean value) {
        this.weaponHintCacheTick = tick;
        this.weaponHintCacheValue = value;
    }

    public boolean tryRefreshAttackTarget() {
        // r38：空手 / 主手没有适用武器时不索敌、不执行攻击任务（对齐上游 TaskAttack
        // 的 hasAssaultWeapon 前置）。先从背包补一把适用武器，补不到就清目标返回。
        if (com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidCombatLogic.isCombatTask(this)
                && !com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidCombatLogic
                        .ensureTaskWeapon(this)) {
            if (this.getAttackTarget() != null) this.setAttackTarget(null);
            return false;
        }
        net.minecraft.entity.EntityLivingBase target = this.getAttackTarget();
        if (com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidCombatLogic
                .isValidTarget(this, target) && !this.isAbandonedTarget(target)) {
            return true;
        }
        // 目标失效：距上次扫描达到间隔就立即重扫（时间戳判据，不会错过窗口）
        if (this.ticksExisted - this.lastTargetScanTick >= TARGET_SCAN_INTERVAL) {
            this.lastTargetScanTick = this.ticksExisted;
            target = com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidCombatLogic
                    .findAttackTarget(this);
            if (com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidCombatLogic
                    .isValidTarget(this, target)) {
                this.setAttackTarget(target);
                return true;
            }
        }
        return false;
    }

    /** 主动索敌间隔（tick）。5 tick = 0.25s，与感知层 MaidPerception.INTERVAL 一致。 */
    public static final int TARGET_SCAN_INTERVAL = 5;

    /** 强制下一次 {@link #tryRefreshAttackTarget()} 立即重扫（放弃当前目标时调用）。 */
    public void forceAttackTargetRescan() {
        forceAttackTargetRescan(this.getAttackTarget());
    }

    /**
     * build243：显式传入「刚被放弃的目标」版本。
     *
     * <p>无参版靠 {@code getAttackTarget()} 取目标，但唯一调用方
     * {@code AttackTaskExecutor} 是先 {@code setAttackTarget(null)} 再调用的 ——
     * 取到的必是 null，导致 build192 的黑名单写入从未发生。这个重载让调用方能在
     * 清空前把目标交进来，从根本上消除这个顺序陷阱。
     */
    public void forceAttackTargetRescan(net.minecraft.entity.EntityLivingBase abandoned) {
        // build192：把刚放弃的目标短期拉黑，避免退化扫描把它立刻重锁（死循环）。
        if (abandoned != null) {
            this.abandonedTargets.put(abandoned.getUniqueID(),
                    (long) this.ticksExisted + ABANDON_BLACKLIST_TICKS);
        }
        // 惰性清理过期条目（上界很小，无需复杂回收）。
        this.abandonedTargets.values().removeIf(expireAt -> expireAt <= this.ticksExisted);
        this.lastTargetScanTick = this.ticksExisted - TARGET_SCAN_INTERVAL;
    }

    /** 已有安全替代目标时短暂压低旧目标优先级，防止护主事件下一帧立即抢回。 */
    public void deferBlockedShot(net.minecraft.entity.EntityLivingBase target) {
        abandonedTargets.values().removeIf(expiry -> expiry <= ticksExisted);
        abandonedTargets.merge(target.getUniqueID(), (long) ticksExisted
                + com.github.tartaricacid.touhoulittlemaid.ai.ShotMemory.DEFER_TICKS, Math::max);
    }

    /** 该实体是否处于「刚被放弃」的短期屏蔽期（攻击索敌用）。 */
    public boolean isAbandonedTarget(net.minecraft.entity.Entity entity) {
        if (entity == null) return false;
        Long expireAt = this.abandonedTargets.get(entity.getUniqueID());
        return expireAt != null && expireAt > this.ticksExisted;
    }

    /** v33 替身地藏：当前是否无敌（服务端写、双端读）。 */
    public boolean isMaidInvulnerable() {
        return this.dataManager.get(INVULNERABLE);
    }

    /** v33 替身地藏：设置无敌。同步到客户端 + 由 NBT 持久化。 */
    public void setMaidInvulnerable(boolean value) {
        this.dataManager.set(INVULNERABLE, value);
    }

    /**
     * v116 举盾格挡：对齐上游 {@code MaidUseShieldTask}。
     *
     * <p>上游语义：{@code canUseShield()} 为真且 {@code ATTACK_TARGET} 存活并在
     * 8 格内时 {@code startUsingItem(OFF_HAND)}，否则 {@code stopUsingItem()}。
     * 1.12.2 用 {@code setActiveHand(OFF_HAND)} 等价表达 —— 之后原版的
     * {@code isActiveItemStackBlocking()} 会在受伤流程里自动做正面减伤/击退，
     * 不需要我们手写伤害公式。
     *
     * <p>这是正交层（和 Goal 仲裁并存），所以女仆能「一边举盾一边被攻击任务
     * 挥剑」，与上游多个 Behavior 同时运行一致。只在副手真的是盾、且当前没有
     * 其它用手动作时才举起；目标消失/走远立刻放下。
     */
    public void updateShieldBlock() {
        if (this.world == null) return;
        // backport.5 持盾修复：副手没盾时立刻清掉被动计时，避免换装后残留举盾状态。
        boolean hasShield = com.github.tartaricacid.touhoulittlemaid.entity.task.MaidItemRules.isOffhandShield(this);
        if (!hasShield) this.passiveShieldTicks = 0;
        // r19：ranged_attack / crossbow / trident / danmaku 拿着副手盾时，被动举盾会把
        // activeHand 抢到副手，AttackTaskExecutor.ranged() 见 OFF_HAND 就不拉弓 → 被箭
        // 射中后 100 tick 一箭不发。上游只在近战 TaskAttack 上挂 MaidUseShieldTask。
        if (!"attack".equals(this.getTaskId())) this.passiveShieldTicks = 0;
        // v120 被动举盾计时（被投射物命中后 100 tick）：每 tick 递减，独立于攻击目标。
        if (this.passiveShieldTicks > 0) this.passiveShieldTicks--;
        // r40 时机格挡：不再 8 格内常驻举盾（举盾把移动压到 20% 导致追怪像爬）。
        // 只在刚挥完刀的冷却窗口内、目标已贴近（≤4.5 格）时举盾，冷却将尽（≤3 tick）就放下准备出手；
        // 追击途中保持空手全速奔跑。投射物被动举盾 passiveShieldTicks 照旧叠加。
        net.minecraft.entity.EntityLivingBase target = this.getAttackTarget();
        boolean meleeGuard = hasShield && !this.isSitting() && !this.isInBed() && !this.getLeashed()
                && "attack".equals(this.getTaskId()) && this.meleeCooldown > 3
                && target != null && target.isEntityAlive() && this.getDistanceSq(target) < 4.5D * 4.5D;
        if (meleeGuard || this.passiveShieldTicks > 0) {
            if (!this.isHandActive()) {
                this.setActiveHand(net.minecraft.util.EnumHand.OFF_HAND);
            }
        } else if (this.isHandActive()
                && this.getActiveHand() == net.minecraft.util.EnumHand.OFF_HAND
                && this.getActiveItemStack() != null
                && this.getActiveItemStack().getItem() instanceof net.minecraft.item.ItemShield) {
            // 只放下「我们举起的副手盾」，不打断主手正在拉弓/吃东西等其它用手动作
            this.resetActiveHand();
        }
    }

    @Override
    public void onStruckByLightning(net.minecraft.entity.effect.EntityLightningBolt lightningBolt) {
        super.onStruckByLightning(lightningBolt);
        if (this.world == null || this.world.isRemote || this.struckByLightning) return;
        this.struckByLightning = true;
        net.minecraft.entity.ai.attributes.IAttributeInstance maxHealth =
                this.getEntityAttribute(SharedMonsterAttributes.MAX_HEALTH);
        if (maxHealth != null) maxHealth.setBaseValue(maxHealth.getBaseValue() + 20.0D);
        com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.triggerForOwner(
                this, com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.LIGHTNING_BOLT);
        if (this.getMaxHealth() >= 100.0F) {
            com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.triggerForOwner(
                    this, com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.MAID_100_HEALTHY);
        }
    }

    @Override
    public boolean attackEntityFrom(DamageSource source, float amount) {
        // v120 友军伤害减免 —— 对齐 26.1 MaidCombatManager.hurtServer：
        // 主人/同队玩家对女仆的伤害 = clamp(amount/5, 0, 2)，避免误伤一剑秒杀。
        // 创造模式玩家的攻击完全免伤（上游 gameMode 判定在 1.12.2 用 capabilities 近似）。
        net.minecraft.entity.Entity src = source.getImmediateSource();
        if (src instanceof EntityPlayer attacker) {
            if (attacker.capabilities.isCreativeMode) return false;
            if (this.isOwner(attacker) || this.isOnSameTeam(attacker)) {
                amount = net.minecraft.util.math.MathHelper.clamp(amount / 5.0F, 0.0F, 2.0F);
            }
        }
        // v120 投射物被动举盾 —— 对齐上游「被箭等投射物命中时自动举盾 100 tick」。
        // backport.5 修复：原版 activeHand 是互斥的，正在拉弓（主手用手）时不能被
        // 强制切到副手举盾，否则这一箭会被打断。因此加 !isHandActive() 门控。
        if (!this.world.isRemote && source.isProjectile() && !this.isHandActive()
                && "attack".equals(this.getTaskId()) // r19：上游只给近战 attack 任务装举盾行为
                && com.github.tartaricacid.touhoulittlemaid.entity.task.MaidItemRules.isOffhandShield(this)) {
            this.setActiveHand(net.minecraft.util.EnumHand.OFF_HAND);
            this.passiveShieldTicks = 100;
        }
        // v33 替身地藏：无敌时免一切伤害（对齐 26.1 setSyncInvulnerable）。
        // 虚空伤害仍允许清除实体，避免无敌女仆永远无法从世界里移除。
        if (this.isMaidInvulnerable() && source != DamageSource.OUT_OF_WORLD) {
            return false;
        }
        // v78 饰品①：伤害拦截 —— 6 类保护护符 + 迅捷布。
        // 对齐 26.1 BaubleItemHandler#fireEvent(onInjured)，返回 true 即取消本次伤害。
        if (!this.world.isRemote && BaubleManager.onInjured(this, source, amount)) {
            return false;
        }
        // v78 饰品②：致死保护 —— 绀珠之药 / 不死图腾。
        // 必须赶在 super.attackEntityFrom 扣血之前判断，等 onDeath() 再救就晚了
        // （1.12.2 那时实体已被标记 setDead，直接 return 会留下不一致状态）。
        if (!this.world.isRemote && amount >= this.getHealth()
                && BaubleManager.onDeath(this, source)) {
            return false;
        }
        boolean hurt = super.attackEntityFrom(source, amount);
        if (hurt && !this.world.isRemote) {
            // Citadel / Alex's Mobs 的 panic 语义：低血量受击 → 短暂逃跑。
            // v71：必须同样遵守 enablePanic，否则攻击任务女仆会写入 panicTicks，
            // 被 PanicGoal 首行无条件放行抢走，弃战逃跑且渲染姿态不一致。
            if (amount >= 3.0F && this.getHealth() < this.getMaxHealth() * 0.5F
                    && com.github.tartaricacid.touhoulittlemaid.entity.ai
                            .MaidCombatLogic.panicAllowed(this)) {
                triggerPanic(140);
            }
            playMaidSound(source.isFireDamage()
                    ? com.github.tartaricacid.touhoulittlemaid.sound.MaidSounds.AI_HURT_FIRE
                    : com.github.tartaricacid.touhoulittlemaid.sound.MaidSounds.AI_HURT);
            // 受伤冒痛表情：对齐上游 RandomEmoji.addHurtChatText（MaidDamageEvent）。
            com.github.tartaricacid.touhoulittlemaid.emote.MaidEmote.onHurt(this,
                    com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid.ENABLE_EMOTE);
        }
        return hurt;
    }

    @Override
    public void onRemovedFromWorld() {
        MaidTargets.release(this);
        if (!this.world.isRemote && this.isEntityAlive() && this.isTamed()) {
            java.util.UUID owner = this.getOwnerIdSafe();
            com.github.tartaricacid.touhoulittlemaid.world.MaidWorldData data =
                    com.github.tartaricacid.touhoulittlemaid.world.MaidWorldData.get(
                            this.world.getMinecraftServer());
            if (owner != null && data != null) {
                BlockPos p = this.getPosition();
                data.putMaid(owner, new com.github.tartaricacid.touhoulittlemaid.world.MaidWorldData.Record(
                        this.getUniqueID(), this.dimension, p.getX(), p.getY(), p.getZ(),
                        this.getName(), System.currentTimeMillis()));
            }
        }
        super.onRemovedFromWorld();
    }

    @Override
    public void onAddedToWorld() {
        super.onAddedToWorld();
        if (!this.world.isRemote && this.isTamed()) {
            com.github.tartaricacid.touhoulittlemaid.world.MaidWorldData data =
                    com.github.tartaricacid.touhoulittlemaid.world.MaidWorldData.get(
                            this.world.getMinecraftServer());
            if (data != null) data.removeMaidByUuid(this.getUniqueID());
        }
    }

    @Override
    public void onDeath(DamageSource cause) {
        MaidTargets.release(this);
        if (!this.world.isRemote) {
            // 26.1 Type.DEATH：死亡扣 2 点好感但不掉级（build245，对齐上游 reduce()）
            reduceFavorabilityOnDeath();
            playMaidSound(com.github.tartaricacid.touhoulittlemaid.sound.MaidSounds.AI_DEATH);
            // r36：已驯服女仆死亡时生成墓碑，背包/装备/饰品/背包/胶片全部进墓碑
            // （对齐上游 MaidDeathManager.dropEquipment + MaidItemManager.addItemsToTomb）。
            // 胶片必须在清空库存之后生成，否则墓碑与胶片会各有一份物品。
            // 无主的（未驯服 / 无 ownerId）仍走旧逻辑直接掉胶片，供祭坛 reborn_maid 复活。
            // 注意 setDead()（石板 / 相机收纳）不走 onDeath，因此不会误掉胶片。
            if (this.isTamed()) {
                EntityTombstone tombstone = null;
                java.util.UUID ownerId = this.getOwnerId();
                if (ownerId != null) {
                    tombstone = MaidTombstones.build(this, ownerId);
                }
                net.minecraft.item.ItemStack film =
                        com.github.tartaricacid.touhoulittlemaid.item.ItemFilm.maidToFilm(this);
                if (tombstone != null) {
                    tombstone.insertItem(film);
                    this.world.spawnEntity(tombstone);
                    com.github.tartaricacid.touhoulittlemaid.world.MaidWorldData data =
                            com.github.tartaricacid.touhoulittlemaid.world.MaidWorldData.get(
                                    this.world.getMinecraftServer());
                    if (data != null && ownerId != null) {
                        data.removeMaidByUuid(this.getUniqueID());
                        net.minecraft.util.math.BlockPos tp = tombstone.getPosition();
                        data.putTomb(ownerId, new com.github.tartaricacid.touhoulittlemaid.world.MaidWorldData.Record(
                                tombstone.getUniqueID(), tombstone.dimension, tp.getX(), tp.getY(), tp.getZ(),
                                tombstone.getMaidName().getUnformattedText(), System.currentTimeMillis()));
                    }
                    if (this.getOwner() instanceof net.minecraft.entity.player.EntityPlayer) {
                        MaidTombstones.sendDeathPosition(this,
                                (net.minecraft.entity.player.EntityPlayer) this.getOwner());
                    }
                } else {
                    this.entityDropItem(film, 0.0F);
                }
            }
        }
        super.onDeath(cause);
    }

    /** 被驯服时播一声（对齐 26.1 {@code MaidSoundManager} 的 tamed 触发）。 */
    public void playTamedSound() {
        if (!this.world.isRemote) {
            playMaidSound(com.github.tartaricacid.touhoulittlemaid.sound.MaidSounds.AI_TAMED);
        }
    }

    /** 拾取掉落物时播一声（上游有 5 次拾取才响一次的节流，这里由播放器统一节流）。 */
    public void playPickupSound() {
        if (!this.world.isRemote) {
            playMaidSound(com.github.tartaricacid.touhoulittlemaid.sound.MaidSounds.AI_ITEM_GET);
        }
    }
}
