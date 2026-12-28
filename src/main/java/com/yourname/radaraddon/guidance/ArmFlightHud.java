package com.yourname.radaraddon.guidance;

import com.yourname.radaraddon.AntiRadiationHelper;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.campaign.CampaignCombat;
import com.yourname.radaraddon.network.ArmSeekerHudPacket;
import com.yourname.radaraddon.network.ExtNetwork;
import com.yourname.radaraddon.network.NetworkGuards;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Server thread only. Follow the launch receipt, never infer ownership by proximity or advance guidance. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class ArmFlightHud {
    private static final Map<UUID, LinkedHashMap<UUID, ArmFlightHud>> LINKS = new HashMap<>();
    private final BlockPos seat, rack;
    private final int handle;
    private int kind, previous;
    private Vec3 dir = Vec3.ZERO;
    private long silentUntil, relockedUntil;

    private ArmFlightHud(BlockPos seat, BlockPos rack, int handle, int kind) {
        this.seat = seat.immutable();
        this.rack = rack.immutable();
        this.handle = handle;
        this.kind = kind;
    }

    static void track(ServerPlayer pilot, BlockPos seat, BlockPos rack, Entity shot, int kind) {
        var links = LINKS.computeIfAbsent(pilot.getUUID(), key -> new LinkedHashMap<>());
        if (links.containsKey(shot.getUUID())) return;
        if (links.size() >= ArmSeekerHudPacket.MAX_FLIGHTS)
            links.remove(links.keySet().iterator().next()).end(pilot);
        ArmFlightHud hud = new ArmFlightHud(seat, rack, Math.max(1, shot.getId()), kind);
        links.put(shot.getUUID(), hud);
        hud.send(pilot, shot);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer pilot)
                || pilot.tickCount % 5 != 0 || LINKS.isEmpty()) return;
        var links = LINKS.get(pilot.getUUID());
        if (links == null) return;
        ServerLevel level = pilot.serverLevel();
        for (var it = links.entrySet().iterator(); it.hasNext();) {
            var row = it.next();
            ArmFlightHud hud = row.getValue();
            Entity shot = level.getEntity(row.getKey());
            if (shot == null) shot = CampaignCombat.resolve(level, row.getKey());
            if (shot == null || shot.isRemoved() || !pilot.isAlive() || !NetworkGuards.requireNearBlock(pilot, hud.seat)) {
                hud.end(pilot);
                it.remove();
            } else hud.send(pilot, shot);
        }
        if (links.isEmpty()) LINKS.remove(pilot.getUUID());
    }

    private void send(ServerPlayer pilot, Entity shot) {
        ServerLevel level = pilot.serverLevel();
        long now = level.getGameTime();
        BlockPos source = AntiRadiationHelper.getEmitterBlockPos(shot);
        var data = shot.getPersistentData();
        int age = Math.max(0, data.getInt("radaraddon_arm_memory"));
        int state = AntiRadiationHelper.hasLostLock(shot) ? 3 : source == null ? 0
                : ArmSeeker.frozen(shot) || age > 0 ? 2 : 1;
        int flags = 0;
        if (state == 1) {
            if (previous == 2) relockedUntil = now + 30;
            if (relockedUntil > now) flags |= ArmSeekerHudPacket.RELOCK;
            silentUntil = 0;
            var entry = RadiatingEmitterIndex.all(level).get(source);
            if (entry != null) kind = entry.kind().ordinal();
        }
        if (state == 2) {
            if (data.getBoolean("radaraddon_arm_commit")) flags |= ArmSeekerHudPacket.COMMIT;
            if (silentUntil == 0 && EmitterWatch.known(level, source) && !EmitterWatch.isRadiating(level, source)) {
                silentUntil = now + ArmSeekerHudPacket.OFF_TICKS;
                if (previous == 1) flags |= ArmSeekerHudPacket.ALERT;
            }
            if (silentUntil > now) flags |= ArmSeekerHudPacket.SILENT;
        }
        if (state == 1 || (state == 2 && dir == Vec3.ZERO)) {
            Vec3 fix = ArmSeeker.lastFix(shot);
            if (fix != null) dir = fix.subtract(RackVsLaunch.opticalOrigin(level, seat)).normalize();
        } else if (state != 2) dir = Vec3.ZERO;
        previous = state;
        packet(pilot, state, state == 2 ? Math.max(0, EmitterWatch.memoryLimit(shot) - age) : 0, flags);
    }

    private void end(ServerPlayer pilot) { packet(pilot, 0, 0, ArmSeekerHudPacket.ENDED); }

    private void packet(ServerPlayer pilot, int state, int remaining, int flags) {
        ExtNetwork.sendToClient(pilot, new ArmSeekerHudPacket(rack, 0, 0, 0, null, null,
                state, kind, (float)dir.x, (float)dir.y, (float)dir.z, seat, handle, remaining, flags));
    }

    private static void forget(PlayerEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            LINKS.remove(player.getUUID());
            ArmPilotLock.clearPlayer(player.getUUID());
        }
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e) { forget(e); }
    @SubscribeEvent public static void change(PlayerEvent.PlayerChangedDimensionEvent e) { forget(e); }
    @SubscribeEvent public static void stop(ServerStoppedEvent e) { LINKS.clear(); ArmPilotLock.clearAll(); }
}
