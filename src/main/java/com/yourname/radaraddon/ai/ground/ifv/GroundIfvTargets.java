package com.yourname.radaraddon.ai.ground.ifv;

import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardRules;
import com.yourname.radaraddon.ai.ground.tac.GroundObs;
import com.yourname.radaraddon.ai.ground.tac.GroundTrack;
import com.yourname.radaraddon.limb.StalkerCore;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ship.core.ShipCores;
import com.yourname.radaraddon.campaign.CampaignIntel;
import com.yourname.radaraddon.campaign.FriendlyArmor;
import com.yourname.radaraddon.campaign.soldier.FriendlySoldier;
import com.yourname.radaraddon.campaign.soldier.SoldierMob;
import com.yourname.radaraddon.campaign.soldier.SoldierSide;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;

/** Shared IFV8/N90M/Z90M target policy. Never uses the campaign's engage_creative switch.
 * Player bodies require survival; loaded hulls and owned AI also accept a connected creative owner.
 * Native infantry is connected automatically; optional providers keep their own namespace and registration budget.
 * All methods run on the server thread, query existing entities/ships only, and never load terrain.
 */
public final class GroundIfvTargets {
    public static final int MAX_CANDIDATES = 32;
    public static final int MAX_PLAYER_CHECKS = 64;
    public static final int MAX_PROVIDERS = 4;
    public static final int MAX_PATH_POINTS = 9;
    public static final double MAX_REACH = 250.0;
    public static final double FRONT_ARMOR_REACH = 384.0;
    private static final double MAX_PATH_LENGTH = 512.0;
    private static final double LINE_MARGIN = 0.35;
    private static final UUID UNKNOWN_OWNER = new UUID(0L, 0L);
    private static final Map<ServerLevel, GroundIfvTargetWorld> WORLDS = new IdentityHashMap<>();

    private GroundIfvTargets() {}

    /** Register an ownership adapter for this world only. A different adapter cannot silently replace the same id. */
    public static boolean register(ServerLevel level, GroundIfvTargetProvider provider) {
        if (!VsPhysics.isLiveLevel(level) || provider == null) return false;
        String id = provider.id();
        if (id == null || id.length() > 128 || !id.matches("[a-z0-9_.-]+:[a-z0-9_/.-]+")) return false;
        GroundIfvTargetWorld state = state(level);
        GroundIfvTargetProvider old = state.providers.get(id);
        if (old != null) return old == provider && !state.failed.contains(id);
        if (state.providers.size() >= MAX_PROVIDERS) return false;
        state.providers.put(id, provider);
        state.failed.remove(id);
        state.order = state.providers.keySet().toArray(new String[0]);
        return true;
    }

    public static void unregister(ServerLevel level, String id) {
        GroundIfvTargetWorld state = WORLDS.get(level);
        if (state == null || id == null) return;
        state.providers.remove(id);
        state.failed.remove(id);
        state.order = state.providers.keySet().toArray(new String[0]);
    }

    public static void clear(ServerLevel level) { WORLDS.remove(level); }
    public static void clearAll() { WORLDS.clear(); }

    /** At most 32 nearest candidates from a fixed work budget. The player window rotates on crowded servers.
     * A hull occupied by several players, or also supplied by a provider, appears once. No fake-player pilots are candidates.
     */
    public static int gather(ServerLevel level, long ownShipId, Vec3 center, double reach, GroundIfvTarget[] out) {
        return gather(level, ownShipId, center, reach, out, false, false, false);
    }

    /** Guard handoff scans all native infantry buckets within the same fixed entity budget.
     * The resulting candidates are ordered by distance from the hull; no terrain is loaded.
     */
    public static int gatherNearest(ServerLevel level, long ownShipId, Vec3 center, double reach, GroundIfvTarget[] out) {
        return gather(level, ownShipId, center, reach, out, true, false, false);
    }

    /** Keep hostile armour in the finite sight queue even in a full infantry crowd. */
    public static int gatherArmorFirst(ServerLevel level, long ownShipId, Vec3 center, double reach,
            GroundIfvTarget[] out) {
        return gather(level, ownShipId, center, reach, out, true, true, false);
    }

    public static int gatherWalkers(ServerLevel level, long own, Vec3 center, double reach, GroundIfvTarget[] out) {
        if (out == null || !query(level, own, center, reach)) return 0;
        int cap = Math.min(MAX_CANDIDATES, out.length);
        if (cap == 0) return 0;
        Arrays.fill(out, 0, cap, null);
        int count = 0;
        for (StalkerCore core : StalkerCore.contacts())
            count = offer(out, count, cap, walker(level, own, core, center, Math.min(reach, FRONT_ARMOR_REACH)), center, true);
        return count;
    }

    /** Periodic armor handoff only. Do not scan 128 soldiers every time a working
     * controller asks whether a higher-priority vehicle entered its sector. */
    public static int reviewHulls(ServerLevel level, long ownShipId, Vec3 center, double reach,
            GroundIfvTarget[] out) {
        return gather(level, ownShipId, center, reach, out, false, true, true);
    }

