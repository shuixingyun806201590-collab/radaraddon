package com.yourname.radaraddon.client;

import com.yourname.radaraddon.eo.net.LaserLockPacket;
import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

/** One immutable S2C receipt. Never reuse an old world's coordinates or a stale lock counter. */
public record LaserLockClient(boolean active, int code, String reason, int locks, Vec3 spot) {
    private static WeakReference<ClientLevel> world = new WeakReference<>(null);
    private static long received, serverTick;
    private static LaserLockClient latest;

    public static void receive(LaserLockPacket p) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(p.dimension())) return;
        if (world.get() == level && latest != null && p.tick() < serverTick) return;
        if (world.get() != level) world = new WeakReference<>(level);
        received = level.getGameTime();
        serverTick = p.tick();
        latest = new LaserLockClient(p.active(), p.code(), p.reason(), p.locks(), p.spot());
    }
    public static LaserLockClient current() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || level != world.get() || level.getGameTime() < received || level.getGameTime() - received > 20)
            latest = null;
        return latest;
    }
}
