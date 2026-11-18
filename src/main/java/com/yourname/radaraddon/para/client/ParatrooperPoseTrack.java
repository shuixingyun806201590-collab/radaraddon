package com.yourname.radaraddon.para.client;

import com.yourname.radaraddon.para.ParaJumpPoses;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** PA-3 card 3.7, client: one paratrooper's pose state for ParatrooperPoses. Render thread. Top-level. */
@OnlyIn(Dist.CLIENT)
public final class ParatrooperPoseTrack {
    /** The pose shown (ParaJumpPoses.NONE..CANOPY), -1 before the first tick. */
    int pose = -1;
    /** Game tick the pose began (EXIT: the first tick off the carrier). */
    long since;
    /** Last game tick stepped, -1 before the first. */
    long tick = -1;
    /** Last game tick he was seen riding a carrier, -1 never. */
    long onCarrierAt = -1;
    /** The shown pose at the last tick and the one before it (drawn between them). */
    final float[] shown = ParaJumpPoses.blank(), prev = ParaJumpPoses.blank();
    /** The model's own values, read each frame before any are overridden. */
    final float[] model = new float[ParaJumpPoses.N];
}
