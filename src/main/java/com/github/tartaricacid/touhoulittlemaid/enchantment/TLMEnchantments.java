package com.github.tartaricacid.touhoulittlemaid.enchantment;

import com.github.tartaricacid.touhoulittlemaid.registry.MaidItems;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantment.Rarity;
import net.minecraft.enchantment.EnumEnchantmentType;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * <b>御币附魔</b> —— 对齐 26.1.2 {@code EnchantmentKeys} 的 3 个自定义附魔。
 *
 * <p>上游 3 个附魔只可打在御币（{@code GOHEI_ENCHANTABLE = hakurei/sanae_gohei}）上，
 * 女仆 / 玩家持御币弹幕攻击时读等级影响弹道：
 * <ul>
 *   <li>{@code impeding}（max 4，common）：减速被弹幕命中的敌人；</li>
 *   <li>{@code speedy}（max 2，rare）：弹速 ×(等级+1)；</li>
 *   <li>{@code enders_ender}（max 1，very rare）：弹幕能伤末影人（默认弹幕对末影人无效）。</li>
 * </ul>
 *
 * <p>1.12.2 没有 DataPack 附魔定义，用 {@link Enchantment} 子类 + Forge 注册表等价落地；
 * 数值（maxLevel / minCost / anvilCost / rarity）取自上游
 * {@code data/touhou_little_maid/enchantment/*.json}。创造栏附魔书由
 * {@code MaidsCreativeTab#displayAllRelevantItems} 加入。
 *
 * @upstream 26.1 datagen/EnchantmentKeys.java + data/.../enchantment/*.json
 */
@Mod.EventBusSubscriber(modid = com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid.MOD_ID)
public final class TLMEnchantments {

    public static final Enchantment IMPEDING = new GoheiEnchantment(
            "impeding", Rarity.UNCOMMON, 4, 10, 8, 1);
    public static final Enchantment SPEEDY = new GoheiEnchantment(
            "speedy", Rarity.RARE, 2, 25, 10, 2);
    public static final Enchantment ENDERS_ENDER = new GoheiEnchantment(
            "enders_ender", Rarity.VERY_RARE, 1, 20, 0, 4);
    /**
     * build178：对齐上游自机狙的 {@code MULTISHOT}（弩附魔，max 1）。
     * 1.12.2 无弩/MULTISHOT，按同一语义做御币限定附魔：命中时自机狙从 1 发变 3 发小扇形。
     */
    public static final Enchantment MULTISHOT = new GoheiEnchantment(
            "multishot", Rarity.RARE, 1, 20, 0, 4);

    private TLMEnchantments() {}

    /** 御币限定附魔基类：只对两种御币生效，数值可配。 */
    public static class GoheiEnchantment extends Enchantment {
        private final int maxLevel;
        private final int minCost;
        private final int costPerLevel;
        private final int anvilCost;

        GoheiEnchantment(String name, Rarity rarity, int maxLevel,
                         int minCost, int costPerLevel, int anvilCost) {
            super(rarity, EnumEnchantmentType.WEAPON,
                    new EntityEquipmentSlot[]{EntityEquipmentSlot.MAINHAND});
            this.maxLevel = maxLevel;
            this.minCost = minCost;
            this.costPerLevel = costPerLevel;
            this.anvilCost = anvilCost;
            this.setName("touhou_little_maid." + name);
            // 1.12.2 Forge 注册要求 registryName 非空：setName 只写 lang key，
            // 与 registryName 是两个独立字段。漏设会让 ForgeRegistry.add 抛
            // "Can't use a null-name for the registry" NPE，在 preInit 直接崩游戏。
            this.setRegistryName(new net.minecraft.util.ResourceLocation(
                    com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid.MOD_ID, name));
        }

        @Override
        public int getMaxLevel() { return this.maxLevel; }

        @Override
        public int getMinEnchantability(int level) {
            return this.minCost + this.costPerLevel * (level - 1);
        }

        @Override
        public int getMaxEnchantability(int level) {
            return this.getMinEnchantability(level) + this.anvilCost * 8;
        }

        /** 对齐上游 GOHEI_ENCHANTABLE tag：只有御币能打这些附魔。 */
        @Override
        public boolean canApply(ItemStack stack) {
            return isGohei(stack.getItem());
        }

        @Override
        public boolean canApplyAtEnchantingTable(ItemStack stack) {
            return isGohei(stack.getItem());
        }
    }

    /** 物品是否是任一御币。 */
    public static boolean isGohei(Item item) {
        return item == MaidItems.HAKUREI_GOHEI || item == MaidItems.SANAE_GOHEI;
    }

    /** 读御币上的附魔等级（无御币 / 无附魔返回 0）。 */
    public static int level(Enchantment enchantment, ItemStack mainHand) {
        return mainHand == null || mainHand.isEmpty()
                ? 0 : EnchantmentHelper.getEnchantmentLevel(enchantment, mainHand);
    }

    public static int impeding(ItemStack mainHand) { return level(IMPEDING, mainHand); }
    public static int speedy(ItemStack mainHand) { return level(SPEEDY, mainHand); }
    public static int endersEnder(ItemStack mainHand) { return level(ENDERS_ENDER, mainHand); }
    public static int multishot(ItemStack mainHand) { return level(MULTISHOT, mainHand); }

    /** 附魔书 NBT：把附魔写进 ItemEnchantedBook。供创造栏与掉落复用。 */
    public static ItemStack book(Enchantment enchantment) {
        ItemStack book = new ItemStack(net.minecraft.init.Items.ENCHANTED_BOOK);
        net.minecraft.nbt.NBTTagCompound tag = new net.minecraft.nbt.NBTTagCompound();
        net.minecraft.nbt.NBTTagList list = new net.minecraft.nbt.NBTTagList();
        net.minecraft.nbt.NBTTagCompound e = new net.minecraft.nbt.NBTTagCompound();
        e.setShort("id", (short) Enchantment.getEnchantmentID(enchantment));
        e.setShort("lvl", (short) 1);
        list.appendTag(e);
        tag.setTag("StoredEnchantments", list);
        book.setTagCompound(tag);
        return book;
    }

    /** 注册 4 个附魔到 Forge 注册表。本类需在 preInit 注册到事件总线。 */
    @SubscribeEvent
    public static void onRegistry(RegistryEvent.Register<Enchantment> event) {
        event.getRegistry().registerAll(IMPEDING, SPEEDY, ENDERS_ENDER, MULTISHOT);
        // 1.12.2 的附魔 lang 键是 enchantment.<name>（setName 里已含 modid 前缀），
        // 这里仅留出 hook：真正的翻译来自 lang 文件。
    }
}