    private static int gather(ServerLevel level, long ownShipId, Vec3 center, double reach,
            GroundIfvTarget[] out, boolean allInfantryBuckets, boolean armorFirst, boolean hullsOnly) {
        if (out == null) return 0;
        int cap = Math.min(MAX_CANDIDATES, out.length);
        Arrays.fill(out, 0, cap, null);
        if (cap == 0 || !query(level, ownShipId, center, reach)) return 0;
        // Expanding the trench armor feed must not expand the infantry AABB,
        // the player/occupied hull window, or the other providers' searches.
        double armorReach = Math.min(armorFirst ? FRONT_ARMOR_REACH : MAX_REACH, reach);
        reach = Math.min(MAX_REACH, reach);
        GroundIfvTargetWorld state = state(level);
        UUID ownOwner = sourceOwner(level, ownShipId, state);
        if (UNKNOWN_OWNER.equals(ownOwner)) return 0;
        int count = armorFirst ? gatherWalkers(level, ownShipId, center, armorReach, out) : 0;
        if (support(level, ownShipId)) {
            if (!eligibleArmorOwner(level, connected(level, ownOwner), ownShipId)) return 0;
            for (long id : state.providers.get("radaraddon:armor_support").campaignHulls(level))
                count = offer(out, count, cap, campaignTank(level, ownShipId, id, center,
                        armorReach(level, ownShipId, id, armorReach)), center, armorFirst);
        }
        List<ServerPlayer> players = level.players();
        int size = players.size(), checks = Math.min(size, MAX_PLAYER_CHECKS);
        int start = size == 0 ? 0 : Math.floorMod(state.playerCursor, size);
        for (int i = 0; i < checks; i++) {
            ServerPlayer player = players.get((start + i) % size);
            GroundIfvTarget target = player(level, ownShipId, ownOwner, player, center, armorReach);
            if (hullsOnly && target != null && target.shipId() == 0) continue;
            count = offer(out, count, cap, target, center, armorFirst);
        }
        state.playerCursor = size == 0 ? 0 : (start + checks) % size;
        if (!hullsOnly) {
            AABB infantryArea = new AABB(center.x - reach, center.y - reach, center.z - reach,
                    center.x + reach, center.y + reach, center.z + reach);
            int infantryBucket = allInfantryBuckets ? -1
                    : Math.floorMod(Math.floorDiv(level.getGameTime(), 4L) + ownShipId, GroundIfvInfantry.SENSE_BUCKETS);
            int infantryChecks = 0;
            for (SoldierMob soldier : GroundIfvInfantry.nearby(level, infantryArea, infantryBucket)) {
                if (infantryChecks++ >= GroundIfvInfantry.MAX_CHECKS) break;
                count = offer(out, count, cap, infantry(level, ownShipId, ownOwner, soldier, center, reach), center, armorFirst);
            }
        }
        for (String id : state.order) {
            GroundIfvTargetProvider provider = state.providers.get(id);
            boolean armor = "radaraddon:armor_support".equals(id);
            int refs = collect(level, state, id, provider, center, armor ? armorReach : reach);
            if (refs < 0) continue;
            for (int i = 0; i < refs; i++) {
                GroundIfvTargetRef ref = state.scratch[i];
                if (hullsOnly && (ref == null || ref.shipId() <= 0)) continue;
                double limit = armor && ref != null ? armorReach(level, ownShipId, ref.shipId(), armorReach) : reach;
                GroundIfvTarget target = supplied(level, ownShipId, ownOwner, id, ref, center, limit);
                count = offer(out, count, cap, target, center, armorFirst);
            }
        }
        return count;
    }

    /** Resolve the same identity again, including current mode, world, owner, occupied hull and IFF.
     * A player boarding/leaving a hull changes identity and must be acquired anew; stale snapshots cannot keep firing.
     */
    public static GroundIfvTarget supportContact(ServerLevel level, long own, GroundIfvTargetRef ref,
                                                  double x, double z, double reach) {
        var index = state(level);
        if (!index.providers.containsKey("radaraddon:armor_support")) return null;
        var owner = sourceOwner(level, own, index);
        if (UNKNOWN_OWNER.equals(owner)) return null;
        return supplied(level, own, owner, "radaraddon:armor_support", ref, new Vec3(x, level.getSeaLevel(), z), reach);
    }

