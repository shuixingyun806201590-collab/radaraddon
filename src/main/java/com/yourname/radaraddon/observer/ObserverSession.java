package com.yourname.radaraddon.observer;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import java.util.List;

/** One server-owned watch session and its crash-safe return point. Never stores a client-supplied position. */
public final class ObserverSession {
    static final String RETURN_TAG = "radaraddon_observer_return_v1";
    final ResourceKey<Level> originDimension;
    final Vec3 origin;
    final float yaw, pitch;
    final GameType mode;
    final ResourceKey<Level> watchDimension;
    long selectedId, lastHeartbeat, lastRoster;
    List<ObserverTarget> targets = List.of();
    /** Munition follow (not persisted: a crash return still goes to the saved origin). 0 = following the vehicle. */
    int followEntityId;
    long followLostTick = -1, returnGraceUntil = Long.MIN_VALUE;
    boolean launchSeen;
    Vec3 followEnd;
    ObserverTarget lastSelected;
    List<ObserverMunition> munitions = List.of();
    /** OBS-05: the observer's client records; ObserverFeedServer streams the replay feed to it while this is set. */
    boolean recordFeed;
    final ObserverAnchorBudget anchorBudget = new ObserverAnchorBudget();

    ObserverSession(ServerPlayer p, long now) {
        originDimension = p.level().dimension(); watchDimension = originDimension;
        origin = p.position(); yaw = p.getYRot(); pitch = p.getXRot(); mode = p.gameMode.getGameModeForPlayer();
        lastHeartbeat = now; lastRoster = now;
    }

    private ObserverSession(ResourceKey<Level> dimension, Vec3 origin, float yaw, float pitch, GameType mode) {
        this.originDimension = dimension; this.watchDimension = dimension; this.origin = origin;
        this.yaw = yaw; this.pitch = pitch; this.mode = mode;
    }

    void save(ServerPlayer p) {
        CompoundTag t = new CompoundTag();
        t.putString("dimension", originDimension.location().toString());
        t.putDouble("x", origin.x); t.putDouble("y", origin.y); t.putDouble("z", origin.z);
        t.putFloat("yaw", yaw); t.putFloat("pitch", pitch); t.putInt("mode", mode.getId());
        p.getPersistentData().put(RETURN_TAG, t);
    }

    static ObserverSession load(ServerPlayer p) {
        if (!p.getPersistentData().contains(RETURN_TAG, 10)) return null;
        CompoundTag t = p.getPersistentData().getCompound(RETURN_TAG);
        if (!t.contains("dimension", 8) || !t.contains("x", 6) || !t.contains("y", 6) || !t.contains("z", 6)
                || !t.contains("yaw", 5) || !t.contains("pitch", 5) || !t.contains("mode", 3)) return null;
        ResourceLocation id = ResourceLocation.tryParse(t.getString("dimension"));
        Vec3 at = new Vec3(t.getDouble("x"), t.getDouble("y"), t.getDouble("z"));
        int modeId = t.getInt("mode"); float yaw = t.getFloat("yaw"), pitch = t.getFloat("pitch");
        if (id == null || modeId < 0 || modeId > 3 || !ObserverTarget.finite(at.x, at.y, at.z)
                || !Float.isFinite(yaw) || !Float.isFinite(pitch)) return null;
        return new ObserverSession(ResourceKey.create(Registries.DIMENSION, id), at, yaw, pitch, GameType.byId(modeId));
    }
}
