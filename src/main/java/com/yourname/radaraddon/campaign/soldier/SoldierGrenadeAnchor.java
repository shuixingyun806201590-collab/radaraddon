package com.yourname.radaraddon.campaign.soldier;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.turret.TurretRay;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** A contact in the innermost frame. A storage coordinate is never an entity position. */
record SoldierGrenadeAnchor(long ship, int part, UUID identity, BlockPos cell, Vec3 local, Direction face) {
    static final double GAP = .04;

    static Set<AbstractContraptionEntity> parts(ServerLevel level, Vec3 from, Vec3 to, double radius) {
        var found = new LinkedHashSet<>(level.getEntitiesOfClass(AbstractContraptionEntity.class,
                new AABB(from, to).inflate(radius)));
        // A moving part may extend beyond the carrier's static bounds.
        for (Object hull : VsPhysics.rayShips(level, from, to, 16 + radius)) {
            if (VsPhysics.knownElsewhere(level, hull)) continue;
            Vec3 a = VsPhysics.pointToLocal(hull, from, false), b = VsPhysics.pointToLocal(hull, to, false);
            if (a != null && b != null) found.addAll(level.getEntitiesOfClass(AbstractContraptionEntity.class,
                    new AABB(a, b).inflate(radius)));
        }
        found.removeIf(p -> !p.isAlive() || p.getContraption() == null);
        return found;
    }

    static SoldierGrenadeAnchor first(ServerLevel level, Vec3 from, Vec3 to) {
        SoldierGrenadeAnchor best = null;
        double nearest = from.distanceToSqr(to);
        var hit = WorldShipRayClip.clipShips(level, from, to, 0);
        if (hit != null) {
            Object hull = VsPhysics.loadedShipById(level, hit.shipId());
            BlockHitResult block = WorldShipRayClip.clipShipBlock(level, hit.shipId(), from, to);
            Vec3 local = block == null || hull == null ? null : VsPhysics.pointToLocal(hull, block.getLocation(), false);
            if (local != null) {
                nearest = from.distanceToSqr(block.getLocation());
                best = new SoldierGrenadeAnchor(hit.shipId(), 0, null, block.getBlockPos(), local, block.getDirection());
            }
        }
        for (var part : parts(level, from, to, .25)) {
            Object hull = carrier(level, part);
            if (hull == null && !SoldierGrenadeWorld.finite(part.position())) continue;
            Vec3 a = toPart(part, hull, from), b = toPart(part, hull, to);
            if (a == null || b == null) continue;
            double length = a.distanceToSqr(b);
            if (!(length > 1e-12)) continue;
            for (double[] step : TurretRay.cells(a.x,a.y,a.z,b.x,b.y,b.z,64)) {
                BlockPos cell = BlockPos.containing(step[0],step[1],step[2]);
                var block = part.getContraption().getBlocks().get(cell);
                if (block == null || block.state().isAir()) continue;
                var shape = block.state().getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
                var contact = shape.clip(a, b, cell);
                if (contact == null) continue;
                double distance = from.distanceToSqr(to) * a.distanceToSqr(contact.getLocation()) / length;
                if (distance < nearest) {
                    nearest = distance;
                    best = new SoldierGrenadeAnchor(hull == null ? 0 : VsPhysics.shipId(hull), part.getId(),
                            part.getUUID(), cell, contact.getLocation(), contact.getDirection());
                }
                break;
            }
        }
        return best;
    }

    static Object carrier(Level level, AbstractContraptionEntity part) {
        Object ship = VsPhysics.shipAt(level, part.blockPosition());
        return ship == null ? null : VsPhysics.loadedShipById(level, VsPhysics.shipId(ship));
    }

    static Vec3 toPart(AbstractContraptionEntity part, Object hull, Vec3 world) {
        Vec3 base = hull == null ? world : VsPhysics.pointToLocal(hull, world, false);
        return base == null ? null : part.toLocalVector(base, 1);
    }

    Vec3 resolve(Level level, float partial, boolean render) {
        Object hull = ship <= 0 ? null : level.isClientSide ? VsPhysics.clientShip(level, ship) : VsPhysics.loadedShipById(level, ship);
        if (ship > 0 && hull == null) return null;
        Vec3 at = local.add(Vec3.atLowerCornerOf(face.getNormal()).scale(GAP));
        if (identity != null) {
            var e = level.getEntity(part);
            if (level instanceof ServerLevel server && (e == null || !identity.equals(e.getUUID()))) e = server.getEntity(identity);
            if (!(e instanceof AbstractContraptionEntity body) || !body.isAlive() || !identity.equals(body.getUUID())
                    || body.getContraption() == null) return null;
            var block = body.getContraption().getBlocks().get(cell);
            if (block == null || block.state().isAir()) return null;
            at = render && body instanceof CranePartEntity rig ? rig.renderPoint(at, partial) : body.toGlobalVector(at, partial);
        } else if (hull == null || !level.isClientSide && (ExistingBlockEntities.blockState(level, cell).isAir()
                || VsPhysics.shipId(VsPhysics.shipAt(level, cell)) != ship)) return null;
        if (hull != null) at = VsPhysics.pointToWorld(hull, at, render);
        return SoldierGrenadeWorld.finite(at) ? at : null;
    }

    CompoundTag save() {
        var tag = new CompoundTag();
        tag.putLong("ship", ship);
        if (identity != null) {
            tag.putUUID("uuid", identity);
            tag.putInt("part", part);
        }
        tag.putLong("cell", cell.asLong());
        tag.putDouble("x", local.x);
        tag.putDouble("y", local.y);
        tag.putDouble("z", local.z);
        tag.putInt("face", face.get3DDataValue());
        return tag;
    }

    static SoldierGrenadeAnchor read(CompoundTag t) {
        if (!t.contains("cell")) return null;
        BlockPos cell = BlockPos.of(t.getLong("cell"));
        Vec3 local = new Vec3(t.getDouble("x"),t.getDouble("y"),t.getDouble("z"));
        if (!(local.distanceToSqr(Vec3.atCenterOf(cell)) <= 4)) return null;
        return new SoldierGrenadeAnchor(t.getLong("ship"), t.getInt("part"), t.hasUUID("uuid") ? t.getUUID("uuid") : null,
                cell, local, Direction.from3DDataValue(t.getInt("face")));
    }
}
