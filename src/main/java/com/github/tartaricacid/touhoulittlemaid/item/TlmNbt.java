package com.github.tartaricacid.touhoulittlemaid.item;

import com.github.tartaricacid.touhoulittlemaid.registry.MaidItems;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

/**
 * <b>TLM 物品 NBT 命名空间隔离层</b> —— 修复「多模组环境下物品变错误」。
 *
 * <p><b>问题背景</b>：1.12.2 的 NBT 键是纯字符串、<b>没有命名空间</b>。旧实现把
 * {@code MaidInfo} / {@code StoredMaid} / {@code MaidName} / {@code Count} /
 * {@code Dim} 这些通用键直接写在 ItemStack tag 的<b>根级</b>。多模组共存时：
 * <ul>
 *   <li>别的模组物品若恰好有同名键（尤其 {@code Count} 与原版 ItemStack 外层序列化键
 *       同名），会被 {@link MaidStore#hasMaid} 误判成「装着女仆的物品」，进而被祭坛
 *       消耗、卷轴列举、凿子雕刻 —— 这就是用户看到的「物品变错误」；</li>
 *   <li>本模组写的通用键也会被别的模组误读 / 覆盖；</li>
 *   <li>{@code setTagCompound(new NBTTagCompound())} 会抹掉根级已有的
 *       {@code ForgeCaps}（其它模组挂在该物品上的 Capability）和别人写入的数据。</li>
 * </ul>
 *
 * <p><b>上游 26.1 的做法</b>：所有物品数据走注册到 {@code touhou_little_maid:}
 * 命名空间的 {@code DataComponentType}，且每个 setter 都有 {@code stack.is(...)}
 * 类型守卫 —— DataComponent 的键天然带命名空间，不可能被别的模组的同名 NBT 命中。
 *
 * <p><b>本层的 1.12.2 等价实现</b>：
 * <ol>
 *   <li>所有 TLM 物品数据写进唯一子标签 {@value #ROOT}，与根级其它模组数据物理隔离；</li>
 *   <li>写入时用 {@link #rootForWrite} 在<b>现有</b> tag 上挂子标签，绝不整体覆盖，
 *       保住 ForgeCaps 与别的模组键；</li>
 *   <li>{@link #isStoreItem} 提供物品类型守卫，非白名单物品一律不认；</li>
 *   <li>读取「新键优先、旧根键兼容」，老存档/老石板不破坏（迁移路径）。</li>
 * </ol>
 */
public final class TlmNbt {

    /** 所有 TLM 物品数据的唯一命名空间根；带前缀，绝不与通用键冲突。 */
    public static final String ROOT = "TLMItemData";

    /** 其它模组挂在本物品上的能力数据键；收纳女仆时必须剔除，避免跨模组反序列化失败。 */
    public static final String FORGE_CAPS = "ForgeCaps";

    private TlmNbt() {}

    /** 该物品是否是本模组「能装女仆」的白名单物品（对齐上游 stack.is(...) 守卫）。 */
    public static boolean isStoreItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        Item item = stack.getItem();
        return item == MaidItems.PHOTO || item == MaidItems.FILM
                || item == MaidItems.SMART_SLAB_HAS_MAID
                || item == MaidItems.SMART_SLAB_INIT;
    }

    /** 该物品是否属于 TLM 家族（用于罗盘/铃铛/卷轴等自身数据的守卫）。 */
    public static boolean isTlmItem(ItemStack stack, Item... allowed) {
        if (stack == null || stack.isEmpty()) return false;
        Item item = stack.getItem();
        for (Item a : allowed) {
            if (item == a) return true;
        }
        return false;
    }

    /**
     * 取命名空间子标签用于<b>写入</b>：在现有 tag 上挂，不整体覆盖。
     * 这样别的模组写在根级的键、以及 {@value #FORGE_CAPS} 都得以保留。
     */
    public static NBTTagCompound rootForWrite(ItemStack stack) {
        NBTTagCompound tag = stack.getTagCompound();
        if (tag == null) {
            tag = new NBTTagCompound();
            stack.setTagCompound(tag);
        }
        NBTTagCompound ns = tag.getCompoundTag(ROOT);
        // getCompoundTag 在键不存在时返回一个新的空 compound，但不会自动挂回去，
        // 因此总是显式 setTag 一次，确保子标签真正落到根 tag 上。
        tag.setTag(ROOT, ns);
        return ns;
    }

    /** 取命名空间子标签用于<b>读取</b>；不存在返回 {@code null}，不创建空标签。 */
    public static NBTTagCompound rootForRead(ItemStack stack) {
        if (stack == null || !stack.hasTagCompound()) return null;
        NBTTagCompound tag = stack.getTagCompound();
        return tag.hasKey(ROOT, 10) ? tag.getCompoundTag(ROOT) : null;
    }

    /**
     * 迁移读：优先从命名空间子标签读 compound 键；没有则回落根级旧键。
     * 借此老存档 / 老石板（根级 {@code MaidInfo}/{@code StoredMaid}）仍可用。
     */
    public static NBTTagCompound readMigrated(ItemStack stack, String newKey, String... legacyKeys) {
        NBTTagCompound ns = rootForRead(stack);
        if (ns != null && ns.hasKey(newKey, 10)) return ns.getCompoundTag(newKey);
        if (!stack.hasTagCompound()) return null;
        NBTTagCompound root = stack.getTagCompound();
        for (String old : legacyKeys) {
            if (root.hasKey(old, 10)) return root.getCompoundTag(old);
        }
        return null;
    }

    /** 迁移读字符串：命名空间优先，回落根级旧键。 */
    public static String readStringMigrated(ItemStack stack, String newKey, String... legacyKeys) {
        NBTTagCompound ns = rootForRead(stack);
        if (ns != null && ns.hasKey(newKey, 8)) return ns.getString(newKey);
        if (!stack.hasTagCompound()) return "";
        NBTTagCompound root = stack.getTagCompound();
        for (String old : legacyKeys) {
            if (root.hasKey(old, 8)) return root.getString(old);
        }
        return "";
    }
}
