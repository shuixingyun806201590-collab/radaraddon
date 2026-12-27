package com.yourname.radaraddon.ai.ground.guards;

import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.blocks.ai_manager.AIManagerBlockEntity;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.GroundPilots;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.ai.ground.body.GroundTaovTurret;
import com.yourname.radaraddon.ai.ground.core.GroundCoreBlockEntity;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.bread.procedures.ShellrackexplodeProcedure;
import com.yourname.radaraddon.campaign.CampaignBodies;
import com.yourname.radaraddon.campaign.CampaignCombat;
import com.yourname.radaraddon.campaign.CampaignSavedData;
import com.yourname.radaraddon.campaign.CampaignUnit;
import com.yourname.radaraddon.crew.CrewShipScan;
import com.yourname.radaraddon.director.NativeBreaks;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.shipyard.ShipYardCaptureGuard;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** N90M/Z90M terminal damage. Death is latched before effects or any native structure removal can re-enter. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GroundGuardCasualties {
    public static final String DEAD = "GuardCatastrophic";
    private static final Map<ServerLevel, Map<Long, GroundGuardLife>> LIVE = new IdentityHashMap<>();
    private static final List<GroundGuardLife> PENDING = new ArrayList<>();
    private static final long CLEANUP_TICKS = 120;

    private GroundGuardCasualties() {}

    /** Runs before driving and combat. A saved wreck never rearms and never replays its cookoff on load. */
    public static boolean tick(ServerLevel level, GroundCoreBlockEntity core, String model) {
        if (!GroundGuardRules.supports(model) || !live(level)) return true;
        Object ship = VsPhysics.shipAt(level, core.getBlockPos());
        long id = VsPhysics.shipId(ship), now = level.getGameTime();
        if (ship == null || id <= 0 || (AIServer.MANAGER != null && AIServer.MANAGER.isInPool(id)) || GroundTankSpawner.building(level, id))
            return !core.getPersistentData().getBoolean(DEAD);
        Map<Long, GroundGuardLife> units = LIVE.computeIfAbsent(level, unused -> new HashMap<>());
        GroundGuardLife state = units.get(id);
        if (state == null || state.core != core || state.ship != ship || !state.model.equals(model) || now < state.seen) {
            if (state != null && state.dead && PENDING.remove(state) && state.hullWreck != null)
                state.hullWreck.discard();
            state = new GroundGuardLife(level, id, ship, core, model, now);
            units.put(id, state);
            if (core.getPersistentData().getBoolean(DEAD)) {
                state.dead = true; state.deadAt = now;
                PENDING.add(state);
                park(state);
            }
        }
        state.seen = now;
        if (now >= state.nextParts) { state.nextParts = now + 20; parts(state); }
        if (state.dead) markManager(state);
        return !state.dead;
    }

    /** Positive, actual RPG/CBC/projectile contact with an AI core, including a hit that does not break its block. */
    public static void hit(ServerLevel level, BlockPos pos) {
        hit(level, pos, null);
    }
    private static void hit(ServerLevel level, BlockPos pos, Entity source) {
        if (!live(level) || pos == null || !level.isLoaded(pos)) return;
        BlockState block = level.getBlockState(pos);
        if (!coreBlock(block)) return;
        if (!com.yourname.radaraddon.destruction.WeaponDestructionService.mayAlterSurface(level, pos)) return;
        GroundGuardLife state = at(level, pos);
        if (eligible(state)) die(state, "AI core hit", source);
    }

    /** Called at LevelChunk.setBlockState HEAD, before CBC/TAOV onRemove can disassemble a destroyed mount. */
    public static void beforeBlockChange(Level world, BlockPos pos, BlockState old, BlockState next) {
        if (!(world instanceof ServerLevel level) || !live(level) || old == null || next == null
                || old.getBlock() == next.getBlock() || !criticalBlock(old)) return;
        GroundGuardLife state = at(level, pos);
        if (state != null && pos.equals(state.core.getBlockPos()) && (state.dead || eligible(state)))
            state.coreDestroyed = true;
        if (!eligible(state)) return;
        if (coreBlock(old) || GroundGuardRules.cannon(state.model) && pos.equals(state.mount))
            die(state, coreBlock(old) ? "AI core destroyed" : "cannon mount destroyed");
    }

    /** The TAOV mixin passes its real baseline; no guessed VS mass or delayed hpLeft snapshot is used. */
    public static void managerTick(Object value, double initialMass, double deadlineFraction) {
        if (!(value instanceof AIManagerBlockEntity manager) || !(manager.getLevel() instanceof ServerLevel level) || !live(level)) return;
        if (manager.getPersistentData().getBoolean(DEAD)) { zero(manager); return; }
        GroundGuardLife state = find(level, manager.getShipOrGroundID());
        if (state == null || state.manager != manager || !eligible(state)) return;
        double mass = GroundTaovTurret.inertiaMass(state.ship);
        if (!(initialMass > 1) || !Double.isFinite(mass) || !Double.isFinite(deadlineFraction)
                || deadlineFraction < 0 || deadlineFraction >= 1) return;
        AiCombatMass.noteHpSpan(state.shipId, initialMass * (1 - deadlineFraction));
        double effective = AiCombatMass.effectiveMass(state.shipId, mass);
        if (!Double.isFinite(effective)) return;
        state.hp = Math.max(0, Math.min(1, (effective / initialMass - deadlineFraction) / (1 - deadlineFraction)));
        if (state.hp <= 0) die(state, "HP zero");
    }

    /** Also catches TAOV's native NO_MASS path before native selfExplode or its delayed pool recycling. */
    public static void managerCrash(Object value) {
        if (!(value instanceof AIManagerBlockEntity manager) || !(manager.getLevel() instanceof ServerLevel level)) return;
        GroundGuardLife state = find(level, manager.getShipOrGroundID());
        if (state != null && state.manager == manager && eligible(state)) die(state, "TAOV fatal damage");
    }

    /** Only our latched guard wreck replaces TAOV's generic explosion with the existing ammo-rack cookoff. */
    public static boolean replacesExplosion(Object value) {
        return value instanceof AIManagerBlockEntity manager && manager.getPersistentData().getBoolean(DEAD);
    }

    /** Campaign HP reaches zero before CampaignGroundTanks tears down the physical hull. */
    public static void campaignDeath(ServerLevel level, long shipId) {
        GroundGuardLife state = find(level, shipId);
        if (eligible(state)) die(state, "campaign HP zero");
    }

    public static void coreUnloaded(Level level, BlockPos pos) {
        Map<Long, GroundGuardLife> units = LIVE.get(level);
        if (units == null) return;
        units.values().removeIf(state -> !state.dead && state.core.getBlockPos().equals(pos));
        if (units.isEmpty()) LIVE.remove(level);
    }

    /** Actual AIPool.discard RETURN, before that same native ship identity can be issued as another template. */
    public static void forget(long shipId) {
        for (Map<Long, GroundGuardLife> units : LIVE.values()) {
            var state = units.get(shipId);
            if (state != null && (!state.dead || retired(state))) units.remove(shipId, state);
        }
        LIVE.values().removeIf(Map::isEmpty);
        PENDING.removeIf(state -> {
            if (state.shipId != shipId || !retired(state)) return false;
            state.cleanupDone = true;
            return true;
        });
    }

    /** Same span as the native health bar, including physical block loss as well as combat debits. */
    public static double wear(ServerLevel level, long id) {
        var state = find(level,id);
        double debit = AiCombatMass.groundWear(id);
        if (state == null || !Double.isFinite(state.hp)) return debit;
        return Math.max(1 - state.hp, debit);
    }

    public static boolean wreck(ServerLevel level, long shipId) {
        GroundGuardLife state = find(level, shipId);
        return state != null && state.dead;
    }

    private static GroundGuardLife at(ServerLevel level, BlockPos pos) {
        return find(level, VsPhysics.shipId(VsPhysics.shipAt(level, pos)));
    }
    private static GroundGuardLife find(ServerLevel level, long id) {
        Map<Long, GroundGuardLife> units = LIVE.get(level); return units == null ? null : units.get(id);
    }
    private static boolean live(ServerLevel level) {
        return level != null && VsPhysics.isLiveLevel(level) && level.getServer().isSameThread();
    }
    private static boolean eligible(GroundGuardLife state) {
        return state != null && !state.dead && live(state.level) && !state.core.isRemoved()
                && ExistingBlockEntities.get(state.level, state.core.getBlockPos()) == state.core
                && VsPhysics.loadedShipById(state.level, state.shipId) == state.ship
                && !ShipYardCaptureGuard.isActive() && !CampaignBodies.isRetiring(state.shipId)
                && !TaovAiBridge.pooled(state.shipId) && !GroundTankSpawner.building(state.level, state.shipId);
    }
    private static boolean coreBlock(BlockState state) {
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        return "radaraddon:ground_ai_core".equals(id) || "taov_core:ai_manager".equals(id)
                || "taov_core:ai_schematic".equals(id) || "vscontrolcraft:ai_manager".equals(id)
                || "vscontrolcraft:ai_schematic".equals(id);
    }
    public static boolean criticalBlock(BlockState state) {
        return coreBlock(state) || "createbigcannons:cannon_mount".equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
    }
    private static void parts(GroundGuardLife state) {
        if (!(VsPhysics.shipLevel(state.level, state.ship) instanceof ServerLevel yard)) return;
        CrewShipScan.forEach(yard, state.ship, be -> {
            if (be instanceof AIManagerBlockEntity manager) state.manager = manager;
            if ("createbigcannons:cannon_mount".equals(BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).toString()))
                state.mount = be.getBlockPos().immutable();
        });
    }

    private static void die(GroundGuardLife state, String cause) {
        die(state, cause, null);
    }
    private static void die(GroundGuardLife state, String cause, Entity source) {
        state.dead = true; state.hp = 0; state.deadAt = state.level.getGameTime();
        // Persist and stop first: block-removal callbacks, the native crash hook and campaign death can all re-enter.
        state.core.getPersistentData().putBoolean(DEAD, true);
        com.yourname.radaraddon.campaign.FriendlyArmor.frontLoss(state.level,state.shipId,state.core);
        state.core.getPersistentData().putBoolean("GuardAttackDisabled", true);
        state.core.setGuardCombatBlocked(true);
        state.core.setChanged();
        markManager(state);
        park(state);
        PENDING.add(state);
        Vec3 center = state.mount == null ? VsPhysics.worldPos(state.ship)
                : VsPhysics.pointToWorld(state.ship, Vec3.atCenterOf(state.mount).add(0, 1, 0), false);
        double mass = GroundTaovTurret.inertiaMass(state.ship);
        if (Double.isFinite(mass) && mass > 0) AiCombatMass.sinkExact(state.level, state.shipId, mass);
        if("n1000".equals(state.model))state.mount=com.yourname.radaraddon.ai.ground.body.GiantTurret.primary(state.core.getBlockPos());
        boolean detached = GroundGuardRules.cannon(state.model) && state.mount != null
                && com.yourname.radaraddon.ai.ground.debris.GroundTurretBlowoff.detach(state.level, state.shipId, state.mount);
        // Capture before native settlement can return the ship to its pool. Never
        // remove a VS structure from inside a block replacement callback.
        if(GroundGuardRules.cannon(state.model) || "z90m".equals(state.model)){
            state.hullWreck=com.yourname.radaraddon.ai.ground.debris.HullDebris.create(state.level,state.ship,state.shipId);
            if(state.hullWreck==null)RadarAddonMod.LOGGER.warn("[debris] no complete hull snapshot for {}, retaining normal cleanup",state.shipId);
        }
        if (center != null && Double.isFinite(center.lengthSqr()) && Math.abs(center.x) < 27_000_000 && Math.abs(center.z) < 27_000_000) {
            ShellrackexplodeProcedure.execute(state.level, center.x, center.y, center.z, state.shipId);
            com.yourname.radaraddon.campaign.DispatchLoss.cookoff(state.level, state.shipId, state.model, center, source);
            if (NativeBreaks.accepting(state.level))
                NativeBreaks.note(state.level, "COOKOFF", state.shipId, center.x, center.y, center.z,
                        "model=" + state.model + ";cause=" + cause + ";detached=" + detached,
                        state.hullWreck == null ? null : state.hullWreck.getUUID());
        }
        // Native battle notification may retire a hull; transfer its turret and capture the world effect before that callback.
        GroundGuardNativeDeath.settle(state.manager);
        RadarAddonMod.LOGGER.info("[GuardCasualty] {} ship {}: {}; turret detached={}", state.model, state.shipId, cause, detached);
    }

    private static void park(GroundGuardLife state) {
        if (state.core.getPersistentData().hasUUID("SupportOrder"))
            com.yourname.radaraddon.campaign.FriendlyArmor.lost(state.shipId, state.core);
        GroundGuardCombat.coreRemoved(state.level, state.core.getBlockPos());
        BlockState block = state.core.getBlockState();
        Direction facing = block.hasProperty(HorizontalDirectionalBlock.FACING) ? block.getValue(HorizontalDirectionalBlock.FACING) : Direction.NORTH;
        GroundPilots.coreBroken(state.level, state.core.getBlockPos(), facing);
    }
    private static void markManager(GroundGuardLife state) {
        if (!state.dead || !state.core.getPersistentData().getBoolean(DEAD)) return;
        AIManagerBlockEntity manager = state.manager;
        if (manager == null || manager.isRemoved() || manager.getLevel() != state.level
                || ExistingBlockEntities.get(state.level, manager.getBlockPos()) != manager
                || VsPhysics.shipAt(state.level, manager.getBlockPos()) != state.ship) return;
        if (!manager.getPersistentData().getBoolean(DEAD)) {
            manager.getPersistentData().putBoolean(DEAD, true);
            manager.setChanged();
        }
        zero(manager);
    }

    private static void zero(AIManagerBlockEntity manager) {
        if (manager == null) return;
        manager.hpLeft = 0;
        if (manager.isRemoved() || manager.getLevel() == null) return;
        manager.aiNetwork().ifPresent(network -> {
            AIVehicleBlackboard data = network.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
            if (data != null) data.hpRemain = 0;
        });
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void projectile(ProjectileImpactEvent event) {
        if (event.isCanceled() || event.getImpactResult() == ProjectileImpactEvent.ImpactResult.STOP_AT_CURRENT_NO_DAMAGE) return;
        if (event.getEntity().level() instanceof ServerLevel level && event.getRayTraceResult() instanceof BlockHitResult hit)
            hit(level, hit.getBlockPos(), event.getEntity());
    }
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void attacked(PlayerInteractEvent.LeftClickBlock event) {
        if (event.isCanceled() || event.getUseBlock() == net.minecraftforge.eventbus.api.Event.Result.DENY) return;
        if (event.getAction() == PlayerInteractEvent.LeftClickBlock.Action.START && event.getLevel() instanceof ServerLevel level)
            hit(level, event.getPos(), event.getEntity());
    }
    @SubscribeEvent public static void tickEnd(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || PENDING.isEmpty()) return;
        // Native settlement and campaign callbacks can synchronously pool a different pending hull.
        for (GroundGuardLife state : List.copyOf(PENDING)) {
            if (!live(state.level) || state.cleanupDone) continue;
            long now = state.level.getGameTime();
            if (now < state.nextRetry) continue;
            if (!original(state, now)) continue;
            if (now >= state.nextParts && (state.manager == null || state.manager.isRemoved())) {
                state.nextParts = now + 20;
                parts(state);
            }
            markManager(state);
            if (!state.campaignSettled) {
                state.campaignSettled = true;
                CampaignUnit unit = CampaignSavedData.get(state.level).byShip(state.shipId);
                if (unit != null && unit.alive() && ("radaraddon:n1000".equals(unit.blueprint) || "radaraddon:n54".equals(unit.blueprint) || "radaraddon:n90m".equals(unit.blueprint) || "radaraddon:z90m".equals(unit.blueprint)))
                    CampaignCombat.damage(state.level, unit, unit.hp, null);
            }
            boolean copied = state.hullWreck != null && !state.hullWreck.isRemoved();
            if (!copied && now >= state.deadAt && now - state.deadAt < CLEANUP_TICKS) continue;
            if (!original(state, now)) continue;
            long id = state.shipId;
            long canonical = AiCombatMass.canonical(state.level, id);
            // A detached turret can change the group root. Never follow that remap for deletion.
            boolean accepted = canonical == id ? AiCombatMass.discardAi(state.level, id)
                    : AiCombatMass.discardExact(state.level, id);
            if (state.cleanupDone || retired(state)) {
                finish(state);
            } else {
                retry(state, now, (accepted ? "TAOV retirement unconfirmed" : "discardAi returned false")
                        + (canonical == id ? "" : ", canonical=" + canonical));
            }
        }
    }

    private static boolean retired(GroundGuardLife state) {
        return AIServer.MANAGER != null && AIServer.MANAGER.isInPool(state.shipId)
                || VsPhysics.loadedShipById(state.level, state.shipId) == null
                && VsPhysics.shipById(state.level, state.shipId) == null;
    }

    private static void finish(GroundGuardLife state) {
        state.cleanupDone = true;
        PENDING.remove(state);
        var units = LIVE.get(state.level);
        if (units != null) units.remove(state.shipId, state);
    }

    private static boolean original(GroundGuardLife state, long now) {
        if (state.cleanupDone) return false;
        if (retired(state)) { finish(state); return false; }
        var level = state.level;
        var pos = state.core.getBlockPos();
        Object ship = VsPhysics.loadedShipById(level, state.shipId);
        if (ship == null || !level.hasChunkAt(pos)) {
            state.nextRetry = now + 20; // Unloaded does not mean deleted.
            return false;
        }
        BlockEntity current = ExistingBlockEntities.get(level, pos);
        if (ship != state.ship || find(level, state.shipId) != state || !state.dead
                || !state.core.getPersistentData().getBoolean(DEAD)
                || current != null && current != state.core || GroundTankSpawner.building(level, state.shipId)) {
            // A different deployment owns this id. Never apply the old death tag to its manager.
            if (state.hullWreck != null) state.hullWreck.discard();
            RadarAddonMod.LOGGER.warn("[GuardCasualty] shipId={} deployment or death tag changed, cancelled stale cleanup",state.shipId);
            finish(state);
            return false;
        }
        if (current == null && !state.coreDestroyed || ShipYardCaptureGuard.isActive()
                || CampaignBodies.isRetiring(state.shipId)) {
            retry(state, now, current == null ? "core identity unavailable" : "capture/retirement in progress");
            return false;
        }
        return true;
    }

    private static void retry(GroundGuardLife state, long now, String reason) {
        if (state.hullWreck != null) {
            state.hullWreck.discard();
            state.hullWreck = null;
        }
        int attempt = ++state.failures;
        // A forced VS delete bypasses TAOV and can corrupt a pool lease. Back off instead.
        state.nextRetry = now + (attempt < 8 ? 20 : 200);
        if (attempt < 8)
            RadarAddonMod.LOGGER.warn("[GuardCasualty] shipId={} retry={} reason={}", state.shipId, attempt, reason);
        else if (attempt == 8 || attempt % 30 == 0)
            RadarAddonMod.LOGGER.error("[GuardCasualty] shipId={} retries={} reason={}, retaining guarded slow retry",
                    state.shipId, attempt, reason);
    }
    /** With no surviving core there will be no block tick to reconstruct this request next session. */
    @SubscribeEvent public static void stopping(net.minecraftforge.event.server.ServerStoppingEvent event) {
        for (var state : List.copyOf(PENDING)) {
            if (!state.coreDestroyed || state.level.getServer() != event.getServer()
                    || !original(state, state.level.getGameTime())) continue;
            AiCombatMass.discardExact(state.level, state.shipId);
            if (retired(state)) finish(state);
            else RadarAddonMod.LOGGER.error("[GuardCasualty] shipId={} core destroyed, TAOV retirement unconfirmed on shutdown",state.shipId);
        }
    }

    @SubscribeEvent public static void unloaded(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            LIVE.remove(level); PENDING.removeIf(state -> state.level == level);
        }
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) { LIVE.clear(); PENDING.clear(); }
}
