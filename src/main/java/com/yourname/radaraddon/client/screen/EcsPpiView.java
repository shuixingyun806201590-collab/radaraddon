package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.block.entity.MissileWarningTrack;
import com.yourname.radaraddon.ecs2.EcsDoctrine;
import com.yourname.radaraddon.ecs2.EcsFlash;
import com.yourname.radaraddon.ecs2.EcsFrameInterceptor;
import com.yourname.radaraddon.ecs2.EcsFrameTrack;
import com.yourname.radaraddon.ecs2.EcsShooterState;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * One PPI paint request (top-level: screen render path). World positions are the measured ones from the
 * ECS packets; ECS-2 positions (shooters, interceptors, flashes) are relative to the console.
 * @param anim client seconds, for sweep / blink / flash animation only
 */
public record EcsPpiView(int x, int y, int size, double range, double panX, double panZ, Vec3 own,
                         List<MissileWarningTrack> tracks, Map<UUID, EcsFrameTrack> notes, EcsDoctrine doctrine,
                         boolean radarUp, Vec3 antenna, float heading, float effRange,
                         List<EcsFrameInterceptor> interceptors, List<EcsFlash> flashes, List<EcsShooterState> shooters,
                         UUID selected, double anim, boolean zonesOnly) {
    public int cx() { return x + size / 2; }
    public int cy() { return y + size / 2; }
    public int radius() { return Math.max(4, size / 2 - 2); }
    public double scale() { return radius() / Math.max(1, range); }

    public int sx(double worldX) { return cx() + (int) Math.round((worldX - own.x - panX) * scale()); }
    public int sy(double worldZ) { return cy() + (int) Math.round((worldZ - own.z - panZ) * scale()); }
    public int rx(double relX) { return cx() + (int) Math.round((relX - panX) * scale()); }
    public int ry(double relZ) { return cy() + (int) Math.round((relZ - panZ) * scale()); }
}
