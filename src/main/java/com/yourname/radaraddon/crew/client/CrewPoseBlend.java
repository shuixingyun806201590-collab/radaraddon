package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.crew.CrewMember;
import net.minecraft.client.model.geom.ModelPart;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * CREW-P1c (user 11-17: "still a bit choppy"): the client eases from one route pose to the next instead of snapping - limbs,
 * head, the body's lean and its drop (kneel / crouch) blend over {@link #BLEND_TICKS} from wherever they were when the pose
 * byte changed. Continuous animation inside one pose (walking, the reach swing) is not damped. Per entity, client thread only,
 * weak keys (an unloaded crew member leaves no state). Top-level (render data type).
 */
public final class CrewPoseBlend {
    static final float BLEND_TICKS = 4F;
    /** head x, right arm x y z, left arm x y z, right leg x z, left leg x z */
    static final int N = 11;

    private static final Map<CrewMember, CrewPoseBlend> STATE = new WeakHashMap<>();

    byte pose = -1;
    float changeAge;
    final float[] from = new float[N], last = new float[N];
    float dropFrom, leanFrom, lastDrop, lastLean;
    boolean have;

    static CrewPoseBlend of(CrewMember m) {
        return STATE.computeIfAbsent(m, k -> new CrewPoseBlend());
    }

    /** Call once per frame before the drop / lean / limbs are used; notes a pose change at {@code age}. */
    void frame(byte now, float age) {
        if (now == pose) return;
        if (have) {
            System.arraycopy(last, 0, from, 0, N);
            dropFrom = lastDrop;
            leanFrom = lastLean;
        }
        pose = now;
        changeAge = age;
    }

    /** 0..1 eased progress of the current blend (1 = done or nothing to blend from). */
    float weight(float age) {
        if (!have) return 1F;
        float u = (age - changeAge) / BLEND_TICKS;
        if (u >= 1F) return 1F;
        if (u <= 0F) return 0F;
        return u * u * (3F - 2F * u);
    }

    float drop(float target, float age) {
        float w = weight(age);
        lastDrop = dropFrom + (target - dropFrom) * w;
        return lastDrop;
    }

    float lean(float target, float age) {
        float w = weight(age);
        lastLean = leanFrom + (target - leanFrom) * w;
        return lastLean;
    }

    /** Blend the model's parts (already set to the target pose) from the pose before; remembers the result. */
    void limbs(ModelPart head, ModelPart hat, ModelPart ra, ModelPart la, ModelPart rl, ModelPart ll, float age) {
        float[] t = {head.xRot, ra.xRot, ra.yRot, ra.zRot, la.xRot, la.yRot, la.zRot, rl.xRot, rl.zRot, ll.xRot, ll.zRot};
        float w = weight(age);
        if (w < 1F) for (int i = 0; i < N; i++) t[i] = from[i] + (t[i] - from[i]) * w;
        head.xRot = t[0];
        hat.xRot = t[0];
        ra.xRot = t[1]; ra.yRot = t[2]; ra.zRot = t[3];
        la.xRot = t[4]; la.yRot = t[5]; la.zRot = t[6];
        rl.xRot = t[7]; rl.zRot = t[8];
        ll.xRot = t[9]; ll.zRot = t[10];
        System.arraycopy(t, 0, last, 0, N);
        have = true;
    }

    /** Riding (seated): no blend state kept (the riding pose is vanilla). */
    static void forget(CrewMember m) {
        STATE.remove(m);
    }
}
