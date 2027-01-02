package com.github.tartaricacid.touhoulittlemaid.entity;

import com.github.tartaricacid.touhoulittlemaid.ai.MaidActivity;
import com.github.tartaricacid.touhoulittlemaid.entity.task.MaidTaskExecutor;
import net.minecraft.entity.Entity;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.datasync.DataParameter;
import net.minecraft.network.datasync.DataSerializers;
import net.minecraft.network.datasync.EntityDataManager;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.List;

/**
 * <b>坐垫实体</b>——对齐 26.1 {@code entity/item/EntitySit}。
 *
 * <p>娱乐方块（书架 / 键盘 / 电脑 / 床）本身不承载「谁坐在上面」，
 * 每次右键生成一个不可见的坐垫实体，让玩家或女仆骑上去。这样：
 * <ul>
 *   <li>同一个方块可以坐不同的人，方块本身不需要存 UUID；</li>
 *   <li>女仆坐上去后每 20 tick 结算一次好感度，到点自己站起来。</li>
 * </ul>
 *
 * <p>与上游的差异：上游用 {@code ridingOffset(-0.25F)} + {@code EntityType.Builder}；
 * 1.12.2 没有这个构建器，改成覆写 {@link #getMountedYOffset()}。
 *
 * <p>消失条件：
 * <ol>
 *   <li>连续 10 tick 没有任何乘客 → {@code setDead()}（与上游一致）。
 *       这条必须有，否则玩家右键一下方块就会在地图里留一个永久空实体。</li>
 *   <li><b>关联方块消失</b> → 先把乘客放下，再 {@code setDead()}（v121）。
 *       上游没有这一条，因为上游的坐垫仍受区块与实体移动系统兜底；本类的
 *       {@code noClip} + 不调 {@code move()} 会让它<b>停在半空</b>，
 *       方块拆了女仆还悬空坐着。判据见 {@link #isAnchorGone()}。</li>
 * </ol>
 *
 * <p>早期注释里写的「方块被拆时坐垫会掉下去 → 自动消失」是错的：{@code noClip}
 * 让实体不参与碰撞，也没有任何代码调 {@code move()} 施加<b>重力</b>，
 * 所以它不会掉，只会留在原地。v121 修正了这条注释并补上真正的判定。
 */
public class EntitySit extends Entity {

    private static final DataParameter<String> JOY_TYPE =
            EntityDataManager.createKey(EntitySit.class, DataSerializers.STRING);

    /** 连续空置 tick 数，超过 {@link #MAX_EMPTY_TICKS} 就销毁。 */
    private int emptyTicks;

    private static final int MAX_EMPTY_TICKS = 10;

    /** 关联方块坐标：坐垫贴在哪张床/书架/电脑上，用于「方块被拆则消失」的判定。 */
    private BlockPos associatedPos = BlockPos.ORIGIN;

    public EntitySit(World worldIn) {
        super(worldIn);
        // 上游 sized(0.5, 0.1)：宽 0.5 格、高 0.1 格
        this.setSize(0.5F, 0.1F);
        // 坐垫不需要碰撞、不需要重力：它就是一个「座位锚点」
        this.noClip = true;
        this.preventEntitySpawning = false;
    }

    public EntitySit(World worldIn, double x, double y, double z, String joyType, BlockPos pos) {
        this(worldIn);
        this.setPosition(x, y, z);
        this.setJoyType(joyType);
        this.associatedPos = pos;
    }

    @Override
    protected void entityInit() {
        this.dataManager.register(JOY_TYPE, "");
    }

    public String getJoyType() {
        return this.dataManager.get(JOY_TYPE);
    }

    public void setJoyType(String type) {
        this.dataManager.set(JOY_TYPE, type == null ? "" : type);
    }

    public BlockPos getAssociatedPos() {
        return this.associatedPos;
    }

    /**
     * 让乘客的模型坐在垫子上而不是浮在半空。
     *
     * <p>上游 EntityType 的 {@code ridingOffset(-0.25)} 会被同类覆写的
     * {@code getPassengerAttachmentPoint(...) = -0.125} 取代；1.12.2 只有
     * {@code getMountedYOffset()} 一处生效，直接写 -0.125，避免坐姿下沉 2 像素、腿穿模。
     */
    @Override
    public double getMountedYOffset() {
        return -0.125D;
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }

    @Override
    public boolean canBePushed() {
        return false;
    }

