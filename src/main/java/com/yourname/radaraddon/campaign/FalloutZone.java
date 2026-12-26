package com.yourname.radaraddon.campaign;

/** A 2D disc. City discs only control respirators, never actual terrain colour or damage. */
public record FalloutZone(double x, double z, double radius, int left) {
    public FalloutZone {
        if (!Double.isFinite(x) || !Double.isFinite(z) || !(radius > 0 && radius <= 4096)
                || left < 1 || left > NukeRules.DURATION)
            throw new IllegalArgumentException("Invalid fallout disc");
    }

    public boolean contains(double px, double pz) {
        double dx = px-x, dz = pz-z;
        return dx*dx + dz*dz < radius*radius;
    }

    public double strength(double px, double pz) {
        return NukeRules.radial(px-x, pz-z, radius) * NukeRules.decay(left);
    }
}
