package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.MaidSleeping;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.Entity;
import net.minecraft.util.EnumFacing;

/** Entity-space sleep transform shared by the model and its equipment layers. */
final class MaidBedPose {
    private MaidBedPose() {}

    static boolean apply(EntityMaid maid, float modelScale) {
        if (maid.deathTime > 0 || !maid.isInBed() || !MaidSleeping.isInBed(maid)) return false;
        Entity seat = maid.getRidingEntity();
        // BlockMaidBed places this seat at the seam and points it towards the foot.
        // The seat yaw is in the vanilla entity spawn packet, including on chunk reload.
        EnumFacing head = seat.getHorizontalFacing().getOpposite();
        // Upstream MaidBedTask anchors the sleeper at the pillow centre, Y + 0.8.
        // LivingEntityRenderer then backs up by standing eye height minus 0.1.
        double alongBed = 0.5D - (maid.getEyeHeight() - 0.1D);
        double lift = 0.8D - (0.5625D + seat.getMountedYOffset() + maid.getYOffset());
        GlStateManager.translate(head.getXOffset() * alongBed / modelScale, lift / modelScale,
                head.getZOffset() * alongBed / modelScale);
        GlStateManager.rotate(-head.getHorizontalAngle(), 0.0F, 1.0F, 0.0F);
        GlStateManager.rotate(90.0F, 1.0F, 0.0F, 0.0F);
        return true;
    }
}
