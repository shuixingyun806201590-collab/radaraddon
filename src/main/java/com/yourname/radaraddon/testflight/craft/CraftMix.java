package com.yourname.radaraddon.testflight.craft;

/** F15 NeriandNori_v18 profile, copied from the inspected author's mixing signs and limits. */
public final class CraftMix {
    private static final double MANUAL_AUTHORITY = 0.5;
    private CraftMix() {}
    public static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
    static double propellerFactor(double density){return Math.pow(density,1.35);}
    public static double output(CraftFrame f, String device, String port, double original) {
        boolean live = f.live();
        if (device.equals("jet")) {
            if (port.equals("thrust")) return live ? f.jetThrust() : 0;
            if (port.equals("horizontal")) return !live ? 0 : -Math.toRadians(f.yaw()*10);
            if (port.equals("vertical")) return !live ? 0 : f.manual() ? Math.toRadians(f.pitch() * 10 * MANUAL_AUTHORITY) : Math.toRadians(f.pitch()*5);
        }
        if (device.equals("maba") && port.equals("target")) return 0; // This F15 has no propeller.
        if (port.equals("angle")) {
            double p=f.pitch()*12, q=f.roll()*12;
            double manual = switch(device) {
                case "left" -> -p-q; case "right" -> p-q;
                case "left_b" -> p-q; case "right_b" -> -p-q;
                case "mid_f" -> f.yaw()*15; case "mid_b" -> -f.yaw()*15;
                default -> Double.NaN;
            };
            if (Double.isFinite(manual)) return !live ? 0 : f.surface(manual)*(f.manual()?MANUAL_AUTHORITY:1);
        }
        return original;
    }
}
