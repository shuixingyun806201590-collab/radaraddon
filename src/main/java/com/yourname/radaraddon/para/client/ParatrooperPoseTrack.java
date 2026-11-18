package com.yourname.radaraddon.para.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.para.ParaJumpPoses;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** PA-3 card 3.7, client: one paratrooper's pose state for ParatrooperPoses. Render thread. Top-level. */
@OnlyIn(Dist.CLIENT)
public final class ParatrooperPoseTrack {
    /** The pose shown (ParaJumpPoses.NONE..CANOPY), -1 before the first tick. */
    int pose = -1;
    /** Game tick the pose began (EXIT: the first tick off the carrier). */
    long since;
    /** Last game tick stepped, -1 before the first. */
    long tick = -1;
    /** Last game tick he was seen aboard (riding a carrier or a troop seat), -1 never. */
    long onCarrierAt = -1;
    /** His renderer's own drop at the last tick stepped (the troop seat's, else 0); NaN not known. */
    float lastOwnDrop = Float.NaN;
    /** The shown pose at the last tick and the one before it (drawn between them). */
    final float[] shown = ParaJumpPoses.blank(), prev = ParaJumpPoses.blank();
    /** The model's own values, read each frame before any are overridden. */
    final float[] model = new float[ParaJumpPoses.N];
    /** The pose stepped towards this tick, and ParatrooperPoses.body's answer - reused (review 8.8 A1). */
    final float[] target = new float[ParaJumpPoses.N], body = new float[4];
    /**
     * ParatrooperBodyPose, his draw now: the pose-stack entry his body pose changed in place (null: none changed) and
     * what it held before, put back after he is drawn.
     */
    PoseStack.Pose drawnOn;
    final Matrix4f drawnPose = new Matrix4f();
    final Matrix3f drawnNormal = new Matrix3f();
}
