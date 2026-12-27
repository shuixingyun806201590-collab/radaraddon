package com.yourname.radaraddon.client.director;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Vector3d;
import org.valkyrienskies.core.api.ships.ClientShip;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Lives only on the client thread until stop. Nearby discovery uses spatial indices every second tick. */
final class DirectorScene {
    private static final int SHIPS = 12, NEIGHBORS = 24;
    private static final EntityTypeTest<Entity, Entity> ENTITIES = EntityTypeTest.forClass(Entity.class);
    private final long[] ships = new long[SHIPS];
    private final long[] previousShips = new long[SHIPS];
    private final double[] ranks = new double[SHIPS];
    private java.util.Iterator<org.valkyrienskies.core.api.ships.LoadedShip> shipCursor;
    private int shipCount;
    private final List<Entity> neighbors = new ArrayList<>(NEIGHBORS);
    // Reuse the existing once-per-second client entity census. Never request a distant chunk.
    private static final int DISTANT_SOLDIERS = 12;
    private final List<Entity> distant = new ArrayList<>(DISTANT_SOLDIERS);

    void observeSoldier(Entity e) {
        if (distant.size() >= DISTANT_SOLDIERS || !(e instanceof com.yourname.radaraddon.campaign.soldier.SoldierMob)) return;
        double d = e.position().distanceToSqr(center);
        if (d > 160*160 && d <= 384*384 && !distant.contains(e)) distant.add(e);
    }
    private final DirectorSenses senses;
    // A camera at midfield needs both hulls, including the pivot offsets of a 400 m duel.
    // This does not request chunks or increase the actor or sample budgets.
    static final int VEHICLE_RADIUS = DirectorSenses.VEHICLE_RADIUS;
    static final int VEHICLE_RADIUS_SQ = DirectorSenses.VEHICLE_RADIUS_SQ;
    final ClientLevel level;
    final CaptureWriter writer;
    final CaptureMunitions ammo;
    final CaptureBodies bodies = new CaptureBodies();
    boolean tracks(long ship) { return shipIds.containsKey(ship); }
    private final UUID playerId;
    private final Vector3d rotation = new Vector3d();
    private final java.util.Map<UUID,String> ids = new java.util.HashMap<>();
    private final java.util.Map<net.minecraft.world.entity.EntityType<?>,String> types = new java.util.IdentityHashMap<>();
    private final java.util.Map<Long,String> shipIds = new java.util.HashMap<>();
    int tick = -1;
    Vec3 center;

    DirectorScene(ClientLevel level, LocalPlayer player, CaptureWriter writer) {
        this.level = level;
        this.writer = writer;
        this.playerId = player.getUUID();
        this.senses = new DirectorSenses(writer::event);
        this.ammo = new CaptureMunitions(writer);
        this.center = player.position();
    }

    boolean valid(ClientLevel world, LocalPlayer player) {
        return world == level && VsPhysics.isLiveLevel(world) && player != null && player.level() == level
                && playerId.equals(player.getUUID());
    }

    void sample(LocalPlayer player) {
        int t = ++tick;
        bodies.advance();
        ClientShip own = VsPhysics.clientCarrier(player);
        center = worldPosition(player, own);
        Entity vehicle = player.getRootVehicle();
        List<CaptureActor> actors = new ArrayList<>(60);
        CaptureActor source = own == null ? null : ship(own, actors);
        if (own == null && vehicle != player && !VsPhysics.clientShipyard(level, vehicle.position())) {
            source = entity(vehicle, vehicle.position(), actors);
        }
        CaptureActor pilot = entity(player, center, actors);
        if (source == null) source = pilot;
        if (source == null) throw new IllegalStateException("玩家世界坐标无效");

        long priority = senses.priorityShip(t);
        long carrier = own == null ? 0 : own.getId();
        if (t % DirectorSenses.STEP == 0) {
            discover(carrier, priority, player, vehicle);
        }
        if (priority > 0 && priority != carrier) addShip(priority, actors);
        for (int i = 0; i < shipCount; i++) {
            if (ships[i] != priority && ships[i] != carrier) addShip(ships[i], actors);
        }
        for (Entity e : neighbors) {
            if (e != vehicle && !e.isRemoved() && e.level() == level && e.position().distanceToSqr(center) <= 160*160) {
                entity(e, e.position(), actors);
            }
        }
        for (int i = distant.size()-1; i >= 0; i--) {
            Entity e = distant.get(i);
            double d = e.position().distanceToSqr(center);
            if (e.isRemoved() || !e.isAlive() || e.level() != level || d <= 160*160 || d > 384*384) distant.remove(i);
            else if (e != vehicle) entity(e, e.position(), actors);
        }
        ammo.sample(level, center, t, source.id(), player, actors);
        Vec3 look = player.getLookAngle();
        senses.sample(t, source, actors, center.x, center.y + player.getEyeHeight(), center.z, look.x, look.y, look.z);
        writer.frame(new CaptureFrame(t, source.id(), level.getDayTime(), level.getRainLevel(1),
                level.getThunderLevel(1), actors));
        DirectorHulls.tick(level);
        bodies.sample(this);
    }

    Vec3 worldPosition(LocalPlayer player, ClientShip ship) {
        Vec3 pos = player.position();
        if (!VsPhysics.clientShipyard(level, pos)) return pos;
        if (ship == null) throw new IllegalStateException("等待坐骑完成世界坐标同步");
        Vector3d world = ship.getTransform().getShipToWorld().transformPosition(new Vector3d(pos.x, pos.y, pos.z));
        return new Vec3(world.x, world.y, world.z);
    }

