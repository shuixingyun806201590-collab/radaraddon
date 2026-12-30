package com.yourname.radaraddon.ai.ground.ifv;

import com.yourname.radaraddon.ai.ground.tac.GroundObs;
import com.yourname.radaraddon.ai.ground.tac.GroundTrack;
import com.yourname.radaraddon.limb.StalkerCore;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ship.core.ShipCores;
import com.yourname.radaraddon.campaign.CampaignIntel;
import com.yourname.radaraddon.campaign.FriendlyArmor;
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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Live, bounded ground contacts. The same observer and target resolvers handle search,
 * ordered fire, retaliation, tracking and the final curved-path veto. Server thread only. */
public final class GroundIfvTargets {
    public static final int MAX_CANDIDATES = 32;
    public static final int MAX_PLAYER_CHECKS = 64;
    public static final int MAX_PROVIDERS = 4;
    public static final int MAX_PATH_POINTS = 49;
    public static final double MAX_REACH = 250.0;
    public static final double FRONT_ARMOR_REACH = 384.0;
    private static final double MAX_PATH_LENGTH = 1100.0;
    private static final double LINE_MARGIN = 0.35;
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

    /** All sources are discovery hints. Only a live hostile identity may enter the bounded queue. */
    public static int gather(ServerLevel level, long own, Vec3 center, double reach, GroundIfvTarget[] out) {
        return gather(level, own, center, reach, out, false, false);
    }

    public static int gatherNearest(ServerLevel level, long own, Vec3 center, double reach, GroundIfvTarget[] out) {
        return gather(level, own, center, reach, out, false, false);
    }

    public static int gatherArmorFirst(ServerLevel level, long own, Vec3 center, double reach, GroundIfvTarget[] out) {
        return gather(level, own, center, reach, out, true, false);
    }

    public static int reviewHulls(ServerLevel level, long own, Vec3 center, double reach, GroundIfvTarget[] out) {
        return gather(level, own, center, reach, out, true, true);
    }

    private static GroundIff observer(ServerLevel level, long own) {
        return GroundIff.observer(level, own, sourceOwner(level, own));
    }

    private static int gather(ServerLevel level, long own, Vec3 center, double reach, GroundIfvTarget[] out,
            boolean armorFirst, boolean hullsOnly) {
        if (out == null) return 0;
        int cap = Math.min(MAX_CANDIDATES, out.length);
        Arrays.fill(out, 0, cap, null);
        if (cap == 0 || !query(level, own, center, reach)) return 0;
        GroundIff iff = observer(level, own);
        if (iff == null) return 0;
        GroundIfvTargetWorld state = state(level);
        double radius = Math.min(reach, MAX_REACH);
        double hullReach = limit(reach, armorFirst ? FRONT_ARMOR_REACH : MAX_REACH);
        int count = 0;
        int slot = Math.floorMod(Long.hashCode(own), state.hullCursor.length);
        int ships = VsPhysics.loadedShipsIn(level, new AABB(center, center).inflate(hullReach), state.hulls, state.hullCursor[slot]);
        state.hullCursor[slot] = ships > state.hulls.length ? state.hullCursor[slot] + state.hulls.length : 0;
        for (int i = 0; i < Math.min(ships, state.hulls.length); i++) {
            GroundIfvTarget contact = hull(iff, state.hulls[i], null, null, center, hullReach, false);
            count = offer(out, count, cap, contact, center, armorFirst);
        }
        List<ServerPlayer> players = level.players();
        int size = players.size(), checks = Math.min(size, MAX_PLAYER_CHECKS);
        int start = size == 0 ? 0 : Math.floorMod(state.playerCursor, size);
        for (int i = 0; i < checks; i++) {
            var player = players.get((start + i) % size);
            if (!GroundIff.targetablePlayer(level, player)) continue;
            long id = CampaignIntel.playerShip(player);
            GroundIfvTarget contact = id > 0 ? hull(iff, id, null, null, center, hullReach, false) : null;
            if (contact == null && !hullsOnly && !player.isPassenger())
                contact = living(iff, player, null, null, center, radius);
            count = offer(out, count, cap, contact, center, armorFirst);
        }
        state.playerCursor = size == 0 ? 0 : (start + checks) % size;
        if (!hullsOnly) {
            AABB area = new AABB(center, center).inflate(radius);
            int bucket = state.nextBucket[slot] - 1;
            List<LivingEntity> nearby = GroundIfvInfantry.nearby(level, area, bucket);
            // Sparse areas see every body immediately. Rotate only after an actual overflow.
            state.nextBucket[slot] = bucket < 0 ? (nearby.size() > GroundIfvInfantry.MAX_CHECKS ? 1 : 0)
                    : (bucket + 2) % (GroundIfvInfantry.SENSE_BUCKETS + 1);
            for (int i = 0; i < Math.min(nearby.size(), GroundIfvInfantry.MAX_CHECKS); i++) {
                GroundIfvTarget contact = living(iff, nearby.get(i), null, null, center, radius);
                count = offer(out, count, cap, contact, center, armorFirst);
            }
        }
        for (String id : state.order) {
            int refs = collect(level, state, id, state.providers.get(id), center, hullReach);
            for (int i = 0; i < refs; i++) {
                GroundIfvTargetRef ref = state.scratch[i];
                if (!reference(ref) || hullsOnly && ref.shipId() == 0) continue;
                GroundIfvTarget contact = supplied(iff, id, ref, center, hullReach);
                count = offer(out, count, cap, contact, center, armorFirst);
            }
        }
        return count;
    }

