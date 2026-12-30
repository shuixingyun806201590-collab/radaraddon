package com.yourname.radaraddon.client.eo;

import net.minecraft.world.phys.Vec3;

public class CannonSoftTrackCheck {
    private static void ok(boolean value) { if (!value) throw new AssertionError(); }

    public static void main(String[] args) {
        var grid = new com.yourname.radaraddon.vs2.ShipRayGrid();
        grid.build(java.util.List.of(new net.minecraft.world.phys.AABB(139,-1,1799,141,1,1801)));
        var far = new Vec3(0,0,2000);
        ok(grid.collect(new net.minecraft.world.phys.AABB(Vec3.ZERO,far)
                .inflate(2000*Math.sin(CannonSoftTrack.angle(1))))==1);
        ok(Math.atan2(140,1800)<CannonSoftTrack.angle(1));
        ok(Math.atan2(140,1800)>CannonSoftTrack.angle(4));
        long step = 50_000_000L;
        for (int i=0;i<20;i++) {
            CannonSoftTrack.sample(1, Vec3.ZERO, i*step);
            ok(!CannonSoftTrack.isLocked());
        }
        double before = CannonSoftTrack.progress();
        CannonSoftTrack.sample(0, null, 20*step);
        CannonSoftTrack.sample(1, Vec3.ZERO, 22*step);
        ok(CannonSoftTrack.progress()==before);
        CannonSoftTrack.sample(1, Vec3.ZERO, 23*step);
        ok(CannonSoftTrack.isLocked() && "TRK".equals(CannonSoftTrack.code()));
        for(int i=0;i<15;i++) CannonSoftTrack.offset(358, 4, 1./60);
        ok(Math.abs(CannonSoftTrack.yaw())<.03 && Math.abs(CannonSoftTrack.pitch())<.05);
        CannonSoftTrack.nudge(2, 0, 2, 90);
        double p = CannonSoftTrack.pitch();
        for(int i=0;i<500;i++) CannonSoftTrack.offset(-1, 1, .02);
        ok(p>1 && p<1.06 && p==CannonSoftTrack.pitch());
        CannonSoftTrack.nudge(100,-200,1,0);
        ok(CannonSoftTrack.yaw()==18 && CannonSoftTrack.pitch()==-15 && CannonSoftTrack.isLocked());
        CannonSoftTrack.clear();
        ok(!CannonSoftTrack.isLocked() && CannonSoftTrack.progress()==0 && CannonSoftTrack.yaw()==0
                && CannonSoftTrack.pitch()==0 && CannonSoftTrack.code()==null && CannonSoftTrack.displayPoint()==null);
        CannonSoftTrack.sample(2, Vec3.ZERO, 25*step);
        CannonSoftTrack.sample(2, Vec3.ZERO, 26*step);
        CannonSoftTrack.sample(3, Vec3.ZERO, 27*step);
        ok(CannonSoftTrack.progress()==0);
        CannonSoftTrack.sample(0, null, 31*step);
        ok(CannonSoftTrack.code()==null);
        System.out.println("PASS dwell, grace, switch, seam, roll, zoom, manual bias hold, limits, reset");
    }
}