    /** Resolve a reported hull through the same ownership and team checks as ordinary sensing.
     * No visibility or range permission is granted by this lookup. */
    public static GroundIfvTarget attacker(ServerLevel level, long own, long ship) {
        if (ship <= 0 || ship == own || friendlyShip(level, own, ship)) return null;
        GroundIfvTargetBody hull = shipBody(level, ship);
        if (hull == null) return null;
        GroundIfvTargetWorld state = state(level);
        UUID owner = sourceOwner(level, own, state);
        if (UNKNOWN_OWNER.equals(owner)) return null;
        Vec3 at = hull.position();
        StalkerCore core = StalkerCore.bound(ship);
        if (core != null) return walker(level, own, core, at, MAX_REACH);
        if (support(level, own)) {
            if (!eligibleArmorOwner(level, connected(level, owner), own)) return null;
            return campaignTank(level, own, ship, at, MAX_REACH);
        }
        String id = "radaraddon:armor_support";
        var provider = state.providers.get(id);
        if (provider != null) {
            int count = collect(level, state, id, provider, at, MAX_REACH);
            for (int i = 0; i < count; i++) {
                var ref = state.scratch[i];
                if (ref != null && ref.shipId() == ship)
                    return supplied(level, own, owner, id, ref, at, MAX_REACH);
            }
        }
        for (ServerPlayer p : level.players()) {
            if (!eligibleAssetOwner(level, p) || CampaignIntel.playerShip(p) != ship) continue;
            var target = player(level, own, owner, p, at, MAX_REACH);
            if (target != null && target.shipId() == ship) return target;
        }
        return null;
    }

    public static GroundIfvTarget refresh(ServerLevel level, long ownShipId, Vec3 center, double reach, GroundIfvTarget previous) {
        if (previous == null || !query(level, ownShipId, center, reach)) return null;
        if (previous.key().startsWith("s50:")) reach = Math.min(reach, FRONT_ARMOR_REACH);
        else if (armorPriority(previous) == 2) reach = armorReach(level, ownShipId, previous.shipId(), reach);
        else if (previous.shipId() <= 0 || previous.fromProvider()) reach = Math.min(MAX_REACH, reach);
        else reach = Math.min(FRONT_ARMOR_REACH, reach);
        GroundIfvTargetWorld state = state(level);
        UUID ownOwner = sourceOwner(level, ownShipId, state);
        if (UNKNOWN_OWNER.equals(ownOwner)) return null;
        GroundIfvTarget fresh;
        if (previous.key().startsWith("s50:")) {
            fresh = walker(level, ownShipId, StalkerCore.bound(previous.shipId()), center, reach);
        } else if (previous.key().startsWith("campaignTank:")) {
            if (!support(level, ownShipId) || !eligibleArmorOwner(level, connected(level, ownOwner), ownShipId)) return null;
            fresh = campaignTank(level, ownShipId, previous.shipId(), center, reach);
        } else if (!previous.fromProvider() && previous.key().startsWith("infantry:")) {
            Entity entity = previous.entityUuid() == null ? null : level.getEntity(previous.entityUuid());
            fresh = entity instanceof SoldierMob soldier ? infantry(level, ownShipId, ownOwner, soldier, center, reach) : null;
            // /data owner replacement invalidates the old contact even when the entity UUID is unchanged.
            if (fresh != null && !Objects.equals(previous.owner(), fresh.owner())) return null;
        } else if (!previous.fromProvider()) {
            fresh = player(level, ownShipId, ownOwner, connected(level, previous.owner()), center, reach);
        } else {
            GroundIfvTargetProvider provider = state.providers.get(previous.providerId());
            GroundIfvTargetRef ref = resolve(level, state, previous.providerId(), provider, previous.providerKey());
            if (ref == null || !Objects.equals(ref.owner(), previous.owner()) || ref.shipId() != previous.shipId()
                    || !Objects.equals(ref.entityUuid(), previous.entityUuid())) return null;
            fresh = supplied(level, ownShipId, ownOwner, previous.providerId(), ref, center, reach);
        }
        return fresh != null && Objects.equals(previous.key(), fresh.key()) ? fresh : null;
    }

    /** Per-shot protected-player/explicit-player-AI veto on a world-space line, including the selected target after a mode change.
     * Callers must refresh the target before firing. Creative passengers do not shield their selected hostile hull.
     * The gun still performs its own world/VS ray and friendly-hull checks. This method does not prove terrain visibility.
     * More players than the safety budget, a saturated provider, or a failed provider withholds fire conservatively.
     */
    public static boolean friendlyInLine(ServerLevel level, long ownShipId, Vec3 from, Vec3 to, GroundIfvTarget target) {
        return friendlyInPath(level, ownShipId, new Vec3[] {from, to}, target);
    }

