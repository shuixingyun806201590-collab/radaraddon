package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.MissileFlightProfiles;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.guidance.aam.AamSalvoCoordinator;
import com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight;
import com.yourname.radaraddon.ordnance.OrdinanceFirePlan;
import com.yourname.radaraddon.ordnance.OrdinanceKind;
import com.yourname.radaraddon.ordnance.OrdinanceMissileEntity;
import com.yourname.radaraddon.ordnance.OrdinanceWarhead;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.SplittableRandom;

/**
 * 每枚弹只在锁定或锚点失效时发射有限条候选射线，选中真实船坞碰撞体素。
 */
public final class ShipAimSelector {

    private static final int RAYS_PER_ZONE = 5;

    private ShipAimSelector() {}

    public static Vec3 resolve(ServerLevel level, Entity missile, long shipId, Vec3 fallback) {
        if (level == null || missile == null || shipId == 0L
                || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
            return fallback;
        }
        CompoundTag nbt = missile.getPersistentData();
        if (nbt.contains(ShipAimAnchor.NBT_SHIP)
                && nbt.getLong(ShipAimAnchor.NBT_SHIP) != shipId) {
            ShipAimAnchor.clear(missile, false);
            nbt.remove(ShipAimAnchor.NBT_NEXT_SELECT);
            nbt.remove(ShipAimAnchor.NBT_RETRY);
        }
        ShipAimAnchor anchor = ShipAimAnchor.load(missile, shipId);
        if (anchor != null) {
            Vec3 world = anchor.world(level);
            if (world != null) {
                long now = level.getGameTime();
                long interval = missile.position().distanceToSqr(world) <= 160.0 * 160.0 ? 8L : 30L;
                if (now - nbt.getLong(ShipAimAnchor.NBT_CHECK) < interval) return world;
                nbt.putLong(ShipAimAnchor.NBT_CHECK, now);
                if (anchor.isCollisionVoxel(level)) return world;
            }
            ShipAimAnchor.clear(missile, true);
        }

        long now = level.getGameTime();
        if (nbt.getLong(ShipAimAnchor.NBT_NEXT_SELECT) > now) return fallback;
        anchor = select(level, missile, shipId);
        if (anchor == null) {
            nbt.putLong(ShipAimAnchor.NBT_NEXT_SELECT, now + 20L);
            return fallback;
        }
        anchor.save(missile, now);
        Vec3 world = anchor.world(level);
        return world != null ? world : fallback;
    }

    public static Vec3 pointVelocity(ServerLevel level, Entity missile, long shipId, Vec3 fallback) {
        ShipAimAnchor anchor = ShipAimAnchor.load(missile, shipId);
        return anchor != null ? anchor.pointVelocity(level, fallback) : fallback;
    }

    /** 发射绑定后立即写入锚点，防止后续发射器再把坐标覆盖回船心。 */
    public static Vec3 stampAim(ServerLevel level, Entity missile, long shipId, Vec3 fallback) {
        Vec3 aim = resolve(level, missile, shipId, fallback);
        if (missile == null || aim == null || shipId == 0L) return aim;
        CompoundTag nbt = missile.getPersistentData();
        nbt.putLong("target_ship", shipId);
        nbt.putDouble("target_x", aim.x);
        nbt.putDouble("target_y", aim.y);
        nbt.putDouble("target_z", aim.z);
        nbt.putDouble("x_target", aim.x);
        nbt.putDouble("y_target", aim.y);
        nbt.putDouble("z_target", aim.z);
        if (missile instanceof OrdinanceMissileEntity) {
            Object ship = VS2ReflectionHelper.getLoadedShipById(level, shipId);
            Vec3 base = ship != null ? VS2ReflectionHelper.getShipVelocity(ship) : Vec3.ZERO;
            Vec3 velocity = pointVelocity(level, missile, shipId, base);
            nbt.putDouble(OrdinanceBallisticFlight.NBT_TVX, velocity.x);
            nbt.putDouble(OrdinanceBallisticFlight.NBT_TVY, velocity.y);
            nbt.putDouble(OrdinanceBallisticFlight.NBT_TVZ, velocity.z);
            nbt.putBoolean(OrdinanceBallisticFlight.NBT_HAS_TV, true);
        }
        return aim;
    }

