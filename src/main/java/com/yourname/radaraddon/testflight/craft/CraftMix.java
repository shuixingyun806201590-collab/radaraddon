package com.yourname.radaraddon.testflight.craft;

/** F15 NeriandNori_v18 profile, copied from the inspected author's mixing signs and limits. */
public final class CraftMix {
    private static final double MANUAL_AUTHORITY = 0.5;
    private CraftMix() {}
    public static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
    public static double output(CraftFrame f, String device, String port, double original) {
        boolean live = f.live();
        if (device.equals("jet")) {
            if (port.equals("thrust")) return live ? clamp(f.throttle(), 0, 1) * 500000 : 0;
            if (port.equals("horizontal")) return !live || f.manual() ? 0 : -Math.toRadians(f.yaw()*10);
            if (port.equals("vertical")) return !live ? 0 : f.manual() ? Math.toRadians(f.pitch() * 10 * MANUAL_AUTHORITY) : Math.toRadians(f.pitch()*5);
        }
        if (device.equals("maba") && port.equals("target")) return 0; // This F15 has no propeller.
        if (port.equals("angle")) {
            double p=f.pitch()*12, q=f.roll()*12;
            double manual = switch(device) {
                case "left" -> -p-q; case "right" -> p-q;
                case "left_b" -> p-q; case "right_b" -> -p-q;
                case "mid_f" -> f.manual()?0:f.yaw()*15; case "mid_b" -> f.manual()?0:-f.yaw()*15;
                default -> Double.NaN;
            };
            if (Double.isFinite(manual)) return !live ? 0 : f.manual() ? clamp(manual,-15,15) * MANUAL_AUTHORITY : clamp(manual,-15,15);
        }
        return original;
    }
}
