package com.yourname.radaraddon.rcws;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 空手点中的机炮吊舱，短时间记在玩家身上。座椅上的坐标另存在 NBT。 */
public final class CannonTurretBind {

    private static final int REMEMBER_TICKS = 20 * 60;
    private static final ConcurrentHashMap<UUID, long[]> PENDING = new ConcurrentHashMap<>();

    private CannonTurretBind() {}

    public static void remember(ServerPlayer player, BlockPos pos) {
        if (player == null || pos == null || player.level() == null) return;
        PENDING.put(player.getUUID(), new long[] {
                player.level().getGameTime(), pos.getX(), pos.getY(), pos.getZ()
        });
    }

    public static @Nullable BlockPos pending(ServerPlayer player) {
        if (player == null || player.level() == null) return null;
        long[] held = PENDING.get(player.getUUID());
        if (held == null) return null;
        if (player.level().getGameTime() - held[0] > REMEMBER_TICKS) {
            PENDING.remove(player.getUUID());
            return null;
        }
        return new BlockPos((int) held[1], (int) held[2], (int) held[3]);
    }

    public static void clear(ServerPlayer player) {
        if (player != null) PENDING.remove(player.getUUID());
    }

    public static void writeTag(CompoundTag tag, @Nullable BlockPos gun) {
        if (tag == null) return;
        if (gun == null) {
            tag.putBoolean("gun_bound", false);
            return;
        }
        tag.putBoolean("gun_bound", true);
        tag.putInt("gun_x", gun.getX());
        tag.putInt("gun_y", gun.getY());
        tag.putInt("gun_z", gun.getZ());
    }

    public static @Nullable BlockPos readTag(CompoundTag tag) {
        if (tag == null || !tag.getBoolean("gun_bound")) return null;
        return new BlockPos(tag.getInt("gun_x"), tag.getInt("gun_y"), tag.getInt("gun_z"));
    }
}
