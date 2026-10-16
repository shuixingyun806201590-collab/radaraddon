package com.yourname.radaraddon.munition.stress;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Pure salvo layout. No world, no entities. */
public final class MunitionSalvoPlan {
    private MunitionSalvoPlan() {}

    public static List<MunitionSalvoShot> plan(double ox, double oy, double oz, double lx, double ly, double lz,
            int[] kinds, int count, double spread, double speed, long seed) {
        if (kinds == null || kinds.length == 0) throw new IllegalArgumentException("kinds");
        if (count < 1 || count > 500) throw new IllegalArgumentException("count");
        if (!(spread >= 0 && spread <= 64)) throw new IllegalArgumentException("spread");
        if (!(speed >= 0 && speed <= 400)) throw new IllegalArgumentException("speed");
        if (!finite(ox) || !finite(oy) || !finite(oz) || !finite(lx) || !finite(ly) || !finite(lz))
            throw new IllegalArgumentException("origin");
        double len = Math.sqrt(lx * lx + ly * ly + lz * lz);
        if (!(len > 1.0e-8)) throw new IllegalArgumentException("look");
        double ux = lx / len, uy = ly / len, uz = lz / len;
        double rx, ry, rz;
        if (Math.abs(uy) < 0.9) {
            rx = -uz;
            ry = 0;
            rz = ux;
        } else {
            rx = 0;
            ry = uz;
            rz = -uy;
        }
        double rlen = Math.sqrt(rx * rx + ry * ry + rz * rz);
        rx /= rlen;
        ry /= rlen;
        rz /= rlen;
        double sx = ry * uz - rz * uy;
        double sy = rz * ux - rx * uz;
        double sz = rx * uy - ry * ux;
        Random rng = new Random(seed);
        List<MunitionSalvoShot> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            double radius = spread * Math.sqrt(rng.nextDouble());
            double theta = rng.nextDouble() * (Math.PI * 2);
            double c = Math.cos(theta), s = Math.sin(theta);
            double ox2 = (rx * c + sx * s) * radius;
            double oy2 = (ry * c + sy * s) * radius;
            double oz2 = (rz * c + sz * s) * radius;
            int kind = kinds[i % kinds.length];
            out.add(new MunitionSalvoShot(kind,
                    ox + ux * 6 + ox2, oy + uy * 6 + oy2, oz + uz * 6 + oz2,
                    ux * speed, uy * speed, uz * speed));
        }
        return List.copyOf(out);
    }

    private static boolean finite(double v) {
        return !Double.isNaN(v) && !Double.isInfinite(v);
    }
}
