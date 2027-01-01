package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.BombDropSafe;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.bread.block.FireBombBlock;
import com.yourname.radaraddon.bread.network.MianbaosModernwarfareModVariables;
import com.yourname.radaraddon.campaign.CampaignCombat;
import com.yourname.radaraddon.combat.LaunchIdentity;
import com.yourname.radaraddon.combat.ShipDamageEvents;
import com.yourname.radaraddon.destruction.BlastWorldPoint;
import com.yourname.radaraddon.destruction.LegacyBlastShield;
import com.yourname.radaraddon.destruction.WeaponDestruction;
import com.yourname.radaraddon.destruction.WeaponDestructionService;
import com.yourname.radaraddon.eventplatform.EventPlatform;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.munitions.BreadSpreadFields;
import com.yourname.radaraddon.radionet.MiluNoGrief;
import com.yourname.radaraddon.strike.StrikeZoneOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The mounted block owns this blast. Its trigger can still have its own terminal event. */
final class FireBombCookoff {
    static final float POWER = 6.0F;
    static final int FIRE_RADIUS = 15;

    private FireBombCookoff() {}

    static void trigger(LevelAccessor world, double x, double y, double z, Entity cause, boolean hit) {
        if (!(world instanceof ServerLevel level) || !VsPhysics.isLiveLevel(level)
                || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;
        BlockPos pos = BlockPos.containing(x, y, z);
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return;
        // Forge replaces the block with air BEFORE wasExploded. A projectile leaves it in place.
        var state = chunk.getBlockState(pos);
        if (hit && (!(state.getBlock() instanceof FireBombBlock) || !ignites(level.getRandom().nextDouble()))) return;

        Vec3 local = Vec3.atCenterOf(pos);
        Vec3 at = BlastWorldPoint.worldOrNull(level, local);
        if (at == null || VsPhysics.inShipyard(level, at)) return;
        if (VsPhysics.inShipyard(level, local)) {
            long hull = VsPhysics.shipId(VsPhysics.shipAt(level, pos));
            long launch = launcher(cause);
            if (hull <= 0 || hull == launch || VsPhysics.loadedShipById(level, hull) == null
                    || EventPlatform.protectedHull(level, hull, launch, CampaignCombat.owner(cause))) return;
        }
        if (BombDropSafe.blockDetonation(cause) || MiluNoGrief.tagged(cause)
                || (cause == null && MiluNoGrief.taggedNear(level, at))
                || (BreadMissileVsSafety.launchShipId(cause) != 0 && BreadMissileVsSafety.isOwnShipBlast(cause, at))
                || StrikeZoneOps.protectsBlocks(level, at.x, at.z)
                || !WeaponDestructionService.mayAlterSurface(level, pos)) return;

        BlockPos center = BlockPos.containing(at);
        // Vanilla exposure traces and the neighbour updates on consumption must stay in resident columns.
        if (!loaded(level, center, FIRE_RADIUS) || (hit && !loaded(level, pos, 1))) return;
        boolean wet = level.isWaterAt(center);
        // An anonymous child gets its own UUID and Start veto. Preserve the old non-cratering interaction.
        if (!WeaponDestruction.withEntityDamage(level, null, at.x, at.y, at.z, POWER, false)) return;
        if (hit && (level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != chunk
                || chunk.getBlockState(pos) != state || !level.removeBlock(pos, false))) return;

        BreadBoomSounds.heavyBomb(level, at.x, at.y, at.z);
        AiCombatMass.onBurst(level, at.x, at.y, at.z, POWER, null);
        if (wet) {
            BreadSpreadFields.waterBurst(level, at.x, at.y, at.z);
            return;
        }
        BreadSpreadFields.igniteSphere(level, at.x, at.y, at.z);
        BreadSpreadFields.startNapalm(level, at.x, at.y, at.z);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(FIRE_RADIUS))) {
            if (target.getBoundingBox().distanceToSqr(at) > FIRE_RADIUS * FIRE_RADIUS) continue;
            if (!target.isInWater() && LegacyBlastShield.seen(level, at, target, pos) > 0f) {
                target.setSecondsOnFire(30);
            }
            if (target instanceof ServerPlayer player) {
                player.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY).ifPresent(capability -> {
                    capability.camera_shake = true;
                    capability.camera_shake_time = 100;
                    capability.syncPlayerVariables(player);
                });
            }
        }
    }

    static boolean ignites(double roll) {
        return roll >= 0 && roll < 0.3;
    }

    static long launcher(Entity cause) {
        long ship = ShipDamageEvents.launchShipOf(cause);
        return ship > 0 ? ship : Math.max(0L, LaunchIdentity.fromShip(cause));
    }

    static boolean loaded(ServerLevel level, BlockPos pos, int radius) {
        for (int x = (pos.getX() - radius) >> 4; x <= (pos.getX() + radius) >> 4; x++) {
            for (int z = (pos.getZ() - radius) >> 4; z <= (pos.getZ() + radius) >> 4; z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
            }
        }
        return true;
    }
}