    /** Same per-shot veto on the native projectile path (at most eight segments).
     * The path includes inherited hull velocity and gravity. Players/providers are collected once for the whole 3D extent,
     * then their protected bodies are clipped against every segment. The caller checks terrain and other hulls per segment.
     */
    public static boolean friendlyInPath(ServerLevel level, long ownShipId, Vec3[] path, GroundIfvTarget target) {
        AABB extent = pathBounds(path);
        if (extent == null || !query(level, ownShipId, path[0], MAX_REACH)) return true;
        GroundIfvTargetWorld state = state(level);
        UUID ownOwner = sourceOwner(level, ownShipId, state);
        if (UNKNOWN_OWNER.equals(ownOwner)) return true;
        List<ServerPlayer> players = level.players();
        if (players.size() > MAX_PLAYER_CHECKS) return true;
        for (ServerPlayer player : players) {
            if (player == null || player instanceof FakePlayer || !player.isAlive() || player.isRemoved() || player.serverLevel() != level) continue;
            if (!friendlyOwner(level, ownShipId, ownOwner, player)) {
                if (eligible(level, player)) continue;
                // Creative protects the person, not the hostile hull they currently occupy. Keep unrelated
                // creative bystanders and actual allied passengers protected, even when aboard another hull.
                if (target != null && target.shipId() > 0 && player.isCreative() && eligibleAssetOwner(level, player)
                        && CampaignIntel.playerShip(player) == target.shipId()) continue;
            }
            GroundIfvTargetBody body = playerBody(level, player);
            if (body == null || intersects(body.bounds(), path)) return true;
        }
        AABB corridor = extent.inflate(LINE_MARGIN);
        for (StalkerCore core : StalkerCore.contacts()) {
            if (core.shipId() == ownShipId) continue;
            Object hull = VsPhysics.loadedShipById(level, core.shipId());
            AABB bounds = hull == null ? null : VsPhysics.worldBounds(hull);
            if (box(bounds) && bounds.intersects(corridor) && intersects(bounds, path)
                    && !hostileWalker(level, ownShipId, core, hull)) return true;
        }
        List<SoldierMob> soldiers = GroundIfvInfantry.nearby(level, corridor, -1);
        if (soldiers.size() > GroundIfvInfantry.MAX_CHECKS) return true;
        for (SoldierMob soldier : soldiers) {
            GroundIfvTargetBody body = body(level, 0L, soldier.getUUID());
            if (body == null) {
                // A loaded raw body in this corridor whose world identity cannot be certified is protected.
                if (box(soldier.getBoundingBox()) && intersects(soldier.getBoundingBox(), path)) return true;
                continue;
            }
            if (intersects(body.bounds(), path)
                    && infantry(level, ownShipId, ownOwner, soldier, path[0], MAX_REACH) == null) return true;
        }
        Vec3 middle = extent.getCenter();
        double dx = extent.getXsize(), dy = extent.getYsize(), dz = extent.getZsize();
        double radius = Math.sqrt(dx * dx + dy * dy + dz * dz) * 0.5 + 32.0;
        for (String id : state.order) {
            GroundIfvTargetProvider provider = state.providers.get(id);
            int refs = collect(level, state, id, provider, middle, radius);
            if (refs < 0) return true;
            for (int i = 0; i < refs; i++) {
                GroundIfvTargetRef ref = state.scratch[i];
                // An incomplete ownership entry cannot certify that nearby AI are safe to shoot past.
                if (!reference(ref)) return true;
                if (ref.shipId() == ownShipId) continue;
                GroundIfvTargetBody body = body(level, ref.shipId(), ref.entityUuid());
                if (body == null || !intersects(body.bounds(), path)) continue;
                GroundIfvTargetRef current = resolve(level, state, id, provider, ref.key());
                // Recheck the selected front hull from the muzzle. The distance
                // cap was applied from the vehicle center, not this offset point.
                // Never widen the clearance policy for an intervening body.
                boolean selected = target != null && ref.shipId() > 0 && ref.shipId() == target.shipId()
                        && id.equals(target.providerId()) && ref.key().equals(target.providerKey())
                        && "radaraddon:armor_support".equals(id) && armorPair(level, ownShipId, ref.shipId());
                if (!sameRef(ref, current) || supplied(level, ownShipId, ownOwner, id, current, path[0],
                        selected ? MAX_PATH_LENGTH : MAX_REACH) == null) return true;
            }
        }
        return false;
    }

    private static GroundIfvTarget player(ServerLevel level, long ownShipId, UUID ownOwner,
            ServerPlayer player, Vec3 center, double reach) {
        if (!eligibleAssetOwner(level, player) || friendlyOwner(level, ownShipId, ownOwner, player)) return null;
        long shipId = CampaignIntel.playerShip(player);
        if (shipId > 0 && StalkerCore.bound(shipId) != null) return null; // a passenger cannot override the walker's IFF
        if (shipId == ownShipId || shipId < 0 || shipId > 0 && friendlyShip(level, ownShipId, shipId)) return null;
        if (shipId == 0 && !eligible(level, player)) return null;
        if (shipId == 0) reach = Math.min(reach, MAX_REACH);
        GroundIfvTargetBody body = shipId == 0 ? playerBody(level, player) : shipBody(level, shipId);
        if (body == null || !within(body.position(), center, reach)) return null;
        String key = shipId == 0 ? "player:" + player.getUUID() : "ship:" + shipId;
        return new GroundIfvTarget(key, player.getUUID(), shipId, shipId == 0 ? player.getUUID() : null,
                "", "", body.position(), body.velocity(), body.radius());
    }