    /** A reported attacker still has to be hostile. Visibility and range are checked by the controller. */
    public static GroundIfvTarget attacker(ServerLevel level, long own, long ship) {
        if (!VsPhysics.isLiveLevel(level) || own <= 0 || ship <= 0 || ship == own) return null;
        GroundIff iff = observer(level, own);
        if (iff == null) return null;
        GroundIfvTarget contact = hull(iff, ship, null, null, null, 0, false);
        if (contact != null) return contact;
        Object loaded = VsPhysics.loadedShipById(level, ship);
        AABB box = loaded == null ? null : VsPhysics.worldBounds(loaded);
        if (!box(box)) return null;
        var state = state(level);
        for (String id : state.order) {
            int n = collect(level, state, id, state.providers.get(id), box.getCenter(), MAX_REACH);
            for (int i = 0; i < n; i++) {
                var ref = state.scratch[i];
                if (reference(ref) && ref.shipId() == ship) {
                    contact = supplied(iff, id, ref, null, 0);
                    if (contact != null) return contact;
                }
            }
        }
        return null;
    }

    /** Keys are opaque incarnation checks. Geometry, live ownership and IFF are always resolved again. */
    /** A spotter supplies identity only. Rebuild the contact under the observing gun's current IFF. */
    public static GroundIfvTarget marked(ServerLevel level,long own,Vec3 center,double reach,long ship,UUID person){
        if(!query(level,own,center,reach))return null;
        GroundIff iff=observer(level,own);
        if(iff==null)return null;
        if(ship>0)return hull(iff,ship,null,null,center,reach,false);
        return person!=null && level.getEntity(person) instanceof LivingEntity e?living(iff,e,null,null,center,reach):null;
    }
    private static double limit(double reach,double normal){
        return reach==com.yourname.radaraddon.ai.ground.gun.GiantArc.REACH?reach:Math.min(reach,normal);
    }
    public static GroundIfvTarget refresh(ServerLevel level, long own, Vec3 center, double reach, GroundIfvTarget previous) {
        if (previous == null || !query(level, own, center, reach)) return null;
        GroundIff iff = observer(level, own);
        return iff == null ? null : recheck(iff, previous, center, reach);
    }

    private static GroundIfvTarget recheck(GroundIff iff, GroundIfvTarget previous, Vec3 center, double reach) {
        GroundIfvTarget fresh;
        if (previous.fromProvider()) {
            var state = state(iff.level);
            String id = previous.providerId();
            var ref = resolve(iff.level, state, id, state.providers.get(id), previous.providerKey());
            if (ref == null || !Objects.equals(ref.owner(), previous.owner()) || ref.shipId() != previous.shipId()
                    || !Objects.equals(ref.entityUuid(), previous.entityUuid())) return null;
            fresh = contact(iff, id, ref, center, reach);
        } else if (previous.shipId() > 0) {
            fresh = hull(iff, previous.shipId(), null, null, center, reach, false);
        } else {
            Entity entity = previous.entityUuid() == null ? null : iff.level.getEntity(previous.entityUuid());
            fresh = entity instanceof LivingEntity live ? living(iff, live, null, null, center, reach) : null;
        }
        return fresh != null && previous.key().equals(fresh.key()) && Objects.equals(previous.owner(), fresh.owner())
                ? fresh : null;
    }

