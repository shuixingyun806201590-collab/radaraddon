package com.yourname.radaraddon.combat;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

/**
 * 告警 / 反导：本舰打出去的弹、IFF/TAOV 友军弹、本舰拦截弹，不当成来袭。
 */
public final class IncomingMunitionFilter {

    private IncomingMunitionFilter() {}

    /** RWR / ESM / APS：忽略本舰、友军、拦截弹、刚出膛的本舰外向弹。陆基（ownShipId=0）用所在区域 IFF 码（StationIff）。 */
    public static boolean ignoreForWarnAndAps(ServerLevel level, long ownShipId, @Nullable Vec3 ownPos, Entity e) {
        return ignoreForWarnAndAps(level, ownShipId, ownPos, e, 0);
    }

    /**
     * IFF-1：同上，{@code stationIff} 为本台自身方块码（近防炮 iffCode 等，0 = 无）。
     * 友军判断不再只在船上做：陆基 ECS / APS / 近防炮按本台码或区域码比对发射方（MunitionIffRule）。
     */
    public static boolean ignoreForWarnAndAps(ServerLevel level, long ownShipId, @Nullable Vec3 ownPos, Entity e, int stationIff) {
        if (e == null || !e.isAlive() || e.isRemoved()) return true;
        if (BreadMissileVsSafety.isFlameProjectile(e) || BreadMissileVsSafety.isDecoyProjectile(e)) return true;
        if (RwrScan.isClutter(e)) return true;
        if (isInterceptor(e)) return true;
        int ownCode = defenderCode(level, ownShipId, ownPos, stationIff);
        MunitionIffFacts facts = LaunchIdentity.facts(level, ownShipId, ownCode, e);
        if (MunitionIffRule.friendly(facts)) return true;
        long launch = facts.launchShip;
        if (looksLikeOwnPadLaunch(ownPos, e, launch, ownShipId)) return true;
        return ownShipId != 0L && looksLikeUnstampedOwnOutbound(level, ownShipId, ownPos, e, launch);
    }

    /** 防御方有效 IFF 码：船码，否则本台方块码，否则陆基区域码（StationIff，只读已加载方块实体）。0 = 未设置。 */
    public static int defenderCode(ServerLevel level, long ownShipId, @Nullable Vec3 ownPos, int stationIff) {
        int shipCode = ownShipId == 0L ? 0 : IffRegistry.get(level, ownShipId);
        int area = 0;
        if (shipCode == 0 && stationIff == 0 && ownShipId == 0L && ownPos != null) {
            area = StationIff.area(level, BlockPos.containing(ownPos));
        }
        return MunitionIffRule.ownCode(ownShipId, shipCode, IffRegistry.clamp(stationIff), area);
    }

    /** 弹体 squawk 与本舰/本炮 IFF 同码 → 友军弹药，不告警不拦截。 */
    public static boolean matchesMunitionIff(@Nullable Entity e, int ownIff) {
        if (ownIff == 0 || e == null) return false;
        int m = e.getPersistentData().getInt(com.yourname.radaraddon.item.LaserPointerOps.NBT_LAUNCH_IFF);
        return m != 0 && m == ownIff;
    }

    /**
     * 岸基/同阵地：刚从本炮附近垂发出去、正在离开的弹，不当来袭。
     * 朝炮口飞来的近距敌弹（closing）仍打。
     */
    private static boolean looksLikeOwnPadLaunch(@Nullable Vec3 ownPos, Entity e, long launch, long ownShipId) {
        if (ownPos == null || e == null) return false;
        if (ownShipId != 0L && launch != 0L && launch != ownShipId) return false;
        var t = e.getPersistentData();
        Vec3 spawn = t.contains(com.yourname.radaraddon.BreadMissileVsSafety.NBT_SPAWN_X)
                ? new Vec3(t.getDouble(com.yourname.radaraddon.BreadMissileVsSafety.NBT_SPAWN_X),
                t.getDouble(com.yourname.radaraddon.BreadMissileVsSafety.NBT_SPAWN_Y),
                t.getDouble(com.yourname.radaraddon.BreadMissileVsSafety.NBT_SPAWN_Z))
                : e.position();
        if (spawn.distanceTo(ownPos) > 110.0) return false;
        Vec3 vel = e.getDeltaMovement();
        if (vel.lengthSqr() < 1.0e-8) {
            return e.tickCount < 48;
        }
        Vec3 toGun = ownPos.subtract(e.position());
        if (toGun.lengthSqr() < 1.0e-8) return true;
        double closing = vel.normalize().dot(toGun.normalize());
        return closing < 0.18;
    }