    private static GroundIfvTarget supplied(ServerLevel level, long ownShipId, UUID ownOwner,
            String providerId, GroundIfvTargetRef ref, Vec3 center, double reach) {
        if (!reference(ref) || ref.shipId() > 0 && StalkerCore.bound(ref.shipId()) != null) return null;
        if (ref.shipId() == 0 && level.getEntity(ref.entityUuid()) instanceof SoldierMob soldier) {
            GroundIfvTarget nativeTarget = infantry(level, ownShipId, ownOwner, soldier, center, reach);
            // An extension cannot re-label a native soldier's real owner or bypass the native side policy.
            return nativeTarget != null && Objects.equals(ref.owner(), nativeTarget.owner()) ? nativeTarget : null;
        }
        ServerPlayer owner = connected(level, ref.owner());
        boolean frontIndex = "radaraddon:armor_support".equals(providerId) && ref.shipId() > 0;
        if (!(frontIndex ? eligibleArmorOwner(level, owner, ref.shipId()) : eligibleAssetOwner(level, owner))
                || friendlyOwner(level, ownShipId, ownOwner, owner)) return null;
        if (ref.shipId() > 0 && friendlyShip(level, ownShipId, ref.shipId())) return null;
        GroundIfvTargetBody body = body(level, ref.shipId(), ref.entityUuid());
        if (body == null || !within(body.position(), center, reach)) return null;
        return new GroundIfvTarget("provider:" + providerId + ":" + ref.key(), ref.owner(), ref.shipId(), ref.entityUuid(),
                providerId, ref.key(), body.position(), body.velocity(), body.radius());
    }

    /** "Friendly" is the player's soldier side, not automatically a friend of an unowned hostile IFV.
     * Native campaign soldiers are allies of an unowned IFV; a valid player-owned IFV may instead engage them.
     * Player-owned soldiers retain the same owner-mode/IFF/scoreboard rules as the external player-AI bridge.
     */
    private static GroundIfvTarget infantry(ServerLevel level, long ownShipId, UUID ownOwner,
            SoldierMob soldier, Vec3 center, double reach) {
        if (soldier == null || !soldier.isAlive() || soldier.isRemoved() || soldier.level() != level) return null;
        UUID ownerId;
        if (soldier instanceof FriendlySoldier friendly) {
            if (friendly.onFront()) {
                // A trench platoon's group id is not a connected player. Only hostile front armor engages it.
                if (ownOwner != null || !com.yourname.radaraddon.campaign.FriendlyArmor.frontEnemy(level, ownShipId)) return null;
                ownerId = null;
            } else {
                ownerId = friendly.owner();
                ServerPlayer owner = connected(level, ownerId);
                if (!eligibleAssetOwner(level, owner) || friendlyOwner(level, ownShipId, ownOwner, owner)) return null;
            }
        } else if (soldier.side() == SoldierSide.ENEMY) {
            ServerPlayer owner = connected(level, ownOwner);
            if (!eligibleArmorOwner(level, owner, ownShipId) || owner.isAlliedTo(soldier)) return null;
            ownerId = null; // Native campaign infantry has no player owner; its UUID is the target identity.
        } else return null;
        GroundIfvTargetBody body = body(level, 0L, soldier.getUUID());
        if (body == null || !within(body.position(), center, reach)) return null;
        return new GroundIfvTarget("infantry:" + soldier.getUUID(), ownerId, 0L, soldier.getUUID(), "", "",
                body.position(), body.velocity(), body.radius());
    }

    private static GroundIfvTargetBody body(ServerLevel level, long shipId, UUID entityUuid) {
        if (shipId > 0) return shipBody(level, shipId);
        Entity found = entityUuid == null ? null : level.getEntity(entityUuid);
        if (!(found instanceof LivingEntity entity) || entity instanceof Player || !entity.isAlive() || entity.isRemoved() || entity.level() != level) return null;
        // A carried NPC must be registered as its hull; raw shipyard entity positions are never world targets.
        if (VsPhysics.seatedShip(entity) != null || VsPhysics.entityShip(entity) != null) return null;
        AABB bounds = entity.getBoundingBox();
        Vec3 velocity = entity.getDeltaMovement().scale(20.0);
        if (!box(bounds) || !vector(velocity) || !level.isLoaded(BlockPos.containing(bounds.getCenter()))) return null;
        return new GroundIfvTargetBody(bounds.getCenter(), velocity, Math.max(0.2, Math.min(12.0, entity.getBbWidth() * 0.5)), bounds);
    }

    private static GroundIfvTargetBody shipBody(ServerLevel level, long shipId) {
        Object hull = VsPhysics.loadedShipById(level, shipId);
        if (hull == null) return null;
        AABB bounds = VsPhysics.worldBounds(hull);
        if (!box(bounds)) return null;
        Vec3 at = bounds.getCenter(), velocity = VsPhysics.pointVelocity(hull, at);
        if (!vector(velocity)) return null;
        return new GroundIfvTargetBody(at, velocity, Math.max(1.0, Math.min(12.0, 0.5 * Math.max(bounds.getXsize(), bounds.getZsize()))), bounds);
    }