    private static GroundIfvTarget supplied(GroundIff iff, String id, GroundIfvTargetRef ref, Vec3 center, double reach) {
        var state = state(iff.level);
        var current = resolve(iff.level, state, id, state.providers.get(id), ref.key());
        return sameRef(ref, current) ? contact(iff, id, current, center, reach) : null;
    }

    private static GroundIfvTarget contact(GroundIff iff, String id, GroundIfvTargetRef ref, Vec3 center, double reach) {
        if (ref.shipId() > 0) return hull(iff, ref.shipId(), id, ref, center, reach, false);
        var entity = iff.level.getEntity(ref.entityUuid());
        return entity instanceof LivingEntity live && !(live instanceof Player)
                ? living(iff, live, id, ref, center, reach) : null;
    }

    private static GroundIfvTarget living(GroundIff iff, LivingEntity entity, String id,
            GroundIfvTargetRef ref, Vec3 center, double reach) {
        if (entity.isPassenger() || entity.level() != iff.level || entity.isRemoved() || !entity.isAlive()) return null;
        UUID owner = ref == null ? GroundIff.nativeOwner(entity) : ref.owner();
        if (iff.entity(entity, ref == null ? null : owner) != GroundRelation.HOSTILE) return null;
        GroundIfvTargetBody body;
        if (entity instanceof ServerPlayer player) {
            long ship = CampaignIntel.playerShip(player);
            if (ship != 0 && iff.ship(ship) == GroundRelation.HOSTILE) return null;
            body = playerBody(player);
        } else {
            body = livingBody(iff.level, entity);
        }
        if (body == null || center != null && !within(body.position(), center, limit(reach,MAX_REACH))) return null;
        UUID uuid = entity.getUUID();
        String key = ref == null ? "entity:" + uuid : id + "/" + ref.key();
        // Minecraft stores gravity on a grounded mob. Over a long flight that predicts a point below the floor.
        Vec3 velocity=body.velocity();
        if(reach==com.yourname.radaraddon.ai.ground.gun.GiantArc.REACH && entity.onGround() && velocity.y<0)
            velocity=new Vec3(velocity.x,0,velocity.z);
        return new GroundIfvTarget(key, owner, 0, uuid, id, ref == null ? null : ref.key(),
                body.position(), velocity, body.radius());
    }

    private static GroundIfvTarget hull(GroundIff iff, long ship, String id, GroundIfvTargetRef ref,
            Vec3 center, double reach, boolean horizontal) {
        if (ship <= 0 || ship == iff.own) return null;
        GroundHull hull = GroundHull.read(iff.level, ship);
        if (hull == null) return null;
        UUID owner = iff.owner(hull, ref == null ? null : ref.owner());
        if (iff.ship(hull, owner) != GroundRelation.HOSTILE) return null;
        AABB bounds = VsPhysics.worldBounds(hull.ship());
        if (!box(bounds)) return null;
        Vec3 at = hull.body() == null ? bounds.getCenter()
                : VsPhysics.pointToWorld(hull.ship(), Vec3.atCenterOf(hull.body().position()), false);
        if (!point(at)) return null;
        boolean armored = hull.side() != 0;
        if (center != null) {
            double limit = limit(reach, armored ? FRONT_ARMOR_REACH : MAX_REACH);
            double distance = horizontal ? (at.x-center.x)*(at.x-center.x) + (at.z-center.z)*(at.z-center.z)
                    : at.distanceToSqr(center);
            if (distance > limit * limit) return null;
        }
        Vec3 velocity = VsPhysics.pointVelocity(hull.ship(), at);
        if (!vector(velocity)) return null;
        double radius = hull.body() != null ? 1.5 : Math.max(1.0, Math.min(12.0, 0.5 * Math.max(bounds.getXsize(), bounds.getZsize())));
        String key = hull.body() != null ? hull.binding() : "ship:" + ship + "/" + hull.binding();
        if (ref != null) key += "/" + id + "/" + ref.key();
        return new GroundIfvTarget(key, owner, ship, null, id, ref == null ? null : ref.key(), at, velocity, radius, armored);
    }
    public static boolean friendlyInLine(ServerLevel level, long own, Vec3 from, Vec3 to, GroundIfvTarget target) {
        return friendlyInPath(level, own, new Vec3[] {from, to}, target);
    }

