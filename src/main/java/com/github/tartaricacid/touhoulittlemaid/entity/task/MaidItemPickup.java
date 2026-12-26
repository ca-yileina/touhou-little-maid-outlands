package com.github.tartaricacid.touhoulittlemaid.entity.task;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidTargets;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityPowerPoint;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidReachability;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidConfigData26;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityXPOrb;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.AxisAlignedBB;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * <b>拾取工具</b> —— 把地上的掉落物塞进女仆背包。
 *
 * <p>被两处复用：{@link FarmTaskExecutor} 收割后立即吸收掉落物（否则女仆
 * 要等自己走过去捡），以及 {@code MaidBrainAi} 里 {@code isPickup()} 开启时
 * 的主动拾取。
 *
 * <p>吸收顺序与 1.12.2 原版 {@code InventoryPlayer#addItemStackToInventory} 一致：
 * 先合并同类堆，再找空格；装不下的部分留在地上，不会凭空消失。
 *
 * <p><b>v32</b>：拾取类型（{@link MaidConfigData26.PickType}）在这里真正生效 ——
 * 由女仆配置页切换，全程读服务端 dataManager：
 * <ul>
 *   <li>{@code ALL}：物品 + 经验球都收；</li>
 *   <li>{@code ITEM}：只收物品；</li>
 *   <li>{@code XP}：只收经验球（折算成女仆经验）。</li>
 * </ul>
 * 经验球不能塞进背包，按原版 {@code EntityXPOrb#getXpValue()} 折算成女仆经验，
 * 与既有经验体系一致，不做凭空掉经验这种假实现。
 */
public final class MaidItemPickup {

    private MaidItemPickup() { }

    /**
     * 该实体在女仆当前拾取类型下，是否是「值得走过去捡」的目标。
     *
     * <p>供 {@link com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception}
     * 统一过滤：以前感知层只认 {@link EntityItem}，经验球 / 落地箭 / P 点超过
     * 2 格就不会主动走过去，玩家会以为拾取开关失效。
     */
    public static boolean isPickupTarget(EntityMaid maid, net.minecraft.entity.Entity entity) {
        if (entity == null || entity.isDead || maid.world == null) return false;
        if (!MaidTargets.available(maid, entity)) return false;
        MaidConfigData26.PickType type = maid.getConfigData().pickType();
        if (entity instanceof EntityItem item) {
            return !item.cannotPickup() && type != MaidConfigData26.PickType.XP
                    && maid.getMaidInventory().canAcceptAny(item.getItem());
        }
        if (entity instanceof EntityArrow arrow) {
            if (type == MaidConfigData26.PickType.XP || !canPickUpArrow(arrow)) return false;
            ItemStack stack = arrowStack(arrow);
            return !stack.isEmpty() && maid.getMaidInventory().canFit(stack);
        }
        if (entity instanceof EntityXPOrb orb) {
            return type != MaidConfigData26.PickType.ITEM && orb.getXpValue() > 0;
        }
        if (entity instanceof EntityPowerPoint point) {
            return type != MaidConfigData26.PickType.ITEM
                    && point.throwTime <= 0 && point.value > 0;
        }
        return false;
    }

    /** 吸收半径内的掉落物，返回成功吸走的堆数。 */
    private static final java.util.Map<EntityMaid, Long> LAST_ABSORB_TICK =
            new java.util.WeakHashMap<>();

    public static int absorbNearby(EntityMaid maid, double radius) {
        if (maid.world == null || maid.world.isRemote) return 0;
        // r44：原实现每 tick 跑 4 次 AABB 查询（战斗中也在跑），群战掉一地箭/经验球时分配量惊人；
        // 2 tick 节流把开销减半而拾取手感不变（每秒仍能吸 10 次）。
        Long lastTick = LAST_ABSORB_TICK.get(maid);
        if (lastTick != null && maid.ticksExisted - lastTick < 2L) return 0;
        LAST_ABSORB_TICK.put(maid, (long) maid.ticksExisted);
        MaidConfigData26.PickType type = maid.getConfigData().pickType();
        int taken = 0;
        if (type != MaidConfigData26.PickType.XP) {
            taken += absorbItems(maid, radius);
            // v116：对齐上游 pickupArrow —— 地上的箭也算「物品」，收进背包
            taken += absorbArrows(maid, radius);
        }
        if (type != MaidConfigData26.PickType.ITEM) {
            taken += absorbXp(maid, radius);
            // v116：对齐上游 pickupPowerPoint —— P 点折算经验
            taken += absorbPowerPoints(maid, radius);
        }
        return taken;
    }

    private static int absorbItems(EntityMaid maid, double radius) {
        List<EntityItem> items = maid.world.getEntitiesWithinAABB(EntityItem.class,
                maid.getEntityBoundingBox().grow(radius, Math.min(radius, 3.0D), radius));
        int taken = 0;
        for (EntityItem entity : items) {
            if (!MaidTargets.available(maid, entity)) continue;
            if (entity.isDead || entity.cannotPickup() || entity.getItem().isEmpty()) continue;
            ItemStack stack = entity.getItem();
            int remaining = maid.getMaidInventory().absorb(stack);
            if (remaining <= 0) {
                entity.setDead();
                taken++;
            } else if (remaining < stack.getCount()) {
                ItemStack rest = stack.copy();
                rest.setCount(remaining);
                entity.setItem(rest);
            }
        }
        return taken;
    }

    private static int absorbXp(EntityMaid maid, double radius) {
        List<EntityXPOrb> orbs = maid.world.getEntitiesWithinAABB(EntityXPOrb.class,
                maid.getEntityBoundingBox().grow(radius, Math.min(radius, 3.0D), radius));
        int taken = 0;
        for (EntityXPOrb orb : orbs) {
            if (!MaidTargets.available(maid, orb)) continue;
            if (orb.isDead) continue;
            int value = orb.getXpValue();
            if (value <= 0) continue;
            // v116：对齐上游 pickupXPOrb —— 经验先修身上带 mending 的装备，
            // 修完剩余的才折算女仆经验。普通经验球不扫背包（P 点才扫）。
            int left = MaidItemRules.repairWithXp(maid, value, false);
            if (left > 0) {
                maid.setMaidExperience(Math.max(0, maid.getMaidExperience() + left));
            }
            orb.setDead();
            taken++;
        }
        return taken;
    }

    /**
     * v116：对齐上游 {@code pickupArrow} —— 把地上可回收的箭收进背包。
     * 1.12.2 的 {@code EntityArrow#getArrowStack()} 是 protected，这里用反射读取，
     * 只在「落地且允许拾取」时才收，飞行中的箭不碰。
     */
    private static int absorbArrows(EntityMaid maid, double radius) {
        List<EntityArrow> arrows = maid.world.getEntitiesWithinAABB(EntityArrow.class,
                maid.getEntityBoundingBox().grow(radius, Math.min(radius, 3.0D), radius));
        int taken = 0;
        for (EntityArrow arrow : arrows) {
            if (!MaidTargets.available(maid, arrow)) continue;
            // build219：对齐大佬版 canPickUpArrow——只收「已落地且不再抖动」的箭。
            // 旧实现只看 isDead/pickupStatus，飞行中的箭会被女仆凭空收缴。
            if (!canPickUpArrow(arrow)) continue;
            ItemStack stack = arrowStack(arrow);
            if (stack.isEmpty() || !maid.getMaidInventory().canFit(stack)) continue;
            int remaining = maid.getMaidInventory().absorb(stack);
            if (remaining <= 0) {
                // 全收：箭消失。装不下时保持原箭不动，留在地上等下一 tick，
                // 不凭空消失（1.12.2 没有 setArrowStack，无法把剩余数量写回箭）。
                arrow.setDead();
                taken++;
            }
        }
        return taken;
    }

    /**
     * build219：对齐大佬版 {@code canPickUpArrow}——拾取/寻路只认「落地且允许拾取」的箭。
     * {@code inGround} 排除飞行中的箭，{@code arrowShake <= 0} 排除刚落地仍在弹跳的箭。
     */
    private static boolean canPickUpArrow(EntityArrow arrow) {
        return !arrow.isDead && arrowInGround(arrow) && arrow.arrowShake <= 0
                && arrow.pickupStatus == EntityArrow.PickupStatus.ALLOWED;
    }

    /**
     * 反射字段名：开发环境是 MCP 名，Outlands 运行时是 SRG 名（编译产物里同理，
     * 正常字段访问已被 remap 到 SRG，但字符串反射不会被 remap）。r18 之前只写
     * MCP 名，运行时 getDeclaredField 抛 NoSuchFieldException → 永远返回 false，
     * 捡箭功能在正式环境实际是死的。两个名字都试。
     */
    private static final String[] IN_GROUND_FIELDS = {"inGround", "field_70254_i"};
    private static final String[] ARROW_STACK_METHODS = {"getArrowStack", "func_184550_j"};

    /**
     * 反射读 protected 的 {@code EntityArrow#inGround}（字段为 protected，需反射）。
     * 拿不到时保守判 false（不收）。
     */
    private static boolean arrowInGround(EntityArrow arrow) {
        for (String name : IN_GROUND_FIELDS) {
            try {
                Field field = EntityArrow.class.getDeclaredField(name);
                field.setAccessible(true);
                return field.getBoolean(arrow);
            } catch (ReflectiveOperationException ignored) {
                // 试下一个名字
            }
        }
        return false;
    }

    /** 反射调用 protected 的 {@code EntityArrow#getArrowStack()}（含子类覆写；MCP/SRG 名都试）。 */
    private static ItemStack arrowStack(EntityArrow arrow) {
        for (String name : ARROW_STACK_METHODS) {
            try {
                Class<?> c = arrow.getClass();
                while (c != null && c != Object.class) {
                    try {
                        Method m = c.getDeclaredMethod(name);
                        m.setAccessible(true);
                        ItemStack s = (ItemStack) m.invoke(arrow);
                        return s == null ? ItemStack.EMPTY : s;
                    } catch (NoSuchMethodException e) {
                        c = c.getSuperclass();
                    }
                }
            } catch (ReflectiveOperationException | ClassCastException e) {
                // r29：从 `catch (Exception ignored)` 收窄 —— 反射能出现的合法失败
                // 就是 IllegalAccessException / InvocationTargetException / ClassCastException；
                // 其他 RuntimeException 应该继续冒泡而不是被静默成「没有箭」。InvocationTargetException
                // 是 ReflectiveOperationException 子类，仍走"试下一个名字"路径，行为等价、日志可查。
                com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid.LOGGER.debug(
                        "[TLM/pickup] arrowStack 反射名 {} 失败: {}", name, e.toString());
            }
        }
        return ItemStack.EMPTY;
    }

    /**
     * v116：对齐上游 {@code pickupPowerPoint} —— 拾取 P 点。
     * 优先修身上所有物品（含背包）里带 mending 的装备，剩余按 4P=1XP 折算经验。
     */
    private static int absorbPowerPoints(EntityMaid maid, double radius) {
        List<EntityPowerPoint> points = maid.world.getEntitiesWithinAABB(EntityPowerPoint.class,
                maid.getEntityBoundingBox().grow(radius, Math.min(radius, 3.0D), radius));
        int taken = 0;
        for (EntityPowerPoint p : points) {
            if (!MaidTargets.available(maid, p)) continue;
            if (p.isDead || p.throwTime > 0 || p.value <= 0) continue;
            int xp = EntityPowerPoint.powerToXp(p.value);
            int left = MaidItemRules.repairWithXp(maid, xp, true);
            if (left > 0) {
                maid.setMaidExperience(Math.max(0, maid.getMaidExperience() + left));
            }
            p.setDead();
            taken++;
        }
        return taken;
    }

    /**
     * 找半径内最近的、<b>走得到</b>的一堆掉落物，供寻路目标使用
     * （只找物品，经验球不需要走过去）。
     *
     * <p>v145：旧版只按距离取最近。掉落物卡在栅栏外/矿洞下一层时，女仆会
     * 一直锁着它顶墙 —— 上游 {@code MaidPickupEntitiesTask} 用
     * {@code MaidPathFindingBFS} 先判可达。
     */
    public static EntityItem findNearest(EntityMaid maid, double radius) {
        if (maid.world == null) return null;
        if (maid.getConfigData().pickType() == MaidConfigData26.PickType.XP) return null;
        AxisAlignedBB box = maid.getEntityBoundingBox().grow(radius, 3.0D, radius);

        List<EntityItem> candidates = new ArrayList<>();
        for (EntityItem item : maid.world.getEntitiesWithinAABB(EntityItem.class, box)) {
            if (!isPickupTarget(maid, item)) continue;
            candidates.add(item);
        }
        // v116：地上可回收的箭也作为寻路目标（对齐上游箭矢拾取）。
        // 借用 EntityItem 构造器把一个「虚拟堆」挂到箭的位置，只用来算距离/朝向，
        // 不真正 spawn 到世界里；拾取动作仍由 absorbArrows 完成。
        for (EntityArrow arrow : maid.world.getEntitiesWithinAABB(EntityArrow.class, box)) {
            // build219：寻路目标同样只认落地的箭，别为了捡飞行中的箭顶墙。
            if (!canPickUpArrow(arrow)) continue;
            if (!isPickupTarget(maid, arrow)) continue;
            candidates.add(new EntityItem(maid.world, arrow.posX, arrow.posY, arrow.posZ, arrowStack(arrow)));
        }
        if (candidates.isEmpty()) return null;

        candidates.sort(Comparator.comparingDouble(maid::getDistanceSq));
        try (MaidReachability reach = MaidReachability.around(maid, (int) Math.ceil(radius), 4)) {
            if (!reach.isUsable()) return null;
            for (EntityItem item : candidates) {
                if (reach.canReach(MaidReachability.probePos(maid, item))) return item;
            }
        }
        return null;
    }
}
