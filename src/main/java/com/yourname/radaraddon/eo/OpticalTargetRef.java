package com.yourname.radaraddon.eo;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Stable identity, never a hidden-target position feed. MUNITION UUID is a logical id.
 * point is a world surface, shipyard surface, or entity-relative offset respectively. */
public record OpticalTargetRef(ResourceLocation dimension, OpticalTargetKind kind,
                               long shipId, UUID entityId, Vec3 point) {
    public OpticalTargetRef {
        if (dimension == null || kind == null || !finite(point)) throw new IllegalArgumentException("Invalid optical target");
        if (kind == OpticalTargetKind.SHIP && shipId <= 0) throw new IllegalArgumentException("Invalid ship");
        if ((kind == OpticalTargetKind.ENTITY || kind == OpticalTargetKind.MUNITION) && entityId == null)
            throw new IllegalArgumentException("Missing optical identity");
    }
    public static OpticalTargetRef world(ResourceLocation dim, Vec3 p) { return new OpticalTargetRef(dim, OpticalTargetKind.WORLD_POINT, 0, null, p); }
    public static OpticalTargetRef ship(ResourceLocation dim, long id, Vec3 p) { return new OpticalTargetRef(dim, OpticalTargetKind.SHIP, id, null, p); }
    public static OpticalTargetRef entity(ResourceLocation dim, UUID id, Vec3 p) { return new OpticalTargetRef(dim, OpticalTargetKind.ENTITY, 0, id, p); }
    public static OpticalTargetRef munition(ResourceLocation dim, UUID id, Vec3 p) { return new OpticalTargetRef(dim, OpticalTargetKind.MUNITION, 0, id, p); }
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("version", 1); tag.putString("dimension", dimension.toString()); tag.putString("kind", kind.name());
        tag.putLong("ship", shipId); if (entityId != null) tag.putUUID("id", entityId);
        tag.putDouble("x", point.x); tag.putDouble("y", point.y); tag.putDouble("z", point.z);
        return tag;
    }
    public static OpticalTargetRef load(CompoundTag tag) {
        if (tag == null || tag.getInt("version") != 1 || !tag.contains("x") || !tag.contains("y") || !tag.contains("z")) return null;
        try {
            return new OpticalTargetRef(new ResourceLocation(tag.getString("dimension")),
                    OpticalTargetKind.valueOf(tag.getString("kind")), tag.getLong("ship"),
                    tag.hasUUID("id") ? tag.getUUID("id") : null,
                    new Vec3(tag.getDouble("x"), tag.getDouble("y"), tag.getDouble("z")));
        } catch (IllegalArgumentException ex) { return null; }
    }
    public static boolean finite(Vec3 p) { return p != null && Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z); }
}
