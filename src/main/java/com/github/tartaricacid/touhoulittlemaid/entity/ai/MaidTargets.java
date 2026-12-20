package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.TargetClaims;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.WeakHashMap;

/** 仅记录不可变方块坐标、实体 UUID 和世界总 tick，不持有实体或世界引用。 */
public final class MaidTargets {
    private static final WeakHashMap<World, TargetClaims<Object>> WORLDS = new WeakHashMap<>();

    private MaidTargets() {}

    private static boolean availableKey(EntityMaid maid, Object key) {
        if (maid.world == null || maid.world.isRemote) return true;
        var claims = WORLDS.get(maid.world);
        return claims == null || claims.available(maid.getUniqueID(), key, maid.world.getTotalWorldTime());
    }

    public static boolean available(EntityMaid maid, BlockPos pos) {
        return availableKey(maid, pos);
    }

    public static boolean available(EntityMaid maid, Entity entity) {
        return availableKey(maid, entity.getUniqueID());
    }

    private static boolean takeKey(EntityMaid maid, Object key) {
        if (maid.world == null || maid.world.isRemote) return false;
        return WORLDS.computeIfAbsent(maid.world, ignored -> new TargetClaims<>())
                .take(maid.getUniqueID(), key, maid.world.getTotalWorldTime());
    }

    public static boolean take(EntityMaid maid, BlockPos pos) {
        return takeKey(maid, pos.toImmutable());
    }

    public static boolean take(EntityMaid maid, Entity entity) {
        return takeKey(maid, entity.getUniqueID());
    }

    public static void release(EntityMaid maid) {
        if (maid.world == null || maid.world.isRemote) return;
        var claims = WORLDS.get(maid.world);
        if (claims != null) claims.release(maid.getUniqueID());
    }
}
