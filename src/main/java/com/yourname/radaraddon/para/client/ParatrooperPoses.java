package com.yourname.radaraddon.para.client;

import com.yourname.radaraddon.para.ParaCarrierEntity;
import com.yourname.radaraddon.para.ParaJumpAct;
import com.yourname.radaraddon.para.ParaJumpPoses;
import com.yourname.radaraddon.para.ParatrooperEntity;
import com.yourname.radaraddon.parachute.ParachuteEntity;
import com.yourname.radaraddon.crew.CrewSeatEntity;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.Map;
import java.util.WeakHashMap;

import static com.yourname.radaraddon.para.ParaJumpPoses.*;

/**
 * PA-3 card 3.7, client: each paratrooper's jump pose. Called last in ParatrooperModel.setupAnim (one line). Per trooper:
 * which pose (the synced JUMP_ACT, else worked out - ParaJumpPoses.which) and since when (a pose first seen mid-way plays
 * from its start), and the shown pose following the target at most ParaJumpPoses.MAX_STEP a tick (ParaJumpPoses.step),
 * stepped once a game tick and drawn between the last two ticks. The model's own values (vanilla / the carrier's walk /
 * PC-7's canopy pose) are read each frame before any are overridden: a joint the pose leaves alone stays the model's,
 * one taken or handed back starts from it. The whole-body part goes to ParatrooperBodyPose ({@link #body}). Weak per
 * entity, cleared on logout. Client only, render thread. Top-level.
 */
@OnlyIn(Dist.CLIENT)
public final class ParatrooperPoses {
    private ParatrooperPoses() {}

    /** Ticks a trooper's pose may catch up at once (off screen longer: started afresh from now). */
    static final int MAX_CATCH_UP = 20;

    private static final Map<ParatrooperEntity, ParatrooperPoseTrack> TRACKS = new WeakHashMap<>();

    public static void apply(ParatrooperModel m, ParatrooperEntity t, float age) {
        ParatrooperPoseTrack k = TRACKS.computeIfAbsent(t, e -> new ParatrooperPoseTrack());
        read(m, t, k.model);
        advance(t, k, t.level().getGameTime());
        // user 11-18: hooked up / in the door on his carrier - the cable draws his line before he is on it (at the door)
        if ((k.pose == HOOK_UP || k.pose == IN_DOOR) && t.getVehicle() instanceof ParaCarrierEntity c) {
            com.yourname.radaraddon.client.StaticLineCabinHooks.show(t.level(), t, c.blockPosition());
        }
        float pt = age - (float) Math.floor(age);
        for (int i = 0; i < JOINTS; i++) {
            float v = shown(k, i, pt);
            if (!Float.isNaN(v)) {
                set(m, i, v);
            }
        }
        m.hat.copyFrom(m.head);
    }

    /**
     * {lean, roll, drop, pivot} to draw now, or null when the body is the renderer's own (all left to it). His own buffer
     * (review 8.8 A1), written again by the next call for him.
     */
    public static float[] body(ParatrooperEntity t, float pt) {
        ParatrooperPoseTrack k = TRACKS.get(t);
        if (k == null) {
            return null;
        }
        float lean = shown(k, LEAN, pt), roll = shown(k, ROLL, pt), drop = shown(k, DROP, pt), pivot = shown(k, PIVOT, pt);
        if (Float.isNaN(lean) && Float.isNaN(roll) && Float.isNaN(drop)) {
            return null;
        }
        float[] b = k.body;
        b[0] = nz(lean);
        b[1] = nz(roll);
        b[2] = ParaJumpPoses.bodyDrop(drop, ownDrop(t));        // on top of the seat's drop, not as well as it
        b[3] = Float.isNaN(pivot) ? 0.75F : pivot;
        return b;
    }

    /** His pose state (ParatrooperBodyPose), or null if he has not been drawn yet. */
    static ParatrooperPoseTrack track(ParatrooperEntity t) {
        return TRACKS.get(t);
    }

    /** The pose being shown (for probes / logs), or -1 if none seen. */
    public static int pose(ParatrooperEntity t) {
        ParatrooperPoseTrack k = TRACKS.get(t);
        return k == null ? -1 : k.pose;
    }

    public static void clear() {
        TRACKS.clear();
    }

