package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.block.entity.MagazineBlockEntity;
import com.yourname.radaraddon.destruction.WeaponDestructionService;
import com.yourname.radaraddon.magazine.MagazineCookoff;
import com.yourname.radaraddon.sfx.hit.HitSfxService;
import com.yourname.radaraddon.turret.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import javax.annotation.Nullable;

/** World contact with an exact storage address, or a live part cell. */
record TankContact(ServerLevel storage, BlockPos pos, BlockState state, Vec3 point, Vec3 normal,
                   @Nullable TurretHit turret) {
    static TankContact first(ServerLevel level, Vec3 from, Vec3 to) {
        var solid = WorldShipRayClip.clip(level, from, to, 0);
        TurretHit moving = TurretHits.first(level, from, solid.location());
        if (moving != null) return new TankContact(level, moving.builtPos(), moving.state(),
                moving.point(), moving.normal(), moving);
        if (solid.miss()) return null;
        Object ship = solid.shipId() == 0 ? null : VsPhysics.loadedShipById(level, solid.shipId());
        if (ship == null && solid.shipId() != 0) return null;
        if (!(VsPhysics.shipLevel(level, ship) instanceof ServerLevel storage) || !VsPhysics.isLiveLevel(storage)) return null;
        BlockPos pos = solid.blockPos();
        var chunk = storage.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null || VsPhysics.shipId(VsPhysics.shipAt(storage, pos)) != solid.shipId()) return null;
        Vec3 local = ship == null ? solid.location() : VsPhysics.pointToLocal(ship, solid.location(), false);
        Vec3 face = HitSfxService.faceNormal(storage, local, pos, to.subtract(from));
        if (face != null && ship != null) face = VsPhysics.directionToWorld(ship, face, false);
        if (face == null) face = from.subtract(to);
        return new TankContact(storage, pos, chunk.getBlockState(pos), solid.location(), face.normalize(), null);
    }

    boolean pierce(double damage,long ship,java.util.UUID operator) {
        if (com.yourname.radaraddon.eventplatform.EventPlatform.active(storage.getServer())
                && com.yourname.radaraddon.eventplatform.EventPlatform.protectedHull(storage,
                VsPhysics.shipId(VsPhysics.shipAt(storage,pos)),ship,operator)) return false;
        if (turret != null) return turret.breakBlock();
        if (ExistingBlockEntities.get(storage, pos) instanceof TurretRingBlockEntity ring) ring.markHit();
        if (ExistingBlockEntities.get(storage, pos) instanceof MagazineBlockEntity mag
                && mag.zone() != null && mag.zone().hasExplosiveStock()) {
            // A zone can straddle a chunk boundary. Never pull missing members into a contact tick.
            for (BlockPos member : mag.zone().members) if (!storage.isLoaded(member)) return false;
            MagazineCookoff.detonateZone(storage, mag.zone(), pos);
            return true;
        }
        return WeaponDestructionService.damageCell(storage, pos, Math.max(1, damage), true,ship,operator);
    }

    double resistance(boolean jet) {
        double strength = Math.max(0, state.getBlock().defaultDestroyTime());
        double armor = Math.max(0, state.getBlock().getExplosionResistance());
        double effective = Math.max(1, strength * 2 + armor);
        if (jet && (state.is(Blocks.IRON_BARS) || state.is(Blocks.CHAIN) || state.is(Blocks.IRON_TRAPDOOR))) effective += 45;
        return effective;
    }
}
