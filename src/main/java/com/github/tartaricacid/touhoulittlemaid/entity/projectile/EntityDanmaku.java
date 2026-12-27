package com.github.tartaricacid.touhoulittlemaid.entity.projectile;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.projectile.EntityThrowable;
import net.minecraft.init.MobEffects;
import net.minecraft.network.datasync.DataParameter;
import net.minecraft.network.datasync.DataSerializers;
import net.minecraft.network.datasync.EntityDataManager;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.DamageSource;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.world.World;

/**
 * <b>弹幕投射物 —— 对齐上游 {@code EntityDanmaku}</b>（build176）。
 *
 * <h2>为什么不再用箭矢</h2>
 * <p>上游御币弹幕任务 {@code TaskDanmakuAttack} 发射的是 {@code EntityDanmaku}
 * 专属弹丸：无重力、彩色发光小弹，按敌人数分「自机狙 / 60° / 120°」三档扇形。
 * 旧版本地拿 {@code EntityTippedArrow} 冒充，玩家一眼就能看出是「御币射出箭矢」，
 * 与上游完全不符。本类用 {@link EntityThrowable} 实现等价弹丸：
 * 无重力直飞、命中造成伤害并按 impeding 附魔挂缓慢，随后消失。
 *
 * <h2>友伤规则按发射者区分</h2>
 * <p>同一个弹丸实体被两条链路复用，友伤规则正好相反：
 * <ul>
 *   <li><b>女仆御币</b>（上游 {@code TaskDanmakuAttack}）：不伤玩家、不伤同主人的女仆；</li>
 *   <li><b>女仆妖精</b>（上游 {@code FairyAttackGoal}）：目标就是玩家与女仆，
 *       必须能造成伤害，只是不伤同类妖精。</li>
 * </ul>
 * build176 曾无条件「玩家不受伤」，导致妖精弹幕穿过玩家完全没有伤害，
 * 妖精变成纯装饰 —— build177 改为按 {@link #getThrower()} 类型分流。
 *
 * <h2>同步</h2>
 * <p>只有 {@link #COLOR}（渲染颜色）需要同步到客户端；伤害在发射时于服务端写入
 * 普通字段，命中结算也在服务端，无需同步。
 */
public final class EntityDanmaku extends EntityThrowable {

    /** 存活上限，避免滞留（上游 MAX_TICKS=200）。 */
    private static final int MAX_TICKS = 200;

    /** 渲染颜色序号（DanmakuColor.ordinal()）。对齐上游 COLOR 同步字段。 */
    private static final DataParameter<Integer> COLOR =
            EntityDataManager.createKey(EntityDanmaku.class, DataSerializers.VARINT);
    /** 弹幕类型序号（DanmakuType.ordinal()）。对齐上游 DANMAKU_TYPE 同步字段。 */
    private static final DataParameter<Integer> DANMAKU_TYPE =
            EntityDataManager.createKey(EntityDanmaku.class, DataSerializers.VARINT);

    /** 命中伤害（服务端写入/读取，不参与渲染，无需同步）。 */
    private float damage = 1.0F;

    /** impeding 附魔等级：命中挂缓慢（上游 impedingLevel）。 */
    private int impedingLevel;

    public EntityDanmaku(World worldIn) {
        super(worldIn);
        this.setSize(0.25F, 0.25F);
    }

    public EntityDanmaku(World worldIn, EntityLivingBase throwerIn) {
        super(worldIn, throwerIn);
        this.setSize(0.25F, 0.25F);
    }

    public EntityDanmaku(World worldIn, double x, double y, double z) {
        super(worldIn, x, y, z);
        this.setSize(0.25F, 0.25F);
    }

    @Override
    protected void entityInit() {
        super.entityInit();
        // 对齐上游 defineSynchedData：COLOR=RED、DANMAKU_TYPE=PELLET 的默认序号。
        this.dataManager.register(COLOR, DanmakuColor.RED.ordinal());
        this.dataManager.register(DANMAKU_TYPE, DanmakuType.PELLET.ordinal());
    }

    /** 无重力 —— 弹幕直飞（对齐上游 getGravity()=0）。 */
    @Override
    protected float getGravityVelocity() {
        return 0.0F;
    }

    @Override
    public void onUpdate() {
        super.onUpdate();
        if (!this.world.isRemote && this.ticksExisted > MAX_TICKS) {
            this.setDead();
        }
    }