    @Nullable
    public static ShipAimAnchor current(Entity missile, long shipId) {
        return ShipAimAnchor.load(missile, shipId);
    }

    @Nullable
    private static ShipAimAnchor select(ServerLevel level, Entity missile, long shipId) {
        Object ship = VS2ReflectionHelper.getLoadedShipById(level, shipId);
        if (ship == null) return null;
        AABB box = VS2ReflectionHelper.getShipyardAABB(ship);
        if (box == null || box.getXsize() < 0.5 || box.getYsize() < 0.5 || box.getZsize() < 0.5) return null;

        int retry = Math.max(0, missile.getPersistentData().getInt(ShipAimAnchor.NBT_RETRY));
        long seed = stableSeed(missile, shipId, retry);
        SplittableRandom random = new SplittableRandom(seed);
        ShipAimZone preferred = weightedZone(missile, random);
        Vec3 missileYard = VS2ReflectionHelper.worldPosToShipyard(
                ship, missile.getX(), missile.getY(), missile.getZ());

        ShipAimZone[] zones = ShipAimZone.values();
        for (int zi = 0; zi < zones.length; zi++) {
            ShipAimZone zone = zi == 0 ? preferred
                    : zones[(preferred.ordinal() + zi) % zones.length];
            for (int ray = 0; ray < RAYS_PER_ZONE; ray++) {
                Vec3[] segment = candidate(box, missileYard, zone, ray, random);
                WorldShipRayHit hit = WorldShipRayClip.clipShipyard(
                        level, shipId, segment[0], segment[1]);
                if (hit == null || hit.miss() || hit.kind() != WorldShipRayKind.SHIP
                        || hit.blockPos() == null) {
                    continue;
                }
                Vec3 yardPoint = Vec3.atCenterOf(hit.blockPos());
                ShipAimAnchor found = new ShipAimAnchor(shipId, yardPoint, zone);
                if (found.isCollisionVoxel(level)) return found;
            }
        }
        return null;
    }

    private static ShipAimZone weightedZone(Entity missile, SplittableRandom random) {
        int[] weights;
        if (isAam(missile)) {
            weights = new int[]{5, 25, 5, 10, 55};
        } else if (isTopAttack(missile)) {
            weights = new int[]{5, 10, 48, 32, 5};
        } else if (isApOrSeaSkimmer(missile)) {
            weights = new int[]{42, 43, 7, 3, 5};
        } else {
            weights = new int[]{25, 35, 22, 13, 5};
        }
        int total = 0;
        for (int weight : weights) total += weight;
        int pick = random.nextInt(total);
        for (int i = 0; i < weights.length; i++) {
            pick -= weights[i];
            if (pick < 0) return ShipAimZone.values()[i];
        }
        return ShipAimZone.CENTER_MASS;
    }