    /** Scan once for the curved path. Range was already tested from the hull, never reapply it from the muzzle.
     * Incomplete ownership or collision coverage withholds fire. Neutral bystanders are protected as well. */
    public static boolean friendlyInPath(ServerLevel level, long own, Vec3[] path, GroundIfvTarget target) {
        AABB extent = pathBounds(path);
        if (extent == null || !query(level, own, path[0], MAX_REACH)) return true;
        GroundIff iff = observer(level, own);
        if (iff == null || target != null && recheck(iff, target, null, 0) == null) return true;
        var players = level.players();
        if (players.size() > MAX_PLAYER_CHECKS) return true;
        for (var player : players) {
            if (com.yourname.radaraddon.vs2.FarCoordEntityGuard.isForgeFakePlayer(player) || player.isRemoved() || !player.isAlive() || player.serverLevel() != level) continue;
            if (iff.entity(player, null) == GroundRelation.HOSTILE) continue;
            if (target != null && target.shipId() > 0 && GroundIff.targetablePlayer(level, player)
                    && VsPhysics.shipId(VsPhysics.seatedShip(player)) == target.shipId() && !iff.allied(player)) continue;
            GroundIfvTargetBody body = playerBody(player);
            if (body == null || intersects(body.bounds(), path)) return true;
        }
        AABB corridor = extent.inflate(LINE_MARGIN);
        var state = state(level);
        int checked = 0;
        double radius = extent.getCenter().distanceTo(new Vec3(extent.maxX, extent.maxY, extent.maxZ)) + 32;
        for (String id : state.order) {
            int n = collect(level, state, id, state.providers.get(id), extent.getCenter(), radius);
            if (n < 0) return true;
            for (int i = 0; i < n; i++) {
                var ref = state.scratch[i];
                if (!reference(ref)) return true;
                if (ref.shipId() == own) continue;
                AABB bounds;
                if (ref.shipId() > 0) {
                    Object ship = VsPhysics.loadedShipById(level, ref.shipId());
                    bounds = ship == null ? null : VsPhysics.worldBounds(ship);
                } else {
                    Entity entity = level.getEntity(ref.entityUuid());
                    bounds = entity == null ? null : entity.getBoundingBox();
                }
                if (!box(bounds) || !bounds.intersects(corridor) || !intersects(bounds, path)) continue;
                if (supplied(iff, id, ref, null, 0) == null) return true;
                state.checked[checked++] = ref;
            }
        }
        // A provider-only asset may have no independent side marker. Do not discard its verified
        // ownership when we encounter the exact same live body again through the spatial index.
        int ships = VsPhysics.loadedShipsIn(level, corridor, state.hulls, 0);
        if (ships > state.hulls.length) return true;
        for (int i = 0; i < ships; i++) {
            long ship = state.hulls[i];
            if (ship == own || verified(state, checked, ship, null)) continue;
            Object loaded = VsPhysics.loadedShipById(level, ship);
            AABB bounds = loaded == null ? null : VsPhysics.worldBounds(loaded);
            if (!box(bounds) || !intersects(bounds, path)) continue;
            GroundHull hull = GroundHull.read(level, ship);
            if (hull == null || iff.ship(hull, iff.owner(hull, null)) != GroundRelation.HOSTILE) return true;
        }
        var entities = GroundIfvInfantry.nearby(level, corridor, -1);
        if (entities.size() > GroundIfvInfantry.MAX_CHECKS) return true;
        for (var entity : entities) {
            if (verified(state, checked, 0, entity.getUUID()) || !intersects(entity.getBoundingBox(), path)) continue;
            if (iff.entity(entity, null) != GroundRelation.HOSTILE) return true;
        }
        return false;
    }

    private static boolean verified(GroundIfvTargetWorld state, int count, long id, UUID uuid) {
        for (int i = 0; i < count; i++) {
            var ref = state.checked[i];
            if (id == ref.shipId() && Objects.equals(uuid, ref.entityUuid())) return true;
        }
        return false;
    }

