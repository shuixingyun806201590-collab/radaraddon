package com.yourname.radaraddon.eo;

/** Hardware resolution, never the player's window size or FPS. */
public record OpticalSensorSpec(double verticalFovDegrees, int verticalPixels, double minimumTargetPixels) {
    public static final OpticalSensorSpec DEFAULT = new OpticalSensorSpec(10, 720, 2);
    /** Weapon seeker head: fixed narrow field (the pod is wide and zoomable; see OpticalTuning). */
    public static final OpticalSensorSpec WEAPON_SEEKER = DEFAULT;
    public OpticalSensorSpec {
        if (!Double.isFinite(verticalFovDegrees) || verticalFovDegrees <= 0 || verticalFovDegrees >= 180
                || verticalPixels <= 0 || !Double.isFinite(minimumTargetPixels) || minimumTargetPixels <= 0)
            throw new IllegalArgumentException("Invalid optical hardware profile");
    }
    public double targetQuality(double projectedDiameter, double distance) {
        if (!Double.isFinite(projectedDiameter) || projectedDiameter <= 0 || !Double.isFinite(distance)) return 0;
        double pixels = projectedDiameter * verticalPixels / (2 * Math.max(.01, distance) * Math.tan(Math.toRadians(verticalFovDegrees * .5)));
        return OpticalEnvironment.clamp(pixels / minimumTargetPixels);
    }
}

