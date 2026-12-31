package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.bread.fx.BreadCombatEffects;
import com.yourname.radaraddon.bread.rpg.BreadRpgTerminal;
import com.yourname.radaraddon.bread.rpg.InfantryArmorHit;
import com.yourname.radaraddon.campaign.CampaignCombat;
import com.yourname.radaraddon.init.ModParticles;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.combat.HitMarkerServer;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.destruction.WeaponDestruction;
import com.yourname.radaraddon.destruction.WeaponDestructionService;
import com.yourname.radaraddon.destruction.WeaponEntityBlast;
import com.yourname.radaraddon.eventplatform.EventPlatform;
import com.yourname.radaraddon.turret.TurretRingBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackArmor;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.Comparator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.Entity;

/** The planner protects nearby allies before release. Once thrown, exposure and damage apply to both sides. */
public final class SoldierGrenadeBlast {
    private SoldierGrenadeBlast() {}

    static void bundleEffects(ServerLevel level, Vec3 at, boolean breached) {
        BreadRpgTerminal.effects(level, at);
        BreadCombatEffects.particles(level, ModParticles.CLUSTER_BURST.get(), at,
                breached ? 12 : 8, .17, .14, .17, .085);
        BreadCombatEffects.particles(level, ParticleTypes.LARGE_SMOKE, at.add(0, .18, 0),
                16, .28, .24, .28, .075);
    }

    static void detonate(ServerLevel level, SoldierGrenadeEntity grenade, Entity owner, SoldierGrenadeAnchor anchor) {
        Vec3 at = grenade.position();
        boolean bundle = grenade.bundle();
        float power = SoldierGrenadeBallistics.POWER;
        if (!WeaponDestruction.beginTerminal(grenade, at, power)) return;
        if (!bundle) WeaponEntityBlast.applyLoaded(level, grenade, at, power, body -> {
            if (body instanceof AbstractContraptionEntity) return false;
            Vec3 point = body.getBoundingBox().getCenter();
            var hit = SoldierGrenadeWorld.clip(level, at, point);
            return hit != null && hit.miss() && SoldierGrenadeAnchor.first(level, at, point) == null;
        });

        int changed = 0;
        // Players and allied infantry share a side byte. Only a verified player may override the allied terrain veto.
        ServerPlayer player = owner instanceof ServerPlayer p ? p : null;
        if (player != null || grenade.sourceSide() == SoldierSide.ENEMY && (!bundle || safeForSquad(level, grenade, owner))) {
            double range = bundle ? 2.6 : 2.0;
            for (var part : SoldierGrenadeAnchor.parts(level, at, at, range)) {
                Object ship = SoldierGrenadeAnchor.carrier(level, part);
                if (ship == null && !SoldierGrenadeWorld.finite(part.position())) continue;
                if (ship != null && !allowed(level, player, ship)) continue;
                Vec3 local = SoldierGrenadeAnchor.toPart(part, ship, at);
                if (local != null) changed += partBlast(level, part, ship, local, range, bundle);
            }
            if (player != null || !bundle) changed += blast(level, player, null, at, at, range, bundle, null);
            for (Object ship : VsPhysics.rayShips(level, at, at, range)) {
                if (!allowed(level, player, ship)) continue;
                Vec3 local = VsPhysics.pointToLocal(ship, at, false);
                if (local != null) changed += blast(level, player, ship, at, local, range, bundle, anchor);
            }
        }
        if (bundle) bundleEffects(level, at, changed > 0);
    }

    private static boolean allowed(ServerLevel level, ServerPlayer player, Object ship) {
        long id = VsPhysics.shipId(ship);
        if (VsPhysics.loadedShipById(level, id) == null) return false;
        if (player == null) return SoldierBundleTarget.hostile(level, SoldierSide.ENEMY, id);
        return !HitMarkerServer.friendlyHull(level, player, 0, id)
                && !EventPlatform.protectedHull(level, id, 0, player.getUUID());
    }

    private static boolean safeForSquad(ServerLevel level, SoldierGrenadeEntity grenade, Entity owner) {
        Vec3 at = grenade.position();
        for (var body : level.getEntitiesOfClass(LivingEntity.class, new AABB(at,at).inflate(4),
                b -> b.isAlive() && !b.isSpectator())) {
            if (body.distanceToSqr(at) < (body == owner ? 9 : 16)
                    && (body == owner || body instanceof SoldierBody actor && actor.side() == grenade.sourceSide())) return false;
        }
        return true;
    }