    private static GroundIfvTargetBody playerBody(ServerLevel level, ServerPlayer player) {
        Vec3 at = CampaignIntel.playerPos(player);
        if (!point(at)) return null;
        double half = player.getBbWidth() * 0.5, height = player.getBbHeight();
        if (!(half > 0 && height > 0) || !Double.isFinite(half + height)) return null;
        AABB bounds = new AABB(at.x - half, at.y, at.z - half, at.x + half, at.y + height, at.z + half);
        Vec3 velocity = player.getDeltaMovement().scale(20.0);
        if (!vector(velocity)) return null;
        return new GroundIfvTargetBody(bounds.getCenter(), velocity, Math.max(0.2, half), bounds);
    }

    private static boolean eligible(ServerLevel level, ServerPlayer player) {
        return eligibleAssetOwner(level, player) && !player.isCreative()
                && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL;
    }

    /** A player's game-mode invulnerability must not propagate to their independently damageable units. */
    private static boolean eligibleAssetOwner(ServerLevel level, ServerPlayer player) {
        return eligibleArmorOwner(level, player, 0);
    }

    /** The front uses the observer UUID for team assignment. Film mode hides
     * the person, not the independent trench AI with that temporary lease. */
    private static boolean eligibleArmorOwner(ServerLevel level, ServerPlayer player, long shipId) {
        return player != null && !(player instanceof FakePlayer) && player.isAlive() && !player.isRemoved() && player.serverLevel() == level
                && connected(level, player.getUUID()) == player && !player.isSpectator()
                && (!com.yourname.radaraddon.campaign.FilmMode.hidden(player)
                    || shipId > 0 && com.yourname.radaraddon.campaign.FriendlyArmor.frontAlly(level, shipId))
                && (player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                    || player.gameMode.getGameModeForPlayer() == GameType.CREATIVE);
    }

    private static ServerPlayer connected(ServerLevel level, UUID uuid) {
        if (uuid == null || UNKNOWN_OWNER.equals(uuid) || level.getServer() == null) return null;
        ServerPlayer player = level.getServer().getPlayerList().getPlayer(uuid);
        return player != null && player.serverLevel() == level ? player : null;
    }

    private static boolean support(ServerLevel level,long shipId) {
        GroundIfvTargetProvider index = state(level).providers.get("radaraddon:armor_support");
        return index != null && index.ownerOfShip(level,shipId) != null;
    }

    static boolean walkerEnemy(int ownSide, int walkerSide, boolean allied) {
        return !allied && (ownSide == 1 || ownSide == -1) && walkerSide == -ownSide;
    }

    // Ordinary TAOV spawns and reloaded debug tanks may have no campaign lease.
    private static int tankSide(ServerLevel level, long own) {
        int side = FriendlyArmor.armorSide(level, own);
        var pool = AIServer.MANAGER;
        if (pool == null || !pool.isAI(own)) return side;
        if (pool.isInPool(own) || pool.getLevelOf(own).orElse(null) != level) return 0;
        var network = pool.getNetworkOf(own);
        var bb = network == null ? null : network.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
        if (bb == null) return 0;
        if (side == 0 && !("radaraddon".equals(bb.namespace) && GroundGuardRules.cannon(bb.name)
                || "default".equals(bb.namespace) && "T72".equalsIgnoreCase(bb.name))) return 0;
        int live = bb.isFriendly || bb.hired ? 1 : -1;
        return side == 0 || side == live ? live : 0;
    }

    public static boolean walkerSafeToEngage(ServerLevel level, long own, long other, String binding) {
        StalkerCore core = StalkerCore.bound(other);
        if (core == null) return binding == null;
        return core.contactKey().equals(binding) && hostileWalker(level, own, core, VsPhysics.loadedShipById(level, other));
    }

    private static boolean hostileWalker(ServerLevel level, long own, StalkerCore core, Object hull) {
        if (hull == null || own == core.shipId()) return false;
        int side = core.targetSide(level, hull);
        if (side == 0 || !walkerEnemy(tankSide(level, own), side, friendlyShip(level, own, core.shipId()))) return false;
        var index = state(level);
        if (sourceOwner(level, core.shipId(), index) != null) return false;
        UUID owner = sourceOwner(level, own, index);
        return !UNKNOWN_OWNER.equals(owner) && (support(level, own)
                ? eligibleArmorOwner(level, connected(level, owner), own) : owner == null);
    }

    private static GroundIfvTarget walker(ServerLevel level, long own, StalkerCore core, Vec3 center, double reach) {
        return walker(level, own, core, center, reach, false);
    }

    private static GroundIfvTarget walker(ServerLevel level, long own, StalkerCore core, Vec3 center, double reach, boolean horizontal) {
        if (core == null || own == core.shipId()) return null;
        Object hull = VsPhysics.loadedShipById(level, core.shipId());
        if (hull == null) return null;
        // Transform the solid torso cell, never aim at the air between feet or at shipyard coordinates.
        Vec3 at = VsPhysics.pointToWorld(hull, Vec3.atCenterOf(core.position()), false);
        if (!point(at)) return null;
        double distance = horizontal
                ? (at.x-center.x)*(at.x-center.x) + (at.z-center.z)*(at.z-center.z) : at.distanceToSqr(center);
        if (distance > reach*reach || !hostileWalker(level, own, core, hull)) return null;
        Vec3 velocity = VsPhysics.pointVelocity(hull, at);
        if (!vector(velocity)) return null;
        return new GroundIfvTarget(core.contactKey(), null, core.shipId(),
                null, "", "", at, velocity, 1.5);
    }