    private void discover(long own, long priority, LocalPlayer player, Entity vehicle) {
        neighbors.clear();
        level.getEntities(ENTITIES, new AABB(center, center).inflate(160),
                e -> e != player && e != vehicle && e.isAlive()
                        && (e instanceof LivingEntity || e instanceof Boat || e instanceof AbstractMinecart),
                neighbors, NEIGHBORS);
        int retained = shipCount;
        System.arraycopy(ships, 0, previousShips, 0, retained);
        shipCount = 0;
        Vec3 look = player.getLookAngle();
        // Re-rank retained tracks before scanning another slice. Revalidate IDs from the previous tick.
        for (int i = 0; i < retained; i++) consider(previousShips[i], own, priority, look);
        for (int i = retained; i < 64; i++) {
            if (shipCursor == null) shipCursor = VsPhysics.clientShips(level).iterator();
            if (!shipCursor.hasNext()) {
                shipCursor = null;
                break;
            }
            long id;
            try {
                id = shipCursor.next().getId();
            } catch (java.util.ConcurrentModificationException invalidated) {
                // VS loaded/unloaded a ship since the previous slice. Restart within the same budget.
                shipCursor = null;
                continue;
            }
            consider(id, own, priority, look);
        }
    }

    private void consider(long id, long own, long priority, Vec3 look) {
        if (id == own || id == priority || id <= 0) return;
        for (int i = 0; i < shipCount; i++) if (ships[i] == id) return;
        var raw = VsPhysics.clientShip(level, id);
        if (raw == null) return;
        var p = raw.getTransform().getPositionInWorld();
        double d2 = center.distanceToSqr(p.x(), p.y(), p.z());
        if (!(d2 <= VEHICLE_RADIUS_SQ)) return;
        double dot = (p.x()-center.x)*look.x + (p.y()-center.y)*look.y + (p.z()-center.z)*look.z;
        double rank = dot > 0 && dot*dot > .98*d2 ? d2 - VEHICLE_RADIUS_SQ : d2;
        int slot = shipCount;
        while (slot > 0 && ranks[slot - 1] > rank) slot--;
        if (slot == SHIPS) return;
        int move = Math.min(shipCount, SHIPS - 1) - slot;
        System.arraycopy(ships, slot, ships, slot + 1, move);
        System.arraycopy(ranks, slot, ranks, slot + 1, move);
        ranks[slot] = rank;
        ships[slot] = id;
        if (shipCount < SHIPS) shipCount++;
    }

    private void addShip(long id, List<CaptureActor> actors) {
        ClientShip s = VsPhysics.clientShip(level, id);
        if (s == null) return;
        var p = s.getTransform().getPositionInWorld();
        if (center.distanceToSqr(p.x(), p.y(), p.z()) <= VEHICLE_RADIUS_SQ) ship(s, actors);
    }

    private CaptureActor ship(ClientShip ship, List<CaptureActor> actors) {
        var at = ship.getTransform();
        var p = at.getPositionInWorld();
        var pivot = at.getPositionInShip();
        var scale = at.getShipToWorldScaling();
        var q = at.getShipToWorldRotation();
        var hull=bodies.hull(ship.getId());
        if(hull!=null) {
            var rig=hull.pose();
            p=new Vector3d(rig.point().x,rig.point().y,rig.point().z);
            q=new org.joml.Quaterniond(rig.x(),rig.y(),rig.z(),rig.w());
            pivot=new Vector3d(hull.pivot().x,hull.pivot().y,hull.pivot().z);
            scale=new Vector3d(hull.scale().x,hull.scale().y,hull.scale().z);
        }
        var v = ship.getVelocity();
        q.getEulerAnglesYXZ(rotation);
        if (shipIds.size() >= 256) shipIds.clear();
        String id = shipIds.computeIfAbsent(ship.getId(), n -> "ship_" + n);
        CaptureTransform pose = new CaptureTransform(q.x(), q.y(), q.z(), q.w(), pivot.x(), pivot.y(), pivot.z(),
                scale.x(), scale.y(), scale.z());
        CaptureActor actor = new CaptureActor(id, "ship", "valkyrienskies:ship", p.x(), p.y(), p.z(),
                -Math.toDegrees(rotation.y), Math.toDegrees(rotation.x), Math.toDegrees(rotation.z),
                v.x(), v.y(), v.z(), pose);
        if (!actor.valid()) return null;
        actors.add(actor);
        DirectorHulls.track(ship);
        return actor;
    }

    private CaptureActor entity(Entity e, Vec3 point, List<CaptureActor> actors) {
        if (ids.size() >= 256) ids.clear();
        if (types.size() >= 128) types.clear();
        String id = ids.get(e.getUUID());
        if (id == null) ids.put(e.getUUID(), id = entityId(e));
        String type = types.get(e.getType());
        if (type == null) types.put(e.getType(), type = registryId(e));
        var v = e.getDeltaMovement();
        CaptureActor a = new CaptureActor(id, kind(e), type, point.x, point.y, point.z, e.getYRot(), e.getXRot(), 0,
                v.x * 20, v.y * 20, v.z * 20, null);
        if (!a.valid()) return null;
        actors.add(a);
        return a;
    }

    private static String kind(Entity e) {
        return e instanceof Player ? "player" : e instanceof LivingEntity ? "living" : "vehicle";
    }

    static String entityId(Entity e) { return kind(e) + "_" + e.getUUID(); }

    static String registryId(Entity e) {
        var id = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        return id == null ? "minecraft:unknown" : id.toString();
    }
}
