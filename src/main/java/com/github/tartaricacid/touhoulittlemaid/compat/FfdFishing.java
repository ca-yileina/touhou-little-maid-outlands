package com.github.tartaricacid.touhoulittlemaid.compat;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.bridge.FarmersFutureDelight;
import java.lang.reflect.Method;
import net.minecraft.entity.projectile.EntityFishHook;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.fml.common.Loader;

/** FFD's open-water loot condition requires a vanilla fish hook at the water source. */
public final class FfdFishing {
    private static final Method CALCULATE = findOpenWaterCheck();

    private FfdFishing() {}

    private static Method findOpenWaterCheck() {
        if (!Loader.isModLoaded(FarmersFutureDelight.MOD_ID)) return null;
        try {
            return Class.forName("xy177.farmersfuturedelight.common.FFDFishing")
                .getMethod("calculate", World.class, BlockPos.class);
        } catch (ClassNotFoundException | NoSuchMethodException oldVersion) {
            return null;
        } catch (LinkageError e) {
            TouhouLittleMaid.LOGGER.warn("FFD open-water integration is unavailable", e);
            return null;
        }
    }

    public static boolean isAvailable() {
        return CALCULATE != null;
    }

    public static boolean isOpen(World world, BlockPos water) {
        if (CALCULATE == null) return true;
        try {
            return (boolean) CALCULATE.invoke(null, world, water);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Unable to evaluate FFD fishing water", e);
        }
    }

    public static EntityFishHook makeLootHook(WorldServer world, BlockPos water, boolean stayedOpen) {
        // EntityFishHook assigns its owner's active rod on construction. Keep the shared
        // Forge fake player's existing rod intact; this local loot context is never spawned.
        FakePlayer angler = FakePlayerFactory.getMinecraft(world);
        EntityFishHook previous = angler.fishEntity;
        EntityFishHook lootHook;
        try {
            lootHook = new EntityFishHook(world, angler);
        } finally {
            angler.fishEntity = previous;
        }
        // Vanilla Entity#getPosition rounds Y up by half a block. Anchor the condition
        // in the source occupied by our float, independently of its animated surface Y.
        lootHook.setPosition(water.getX() + 0.5D, water.getY() + 0.25D, water.getZ() + 0.5D);
        lootHook.getEntityData().setBoolean("FFDOpenWater", stayedOpen);
        return lootHook;
    }
}
