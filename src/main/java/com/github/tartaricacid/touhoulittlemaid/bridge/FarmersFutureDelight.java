package com.github.tartaricacid.touhoulittlemaid.bridge;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.registry.ForgeRegistries;

import javax.annotation.Nullable;
import java.lang.reflect.Method;

public final class FarmersFutureDelight {
    public static final String MOD_ID = "farmers_future_delight";
    private static Method setHoneyLevel;

    private FarmersFutureDelight() { }

    @Nullable
    public static Item item(String path) {
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(MOD_ID, path));
        return item == Items.AIR ? null : item;
    }

    /** Check individual registries: FFD has per-feature registration switches. */
    public static boolean enableHoneyHarvest() {
        if (!Loader.isModLoaded(MOD_ID) || item("honey_bottle") == null || item("honeycomb") == null) return false;
        if (!ForgeRegistries.BLOCKS.containsKey(new ResourceLocation(MOD_ID, "beehive"))
                && !ForgeRegistries.BLOCKS.containsKey(new ResourceLocation(MOD_ID, "bee_nest"))) return false;
        try {
            Class<?> type = Class.forName("xy177.farmersfuturedelight.common.tile.TileEntityBeehive");
            setHoneyLevel = type.getMethod("setHoneyLevel", int.class);
            return true;
        } catch (ReflectiveOperationException | LinkageError ex) {
            TouhouLittleMaid.LOGGER.warn("Could not enable FFD beehive integration", ex);
            return false;
        }
    }

    public static boolean isHive(@Nullable TileEntity tile) {
        return setHoneyLevel != null && setHoneyLevel.getDeclaringClass().isInstance(tile);
    }

    public static boolean emptyHive(TileEntity hive) {
        if (!isHive(hive)) return false;
        try {
            // FFD persists this field on its tile; setBlockState alone would refill it next tick.
            setHoneyLevel.invoke(hive, 0);
            return true;
        } catch (ReflectiveOperationException ex) {
            setHoneyLevel = null;
            TouhouLittleMaid.LOGGER.warn("Could not update FFD hive honey level", ex);
            return false;
        }
    }
}
