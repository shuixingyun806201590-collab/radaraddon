package com.yourname.radaraddon.tank.client;

/**
 * The stabilized demand and the independent commander's line live in world space.
 * No passenger, vehicle, roll, turret or interpolated camera angle is fed back into them.
 */
public final class TankAim {
    public static final int CHASE = 0, GUN = 1, CITV = 2;
    public static final int DAY = 0, WHOT = 1, BHOT = 2;
    private static final int[] MAGNIFICATION = {2, 6, 12};
    private double yaw, pitch, lookYaw, lookPitch, magnification = 2;
    private int mode, previous, channel, step;
    private boolean free;

    public void reset(double y, double p) {
        yaw = lookYaw = Double.isFinite(y) ? Math.IEEEremainder(y, 360) : 0;
        pitch = lookPitch = Double.isFinite(p) ? clamp(p) : 0;
        mode = previous = CHASE;
        free = false;
        channel = DAY;
        step = 0;
        magnification = MAGNIFICATION[0];
    }

    public void toggleScope() {
        mode = mode == GUN ? CHASE : GUN;
        recenter();
    }

    public void setScoped(boolean on) {
        int want = on ? GUN : CHASE;
        if (mode == CITV || mode == want) return;
        mode = want;
        recenter();
    }

    public double rawMagnification() { return magnification; }

    public void togglePanorama() {
        if (mode == CITV) {
            mode = previous;
        } else {
            previous = mode;
            mode = CITV;
        }
        recenter();
    }

    private void recenter() {
        free = false;
        lookYaw = yaw;
        lookPitch = pitch;
    }

    public void freeLook(boolean held) {
        if (mode == CITV || held == free) return;
        recenter();
        free = held;
    }

    void follow(net.minecraft.world.phys.Vec3 d){
        double y=Math.toDegrees(Math.atan2(-d.x,d.z));
        double p=Math.toDegrees(Math.atan2(-d.y,d.horizontalDistance()));
        lookYaw=Math.IEEEremainder(lookYaw+Math.IEEEremainder(y-lookYaw,360)*.45,360);
        lookPitch=clamp(lookPitch+(p-lookPitch)*.45);
        designate();
    }
    public void turn(double deltaYaw, double deltaPitch) {
        if (!Double.isFinite(deltaYaw) || !Double.isFinite(deltaPitch)) return;
        double sensitivity = .15 / zoom();
        lookYaw = Math.IEEEremainder(lookYaw + deltaYaw * sensitivity, 360);
        lookPitch = clamp(lookPitch + deltaPitch * sensitivity);
        if (mode == CHASE) lookPitch = com.yourname.radaraddon.client.vehcam.VehicleCamRules.pitch(lookPitch);
        if (!independent()) designate();
    }

    public void designate() {
        yaw = lookYaw;
        pitch = lookPitch;
    }

    public void cycleChannel() { if (scoped()) channel = (channel + 1) % 3; }
    public void cycleZoom() { if (scoped()) step = (step + 1) % MAGNIFICATION.length; }
    public void wheel(int direction) {
        if (scoped()) step = Math.max(0, Math.min(step + Integer.signum(direction), MAGNIFICATION.length - 1));
    }

    public void advance(double seconds) {
        if (!(seconds > 0)) return;
        double target = MAGNIFICATION[step];
        magnification += (target - magnification) * -Math.expm1(-seconds * 20);
        if (Math.abs(magnification - target) < .005) magnification = target;
    }

    /** Tangent-space zoom makes the marked 6x exactly three times the 2x pixel scale. */
    public double fieldOfView(double verticalFov) {
        return Math.toDegrees(2 * Math.atan(Math.tan(Math.toRadians(verticalFov) * .5) / zoom()));
    }

    public static boolean ready(double alignmentCos, int chamber, double progress, boolean damaged, boolean limited) {
        return !damaged && !limited && chamber != 0 && progress >= .999 && alignmentCos > Math.cos(Math.toRadians(.6));
    }

    public static boolean accepts(int caliber, int slot) {
        return caliber > 0 && slot >= 1 && (slot <= 3 || slot == 4 && caliber == 125);
    }

    private static double clamp(double p) { return Math.max(-89, Math.min(89, p)); }
    public float yaw() { return (float)yaw; }
    public float pitch() { return (float)pitch; }
    public float viewYaw() { return (float)lookYaw; }
    public float viewPitch() { return (float)lookPitch; }
    public boolean independent() { return free || mode == CITV; }
    public boolean free() { return free; }
    public boolean panoramic() { return mode == CITV; }
    public boolean scoped() { return mode != CHASE; }
    public int channel() { return scoped() ? channel : DAY; }
    public int zoomLabel() { return MAGNIFICATION[step]; }
    public double zoom() { return scoped() ? magnification : 1; }
}