    /**
     * <b>坐垫不可被乘客操控</b>（v121）。
     *
     * <p>1.12.2 {@code Entity.canPassengerSteer()} 的默认实现是
     * 「控制者是玩家就返回 {@code isUser()}」—— 客户端对本地玩家恒为 true。
     * 于是客户端每 tick 都会把坐垫的位置通过 {@code CPacketVehicleMove} 回传，
     * 服务端 {@code NetHandlerPlayServer.processVehicleMove} 再
     * {@code setPositionAndRotation} 落回去。坐垫本身不移动，但这条往返有三处副作用：
     * <ul>
     *   <li>浮点误差累积会触发 {@code vehicleFloating} 检查，服务端把玩家
     *       {@code setPositionAndUpdate} 回弹 —— 表现为坐着时偶发「抖一下」；</li>
     *   <li>服务端把 {@code lowestRiddenEnt.motionX/Y/Z} 写成位置差分，
     *       坐垫虽然不调 {@code move()}，但同步给客户端的 motion 会污染渲染插值；</li>
     *   <li>任何「坐着的玩家会不会移动载具」的推理都要先排除这一条。</li>
     * </ul>
     *
     * <p>坐垫是纯静态座位，没有操控语义，直接拒绝最准确。<b>与
     * {@link EntityBroom} 相反</b>：扫帚需要这条路径（玩家 WASD 由客户端模拟、
     * 靠 {@code CPacketVehicleMove} 回传服务端），所以它保持默认实现。
     */
    @Override
    public boolean canPassengerSteer() {
        return false;
    }

    @Override
    public void onUpdate() {
        super.onUpdate();

        if (this.world.isRemote) {
            return;
        }

        // 掉出世界（方块被拆 / 地形塌了）直接销毁，别让它永远往下掉
        if (this.posY < -64.0D) {
            this.setDead();
            return;
        }

        List<Entity> passengers = this.getPassengers();
        if (passengers.isEmpty()) {
            if (++this.emptyTicks > MAX_EMPTY_TICKS) {
                this.setDead();
            }
            return;
        }
        this.emptyTicks = 0;

        // v121：锚点方块没了就先把乘客放下再自毁。
        // 坐垫是 noClip + 从不调 move() 的静态实体，方块被拆后它不会掉下去，
        // 只会停在半空 —— 女仆也跟着悬空坐着，玩家看到的是「拆了床她还睡在空气里」。
        // 类注释早期写的「方块被拆时坐垫会掉下去」并不成立，这里是那条承诺的兑现。
        if (this.isAnchorGone()) {
            for (Entity passenger : new java.util.ArrayList<>(passengers)) {
                passenger.dismountRidingEntity();
                if (passenger instanceof EntityMaid maid) {
                    maid.setInBed(false);
                }
            }
            this.setDead();
            return;
        }

        Entity rider = passengers.get(0);
        if (rider instanceof EntityMaid maid) {
            this.tickMaid(maid);
        }
    }

    /**
     * 关联方块是否已经不存在。
     *
     * <p>{@code associatedPos == BlockPos.ORIGIN} 视为「没记录过锚点」（默认构造
     * 或旧存档缺字段），返回 false 而不是自毁 —— 把坐标原点当成有效锚点会误删
     * 世界原点附近的所有坐垫。区块未加载时同样不能判定。
     */
    private boolean isAnchorGone() {
        BlockPos anchor = this.associatedPos;
        if (anchor == null || BlockPos.ORIGIN.equals(anchor)) {
            return false;
        }
        if (!this.world.isBlockLoaded(anchor)) {
            return false;
        }
        net.minecraft.block.Block block = this.world.getBlockState(anchor).getBlock();
        if (block instanceof com.github.tartaricacid.touhoulittlemaid.block.BlockPicnicMat) return false;
        return !(block instanceof com.github.tartaricacid.touhoulittlemaid.block.BlockJoy);
    }

    /**
     * 女仆乘坐时：每 20 tick 结算一次好感度；不再需要休息就站起来。
     *
     * <p>上游还判断「工作任务的 {@code canSitInJoy}」，本项目任务执行器没有这个声明，
     * 所以只用「当前大脑活动是否仍为 REST」做判据 —— 这样女仆休息结束会自动下来，
     * 不会出现「工作铃响了还赖在书架上」。
     */
    private void tickMaid(EntityMaid maid) {
        if (JoyType.ON_HOME_MEAL.typeName().equals(this.getJoyType())) {
            com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPicnicSeating.tickRidingMeal(maid, this);
            return;
        }
        maid.rotationYaw = this.rotationYaw;
        maid.rotationYawHead = this.rotationYaw;

        if (this.ticksExisted % 20 == 0) {
            maid.applyJoy(this.getJoyType());
        }

        // 躺在床上：头顶冒「Zzz」。1.12.2 没有真正的 Sleeping 状态，
        // 这点粒子是玩家唯一能一眼看出「她在睡觉」的视觉线索。
        if (isSleepSeat() && this.ticksExisted % 40 == 0) {
            maid.world.spawnParticle(net.minecraft.util.EnumParticleTypes.CLOUD,
                    maid.posX + (this.rand.nextDouble() - 0.5D) * 0.4D,
                    maid.posY + 1.05D,
                    maid.posZ + (this.rand.nextDouble() - 0.5D) * 0.4D,
                    0.0D, 0.02D, 0.0D);
        }

        // 对齐 26.1 MaidClearSleepTask：睡眠（床位坐垫）期间活动一旦不再是 REST，
        // 立即清醒下车，不再等 40 tick 轮询。
        if (isSleepSeat() && maid.lastDecision() != null && !maid.lastDecision().rest()) {
            maid.setInBed(false);
            maid.dismountRidingEntity();
            return;
        }

        // 每 2 秒复核一次，避免每 tick 都读大脑。
        // 注意 lastDecision 可能为 null（刚生成、大脑还没跑过），
        // 那时不能判成「不需要休息」—— 否则女仆刚坐下就被踢起来。
        if (this.ticksExisted % 40 == 0 && maid.lastDecision() != null) {
            MaidActivity activity = maid.lastDecision().activity();
            boolean allowed = isSleepSeat()
                    ? maid.lastDecision().rest()
                    : allowsSitting(maid, activity);
            if (!allowed) {
                // 先清睡眠标记再下车：EntityMaid 每 tick 的校验会在下一 tick
                // 发现「标记为真但不在坐垫上」并自行纠正，但显式清更直观
                if (isSleepSeat()) maid.setInBed(false);
                maid.dismountRidingEntity();
            }
        }
    }

