package com.yourname.radaraddon.opticsprobe;

import com.yourname.radaraddon.client.MissileFarTrail;
import com.yourname.radaraddon.client.MunitionEventFx;
import com.yourname.radaraddon.munition.runtime.net.MunitionEventPacket;
import com.yourname.radaraddon.munition.runtime.net.MunitionTrailPacket;
import com.yourname.radaraddon.munition.runtime.net.MunitionTrailHint;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import java.util.List;
import java.util.UUID;

/** TK-017 only. Two detached packet streams at 127 / 400 blocks in a single shot. */
public final class FxScene {
    private static final UUID LEFT = new UUID(0x0f177a1L, 123), RIGHT = new UUID(0x0f177a1L, 410);
    private static final float PITCH = -31f;
    // Same view before the first ribbon and with two trails. Stop sampling before any PNG readback.
    private static final long[][] frames = new long[2][1024];
    private static final int[] count = new int[2];
    private static long previous;
    public static void rendered(int age) {
        long now = System.nanoTime();
        int i = age >= -35 && age < -3 ? 0 : age >= 5 && age < 37 ? 1 : -1;
        if (i >= 0 && previous != 0 && count[i] < frames[i].length) frames[i][count[i]++] = now-previous;
        previous = now;
    }
    private static void metrics() {
        for (int i=0;i<2;i++) {
            int n = count[i];
            if (n == 0) continue;
            java.util.Arrays.sort(frames[i],0,n);
            System.out.println("OPTICS_FRAMES "+(i==0?"idle":"two trails")+" n="+n
                    +" median_ms="+frames[i][n/2]/1e6+" p95_ms="+frames[i][(int)Math.floor(.95*n)]/1e6);
        }
    }
    private static float oldYaw, oldPitch;
    private static CameraType oldType;
    private static boolean oldHud;
    private static Vec3 origin;

    private static Vec3 position(double t, boolean left) {
        double p = Math.toRadians(-PITCH);
        double x = (left ? 1 : -1) * (.83 - .56*t);
        double y = -.34 + (.67 + (left ? -.08 : .05))*t - .17*t*t + .037*Math.sin(t*6);
        return origin.add(new Vec3(x, Math.sin(p)+y*Math.cos(p), Math.cos(p)-y*Math.sin(p))
                .normalize().scale(left ? 127 : 400));
    }

    public static void tick(Minecraft mc, int frame) {
        if (frame > 138 || mc.level == null || mc.player == null || mc.isPaused()) return;
        var player = mc.player;
        if (origin == null) {
            oldYaw = player.getYRot(); oldPitch = player.getXRot();
            oldType = mc.options.getCameraType(); oldHud = mc.options.hideGui;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.options.hideGui = true;
            origin = player.getEyePosition();
        }
        player.setYRot(0); player.yRotO = 0; player.setXRot(PITCH); player.xRotO = PITCH;
        var dim = mc.level.dimension().location();
        long tick = mc.level.getGameTime();
        if (frame >= 2 && frame <= 42 && frame % 2 == 0) {
            Vec3 a = position((frame-2)/40., true), b = position((frame-2)/40., false);
            if (frame < 42) {
                MissileFarTrail.accept(new MunitionTrailPacket(dim,tick,List.of(
                        new MunitionTrailHint(LEFT, a.x, a.y, a.z, true),
                        new MunitionTrailHint(RIGHT,b.x, b.y, b.z, true))));
            } else {
                MunitionEventFx.accept(new MunitionEventPacket(dim,tick,LEFT,0,(byte)1,a.x,a.y,a.z,12));
                MunitionEventFx.accept(new MunitionEventPacket(dim,tick,RIGHT,0,(byte)1,b.x,b.y,b.z,12));
                System.out.println("OPTICS_FX emitted two terminal events at distances " +
                        a.distanceTo(player.getEyePosition()) + " and " + b.distanceTo(player.getEyePosition()));
            }
        }
        switch (frame) {
            case 37 -> {metrics();OpticsProbe.shot(mc, "trail");}
            case 43 -> OpticsProbe.shot(mc, "blast-flash");
            case 54 -> OpticsProbe.shot(mc, "blast-fire");
            case 76 -> OpticsProbe.shot(mc, "blast-column");
            case 122 -> OpticsProbe.shot(mc, "blast-fade");
            case 138 -> {
                player.setYRot(oldYaw); player.yRotO=oldYaw; player.setXRot(oldPitch); player.xRotO=oldPitch;
                mc.options.setCameraType(oldType); mc.options.hideGui=oldHud;
            }
        }
    }
}
