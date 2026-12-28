package com.yourname.radaraddon.client.eo;

import com.yourname.radaraddon.client.LaserLockClient;
import com.yourname.radaraddon.client.hmd.HudWorldProjector;
import com.yourname.radaraddon.eo.OpticalTuning;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;

/** Shared sensor aperture, scale ticks and server-confirmed designator returns. */
final class OpticalSightHud {
    private static LaserLockClient last;
    private static long started;
    private static String status;
    private OpticalSightHud() {}

    static int half(int available, double magnification, boolean seeker) {
        double field = seeker ? OpticalTuning.RACK_FIELD_DEGREES : OpticalTuning.POD_FOV_DEGREES * .5;
        double sensor = Math.tan(Math.toRadians(field) / Math.max(1, magnification));
        double projection = Math.tan(Math.toRadians(OpticalTuning.RACK_FIELD_DEGREES)) / Math.max(1, magnification);
        return Math.min(available, Math.max(Math.min(available, 67), (int)Math.round(available * sensor/projection)));
    }

    static void scale(GuiGraphics g, int x, int y, int half, int c) {
        int step = Math.max(10,(half-22)/4);
        for (int i=1; i<=3; i++) {
            int d = i*step, len = i==2 ? 4 : 2;
            EoTgpHud.hLine(g,x-len,x+len,y-d,c);
            EoTgpHud.hLine(g,x-len,x+len,y+d,c);
            EoTgpHud.vLine(g,x-d,y-len,y+len,c);
            EoTgpHud.vLine(g,x+d,y-len,y+len,c);
        }
    }

    static String clock(String fallback) {
        LaserLockClient receipt = LaserLockClient.current();
        if (receipt == null || !receipt.active()) {
            started = 0;
            return fallback;
        }
        long now = System.nanoTime();
        if (started == 0 || last != null && last.code() != receipt.code()) started = now;
        return "LAS " + Math.min(999, (now - started)/1_000_000_000L) + "s";
    }

    static void laser(GuiGraphics g, Minecraft mc, int x, int y) {
        LaserLockClient s = LaserLockClient.current();
        if (s == null || !s.active() && s.reason().isEmpty()) {
            last = null;
            started = 0;
            return;
        }
        if (s != last) {
            if (!s.active()) started = 0;
            last = s;
            status = "LSR " + s.code() + " · " + s.locks() + " LOCK"
                    + (s.reason().isEmpty() ? "" : "  " + s.reason());
        }
        int color = s.reason().isEmpty() ? EoTgpHud.SYM : EoTgpHud.CAUTION;
        EoTgpHud.centered(g,mc.font,status,x,y,color);
        Vec3 spot = s.spot();
        if (!s.active() || spot == null) return;
        int[] p = HudWorldProjector.projectOnScreen(mc,spot,g.guiWidth(),g.guiHeight());
        if (p == null) return;
        EoTgpHud.brackets(g,p[0],p[1],7,4,EoTgpHud.LASE);
        EoTgpHud.dot(g,p[0],p[1]);
    }
}
