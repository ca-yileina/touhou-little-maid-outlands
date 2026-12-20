package com.github.tartaricacid.touhoulittlemaid.item.bauble;

import com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.inventory.MaidBaubleInventory;
import com.github.tartaricacid.touhoulittlemaid.registry.MaidItems;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.DamageSource;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * <b>女仆饰品效果注册与分发中心</b> —— 对齐 26.1
 * {@code item/bauble/BaubleManager} + {@code inventory/handler/BaubleItemHandler#fireEvent}。
 *
 * <p>上游用 {@code DeferredItem -> IMaidBauble} 的 Map，在 {@code init()} 里逐个
 * {@code bind}，再由 {@code BaubleItemHandler#fireEvent} 遍历饰品栏触发回调。
 * 1.12.2 侧结构完全一致，只是把 DeferredItem 换成注册好的 {@link Item} 实例、
 * 把 ResourceHandler 换成 {@link MaidBaubleInventory}。
 *
 * <p><b>为什么要这张表</b>：v77 之前 10 个饰品是「有贴图、无作用」——
 * 物品本体没有任何交互，上游的效果全靠这张表挂到女仆身上。缺了它，
 * 饰品就永远只是创造栏里的一个图标。新增饰品时只需在 {@link #init()} 加一行 bind，
 * 不用改实体代码 —— 这也是追随上游包重构时最省事的接缝。
 *
 * @upstream 26.1 item/bauble/BaubleManager
 * @parity EQUIVALENT —— 注册表 + 事件分发语义一致，API 换 1.12.2
 */
public final class BaubleManager {

    private static final Map<Item, MaidBaubleEffect> EFFECTS = new IdentityHashMap<>();

    static {
        init();
    }

    private BaubleManager() { }

    /** 幂等：重复调用只是覆盖同一批绑定，方便热重载/测试。 */
    public static void init() {
        EFFECTS.clear();
        bind(MaidItems.EXPLOSION_PROTECT_BAUBLE, new ExplosionProtectBauble());
        bind(MaidItems.FIRE_PROTECT_BAUBLE, new FireProtectBauble());
        bind(MaidItems.PROJECTILE_PROTECT_BAUBLE, new ProjectileProtectBauble());
        bind(MaidItems.MAGIC_PROTECT_BAUBLE, new MagicProtectBauble());
        bind(MaidItems.FALL_PROTECT_BAUBLE, new FallProtectBauble());
        bind(MaidItems.DROWN_PROTECT_BAUBLE, new DrownProtectBauble());
        bind(MaidItems.ULTRAMARINE_ORB_ELIXIR, new ExtraLifeBauble());
        bind(MaidItems.NIMBLE_FABRIC, new NimbleFabricBauble());
        bind(MaidItems.ITEM_MAGNET_BAUBLE, new ItemMagnetBauble());
        bind(MaidItems.MUTE_BAUBLE, new MuteBauble());
        // 上游把 wireless_io 也当饰品绑定；这里让它装备后真正开始搬运
        bind(MaidItems.WIRELESS_IO, new WirelessIOBauble());
        // 上游把原版不死图腾绑进来，女仆装备后可抵消一次死亡
        bind(Items.TOTEM_OF_UNDYING, new UndyingTotemBauble());
    }

    /**
     * 注册饰品效果（addon 扩展点：附属可在自己的初始化阶段调本方法注册自定义饰品）。
     * null item 会被忽略；同一 item 重复注册以最后一次为准。
     */
    public static void bind(Item item, MaidBaubleEffect effect) {
        if (item != null) EFFECTS.put(item, effect);
    }

    /** 饰品栏白名单：对应上游 {@code BaubleItemHandler#isValid}。 */
    public static boolean isBauble(ItemStack stack) {
        return !stack.isEmpty() && EFFECTS.containsKey(stack.getItem());
    }

    public static MaidBaubleEffect get(ItemStack stack) {
        return stack.isEmpty() ? null : EFFECTS.get(stack.getItem());
    }

    /** 本次生命周期绑定的效果数（供真机探针回读）。 */
    public static int boundCount() { return EFFECTS.size(); }

    // ------------------------------------------------------------------
    // 事件分发：用索引遍历，效果类里扣耐久清空槽位也不会触发并发修改
    // ------------------------------------------------------------------

    /** 受伤前：任一饰品取消伤害则返回 true，后续饰品不再触发。 */
    public static boolean onInjured(EntityMaid maid, DamageSource source, float damage) {
        if (maid == null || maid.world == null || maid.world.isRemote) return false;
        MaidBaubleInventory inv = maid.getMaidBauble();
        for (int i = 0; i < inv.getSizeInventory(); i++) {
            ItemStack stack = inv.getStackInSlot(i);
            if (stack.isEmpty()) continue;
            MaidBaubleEffect effect = get(stack);
            if (effect != null && effect.onInjured(maid, stack, source, damage)) {
                // 成就：饰品实际挡下伤害时才算「使用」
                String ach = effect instanceof NimbleFabricBauble
                        ? MaidAchievements.USE_NIMBLE_FABRIC
                        : MaidAchievements.USE_PROTECT_BAUBLE;
                MaidAchievements.triggerForOwner(maid, ach);
                return true;
            }
        }
        return false;
    }

    /** 致命伤前：任一饰品取消死亡则返回 true。 */
    public static boolean onDeath(EntityMaid maid, DamageSource source) {
        if (maid == null || maid.world == null || maid.world.isRemote) return false;
        MaidBaubleInventory inv = maid.getMaidBauble();
        for (int i = 0; i < inv.getSizeInventory(); i++) {
            ItemStack stack = inv.getStackInSlot(i);
            if (stack.isEmpty()) continue;
            MaidBaubleEffect effect = get(stack);
            if (effect != null && effect.onDeath(maid, stack, source)) {
                MaidAchievements.triggerForOwner(maid, MaidAchievements.USE_UNDEAD_BAUBLE);
                return true;
            }
        }
        return false;
    }

    /** 服务端每 tick：逐格调用 onTick，效果类自行节流。 */
    public static void onTick(EntityMaid maid) {
        if (maid == null || maid.world == null || maid.world.isRemote) return;
        MaidBaubleInventory inv = maid.getMaidBauble();
        if (inv.isEmpty()) return;
        for (int i = 0; i < inv.getSizeInventory(); i++) {
            ItemStack stack = inv.getStackInSlot(i);
            if (stack.isEmpty()) continue;
            MaidBaubleEffect effect = get(stack);
            if (effect != null) {
                effect.onTick(maid, stack);
                // 成就：磁铁 / 无线 IO 饰品生效（一次性标记，避免每 tick 触发）
                if (effect instanceof ItemMagnetBauble) {
                    triggerOnce(maid, "ach_magnet", MaidAchievements.USE_ITEM_MAGNET_BAUBLE);
                } else if (effect instanceof WirelessIOBauble) {
                    triggerOnce(maid, "ach_wireless", MaidAchievements.USE_WIRELESS_IO);
                }
            }
        }
    }

    /** 用女仆持久化 NBT 标记保证某个一次性成就只触发一次。 */
    private static void triggerOnce(EntityMaid maid, String tag, String event) {
        net.minecraft.nbt.NBTTagCompound data = maid.getEntityData();
        if (data.getBoolean(tag)) return;
        data.setBoolean(tag, true);
        MaidAchievements.triggerForOwner(maid, event);
    }

    /** 好感度等级变化：逐格通知饰品（对齐 26.1 FavorabilityManager#onFavorabilityLevelChange）。 */
    public static void onFavorabilityLevelChange(EntityMaid maid, int oldLevel, int newLevel) {
        if (maid == null || maid.world == null || maid.world.isRemote) return;
        MaidBaubleInventory inv = maid.getMaidBauble();
        for (int i = 0; i < inv.getSizeInventory(); i++) {
            ItemStack stack = inv.getStackInSlot(i);
            if (stack.isEmpty()) continue;
            MaidBaubleEffect effect = get(stack);
            if (effect != null) {
                effect.onFavorabilityLevelChange(maid, stack, oldLevel, newLevel);
            }
        }
    }

    /** 是否静音（任一 mute 饰品即静音）。 */
    public static boolean isMuted(EntityMaid maid) {
        if (maid == null) return false;
        MaidBaubleInventory inv = maid.getMaidBauble();
        for (int i = 0; i < inv.getSizeInventory(); i++) {
            ItemStack stack = inv.getStackInSlot(i);
            if (stack.isEmpty()) continue;
            MaidBaubleEffect effect = get(stack);
            if (effect != null && effect.mutes(maid, stack)) return true;
        }
        return false;
    }
}
