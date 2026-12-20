package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.ChunkLineLoaded;
import com.yourname.radaraddon.radionet.MiluStrikeOps;
import com.yourname.radaraddon.radionet.RadioServerConfig;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.UUID;

/** Motorized AI only. All mutable state belongs to the current server's overworld ledger. */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class MotorArtillery {
    private MotorArtillery() {}

    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        // Load the small persistent ledger at startup, before the tick/request path needs it.
        if (event.getServer().overworld() != null) MotorArtilleryData.get(event.getServer());
    }

    static boolean eligible(ServerLevel level, SiegeSoldier soldier) {
        if (level == null || soldier == null || soldier.level() != level || !soldier.isAlive()
                || soldier.isRemoved() || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return false;
        SoldierSquad squad = SiegeInfantry.squad(soldier);
        return squad != null && squad.motorized && squad.id == soldier.squad() && squad.town == soldier.town()
                && SiegeInfantry.of(soldier.town()).contains(soldier) && SiegeInfantry.wanted(level, soldier);
    }

    /** Called only after the ordinary soldier target selection has confirmed a visible hostile world point. */
    static boolean sighted(ServerLevel level, SiegeSoldier soldier, Vec3 aim, long now) {
        if (!eligible(level, soldier) || !level.getServer().isSameThread() || !worldPoint(aim)) return false;
        Vec3 origin = soldier.position();
        if (!worldPoint(origin)) return false;
        double distance = origin.distanceTo(aim);
        if (distance < MiluStrikeOps.MIN_RANGE || distance > 2500.0 || !loaded(level, aim.x, aim.z)) return false;
        MotorArtilleryData data = MotorArtilleryData.get(level.getServer());
        if (data.busy()) return false;
        MotorArtilleryMission mission = new MotorArtilleryMission(soldier.getUUID(), soldier.town(), soldier.squad(),
                level.dimension(), origin, aim, RadioServerConfig.miluAllowGrief(), now);
        if (!data.reserve(mission)) return false;
        soldier.cue(SoldierField.RADIO);
        MiluStrikeOps.playOneVolley(level, mission.job);
        com.yourname.radaraddon.campaign.CampaignCitySiege.supportNotice(level,mission.town);
        RadarAddonMod.LOGGER.info("[MotorArtillery] town {} squad {} called one small HE volley ({} rounds, {}m) at {}",
                mission.town, mission.squad, mission.job.roundsLeft, mission.job.scatterM, aim);
        return true;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer() == null) return;
        MinecraftServer server = event.getServer();
        if (server.overworld() == null) return;
        MotorArtilleryData data = MotorArtilleryData.get(server);
        if (!data.busy()) return;
        for (MotorArtilleryRound round : new ArrayList<>(data.rounds.values())) reconcile(server, data, round);
        MotorArtilleryMission mission = data.pending;
        if (mission == null) return;
        ServerLevel level = server.getLevel(mission.job.dim);
        if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
            data.stopPending(mission);
            return;
        }
        // Any surviving member of the issuing squad may keep the call alive after its original observer falls.
        SiegeSoldier caller = null;
        for (SiegeSoldier member : SiegeInfantry.of(mission.town)) {
            if (member.squad() == mission.squad && eligible(level, member)) { caller = member; break; }
        }
        long now = level.getGameTime();
        if (caller == null || mission.expired(now)) {
            if (caller != null) RadarAddonMod.LOGGER.warn("[MotorArtillery] mission {} stopped after launch retries; {} native rounds still tracked",
                    mission.id, data.rounds.size());
            data.stopPending(mission);
            return;
        }
        if (!mission.due(now)) return;
        long sourceStamp = caller.stamp();
        UUID[] attempted = {null};
        Entity launched;
        try {
            launched = MiluStrikeOps.fireCannon(level, mission.job, caller, entity -> {
                Vec3 from = entity.position();
                var tag = entity.getPersistentData();
                Vec3 hit = new Vec3(tag.getDouble("target_x"), tag.getDouble("target_y"), tag.getDouble("target_z"));
                if (!worldPoint(from) || !worldPoint(hit) || !level.getWorldBorder().isWithinBounds(BlockPos.containing(hit))
                        || !ChunkLineLoaded.all(from.x, from.z, hit.x, hit.z,
                        (x, z) -> level.getChunkSource().getChunkNow(x, z) != null)) return false;
                tag.putLong("CampaignSource", sourceStamp);
                tag.putUUID(MotorArtilleryData.PROJECTILE_MISSION, mission.id);
                attempted[0] = entity.getUUID();
                data.track(entity, mission.id);
                return true;
            });
        } catch (RuntimeException failure) {
            // A mod hook may throw after inserting a projectile: preserve any recorded native round until reconciled.
            data.stopPending(mission);
            if (attempted[0] != null) {
                MotorArtilleryRound round = data.rounds.get(attempted[0]);
                if (round != null) {
                    ServerLevel recordedLevel = server.getLevel(round.dimension);
                    round.entity = recordedLevel == null ? null : recordedLevel.getEntity(round.id);
                    round.waitForUnload = false;
                    round.absentChecks = 0;
                }
            }
            RadarAddonMod.LOGGER.error("[MotorArtillery] mission {} launch failed; preserving tracked native rounds", mission.id, failure);
            return;
        }
        if (launched == null) {
            if (attempted[0] != null) data.terminal(attempted[0]);
            mission.retry(now);
            return;
        }
        mission.fired(now);
        if (mission.job.roundsLeft == 0) data.stopPending(mission);
    }

    private static void reconcile(MinecraftServer server, MotorArtilleryData data, MotorArtilleryRound round) {
        Entity entity = round.entity;
        if (entity != null) {
            data.locate(round, entity);
            // Join events run before admission. A later handler may cancel them without removing the candidate.
            if (!entity.isRemoved() && entity.isAddedToWorld()) return;
            Entity.RemovalReason reason = entity.getRemovalReason();
            if (reason != null && reason.shouldDestroy()) { data.terminal(round.id); return; }
            round.entity = null;
            round.waitForUnload = reason == Entity.RemovalReason.UNLOADED_TO_CHUNK;
            round.absentChecks = 0;
        }
        ServerLevel level = server.getLevel(round.dimension);
        if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        Entity found = level.getEntity(round.id);
        if (found != null && !found.isRemoved()) { data.track(found, round.mission); return; }
        if (!level.areEntitiesLoaded(round.chunkKey())) {
            round.waitForUnload = false;
            round.absentChecks = 0;
            return;
        }
        // The UUID lookup contains accessible entities only; LOADED+HIDDEN is not proof that a shell is absent.
        if (!level.isPositionEntityTicking(new BlockPos(round.chunkX << 4, 0, round.chunkZ << 4))) {
            round.absentChecks = 0;
            return;
        }
        // Entity loading completes asynchronously. Never infer completion from getEntity(null) alone.
        if (!round.waitForUnload && ++round.absentChecks >= 2) data.terminal(round.id);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void joined(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !VS2ReflectionHelper.isLiveMinecraftLevel(level)
                || level.getServer().overworld() == null) return;
        Entity entity = event.getEntity();
        var tag = entity.getPersistentData();
        if (!tag.hasUUID(MotorArtilleryData.PROJECTILE_MISSION)) return;
        MotorArtilleryData.get(level.getServer()).track(entity, tag.getUUID(MotorArtilleryData.PROJECTILE_MISSION));
    }

    @SubscribeEvent
    public static void left(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !VS2ReflectionHelper.isLiveMinecraftLevel(level)
                || level.getServer().overworld() == null) return;
        Entity entity = event.getEntity();
        if (!entity.getPersistentData().hasUUID(MotorArtilleryData.PROJECTILE_MISSION)) return;
        MotorArtilleryData data = MotorArtilleryData.get(level.getServer());
        MotorArtilleryRound round = data.rounds.get(entity.getUUID());
        // Dimension transfer admits the replacement (same UUID) before the old instance leaves.
        if (round != null && round.entity != null && round.entity != entity
                && !round.entity.isRemoved() && round.entity.isAddedToWorld()) return;
        Entity.RemovalReason reason = entity.getRemovalReason();
        if (reason != null && reason.shouldDestroy()) { data.terminal(entity.getUUID()); return; }
        if (round != null) {
            data.locate(round, entity);
            round.entity = null;
            round.waitForUnload = reason == Entity.RemovalReason.UNLOADED_TO_CHUNK;
            round.absentChecks = 0;
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !VS2ReflectionHelper.isLiveMinecraftLevel(level)
                || level.getServer().overworld() == null) return;
        MotorArtilleryData data = MotorArtilleryData.get(level.getServer());
        if (data.pending != null && data.pending.job.dim.equals(level.dimension())) data.stopPending(data.pending);
        for (MotorArtilleryRound round : data.rounds.values()) if (round.dimension.equals(level.dimension())) {
            if (round.entity != null) data.locate(round, round.entity);
            round.entity = null;
            round.waitForUnload = true;
            round.absentChecks = 0;
        }
    }

    static void cancelTown(int town) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || server.overworld() == null) return;
        MotorArtilleryData data = MotorArtilleryData.get(server);
        if (data.pending != null && data.pending.town == town) data.stopPending(data.pending);
    }

    static String status(ServerLevel level) {
        MotorArtilleryData data = MotorArtilleryData.get(level.getServer());
        return data.busy() ? "炮火支援占用：待发 " + (data.pending == null ? 0 : data.pending.job.roundsLeft)
                + "，在飞/待区块恢复 " + data.rounds.size() : "炮火支援空闲（全服共用一个名额）";
    }

    private static boolean loaded(ServerLevel level, double x, double z) {
        return level.getChunkSource().getChunkNow((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4) != null;
    }

    private static boolean worldPoint(Vec3 point) {
        return point != null && Double.isFinite(point.x) && Double.isFinite(point.y) && Double.isFinite(point.z)
                && Math.abs(point.x) < 27_000_000.0 && Math.abs(point.y) < 27_000_000.0 && Math.abs(point.z) < 27_000_000.0;
    }
}