    /** The synced act as a pose here. */
    static int fromAct(byte act) {
        return switch (act) {
            case ParaJumpAct.STAND_UP -> STAND_UP;
            case ParaJumpAct.HOOK_UP -> HOOK_UP;
            case ParaJumpAct.IN_DOOR -> IN_DOOR;
            case ParaJumpAct.LAND_ROLL -> LAND_ROLL;
            case ParaJumpAct.GATHER -> GATHER;
            case ParaJumpAct.CLIMB -> CLIMB;
            default -> NONE;
        };
    }

    static void advance(ParatrooperEntity t, ParatrooperPoseTrack k, long now) {
        if (k.tick < 0 || now - k.tick > MAX_CATCH_UP || now < k.tick) {
            k.tick = now - 1;
            k.lastOwnDrop = Float.NaN;                      // where he was drawn before is not known
        }
        while (k.tick < now) {
            k.tick++;
            // in his troop seat he is aboard too: sitting down off his carrier is not going out of the door (EXIT)
            boolean aboard = t.getVehicle() instanceof ParaCarrierEntity || t.getVehicle() instanceof CrewSeatEntity;
            if (aboard) {
                k.onCarrierAt = k.tick;
            }
            int off = k.onCarrierAt < 0 ? -1 : (int) Math.min(Integer.MAX_VALUE, k.tick - k.onCarrierAt - 1);
            int pose = ParaJumpPoses.which(fromAct(t.jumpAct()), aboard, t.getVehicle() instanceof ParachuteEntity,
                    t.onGround(), t.getY() - t.yo, aboard ? -1 : off);
            if (pose != k.pose) {
                k.pose = pose;
                k.since = pose == EXIT ? k.onCarrierAt + 1 : k.tick;
            }
            System.arraycopy(k.shown, 0, k.prev, 0, N);
            ParaJumpPoses.step(k.shown, ParaJumpPoses.target(pose, k.tick - k.since, k.tick, k.target), k.model, k.lastOwnDrop);
            k.lastOwnDrop = k.model[DROP];
        }
    }

    /** His renderer's own drop: ParatrooperRenderer lets him down SEATED_DROP in a troop seat. */
    static float ownDrop(ParatrooperEntity t) {
        return t.getVehicle() instanceof CrewSeatEntity ? ParatrooperRenderer.SEATED_DROP : 0.0F;
    }

    /** Slot {@code i} drawn {@code pt} into the tick: between the last two ticks; NaN - the model's. */
    static float shown(ParatrooperPoseTrack k, int i, float pt) {
        float b = k.shown[i], a = k.prev[i];
        if (Float.isNaN(b)) {
            return Float.NaN;
        }
        return Float.isNaN(a) ? b : a + (b - a) * pt;
    }

    /** The model's own values this frame (the body: the seat's drop, nothing else). */
    static void read(ParatrooperModel m, ParatrooperEntity t, float[] out) {
        out[RA_X] = m.rightArm.xRot;
        out[RA_Y] = m.rightArm.yRot;
        out[RA_Z] = m.rightArm.zRot;
        out[LA_X] = m.leftArm.xRot;
        out[LA_Y] = m.leftArm.yRot;
        out[LA_Z] = m.leftArm.zRot;
        out[RL_X] = m.rightLeg.xRot;
        out[RL_Y] = m.rightLeg.yRot;
        out[RL_Z] = m.rightLeg.zRot;
        out[LL_X] = m.leftLeg.xRot;
        out[LL_Y] = m.leftLeg.yRot;
        out[LL_Z] = m.leftLeg.zRot;
        out[HEAD_X] = m.head.xRot;
        out[LEAN] = 0.0F;
        out[ROLL] = 0.0F;
        out[DROP] = ownDrop(t);
        out[PIVOT] = Float.NaN;
    }

    static void set(ParatrooperModel m, int i, float v) {
        ModelPart p = switch (i) {
            case RA_X, RA_Y, RA_Z -> m.rightArm;
            case LA_X, LA_Y, LA_Z -> m.leftArm;
            case RL_X, RL_Y, RL_Z -> m.rightLeg;
            case LL_X, LL_Y, LL_Z -> m.leftLeg;
            default -> m.head;
        };
        switch (i) {
            case RA_X, LA_X, RL_X, LL_X, HEAD_X -> p.xRot = v;
            case RA_Y, LA_Y, RL_Y, LL_Y -> p.yRot = v;
            default -> p.zRot = v;
        }
    }

    static float nz(float v) {
        return Float.isNaN(v) ? 0.0F : v;
    }
}
