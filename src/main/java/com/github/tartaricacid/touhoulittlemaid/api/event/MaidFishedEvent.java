package com.github.tartaricacid.touhoulittlemaid.api.event;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.projectile.MaidFishingHook;
import net.minecraft.item.ItemStack;
import net.minecraft.util.NonNullList;
import net.minecraftforge.fml.common.eventhandler.Cancelable;
import net.minecraftforge.fml.common.eventhandler.Event;

import java.util.List;

/** Posted on the server after the fishing loot roll and before items or XP are awarded.
 * List edits affect the catch. Cancellation discards the catch and still applies getRodDamage(). */
@Cancelable
public class MaidFishedEvent extends Event {
    private final EntityMaid maid;
    private final MaidFishingHook hook;
    private final NonNullList<ItemStack> drops = NonNullList.create();
    private int rodDamage;

    public MaidFishedEvent(List<ItemStack> drops, int rodDamage, EntityMaid maid, MaidFishingHook hook) {
        this.drops.addAll(drops);
        this.maid = maid;
        this.hook = hook;
        damageRodBy(rodDamage);
    }

    public EntityMaid getMaid() { return maid; }
    public MaidFishingHook getHook() { return hook; }
    public NonNullList<ItemStack> getDrops() { return drops; }
    public int getRodDamage() { return rodDamage; }
    public void damageRodBy(int rodDamage) { this.rodDamage = Math.max(0, rodDamage); }
}