    /**
     * 哪些活动允许女仆继续坐在坐垫上。
     *
     * <p>逐项对齐 26.1 {@code EntitySit.tickMaid()}：
     * <pre>
     *   if (isIdleSchedule(maid)) return;                       // IDLE 随便坐
     *   if (isWorkSchedule(maid) &amp;&amp; task.canSitInJoy(...)) return;
     *   maid.stopRiding();                                      // 其余一律起身
     * </pre>
     *
     * <p><b>REST / RIDE_REST 不放行</b>：这是旧版把「睡觉」误当成「继续坐娱乐方块」
     * 的遗留白名单。上游 REST 会 {@code stopRiding()}，随后由 {@code MaidBedTask}
     * 去床上睡；本工程 {@code canBrainMoving} 又把「骑乘」视为不可移动，导致
     * {@code RestGoal} / {@code MaidSleeping.trySleep} 全被挡住，女仆整夜坐在
     * 椅子 / 书架上不睡觉。床位仍由 {@link #isSleepSeat()} 分支单独放行，不受影响。
     *
     * <p><b>IDLE / RIDE_IDLE</b>：v121 补上。v101 给 {@code RestGoal} 加了
     * 「IDLE 也去坐娱乐方块」，但这里的白名单当时没跟着改 —— 女仆自己走到
     * 椅子上坐下，2 秒后被本方法踢下来，再走过去坐下、再被踢。玩家看到的是
     * 女仆在椅子前反复起坐抽搐。上游对 IDLE 是明确放行的（{@code isIdleSchedule}）。
     *
     * <p><b>WORK 仍然不放行</b>：上游放行的前提是
     * {@code task.canSitInJoy(maid, joyType)}，即任务自己声明「可以坐着干」；
     * 本项目的 {@code MaidTaskExecutor} 没有这个声明，宁可让她站起来干活，
     * 也不假装支持一个没人实现的能力。这是<b>有意的保守偏离</b>，已写进
     * {@code tools/verify_brain_gate.py} 的断言，避免以后被当成遗漏「顺手补上」。
     */
    private boolean allowsSitting(EntityMaid maid, MaidActivity activity) {
        return switch (activity) {
            case IDLE, RIDE_IDLE -> { yield idleSeatAllowed(maid); }
            case WORK, RIDE_WORK -> {
                MaidTaskExecutor task = maid.taskExecutor();
                yield task != null && task.canSitInJoy(maid, getJoyType());
            }
            default -> false;
        };
    }

    /** r41：IDLE 座椅在主人近处照常保留；主人走远到 FOLLOW 线外时让她起身步行跟上（不瞬移）。 */
    private boolean idleSeatAllowed(EntityMaid maid) {
        net.minecraft.entity.EntityLivingBase owner = maid.getOwner();
        if (owner == null || !owner.isEntityAlive() || owner.world != maid.world) return true;
        if (owner instanceof net.minecraft.entity.player.EntityPlayer p && p.isSpectator()) return true;
        double threshold = Math.max(com.github.tartaricacid.touhoulittlemaid.ai.DailyBrainPolicy.IDLE_SEAT_OWNER_RELEASE_MIN,
                com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidGoals.FollowGoal.startDistance(maid) + 4.0D);
        return com.github.tartaricacid.touhoulittlemaid.ai.DailyBrainPolicy.idleJoySeatAllowed(maid.getDistance(owner), threshold);
    }

    /** 这是不是一张床的坐垫。 */
    private boolean isSleepSeat() {
        return JoyType.SLEEP.typeName().equals(this.getJoyType());
    }

    @Override
    protected void readEntityFromNBT(NBTTagCompound compound) {
        this.setJoyType(compound.getString("JoyType"));
        if (compound.hasKey("AssociatedPos")) {
            int[] arr = compound.getIntArray("AssociatedPos");
            if (arr.length == 3) {
                this.associatedPos = new BlockPos(arr[0], arr[1], arr[2]);
            }
        }
        this.emptyTicks = 0;
    }

    @Override
    protected void writeEntityToNBT(NBTTagCompound compound) {
        compound.setString("JoyType", this.getJoyType());
        compound.setIntArray("AssociatedPos",
                new int[]{this.associatedPos.getX(), this.associatedPos.getY(), this.associatedPos.getZ()});
    }
}
