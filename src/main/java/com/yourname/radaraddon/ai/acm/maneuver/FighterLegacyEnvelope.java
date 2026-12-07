package com.yourname.radaraddon.ai.acm.maneuver;

import com.yourname.radaraddon.ai.acm.AcmCommand;

/** Default fighter actuator shaping. Inputs m/s, output contract blocks/tick; no world scans or maps. */
public final class FighterLegacyEnvelope {
    private final AcmEnergy energy = AcmEnergy.fighter();
    private final AcmEnergyState state = new AcmEnergyState(0);
    private long lastTick = Long.MIN_VALUE;
    private AcmCommand lastCommand;

    public AcmCommand command(long tick, AcmVec nose, AcmVec desired, double measuredSpeed, double throttle) {
        if (lastTick == tick && lastCommand != null) return lastCommand;
        // Always anchor on measured motion. An unloaded/delayed craft cannot bank fictitious acceleration.
        double speed = Double.isFinite(measuredSpeed) ? Math.max(0, measuredSpeed) : 0;
        state.speed = speed;
        AcmVec n = nose.norm(AcmVec.NORTH);
        AcmVec wanted = desired.norm(n);
        AcmVec next = AcmGeometry.rotateToward(n, wanted, energy.maxTurnRateDeg(speed), null);
        double turn = AcmVec.angleDeg(n, next);
        energy.step(state, turn, next.y * speed / 20.0, 1,
                Math.min(FighterCombatEnvelope.MAX, Math.max(0, throttle)));
        lastTick = tick;
        lastCommand = new AcmCommand(next.x, next.y, next.z, state.speed / 20.0,
                false, 0, 0, "legacy-fighter");
        return lastCommand;
    }
}
