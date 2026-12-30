package com.yourname.radaraddon.eventplatform;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Both points belong to the same dimension. Repositioning one never silently moves the other. */
public final class EventBase {
    public String dim = "";
    public BlockPos spawn = BlockPos.ZERO, center = BlockPos.ZERO;
    public int radius = 48;
    public boolean hasSpawn, hasCenter;

    public boolean contains(ServerLevel level, Vec3 point) {
        return level != null && point != null && dim.equals(level.dimension().location().toString())
                && hasCenter && EventRules.inside(point.x,point.z,center.getX(),center.getZ(),radius);
    }

    public ServerLevel level(MinecraftServer server) {
        for (var world : server.getAllLevels()) if (dim.equals(world.dimension().location().toString())) return world;
        return null;
    }

    public boolean ready(MinecraftServer server) {
        var world = level(server);
        return hasSpawn && hasCenter && world != null && !com.yourname.radaraddon.activity.ActivityDim.is(world)
                && world.getWorldBorder().isWithinBounds(spawn)
                && world.getWorldBorder().isWithinBounds(center) && !world.isOutsideBuildHeight(spawn);
    }

    public CompoundTag save() {
        var tag = new CompoundTag();
        tag.putString("dim",dim);
        tag.putLong("center",center.asLong());
        tag.putLong("spawn",spawn.asLong());
        tag.putBoolean("hasSpawn",hasSpawn);
        tag.putBoolean("hasCenter",hasCenter);
        tag.putInt("radius",radius);
        return tag;
    }

    void read(CompoundTag t) {
        dim=t.getString("dim");
        center=BlockPos.of(t.getLong("center"));
        spawn=BlockPos.of(t.getLong("spawn"));
        hasSpawn=t.getBoolean("hasSpawn");
        hasCenter=t.getBoolean("hasCenter");
        radius=Math.max(4,Math.min(512,t.getInt("radius")));
    }
}
