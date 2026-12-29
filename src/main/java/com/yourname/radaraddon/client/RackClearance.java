package com.yourname.radaraddon.client;

/** Local offsets only. The rack and the authoritative sight stay on the original rail. */
public final class RackClearance {
    public interface Ray { boolean blocked(double side, double down); }

    double side, down;
    public double side() { return side; }
    public double down() { return down; }
    private long carrier, rack;
    private double targetSide, targetDown;

    public void reset() {
        carrier = 0;
        side = down = targetSide = targetDown = 0;
    }

    public void update(long shipId, long rackKey, double lateral, double dt, Ray ray) {
        if (carrier != shipId || rack != rackKey) {
            reset();
            carrier = shipId;
            rack = rackKey;
        }
        targetSide = targetDown = 0;
        if (ray.blocked(0, 0)) {
            int sign = Math.abs(lateral) <= .25 ? 0 : lateral < 0 ? -1 : 1;
            search:
            for (int j = 0; j <= 3; j++) {
                for (int i = j == 0 ? 1 : 0; i <= 10; i++) {
                    double x = i * .5 * (sign == 0 ? (side < 0 ? -1 : 1) : sign);
                    double y = j * .5;
                    if (ray.blocked(x, y)) {
                        if (sign != 0 || i == 0 || ray.blocked(-x, y)) continue;
                        x = -x;
                    }
                    targetSide = x;
                    targetDown = y;
                    break search;
                }
            }
        }
        double a = -Math.expm1(-15 * Math.max(0, dt));
        side += (targetSide - side) * a;
        down += (targetDown - down) * a;
        if (Math.abs(side) < 1e-5) side = 0;
        if (Math.abs(down) < 1e-5) down = 0;
    }
}