    /** T-72 platoons consume observations, not the guard controller's target queue. */
    public static int observeWalkers(ServerLevel level, long own, double x, double z, double reach, GroundObs[] obs, int n) {
        Vec3 center = new Vec3(x, 0, z);
        for (StalkerCore core : StalkerCore.contacts()) {
            if (n >= obs.length) break;
            var target = walker(level, own, core, center, reach, true);
            if (target == null) continue;
            int i = 0;
            while (i < n && obs[i].id != target.shipId()) i++;
            Vec3 p = target.position(), v = target.velocity();
            obs[i].set(target.shipId(), GroundTrack.VEHICLE, p.x, p.y, p.z, v.x, v.y, v.z, target.radius(), 3, 0);
            obs[i].binding = target.key();
            if (i == n) n++;
        }
        return n;
    }

    private static GroundIfvTarget campaignTank(ServerLevel level,long own,long id,Vec3 center,double reach) {
        if (id <= 0 || id == own || StalkerCore.bound(id) != null) return null;
        String key = state(level).providers.get("radaraddon:armor_support").campaignKey(level,id);
        if (key == null || friendlyShip(level,own,id) || sourceOwner(level,id,state(level)) != null) return null;
        GroundIfvTargetBody hull = shipBody(level,id);
        if (hull == null || !within(hull.position(),center,reach)) return null;
        return new GroundIfvTarget("campaignTank:"+key+":"+id,null,id,null,"","",
                hull.position(),hull.velocity(),hull.radius());
    }

    private static boolean friendlyOwner(ServerLevel level, long ownShipId, UUID ownOwner, ServerPlayer player) {
        if (support(level, ownShipId)) return true;
        long aboard = CampaignIntel.playerShip(player);
        if (aboard > 0 && friendlyShip(level, ownShipId, aboard)) return true;
        if (TaovAllyIff.isFriendlyPlayer(level, ownShipId, player)) return true;
        if (ownOwner == null) return false;
        ServerPlayer own = connected(level, ownOwner);
        return !eligibleAssetOwner(level, own) || ownOwner.equals(player.getUUID()) || own.isAlliedTo(player);
    }

    private static boolean friendlyShip(ServerLevel level, long ownShipId, long other) {
        return other == ownShipId || IffRegistry.isFriend(level, ownShipId, other) || TaovAllyIff.isSameTeamOrAlly(level, ownShipId, other);
    }

    private static UUID sourceOwner(ServerLevel level, long ownShipId, GroundIfvTargetWorld state) {
        UUID owner = ShipCores.ownerOf(level, ownShipId);
        for (String id : state.order) {
            if (state.failed.contains(id)) return UNKNOWN_OWNER;
            GroundIfvTargetProvider provider = state.providers.get(id);
            if (provider == null) continue;
            try {
                UUID claim = provider.ownerOfShip(level, ownShipId);
                if (claim == null) continue;
                if (UNKNOWN_OWNER.equals(claim) || owner != null && !owner.equals(claim)) return UNKNOWN_OWNER;
                owner = claim;
            } catch (RuntimeException failure) {
                failed(level, state, id, failure);
                return UNKNOWN_OWNER;
            }
        }
        return owner;
    }

    private static int collect(ServerLevel level, GroundIfvTargetWorld state, String id,
            GroundIfvTargetProvider provider, Vec3 center, double reach) {
        if (provider == null || state.failed.contains(id)) return -1;
        Arrays.fill(state.scratch, null);
        try {
            int count = provider.collect(level, center, reach, state.scratch);
            if (count < -1 || count > state.scratch.length) throw new IllegalStateException("Provider count outside the supplied buffer: " + count);
            return count;
        } catch (RuntimeException failure) {
            failed(level, state, id, failure);
            return -1;
        }
    }

    private static GroundIfvTargetRef resolve(ServerLevel level, GroundIfvTargetWorld state, String id,
            GroundIfvTargetProvider provider, String key) {
        if (provider == null || state.failed.contains(id) || key == null) return null;
        try {
            GroundIfvTargetRef current = provider.resolve(level, key);
            return reference(current) && key.equals(current.key()) ? current : null;
        } catch (RuntimeException failure) {
            failed(level, state, id, failure);
            return null;
        }
    }

    private static void failed(ServerLevel level, GroundIfvTargetWorld state, String id, RuntimeException failure) {
        if (state.failed.add(id)) RadarAddonMod.LOGGER.warn("[IFV8] target provider {} failed in {}; firing is withheld until it is unregistered/re-registered",
                id, level.dimension().location(), failure);
    }

    private static GroundIfvTargetWorld state(ServerLevel level) {
        GroundIfvTargetWorld state = WORLDS.get(level);
        if (state == null) { state = new GroundIfvTargetWorld(); WORLDS.put(level, state); }
        return state;
    }

