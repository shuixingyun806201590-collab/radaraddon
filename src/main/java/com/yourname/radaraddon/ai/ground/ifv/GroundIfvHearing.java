package com.yourname.radaraddon.ai.ground.ifv;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignIntel;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.PlayLevelSoundEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Explicit player sounds and short-range running cues. Position-only sounds are deliberately not attributed to nearby players. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GroundIfvHearing {
    private static final int MAX_SOURCES = 128, SOUND_INTERVAL = 20;
    private static final double RUN_RADIUS = 24.0, MAX_RADIUS = 64.0;
    private static final Map<ServerLevel, GroundIfvHearingWorld> WORLDS = new IdentityHashMap<>();

    private GroundIfvHearing() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void atEntity(PlayLevelSoundEvent.AtEntity event) {
        if (event.isCanceled() || event.getSound() == null || !(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof ServerPlayer player) || !valid(level, player)) return;
        float volume = event.getNewVolume();
        if (!Float.isFinite(volume) || volume < 0.8f) return;
        Vec3 at = CampaignIntel.playerPos(player);
        if (!finite(at)) return;
        long ship = CampaignIntel.playerShip(player);
        if (ship < 0) return;
        remember(level, player.getUUID(), ship, at.add(0, player.getBbHeight() * 0.5, 0),
                Math.min(MAX_RADIUS, 24.0 * Math.max(1.0, volume)), level.getGameTime());
    }

    /** Called only for an already eligible bounded candidate. A sprint flag alone is not evidence: actual motion is required. */
    static GroundIfvNoise listen(ServerLevel level, GroundIfvTarget target, Vec3 observer, long now) {
        if (target == null || target.owner() == null || target.fromProvider()
                || !(target.key().startsWith("player:") || target.key().startsWith("ship:")) || !finite(observer)) return null;
        if (!VsPhysics.isLiveLevel(level) || level.getServer() == null) return null;
        ServerPlayer player = level.getServer().getPlayerList().getPlayer(target.owner());
        if (!valid(level, player)) return null;
        GroundIfvHearingWorld world = world(level, now);
        // Quiet walking/crouching and stationary sprint-key presses do not reveal a never-seen player through a wall.
        if (target.shipId() == 0 && player.isSprinting() && !player.isCrouching() && player.onGround()) {
            GroundIfvNoise previous = world.motion.get(player.getUUID());
            if (previous == null || now > previous.heardAt()) {
                if (world.motion.size() < MAX_SOURCES || previous != null)
                    world.motion.put(player.getUUID(), new GroundIfvNoise(0, target.position(), 0, now));
                if (previous != null && now > previous.heardAt() && now - previous.heardAt() <= 20) {
                    double dx = target.position().x - previous.point().x, dz = target.position().z - previous.point().z;
                    double step = dx * dx + dz * dz;
                    double maxStep = (now - previous.heardAt()) * 0.8 + 0.5;
                    if (step >= 0.0625 && target.position().distanceToSqr(previous.point()) <= maxStep * maxStep)
                        remember(level, player.getUUID(), 0, target.position(), RUN_RADIUS, now);
                }
            }
        } else {
            world.motion.remove(player.getUUID());
        }
        GroundIfvNoise noise = world.noises.get(target.owner());
        return noise != null && noise.shipId() == target.shipId() && now >= noise.heardAt()
                && now - noise.heardAt() < GroundIfvContact.HEARD_TICKS
                && observer.distanceToSqr(noise.point()) <= noise.radius() * noise.radius() ? noise : null;
    }

    private static void remember(ServerLevel level, UUID source, long ship, Vec3 at, double radius, long now) {
        if (!finite(at)) return;
        GroundIfvHearingWorld world = world(level, now);
        GroundIfvNoise old = world.noises.get(source);
        if (old != null && now >= old.heardAt() && now - old.heardAt() < SOUND_INTERVAL) return;
        if (world.noises.size() >= MAX_SOURCES && old == null) return;
        Vec3 approximate = new Vec3(Math.floor(at.x / 2.0) * 2.0 + 1.0,
                Math.floor(at.y) + 0.5, Math.floor(at.z / 2.0) * 2.0 + 1.0);
        world.noises.put(source, new GroundIfvNoise(ship, approximate, radius, now));
    }

    private static GroundIfvHearingWorld world(ServerLevel level, long now) {
        GroundIfvHearingWorld world = WORLDS.computeIfAbsent(level, unused -> new GroundIfvHearingWorld());
        if (now < world.lastTick) { world.noises.clear(); world.motion.clear(); }
        if (world.lastTick != now) {
            world.noises.values().removeIf(n -> now < n.heardAt() || now - n.heardAt() >= GroundIfvContact.HEARD_TICKS);
            world.motion.values().removeIf(n -> now < n.heardAt() || now - n.heardAt() > 20);
            world.lastTick = now;
        }
        return world;
    }

    private static boolean valid(ServerLevel level, ServerPlayer player) {
        return VsPhysics.isLiveLevel(level) && player != null && !(player instanceof FakePlayer) && player.serverLevel() == level
                && player.isAlive() && !player.isRemoved() && !player.isCreative() && !player.isSpectator() && !com.yourname.radaraddon.campaign.FilmMode.hidden(player)
                && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && level.getServer() != null && level.getServer().getPlayerList().getPlayer(player.getUUID()) == player;
    }

    private static boolean finite(Vec3 value) {
        return value != null && Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z)
                && Math.abs(value.x) < 27_000_000 && Math.abs(value.z) < 27_000_000;
    }

    static void clear(ServerLevel level) { WORLDS.remove(level); }
    static void clearAll() { WORLDS.clear(); }
}
