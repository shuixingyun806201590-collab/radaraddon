package com.yourname.radaraddon.client.observer;

import com.yourname.radaraddon.observer.ObserverPose;

/** World-space offline camera. No player, world, tick-rate or playback-rate dependency. */
public final class ReplayFreeCamera {
    public static final double MIN_SPEED = 2, MAX_SPEED = 4096;
    private static final double RESPONSE_SECONDS = .09;
    private double x, y, z, yaw, pitch, speed = 80, vx, vy, vz;
    private boolean active;

    public boolean active() { return active; }
    public double speed() { return speed; }
    public void stopMotion() { vx = vy = vz = 0; }
    public void leave() { active = false; stopMotion(); }

    /** Start from the last displayed world-space pose, rather than jumping to the selected vehicle. */
    public void enter(ObserverPose camera, double suggestedSpeed) {
        if (camera == null || !finite(camera.x(), camera.y(), camera.z(), camera.lookX(), camera.lookY(), camera.lookZ())) return;
        x = camera.x(); y = camera.y(); z = camera.z();
        double dx = camera.lookX()-x, dy = camera.lookY()-y, dz = camera.lookZ()-z;
        if (Math.hypot(Math.hypot(dx,dy),dz) > 1e-8) {
            yaw = Math.atan2(-dx,dz);
            pitch = Math.max(-Math.toRadians(89),Math.min(Math.toRadians(89),Math.atan2(dy,Math.hypot(dx,dz))));
        }
        speed = clamp(suggestedSpeed, MIN_SPEED, MAX_SPEED, 80);
        stopMotion(); active = true;
    }

    public void look(double dx, double dy) {
        if (!active || !finite(dx,dy)) return;
        yaw = Math.IEEEremainder(yaw + Math.toRadians(dx * .24), Math.PI*2);
        pitch = Math.max(-Math.toRadians(89),Math.min(Math.toRadians(89),pitch-Math.toRadians(dy*.24)));
    }
    public void scrollSpeed(double steps) {
        if (Double.isFinite(steps)) speed = clamp(speed*Math.pow(1.22,Math.max(-20,Math.min(20,steps))),MIN_SPEED,MAX_SPEED,80);
    }

    /** WASD stays horizontal; vertical movement always follows world Y, even while looking down. */
    public void move(double forward, double right, double rise, double seconds) {
        if (!active || !finite(forward,right,rise,seconds) || seconds <= 0) return;
        double dt = Math.min(.1,seconds), length = Math.max(1,Math.hypot(Math.hypot(forward,right),rise));
        forward /= length; right /= length; rise /= length;
        double tx=(-Math.sin(yaw)*forward-Math.cos(yaw)*right)*speed;
        double ty=rise*speed, tz=(Math.cos(yaw)*forward-Math.sin(yaw)*right)*speed;
        double decay=Math.exp(-dt/RESPONSE_SECONDS), integral=RESPONSE_SECONDS*(1-decay);
        x=clamp(x+tx*dt+(vx-tx)*integral,-30_000_000,30_000_000,x);
        y=clamp(y+ty*dt+(vy-ty)*integral,-30_000_000,30_000_000,y);
        z=clamp(z+tz*dt+(vz-tz)*integral,-30_000_000,30_000_000,z);
        vx=tx+(vx-tx)*decay; vy=ty+(vy-ty)*decay; vz=tz+(vz-tz)*decay;
    }

    public ObserverPose pose() {
        double horizontal=Math.cos(pitch);
        return new ObserverPose(x,y,z,x-Math.sin(yaw)*horizontal,y+Math.sin(pitch),z+Math.cos(yaw)*horizontal,0);
    }
    private static boolean finite(double... values) { for(double value:values)if(!Double.isFinite(value))return false;return true; }
    private static double clamp(double value,double low,double high,double fallback) { return Double.isFinite(value)?Math.max(low,Math.min(high,value)):fallback; }
}