    public static int armorPriority(GroundIfvTarget t) {
        if (t.shipId() <= 0) return 0;
        return t.key().startsWith("campaignTank:") || t.key().startsWith("s50:") || "radaraddon:armor_support".equals(t.providerId()) ? 2 : 1;
    }

    private static boolean armorPair(ServerLevel level, long own, long other) {
        int side = FriendlyArmor.armorSide(level, own);
        return side != 0 && FriendlyArmor.armorSide(level, other) == -side;
    }

    private static double armorReach(ServerLevel level, long own, long other, double requested) {
        if (requested <= MAX_REACH) return requested;
        return other > 0 && armorPair(level, own, other) ? Math.min(requested, FRONT_ARMOR_REACH) : MAX_REACH;
    }

    private static double rank(GroundIfvTarget t, Vec3 center, boolean armorFirst) {
        double distance = t.position().distanceToSqr(center);
        return armorFirst ? distance - armorPriority(t) * (FRONT_ARMOR_REACH * FRONT_ARMOR_REACH + 1) : distance;
    }

    static int offer(GroundIfvTarget[] out, int count, int cap, GroundIfvTarget candidate,
            Vec3 center, boolean armorFirst) {
        if (candidate == null) return count;
        for (int i = 0; i < count; i++) {
            if (out[i].key().equals(candidate.key())) return count;
            if (candidate.shipId() > 0 && candidate.shipId() == out[i].shipId()) {
                // A passenger may have introduced the same hull as a generic ship.
                // Keep one contact, with the validated armor provider's identity.
                if (!armorFirst || armorPriority(candidate) <= armorPriority(out[i])) return count;
                System.arraycopy(out, i + 1, out, i, count - i - 1);
                out[--count] = null;
                break;
            }
            if (candidate.entityUuid() != null && candidate.entityUuid().equals(out[i].entityUuid())) return count;
        }
        double distance = rank(candidate, center, armorFirst);
        int place = count;
        while (place > 0 && rank(out[place - 1], center, armorFirst) > distance) place--;
        if (place >= cap) return count;
        int end = Math.min(count, cap - 1);
        for (int i = end; i > place; i--) out[i] = out[i - 1];
        out[place] = candidate;
        return Math.min(cap, count + 1);
    }

    private static boolean reference(GroundIfvTargetRef ref) {
        return ref != null && ref.key() != null && !ref.key().isEmpty() && ref.key().length() <= 128
                && ref.owner() != null && !UNKNOWN_OWNER.equals(ref.owner()) && ref.shipId() >= 0
                && (ref.shipId() > 0 ? ref.entityUuid() == null : ref.entityUuid() != null);
    }

    private static boolean sameRef(GroundIfvTargetRef a, GroundIfvTargetRef b) {
        return reference(a) && reference(b) && a.key().equals(b.key()) && a.owner().equals(b.owner())
                && a.shipId() == b.shipId() && Objects.equals(a.entityUuid(), b.entityUuid());
    }

    private static boolean query(ServerLevel level, long ownShipId, Vec3 center, double reach) {
        return VsPhysics.isLiveLevel(level) && ownShipId > 0 && point(center) && Double.isFinite(reach) && reach > 0;
    }

    private static boolean within(Vec3 at, Vec3 center, double reach) { return at.distanceToSqr(center) <= reach * reach; }
    private static boolean vector(Vec3 v) { return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z); }
    private static boolean point(Vec3 v) { return vector(v) && Math.abs(v.x) < 27_000_000.0 && Math.abs(v.z) < 27_000_000.0; }
    private static boolean box(AABB b) {
        return b != null && point(new Vec3(b.minX, b.minY, b.minZ)) && point(new Vec3(b.maxX, b.maxY, b.maxZ))
                && b.getXsize() > 0 && b.getYsize() > 0 && b.getZsize() > 0;
    }
    private static AABB pathBounds(Vec3[] path) {
        if (path == null || path.length < 2 || path.length > MAX_PATH_POINTS || !point(path[0])) return null;
        double minX = path[0].x, maxX = minX, minY = path[0].y, maxY = minY, minZ = path[0].z, maxZ = minZ;
        double length = 0.0;
        for (int i = 1; i < path.length; i++) {
            Vec3 point = path[i];
            if (!point(point)) return null;
            length += path[i - 1].distanceTo(point);
            if (!Double.isFinite(length) || length > MAX_PATH_LENGTH) return null;
            minX = Math.min(minX, point.x); maxX = Math.max(maxX, point.x);
            minY = Math.min(minY, point.y); maxY = Math.max(maxY, point.y);
            minZ = Math.min(minZ, point.z); maxZ = Math.max(maxZ, point.z);
        }
        return length <= 1.0e-6 ? null : new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    private static boolean intersects(AABB bounds, Vec3[] path) {
        AABB padded = bounds.inflate(LINE_MARGIN);
        for (int i = 1; i < path.length; i++) {
            if (padded.contains(path[i - 1]) || padded.contains(path[i]) || padded.clip(path[i - 1], path[i]).isPresent()) return true;
        }
        return false;
    }
}