    /** 照射源是本舰或友军雷达时，RWR/ESM 不当成敌方锁定。未知船仍当敌。 */
    public static boolean isHostileRadarSource(ServerLevel level, long ownShipId, BlockPos radarPos) {
        if (level == null || radarPos == null) return true;
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, radarPos);
        long sid = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
        if (sid == 0L) return true;
        if (ownShipId != 0L && sid == ownShipId) return false;
        return ownShipId == 0L || !IffRegistry.isFriend(level, ownShipId, sid);
    }

    public static boolean isInterceptor(Entity e) {
        if (e == null) return false;
        String cn = e.getClass().getSimpleName().toLowerCase();
        if (cn.contains("portableantimissile")) return true;
        ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        String path = key != null ? key.getPath().toLowerCase() : "";
        return path.contains("portableantimissile");
    }

    public static long resolveLaunchShip(ServerLevel level, Entity e) {
        long id = BreadMissileVsSafety.launchShipId(e);
        if (id != 0L) return id;
        // 刚出膛、还在船体方块上才用当前位置认船，飞出去后不能把路过的敌弹认成本舰
        if (level == null || e == null || e.tickCount > 12) return 0L;
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, BlockPos.containing(e.position()));
        return ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
    }

    /**
     * 航弹/导弹没打上 launch_ship 时：刚出膛、在本舰盒内或正在离舰，仍当本舰弹。
     */
    private static boolean looksLikeUnstampedOwnOutbound(ServerLevel level, long ownShipId,
                                                         @Nullable Vec3 ownPos, Entity e, long launch) {
        if (launch != 0L || e.tickCount > 100) return false;
        Vec3 origin = ownPos;
        if (origin == null) {
            origin = VsShipCache.get(level, ownShipId).map(VsShipCache.CachedShip::pos).orElse(null);
        }
        if (origin == null) return false;
        var cached = VsShipCache.get(level, ownShipId);
        if (cached.isPresent()) {
            var s = cached.get();
            AABB aabb = new AABB(
                    s.pos().x - s.dx() / 2.0 - 16, s.pos().y - s.dy() / 2.0 - 16, s.pos().z - s.dz() / 2.0 - 16,
                    s.pos().x + s.dx() / 2.0 + 16, s.pos().y + s.dy() / 2.0 + 16, s.pos().z + s.dz() / 2.0 + 16);
            if (aabb.contains(e.position())) {
                // 朝本舰飞来的未打标敌弹不能当「本舰外向」
                if (closingOn(origin, e)) return false;
                return true;
            }
        }
        Vec3 away = e.position().subtract(origin);
        if (away.lengthSqr() < 1.0) return true;
        if (e.position().distanceToSqr(origin) > 220.0 * 220.0) return false;
        Vec3 vel = e.getDeltaMovement();
        return vel.lengthSqr() > 1.0e-6 && away.normalize().dot(vel.normalize()) > 0.15;
    }

    private static boolean closingOn(Vec3 origin, Entity e) {
        if (origin == null || e == null) return false;
        Vec3 toOwn = origin.subtract(e.position());
        Vec3 vel = e.getDeltaMovement();
        if (toOwn.lengthSqr() < 1.0e-6 || vel.lengthSqr() < 1.0e-8) return false;
        return vel.normalize().dot(toOwn.normalize()) > 0.22;
    }
}
