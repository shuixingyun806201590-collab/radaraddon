package com.yourname.radaraddon.client.director;

import com.yourname.radaraddon.client.vehcam.VehicleCamRules;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/** One solver per shot. Its clock is the export frame index, not the game or wall clock. */
final class DirectorCamera {
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 RIGHT = new Vec3(1, 0, 0);
    private DirectorActor follow, target;
    private boolean seen;
    private Vec3 offset;
    private DirectorPose last;
    private double lastTick = Double.NaN, missingSec, clearance = 1, hold;

    // Resolve the subject before collision tests so the first ray of a distant cut has real terrain.
    Vec3 subject(DirectorShot shot, DirectorTake take, double tick) {
        String id=shot.lens().lookAtEntity();
        if(id==null) return shot.lens().lookAt();
        var actor=take.actor(id,tick);
        if(actor==null) actor=last==null?take.first(id,shot):target;
        return actor==null?shot.lens().lookAt():actor.focus();
    }

    DirectorPose solve(DirectorShot shot, DirectorTake take, double tick, Minecraft mc, int fps) {
        if (lastTick == tick) return last;
        DirectorLens lens = shot.lens();
        double dt = last == null ? 1.0 / fps : (tick - lastTick) / 20;
        DirectorJson.check(dt > 0, "镜头采样时间倒退");
        lastTick = tick;
        double amount = lens.tauSec() == 0 ? 1 : -Math.expm1(-dt / lens.tauSec());
        Vec3 eye;
        if (lens.dollyStart() != null) {
            double u = Math.max(0, Math.min(1, (tick - shot.startTick()) / (shot.endTick() - shot.startTick())));
            // Fast, mostly linear line pass. The final pullback gently eases at both ends.
            if (lens.archetype().equals("aftermath_pullback")) u = u * u * (3 - 2 * u);
            eye = lens.dollyStart().lerp(lens.dollyEnd(), u);
        } else if (lens.anchor() != null) {
            eye = lens.anchor();
        } else {
            DirectorActor sample = take.actor(lens.followEntity(), tick);
            if (sample != null) {
                follow = sample;
                seen = true;
                missingSec = 0;
            } else if (last == null) {
                // A bridge may start before spawn. Frame its launch point, never the world origin.
                follow = take.first(lens.followEntity(), shot);
            } else if (seen) missingSec += dt;

            Vec3 center = follow == null ? lens.lookAt() : follow.focus();
            Vec3 local = follow != null && lens.avoidOcclusion()
                    ? take.outside(follow, lens.localOffset()) : lens.localOffset();
            Vec3 arm = follow == null ? local : follow.offset(local);
            if (lens.archetype().equals("projectile_bridge") && follow != null) {
                arm = tailArm(follow, lens.localOffset());
                // Ease away from the last recorded position, never fly through the impact.
                double exit = 1 - Math.exp(-missingSec / .28);
                arm = arm.scale(1 + .6 * exit).add(0, exit * 1.4, 0);
            }
            // Smooth in the subject frame. Absolute smoothing would lag a fast projectile by tens of blocks.
            offset = offset == null ? arm : offset.lerp(arm, amount);
            eye = center.add(offset);
        }

        String id = lens.lookAtEntity();
        if (id != null) {
            if (id.equals(lens.followEntity())) target = follow;
            else {
                DirectorActor sample = take.actor(id, tick);
                if (sample != null) target = sample;
                else if (last == null) target = take.first(id, shot);
            }
        }
        Vec3 focus = target == null ? lens.lookAt() : target.focus();
        if (focus == null) throw new IllegalArgumentException("焦点轨迹缺失 " + shot.camId());
        // Bound terrain work before traversing user-authored distant coordinates.
        if (eye.distanceToSqr(focus) > 2048.0 * 2048.0 && lens.avoidOcclusion())
            throw new IllegalArgumentException("机位与焦点相距超过 2048 格，长焦远景请关闭 avoidOcclusion");
        if (lens.avoidOcclusion() && mc != null && VS2ReflectionHelper.isLiveMinecraftLevel(mc.level))
            eye = clip(focus, eye, dt, mc, DirectorCamera::terrain);

        Vec3 delta = focus.subtract(eye);
        if (delta.lengthSqr() < 1e-8) {
            if (last != null) return last;
            throw new IllegalArgumentException("机位与焦点重合 " + shot.camId());
        }
        float yaw = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
        float pitch = (float) Math.toDegrees(Math.atan2(-delta.y, Math.hypot(delta.x, delta.z)));
        if (last != null) {
            yaw = DirectorActor.angle(last.yaw(), yaw, amount);
            pitch = DirectorActor.angle(last.pitch(), pitch, amount);
        }
        last = new DirectorPose(eye, yaw, pitch, lens.rollDeg(), lens.fov());
        return last;
    }

    private static Vec3 tailArm(DirectorActor actor, Vec3 local) {
        if (actor.vel().lengthSqr() < 1e-6) return actor.offset(local);
        Vec3 forward = actor.vel().normalize();
        Vec3 side = UP.cross(forward);
        // Near vertical, keep a stable roll reference from the recorded pose.
        if (side.lengthSqr() < 1e-5) return actor.offset(local);
        side = side.normalize();
        return side.scale(local.x).add(forward.cross(side).scale(local.y)).add(forward.scale(local.z));
    }

    /** Track the allowed fraction, not distance. Otherwise a clear pullback would stall after every inward step. */
    Vec3 clip(Vec3 focus, Vec3 eye, double dt, Minecraft mc, DirectorRay ray) {
        Vec3 delta = eye.subtract(focus);
        double length = delta.length();
        if (length < .001) return eye;
        Vec3 out = delta.scale(1 / length);
        Vec3 side = UP.cross(out);
        side = side.lengthSqr() < 1e-6 ? RIGHT : side.normalize();
        Vec3 up = out.cross(side);
        double allowed = 1;
        for (int i = 0; i < 5; i++) {
            Vec3 shift = i == 0 ? Vec3.ZERO : (i <= 2 ? side : up)
                    .scale((i % 2 == 1 ? 1 : -1) * VehicleCamRules.RAY_SPREAD);
            double hit = ray.distance(mc, focus.add(shift), eye.add(shift));
            if (hit < Double.POSITIVE_INFINITY)
                allowed = Math.min(allowed, Math.max(.01, hit - VehicleCamRules.CLIP_MARGIN) / length);
        }
        if (allowed == 1 && clearance == 1) return eye;
        double[] next = VehicleCamRules.clip(clearance, hold, allowed, dt);
        clearance = next[0];
        hold = next[1];
        return focus.add(delta.scale(clearance));
    }

    private static double terrain(Minecraft mc, Vec3 a, Vec3 b) {
        // Use loaded world blocks. A live VS hull at a different time must not occlude its recorded pose.
        var hit = WorldShipRayClip.clipWorldBlock(mc.level, a, b);
        // Ground impacts and actors' feet can place a peripheral ray just inside the floor.
        // Seek the next surface after the origin block instead of snapping into that block.
        if (hit != null && hit.isInside() && a.distanceToSqr(b) > 1)
            hit = WorldShipRayClip.clipWorldBlock(mc.level, a.add(b.subtract(a).normalize()), b);
        return hit == null ? Double.POSITIVE_INFINITY : a.distanceTo(hit.getLocation());
    }
}

@FunctionalInterface
interface DirectorRay {
    double distance(Minecraft mc, Vec3 from, Vec3 to);
}
