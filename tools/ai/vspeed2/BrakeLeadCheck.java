package com.yourname.radaraddon.world;

import java.io.BufferedReader;
import java.nio.file.Files;
import java.nio.file.Path;

/** Offline check of the production forecast; CSV rows are recorded seat/airframe positions and velocity samples. */
public final class BrakeLeadCheck {
    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            if (BrakeLead.ahead(0, 0, 0, -60, 0, -3) || !BrakeLead.ahead(0, 0, 0, -60, 0, -6)
                    || BrakeLead.ahead(0, 0, 60, 0, -5, 0) || BrakeLead.ahead(0, 0, 0, -60, 8, -6)) {
                throw new AssertionError("Five-by-five ray intersection");
            }
            for (int pattern = 0; pattern < 4; pattern++) {
                BrakeLead lead = new BrakeLead();
                for (int i = 0; i < 200; i++) {
                    double v = pattern == 0 ? 210 : pattern == 1 ? 210 + 4 * Math.sin(i) :
                            pattern == 2 ? Math.min(210, 20 + i * 2) : i < 80 ? 210 : 85;
                    if (lead.distance(5, v, 0, 100, (100L + i) * 50_000_000L) > 0)
                        throw new AssertionError("False arm on steady, oscillating, accelerating or instant velocity change");
                }
            }
            BrakeLead lead = new BrakeLead();
            lead.distance(5, 100, 0, 100, 1);
            lead.used(85, 0);
            lead.distance(5, 0, 84, 100, 2);
            if (lead.valid()) throw new AssertionError("Turn retained the old request");
            lead.used(50, 0);
            lead.distance(5, 75, 0, 100, 3);
            if (lead.valid()) throw new AssertionError("Acceleration retained the old request");
            System.out.println("PASS forecast controls");
            return;
        }
        BrakeLead lead = new BrakeLead();
        String run = "";
        try (BufferedReader f = Files.newBufferedReader(Path.of(args[0]))) {
            for (String line; (line = f.readLine()) != null;) {
                String[] s = line.split(",");
                if (!run.equals(s[0])) {
                    run = s[0];
                    lead.reset();
                }
                long ns = Long.parseLong(s[2]);
                double x = Double.parseDouble(s[3]), z = Double.parseDouble(s[4]);
                double vx = Double.parseDouble(s[5]), vz = Double.parseDouble(s[6]);
                double distance = lead.distance(7, vx, vz, 100, ns), speed = Math.hypot(vx, vz);
                if (distance <= 0) continue;
                int cx = (int) Math.floor((x + vx / speed * distance) / 16);
                int cz = (int) Math.floor((z + vz / speed * distance) / 16);
                int radius = Math.max(Math.abs(cx - (int) Math.floor(x / 16)), Math.abs(cz - (int) Math.floor(z / 16)));
                if (radius > 6 || Integer.parseInt(s[7]) <= 0 || !BrakeLead.ahead(x, z, vx, vz, cx, cz)) continue;
                lead.used(vx, vz);
                System.out.println(run + "," + s[1] + "," + cx + "," + cz + "," + radius + "," + distance);
            }
        }
    }
}
