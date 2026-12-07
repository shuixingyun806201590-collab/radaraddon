package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.acm.AcmCommand;
import com.yourname.radaraddon.ai.acm.maneuver.AcmVec;
import com.yourname.radaraddon.ai.acm.maneuver.FighterCombatEnvelope;
import com.yourname.radaraddon.ai.acm.maneuver.FighterLegacyEnvelope;

/** Per-ace pursuit with measured-speed actuation. No world access, weapons or extra perception. */
public final class AceFlightEnvelope {
    private final FighterLegacyEnvelope actuator = new FighterLegacyEnvelope();

    public static boolean figureAllowed(double speed, double minimum, double maximum) {
        return Double.isFinite(speed) && speed >= minimum && speed <= maximum;
    }

    public AcmCommand command(long tick, AcmVec pos, AcmVec nose, double measuredSpeed,
                              AcmVec target, AcmVec targetVelocity, double hullGap,
                              boolean breakingAway, boolean climbRequired) {
        double distance = target.sub(pos).length();
        double targetSpeed = targetVelocity.length();
        double speed;
        AcmVec direction;
        if (breakingAway) {
            AcmVec away = pos.sub(target);
            away = new AcmVec(away.x, 0, away.z).norm(new AcmVec(nose.x, 0, nose.z).norm(AcmVec.NORTH));
            AcmVec side = new AcmVec(-away.z, 0, away.x);
            if (side.dot(nose) < 0) side = side.scale(-1);
            direction = away.add(side).add(new AcmVec(0, .5, 0));
            speed = FighterCombatEnvelope.FAST;
        } else {
            speed = distance > 600 ? FighterCombatEnvelope.interceptSpeed(targetSpeed)
                    : Math.max(FighterCombatEnvelope.STALL, Math.min(FighterCombatEnvelope.MAX,
                    targetSpeed + Math.max(-15, Math.min(20, (hullGap - 80) / 8))));
            AcmVec rel = target.sub(pos);
            double lead = distance > 600 ? FighterCombatEnvelope.interceptLeadSeconds(
                    rel.x, rel.y, rel.z, targetVelocity.x, targetVelocity.y, targetVelocity.z,
                    Math.max(FighterCombatEnvelope.STALL, measuredSpeed)) : Math.min(1.5, distance / 300);
            direction = target.add(targetVelocity.scale(lead)).sub(pos);
        }
        direction = direction.norm(nose);
        if (climbRequired && direction.y < .3) direction = new AcmVec(direction.x, .3, direction.z).norm(nose);
        return actuator.command(tick, nose, direction, measuredSpeed, speed);
    }
}