    private static Vec3[] candidate(AABB box, @Nullable Vec3 missileYard, ShipAimZone zone,
                                    int rayIndex, SplittableRandom random) {
        double sx = box.getXsize();
        double sy = box.getYsize();
        double sz = box.getZsize();
        Vec3 center = box.getCenter();
        double margin = Math.max(2.0, Math.min(12.0, Math.max(sx, Math.max(sy, sz)) * 0.08));
        if (zone == ShipAimZone.DECK || zone == ShipAimZone.SUPERSTRUCTURE) {
            double spread = zone == ShipAimZone.SUPERSTRUCTURE ? 0.52 : 0.86;
            double x = center.x + (random.nextDouble() - 0.5) * sx * spread;
            double z = center.z + (random.nextDouble() - 0.5) * sz * spread;
            return new Vec3[]{
                    new Vec3(x, box.maxY + margin, z),
                    new Vec3(x, box.minY - margin, z)
            };
        }
        if (zone == ShipAimZone.CENTER_MASS) {
            Vec3 from = missileYard;
            Vec3 jitter = new Vec3((random.nextDouble() - 0.5) * sx * 0.24,
                    (random.nextDouble() - 0.5) * sy * 0.20,
                    (random.nextDouble() - 0.5) * sz * 0.24);
            Vec3 target = center.add(jitter);
            Vec3 outward = from != null ? from.subtract(target) : new Vec3(1.0, 0.0, 0.0);
            if (outward.lengthSqr() < 1.0e-8) outward = new Vec3(1.0, 0.0, 0.0);
            outward = outward.normalize();
            double span = Math.sqrt(sx * sx + sy * sy + sz * sz) + margin;
            if (from == null || box.inflate(margin).contains(from)) from = target.add(outward.scale(span));
            return new Vec3[]{from, target.subtract(outward.scale(span))};
        }

        int preferredFace = approachFace(box, missileYard);
        int face = rayIndex % 2 == 0 ? preferredFace : random.nextInt(4);
        double yFrac = zone == ShipAimZone.WATERLINE
                ? 0.18 + random.nextDouble() * 0.18
                : 0.34 + random.nextDouble() * 0.34;
        double y = box.minY + sy * yFrac;
        double x = box.minX + sx * (0.10 + random.nextDouble() * 0.80);
        double z = box.minZ + sz * (0.10 + random.nextDouble() * 0.80);
        return switch (face) {
            case 0 -> new Vec3[]{new Vec3(box.minX - margin, y, z), new Vec3(box.maxX + margin, y, z)};
            case 1 -> new Vec3[]{new Vec3(box.maxX + margin, y, z), new Vec3(box.minX - margin, y, z)};
            case 2 -> new Vec3[]{new Vec3(x, y, box.minZ - margin), new Vec3(x, y, box.maxZ + margin)};
            default -> new Vec3[]{new Vec3(x, y, box.maxZ + margin), new Vec3(x, y, box.minZ - margin)};
        };
    }

    private static int approachFace(AABB box, @Nullable Vec3 missileYard) {
        if (missileYard == null) return 0;
        Vec3 center = box.getCenter();
        double nx = (missileYard.x - center.x) / Math.max(1.0, box.getXsize());
        double nz = (missileYard.z - center.z) / Math.max(1.0, box.getZsize());
        if (Math.abs(nx) >= Math.abs(nz)) return nx < 0.0 ? 0 : 1;
        return nz < 0.0 ? 2 : 3;
    }

    private static long stableSeed(Entity missile, long shipId, int retry) {
        long seed = missile.getUUID().getMostSignificantBits();
        seed ^= Long.rotateLeft(missile.getUUID().getLeastSignificantBits(), 17);
        seed ^= Long.rotateLeft(shipId * 0x9E3779B97F4A7C15L, 29);
        seed ^= (long) AamSalvoCoordinator.salvoIndex(missile) * 0xD1B54A32D192ED03L;
        seed ^= (long) retry * 0x94D049BB133111EBL;
        seed ^= seed >>> 30;
        seed *= 0xBF58476D1CE4E5B9L;
        seed ^= seed >>> 27;
        return seed;
    }

    private static boolean isAam(Entity missile) {
        AamKind kind = AamKind.fromEntity(missile);
        String name = missile.getClass().getName().toLowerCase();
        return kind.isAam() || AamKind.isVlsSamName(name);
    }

    private static boolean isTopAttack(Entity missile) {
        String name = missile.getClass().getName().toLowerCase();
        if (missile instanceof OrdinanceMissileEntity ordinance
                && OrdinanceFirePlan.highLoft(
                ordinance.getPersistentData().getByte(OrdinanceBallisticFlight.NBT_PF))) {
            return true;
        }
        return name.contains("agm2") || name.contains("jdam") || name.contains("earthpenetrator")
                || name.contains("highresistance") || MissileFlightProfiles.forEntity(missile).topAttack();
    }

    private static boolean isApOrSeaSkimmer(Entity missile) {
        String name = missile.getClass().getName().toLowerCase();
        if (name.contains("penetrator") || name.contains("antitank")
                || missile.getPersistentData().getString("flight_phase").contains("SEA_SKIMMING")) {
            return true;
        }
        if (missile instanceof OrdinanceMissileEntity ordinance) {
            if (OrdinanceWarhead.noseOf(ordinance) == OrdinanceKind.NOSE_AP) return true;
            return ordinance.getPersistentData().getByte(OrdinanceBallisticFlight.NBT_PF)
                    == OrdinanceFirePlan.PROF_LOW;
        }
        return false;
    }
}