    // Include adjacent columns for block update notifications.
    private static boolean resident(ServerLevel level, BlockPos cell) {
        if (level.isOutsideBuildHeight(cell)) return false;
        for (int x=(cell.getX()-1)>>4; x<=(cell.getX()+1)>>4; x++)
            for (int z=(cell.getZ()-1)>>4; z<=(cell.getZ()+1)>>4; z++)
                if (level.getChunkSource().getChunkNow(x,z) == null) return false;
        return true;
    }

    private static java.util.List<BlockPos> nearby(Vec3 point, double radius) {
        return BlockPos.betweenClosedStream(new AABB(point,point).inflate(radius))
                .filter(p -> p.distToCenterSqr(point) <= radius * radius).map(BlockPos::immutable)
                .sorted(Comparator.comparingDouble(p -> p.distToCenterSqr(point))).toList();
    }

    // One directed breach per hull. Immediate contacts cannot lease terrain or wait for a missing ship.
    private static int blast(ServerLevel level, ServerPlayer player, Object ship, Vec3 at, Vec3 local,
                             double range, boolean bundle, SoldierGrenadeAnchor anchor) {
        long id = VsPhysics.shipId(ship);
        int broken = 0;
        var owner = CampaignCombat.owner(player);
        boolean direct = anchor != null && anchor.identity() == null && id > 0 && anchor.ship() == id;
        for (BlockPos pos : nearby(local, range)) {
            if (direct && bundle && !pos.equals(anchor.cell())) continue;
            if (!resident(level, pos)) continue;
            var state = ExistingBlockEntities.blockState(level, pos);
            if (state.isAir() || !state.getFluidState().isEmpty() || VsPhysics.shipId(VsPhysics.shipAt(level,pos)) != id
                    || !WeaponDestructionService.mayAlterSurface(level, pos)) continue;
            Vec3 inward = Vec3.atCenterOf(pos).subtract(local).normalize();
            if (bundle && ship != null) {
                if (direct) inward = Vec3.atLowerCornerOf(anchor.face().getOpposite().getNormal());
                Vec3 direction = VsPhysics.directionToWorld(ship, inward, false);
                if (direction == null) break;
                var hit = new BlockHitResult(at, Direction.getNearest(-inward.x,-inward.y,-inward.z), pos, false);
                broken = InfantryArmorHit.bundle(level, hit, direction, owner);
                if (broken > 0 || TrackArmor.isTrack(state)) VsPhysics.applyForce(ship, direction.normalize().scale(22000));
                break;
            }
            if (TrackArmor.isTrack(state)) {
                TrackArmor.rpgImpact(level, pos, local, false);
                break;
            }
            if (state.getBlock().getExplosionResistance() > (bundle ? 12 : 6)) continue;
            double distance = Math.sqrt(pos.distToCenterSqr(local));
            double budget = WeaponDestructionService.cannonIronHealth(level,pos) * (bundle ? 2.4 : 1.3)
                    * (1 - .55 * distance / range);
            if (WeaponDestructionService.cannonPenetrate(level, pos, Math.max(1,budget),false,0,owner) >= 0) {
                if (++broken == 1 && ship != null) {
                    Vec3 dir = VsPhysics.directionToWorld(ship, inward, false);
                    if (dir != null) VsPhysics.applyForce(ship, dir.normalize().scale(8500));
                }
                if (broken >= (bundle ? 12 : 6)) break;
            }
        }
        return broken;
    }

    private static int partBlast(ServerLevel level, AbstractContraptionEntity part, Object ship, Vec3 local,
                                 double range, boolean bundle) {
        var body = part.getContraption();
        int broken = 0;
        for (BlockPos cell : nearby(local, range)) {
            var info = body.getBlocks().get(cell);
            if (info == null || info.state().isAir() || info.state().getBlock().getExplosionResistance() > (bundle ? 24 : 6)) continue;
            Vec3 at = part.toGlobalVector(Vec3.atCenterOf(cell), 1);
            if (ship != null) at = VsPhysics.pointToWorld(ship, at, false);
            if (!SoldierGrenadeWorld.loaded(level, at, at, 0)
                    || !WeaponDestructionService.mayAlterSurface(level, BlockPos.containing(at))) continue;
            if (part instanceof CranePartEntity rig && rig.owner() != null
                    && ExistingBlockEntities.get(level,rig.owner()) instanceof TurretRingBlockEntity ring) {
                if (ring.part() != rig || !ring.breakBlock(cell,at,bundle,level.random.nextDouble())) continue;
            } else {
                if (info.state().getDestroySpeed(net.minecraft.world.level.EmptyBlockGetter.INSTANCE,cell) < 0) continue;
                part.setBlock(cell,new StructureBlockInfo(cell, Blocks.AIR.defaultBlockState(),null));
                body.invalidateColliders();
            }
            if (++broken >= (bundle ? 4 : 2)) break;
        }
        return broken;
    }
}