    private static GroundIfvTargetBody livingBody(ServerLevel level, LivingEntity entity) {
        if (VsPhysics.inShipyard(level, entity.position()) || VsPhysics.entityShip(entity) != null) return null;
        AABB bounds = entity.getBoundingBox();
        Vec3 velocity = entity.getDeltaMovement().scale(20.0);
        if (!box(bounds) || !vector(velocity) || !level.isLoaded(BlockPos.containing(bounds.getCenter()))) return null;
        return new GroundIfvTargetBody(bounds.getCenter(), velocity, Math.max(0.2, Math.min(12.0, entity.getBbWidth() * 0.5)), bounds);
    }

    private static GroundIfvTargetBody playerBody(ServerPlayer player) {
        Vec3 at = CampaignIntel.playerPos(player);
        if (!point(at)) return null;
        double half = player.getBbWidth() * 0.5, height = player.getBbHeight();
        if (!(half > 0 && height > 0) || !Double.isFinite(half + height)) return null;
        AABB bounds = new AABB(at.x - half, at.y, at.z - half, at.x + half, at.y + height, at.z + half);
        Vec3 velocity = player.getDeltaMovement().scale(20.0);
        if (!vector(velocity)) return null;
        return new GroundIfvTargetBody(bounds.getCenter(), velocity, Math.max(0.2, half), bounds);
    }

    /** T-72's platoon feed keeps its existing deployment binding throughout shared tracking. */
    public static GroundIfvTarget supportContact(ServerLevel level, long own, GroundIfvTargetRef ref,
            double x, double z, double reach) {
        if (!VsPhysics.isLiveLevel(level) || !reference(ref) || ref.shipId() <= 0
                || !ref.owner().equals(FriendlyArmor.groundOwner(level, ref.shipId()))
                || !ref.key().equals(FriendlyArmor.groundBinding(level, ref.shipId()))) return null;
        GroundIff iff = observer(level, own);
        return iff == null ? null : hull(iff, ref.shipId(), null, null, new Vec3(x, 0, z), reach, true);
    }

    public static boolean walkerSafeToEngage(ServerLevel level, long own, long other, String binding) {
        var core = StalkerCore.bound(other);
        if (core == null) return binding == null;
        if (!core.contactKey().equals(binding)) return false;
        var contact = attacker(level, own, other);
        return contact != null && binding.equals(contact.key());
    }

    public static int observeWalkers(ServerLevel level, long own, double x, double z, double reach, GroundObs[] obs, int n) {
        GroundIff iff = observer(level, own);
        if (iff == null) return n;
        Vec3 center = new Vec3(x, 0, z);
        for (StalkerCore core : StalkerCore.contacts()) {
            if (n >= obs.length) break;
            var target = hull(iff, core.shipId(), null, null, center, reach, true);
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

    public static UUID sourceOwner(ServerLevel level, long ownShipId) {
        GroundIfvTargetWorld state = state(level);
        UUID owner = ShipCores.ownerOf(level, ownShipId);
        if (FriendlyArmor.patrol(level, ownShipId)) return owner; // A nearby observer is not the city's commander.
        UUID support = FriendlyArmor.groundOwner(level, ownShipId);
        if (support != null && owner != null && !support.equals(owner)) return GroundIff.CONFLICT;
        if (owner == null) owner = support;
        for (String id : state.order) {
            if (state.failed.contains(id)) return GroundIff.CONFLICT;
            GroundIfvTargetProvider provider = state.providers.get(id);
            if (provider == null) continue;
            try {
                UUID claim = provider.ownerOfShip(level, ownShipId);
                if (claim == null) continue;
                if (GroundIff.CONFLICT.equals(claim) || owner != null && !owner.equals(claim)) return GroundIff.CONFLICT;
                owner = claim;
            } catch (RuntimeException failure) {
                failed(level, state, id, failure);
                return GroundIff.CONFLICT;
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
        return t.armored() ? 2 : 1;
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
                // Keep one verified incarnation per hull.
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
                && ref.owner() != null && !GroundIff.CONFLICT.equals(ref.owner()) && ref.shipId() >= 0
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
