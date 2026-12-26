package com.yourname.radaraddon.client.director;

import com.google.gson.JsonObject;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.client.director.DirectorJson.*;

record DirectorLens(String archetype, Vec3 dollyStart, Vec3 dollyEnd, Vec3 anchor, String followEntity,
                    Vec3 localOffset, String lookAtEntity, Vec3 lookAt, float fov, float rollDeg,
                    double tauSec, boolean avoidOcclusion) {
    static DirectorLens parse(JsonObject o) {
        String kind = text(o, "archetype");
        Vec3 a = null, b = null, fixed = null, offset = null;
        String follow = null;
        switch (kind) {
            case "lineup_flyby", "aftermath_pullback" -> {
                a = vector(o, "dollyStart", 30_000_000);
                b = vector(o, "dollyEnd", 30_000_000);
            }
            case "cpa_whip_pass" -> fixed = vector(o, "anchor", 30_000_000);
            case "intent_closeup", "lead_chase_dutch", "projectile_bridge" -> {
                follow = text(o, "followEntity");
                offset = vector(o, "localOffset", 512);
            }
            default -> throw new IllegalArgumentException("未知镜头 " + kind);
        }
        Vec3 point = o.has("lookAt") ? vector(o, "lookAt", 30_000_000) : null;
        String target = o.has("lookAtEntity") ? text(o, "lookAtEntity") : point == null ? follow : null;
        check(target != null || point != null, "lookAt / lookAtEntity");
        boolean whip = kind.equals("cpa_whip_pass");
        return new DirectorLens(kind, a, b, fixed, follow, offset, target, point,
                (float) number(o, "fov", 10, 150, whip ? 74 : 64),
                (float) number(o, "rollDeg", -8, 8, kind.equals("lead_chase_dutch") ? 6 : 0),
                number(o, "smoothTauSec", 0, 5, whip ? .08 : .15),
                !o.has("avoidOcclusion") || bool(o, "avoidOcclusion"));
    }
}