    @Override
    protected void onImpact(RayTraceResult result) {
        if (this.world.isRemote) {
            return;
        }
        if (result.typeOfHit == RayTraceResult.Type.BLOCK) {
            // 撞到不可穿过的方块才消失：草丛 / 藤蔓 / 空气这类 passable 方块直接飞过去，
            // 但台阶、栅栏、门、玻璃等只要 isPassable 为 false 就算命中 ——
            // 用 isFullBlock 判定会让弹幕穿过台阶和栅栏，看起来像穿墙。
            net.minecraft.block.state.IBlockState state =
                    this.world.getBlockState(result.getBlockPos());
            if (!state.getBlock().isPassable(this.world, result.getBlockPos())) {
                this.setDead();
            }
            return;
        }
        if (result.typeOfHit != RayTraceResult.Type.ENTITY) {
            return;
        }
        Entity hit = result.entityHit;
        if (hit == null) return;
        // r47：EntityThrowable.onImpact 不会自动消亡。撞到投掷者自身时必须 setDead()，
        // 否则弹丸会在女仆身上停留最多 MAX_TICKS、每 tick 反复触发 onImpact，
        // 甚至之后还能误伤敌人（「弹幕黏在女仆身上」）。友方非投掷者仍保留 r40 的穿透语义。
        if (hit == this.getThrower()) {
            this.setDead();
            return;
        }
        Entity thrower = this.getThrower();
        // 同一枚弹丸实体有「女仆御币」和「女仆妖精」两个发射者，友伤规则相反：
        //   · 女仆弹幕：不伤玩家、不伤同主人的女仆（上游 TaskDanmakuAttack 语义）；
        //   · 妖精弹幕：<b>要</b>伤玩家与女仆（上游 FairyAttackGoal 的目标就是它们），
        //     只是不伤同类妖精。
        // build176 曾无条件「玩家不受伤」，结果妖精的弹幕穿过玩家毫无伤害，
        // 妖精彻底变成装饰品 —— 这里按发射者分流。
        if (thrower instanceof com.github.tartaricacid.touhoulittlemaid.entity.EntityFairy) {
            if (hit instanceof com.github.tartaricacid.touhoulittlemaid.entity.EntityFairy) {
                this.setDead();
                return;
            }
        } else if (thrower instanceof EntityMaid maid) {
            // r40：女仆弹幕穿过友方而不自毁。伤害本就由 isFriendlyFire / MaidCombatEvents 拦截，
            // 旧版在这里 setDead 等于让站在扇形斜侧的主人/队友用身体吃掉半边弹幕。
            if (com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidCombatLogic
                    .isFriendlyFire(maid, hit)) {
                return;
            }
        }
        if (hit instanceof EntityLivingBase living) {
            living.attackEntityFrom(DamageSource.causeIndirectMagicDamage(this, thrower), this.damage);
            if (this.impedingLevel > 0) {
                // 上游时长 (20 + impeding*10) 秒；1.12.2 PotionEffect 用 tick
                int duration = (20 + this.impedingLevel * 10) * 20;
                living.addPotionEffect(new PotionEffect(MobEffects.SLOWNESS, duration,
                        Math.min(this.impedingLevel - 1, 4)));
            }
        }
        this.setDead();
    }

    /** 颜色枚举序号（图集列号）。对齐上游 getColor() 返回 DanmakuColor。 */
    public int getColor() {
        return this.dataManager.get(COLOR);
    }

    /** 颜色枚举（供发射端/契约读取）。 */
    public DanmakuColor getDanmakuColor() {
        return DanmakuColor.getColor(this.dataManager.get(COLOR));
    }

    /** 设置颜色：接受颜色枚举，存其序号（对齐上游 setColor(DanmakuColor)）。 */
    public EntityDanmaku setColor(DanmakuColor color) {
        this.dataManager.set(COLOR, (color == null ? DanmakuColor.RED : color).ordinal());
        return this;
    }

    /** 兼容旧调用点：按序号设置颜色。 */
    public EntityDanmaku setColor(int colorIndex) {
        this.dataManager.set(COLOR, DanmakuColor.getColor(colorIndex).ordinal());
        return this;
    }

    /** 弹幕类型枚举（图集行号）。对齐上游 getDanmakuType()。 */
    public DanmakuType getDanmakuType() {
        return DanmakuType.getType(this.dataManager.get(DANMAKU_TYPE));
    }

    public EntityDanmaku setDanmakuType(DanmakuType type) {
        this.dataManager.set(DANMAKU_TYPE, (type == null ? DanmakuType.PELLET : type).ordinal());
        return this;
    }

    public EntityDanmaku setDamage(float damage) {
        this.damage = damage;
        return this;
    }

    public EntityDanmaku setImpedingLevel(int level) {
        this.impedingLevel = level;
        return this;
    }
}
