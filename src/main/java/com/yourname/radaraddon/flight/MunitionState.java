package com.yourname.radaraddon.flight;

/** Mutable flight state; the sole runtime owner persists every field. Body forward is +Z. */
public final class MunitionState {
    public static final int ENGINE_UNIGNITED = 0, ENGINE_BOOST = 1, ENGINE_SUSTAIN = 2, ENGINE_COAST = 3;
    public double positionX, positionY, positionZ;
    public double velocityX, velocityY, velocityZ;
    /** Unit quaternion XYZW rotating body coordinates to world coordinates. */
    public double quaternionX, quaternionY, quaternionZ, quaternionW = 1;
    /** Body-frame radians per second. */
    public double angularVelocityX, angularVelocityY, angularVelocityZ;
    public double elapsedSeconds, engineElapsedSeconds, fuelMassKg, massKg = 1;
    public int enginePhase;
    /** Actual actuator deflections; committed together with the flight state, including on reload. */
    public double surfaceX, surfaceY, surfaceZ;

    public void copyFrom(MunitionState s) {
        positionX = s.positionX; positionY = s.positionY; positionZ = s.positionZ;
        velocityX = s.velocityX; velocityY = s.velocityY; velocityZ = s.velocityZ;
        quaternionX = s.quaternionX; quaternionY = s.quaternionY; quaternionZ = s.quaternionZ; quaternionW = s.quaternionW;
        angularVelocityX = s.angularVelocityX; angularVelocityY = s.angularVelocityY; angularVelocityZ = s.angularVelocityZ;
        elapsedSeconds = s.elapsedSeconds; engineElapsedSeconds = s.engineElapsedSeconds;
        fuelMassKg = s.fuelMassKg; massKg = s.massKg; enginePhase = s.enginePhase;
        surfaceX=s.surfaceX; surfaceY=s.surfaceY; surfaceZ=s.surfaceZ;
    }

    public boolean isFinite() {
        double q2 = quaternionX * quaternionX + quaternionY * quaternionY + quaternionZ * quaternionZ + quaternionW * quaternionW;
        return Double.isFinite(positionX) && Double.isFinite(positionY) && Double.isFinite(positionZ)
                && Double.isFinite(velocityX) && Double.isFinite(velocityY) && Double.isFinite(velocityZ)
                && Double.isFinite(q2) && q2 > 1.0e-20
                && Double.isFinite(angularVelocityX) && Double.isFinite(angularVelocityY) && Double.isFinite(angularVelocityZ)
                && Double.isFinite(elapsedSeconds) && elapsedSeconds >= 0
                && Double.isFinite(engineElapsedSeconds) && engineElapsedSeconds >= 0
                && Double.isFinite(fuelMassKg) && fuelMassKg >= 0 && Double.isFinite(massKg) && massKg > 0
                && enginePhase >= ENGINE_UNIGNITED && enginePhase <= ENGINE_COAST
                && Double.isFinite(surfaceX) && Math.abs(surfaceX)<=Math.PI/2
                && Double.isFinite(surfaceY) && Math.abs(surfaceY)<=Math.PI/2
                && Double.isFinite(surfaceZ) && Math.abs(surfaceZ)<=Math.PI/2;
    }
}
