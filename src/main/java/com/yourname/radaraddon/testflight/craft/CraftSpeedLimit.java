package com.yourname.radaraddon.testflight.craft;

import com.yourname.radaraddon.eventplatform.air.EventAir;
import java.math.BigDecimal;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** One setting per save. Only the server thread publishes it. */
public final class CraftSpeedLimit extends SavedData {
    public static final double DEFAULT_MAX_SPEED = 1000.0;
    public static final double MIN_SPEED = 10.0;
    private static volatile double current = DEFAULT_MAX_SPEED;
    private double saved = DEFAULT_MAX_SPEED;

    private CraftSpeedLimit() {}

    private static CraftSpeedLimit data(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(CraftSpeedLimit::read,
                CraftSpeedLimit::new, "radaraddon_craft_speed_limit");
    }

    static double clamp(double value) {
        return Double.isNaN(value) ? DEFAULT_MAX_SPEED : Math.max(MIN_SPEED, Math.min(DEFAULT_MAX_SPEED, value));
    }

    static CraftSpeedLimit read(CompoundTag tag) {
        var data = new CraftSpeedLimit();
        if (tag.contains("maxSpeed", Tag.TAG_ANY_NUMERIC)) data.saved = clamp(tag.getDouble("maxSpeed"));
        return data;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        tag.putDouble("maxSpeed", saved);
        return tag;
    }

    static void start(MinecraftServer server) { current = data(server).saved; }
    static void stop() { current = DEFAULT_MAX_SPEED; }
    public static double maxSpeed() { return current; }

    static double effective(MinecraftServer server, UUID pilot) {
        return Math.min(maxSpeed(), EventAir.speedLimit(server, pilot));
    }

    static String format(double speed) { return BigDecimal.valueOf(speed).stripTrailingZeros().toPlainString(); }

    static void lowerTarget(double target, double cap, java.util.function.DoubleConsumer update) {
        if (target > cap) update.accept(cap);
    }

    void publish(double speed) {
        saved = clamp(speed);
        setDirty();
        current = saved;
    }

    public static void setMaxSpeed(MinecraftServer server, double speed) {
        data(server).publish(speed);
        CraftSessions.applyGlobalSpeedCap(current);
    }

    public static void reset(MinecraftServer server) { setMaxSpeed(server, DEFAULT_MAX_SPEED); }
}
