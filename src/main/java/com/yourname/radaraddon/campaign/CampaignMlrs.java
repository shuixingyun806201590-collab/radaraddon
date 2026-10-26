package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.bread.cannon.FarRocketOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * 支线「摧毁敌方火箭炮」（用户 10-26）：据点一波守住后，离据点 SIDE_MIN–SIDE_MAX 的陆地上出现一个 BM-30 龙卷风炮兵连（BATTERY 辆，GPT 美术
 * art/smerch-models，CampaignVehicleBlock 显示），在支线时限内全部摧毁即完成，否则按支线失败处罚。
 * <p>
 * 炮兵连定时齐射正在防守的节点（用户："火箭炮会定时齐射轰炸正在防守的节点，且如果有玩家的话会更优先炸玩家位置，注意还有散布"）：
 * 每辆车轮流，一次 12 发连射（ROUND_GAP tick 一发），整个连约 STAGGER 一次齐射；每次齐射先定瞄准点——节点内（capture_radius）有玩家就打其中
 * 一名玩家的位置，没有就打节点中心——每发再在 DISPERSION 半径的圆里随机散布。弹是本模组面包军火库的远程火箭（高爆弹头，
 * FarRocketOps.fireCampaign：它自己的尾烟、爆炸、火光和声音），固定 40° 射角（车模发射箱的角度）按落点解出速度，爆炸不破坏方块（同据点
 * 轰炸机编队）。齐射前给节点内的玩家一句"火箭炮来袭"。
 * <p>
 * 附近没有玩家（据点或炮兵连 NEAR 内）就不打：火箭要在加载的区块里飞。发射点区块不跑实体时先申请租约，下一秒再试。
 * 状态都在 CampaignUnit 已存档的字段里：ammo = 本轮剩余发数，restartAfter = 下一发/下一轮，lastKnown/lastSeen = 本轮瞄准点和时刻（车上发射架据此转向）。
 */
public final class CampaignMlrs {
    private CampaignMlrs() {}

    /** Launchers in the battery; rounds per launcher; ticks between rounds of a ripple. */
    public static final int BATTERY = 3, ROUNDS = 12;
    static final long ROUND_GAP = 4;
    /** First salvo after the mission starts, the battery's salvo interval (launchers take turns), so each reloads BATTERY x STAGGER. */
    static final long FIRST = 30 * 20, STAGGER = 40 * 20, RELOAD = BATTERY * STAGGER;
    /** Fast-test timings (CampaignSite.fast). */
    static final long FIRST_FAST = 8 * 20, STAGGER_FAST = 15 * 20;
    /** The launcher keeps pointing at its last aim point this long (CampaignVehicleBlockEntity.smerchTick). */
    public static final long AIM_HOLD = 400;
    /** Fall-of-shot scatter radius round the aim point (blocks); a player is aimed at a bit tighter. */
    static final double DISPERSION = 40, DISPERSION_PLAYER = 28;
    /** Launch: fixed elevation of the art's raised pack, gravity of FarRocketOps, top speed (blocks/tick). */
    static final double ELEVATION = Math.toRadians(40), GRAVITY = -FarRocketOps.GRAVITY, MAX_SPEED = 12.5;
    /** Somebody within this of the site or the battery, or the battery holds fire. */
    static final double NEAR = 3000;
    /** Battery layout: launchers this far apart round the battery point. */
    static final double SPREAD = 60, GAP = 22;

    /** Runtime model geometry (blocks; front +Z, see tools/ai/import_bbmodel_vehicle.py): turntable pivot, elevation pivot, tube length. */
    static final double TURNTABLE_BACK = 3.55, TURNTABLE_UP = 1.65, ELEV_BACK = 1.0, ELEV_UP = .4, TUBE = 5.97;
    /** The twelve tubes (art pixels): x across, y height; the elevation pivot is at y = 32.8. */
    static final double[][] TUBES = {{-12, 52.96}, {-4, 52.96}, {4, 52.96}, {12, 52.96}, {-20, 44.64}, {-12, 44.64}, {12, 44.64}, {20, 44.64},
            {-20, 36.32}, {-12, 36.32}, {12, 36.32}, {20, 36.32}};
    static final double ELEV_PIVOT_Y = 32.8;

    // ---------------- 生成 ----------------
    /** Lay a battery for site s (true when at least one launcher was placed). Positions go to s.sidePos, units to s.mlrs. */
    static boolean spawn(ServerLevel l, CampaignSavedData d, CampaignSite s, CampaignNode host, int group) {
        s.mlrs.clear();
        s.sidePos.clear();
        if (host == null) return false;
        Random r = new Random(CampaignRuntime.mix(l.getSeed() ^ d.clock ^ (s.id * 31L + 7)));
        CampaignRegion region = s.zone >= 0 && s.zone < d.regions.size() ? d.regions.get(s.zone) : null;
        Vec3 at = null;
        for (int pass = 0; pass < 2 && at == null; pass++) {
            for (int t = 0; t < 240; t++) {
                double a = r.nextDouble() * Math.PI * 2, dist = CampaignSiege.SIDE_MIN + r.nextDouble() * (CampaignSiege.SIDE_MAX - CampaignSiege.SIDE_MIN);
                double x = Math.floor(s.pos.x + Math.cos(a) * dist), z = Math.floor(s.pos.z + Math.sin(a) * dist);
                if (pass == 0 && region != null && !region.contains(x, z)) continue; // second pass: anywhere round the site
                if (!CampaignTerrain.dry(l, x, z) || CampaignNuke.ruined(d, x, z)) continue;
                at = new Vec3(x, 0, z);
                break;
            }
        }
        if (at == null) return false;
        List<Vec3> parked = new java.util.ArrayList<>();
        long first = s.fast ? FIRST_FAST : FIRST, stagger = s.fast ? STAGGER_FAST : STAGGER;
        for (int k = 0; k < BATTERY; k++) {
            Vec3 v = CampaignVehicles.spot(l, r, at, k == 0 ? 0 : 8, SPREAD, parked, GAP);
            if (v == null) continue;
            CampaignUnit u = CampaignRuntime.newUnit(d, host, CampaignKind.SMERCH, v);
            u.task = "SIDE";
            u.group = group;
            u.reinforcement = true;
            u.ammo = ROUNDS;
            u.restartAfter = d.clock + first + k * stagger;
            u.lastKnown = s.pos;
            s.mlrs.add(u.id);
            s.sidePos.add(v);
        }
        d.setDirty();
        return !s.mlrs.isEmpty();
    }

    /** Launchers still standing. */
    static int alive(CampaignSavedData d, CampaignSite s) {
        int n = 0;
        for (UUID id : s.mlrs) {
            CampaignUnit u = d.units.get(id);
            if (u != null && u.alive()) n++;
        }
        return n;
    }

    // ---------------- 齐射 ----------------
    /** Every tick (CampaignRuntime.run): the batteries of the sites in their MLRS side mission fire their ripples. */
    static void tick(ServerLevel l, CampaignSavedData d) {
        for (CampaignSite s : d.sites) {
            if (s.state != CampaignSite.CONTESTED || s.phase != CampaignSite.SIDE || s.sideKind != CampaignSite.MLRS || s.mlrs.isEmpty()) continue;
            for (UUID id : s.mlrs) {
                CampaignUnit u = d.units.get(id);
                if (u == null || !u.alive() || d.clock < u.restartAfter) continue;
                round(l, d, s, u);
            }
        }
    }

    private static void round(ServerLevel l, CampaignSavedData d, CampaignSite s, CampaignUnit u) {
        if (u.ammo <= 0 || u.ammo > ROUNDS) u.ammo = ROUNDS;
        boolean start = u.ammo == ROUNDS;
        if (start && !anyoneNear(l, s, u)) { u.restartAfter = d.clock + 20; return; } // nobody to see it: hold fire, look again in a second
        if (start) aim(l, d, s, u);
        Vec3 aim = u.lastKnown;
        double yaw = Math.atan2(aim.x - u.pos.x - .5, aim.z - u.pos.z - .5);
        int tube = ROUNDS - u.ammo;
        Vec3 muzzle = muzzle(u, yaw, tube);
        BlockPos col = BlockPos.containing(muzzle);
        if (!l.isPositionEntityTicking(col)) {
            com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.request(l, u.id, new ChunkPos(col), com.yourname.radaraddon.munition.terrain.LeasePurpose.EVENT, 2);
            u.restartAfter = d.clock + 20;
            return;
        }
        Vec3 target = scatter(l, aim, s.pos);
        Vec3 v = velocity(muzzle, target);
        if (FarRocketOps.fireCampaign(l, muzzle, v, true)) {
            if (l.getBlockEntity(BlockPos.containing(u.pos)) instanceof CampaignVehicleBlockEntity be) be.fired(l);
        }
        u.lastSeen = d.clock;
        u.ammo--;
        if (u.ammo <= 0) {
            u.ammo = ROUNDS;
            u.restartAfter = d.clock + (s.fast ? BATTERY * STAGGER_FAST : RELOAD);
        } else u.restartAfter = d.clock + ROUND_GAP;
        d.setDirty();
    }

    /** The salvo's aim point: one of the players holding the node, else the node centre (on the ground). Warns the holders. */
    private static void aim(ServerLevel l, CampaignSavedData d, CampaignSite s, CampaignUnit u) {
        List<ServerPlayer> in = CampaignFront.holders(l, d, s);
        Vec3 p;
        if (!in.isEmpty()) {
            ServerPlayer who = in.get(l.random.nextInt(in.size()));
            p = CampaignIntel.playerPos(who);
            u.hostile = who.getUUID();
        } else {
            p = ground(l, s.pos.x, s.pos.z, s.pos.y);
            u.hostile = null;
        }
        u.lastKnown = p;
        for (ServerPlayer h : in) h.displayClientMessage(Component.literal("§c§l敌方火箭炮齐射来袭！§r§c 远离节点中心或隐蔽"), true);
    }

    /** The point one round falls on: uniform in the scatter disc round the aim point, on the ground there when it is loaded. */
    private static Vec3 scatter(ServerLevel l, Vec3 aim, Vec3 site) {
        double r = (aim.distanceToSqr(site) < 1 ? DISPERSION : DISPERSION_PLAYER) * Math.sqrt(l.random.nextDouble()), a = l.random.nextDouble() * Math.PI * 2;
        double x = aim.x + Math.cos(a) * r, z = aim.z + Math.sin(a) * r;
        return ground(l, x, z, aim.y);
    }

    private static Vec3 ground(ServerLevel l, double x, double z, double fallback) {
        BlockPos c = BlockPos.containing(x, 0, z);
        double y = CampaignChunks.loaded(l, c) ? l.getHeight(Heightmap.Types.MOTION_BLOCKING, c.getX(), c.getZ()) : fallback;
        return new Vec3(x, y, z);
    }

    private static boolean anyoneNear(ServerLevel l, CampaignSite s, CampaignUnit u) {
        for (ServerPlayer p : l.players()) {
            if (p.isSpectator()) continue;
            Vec3 q = CampaignIntel.playerPos(p);
            if (CampaignFront.flat(q, s.pos) <= NEAR || CampaignFront.flat(q, u.pos) <= NEAR) return true;
        }
        return false;
    }

    /**
     * Launch velocity for a fixed ELEVATION to reach target: v^2 = g R^2 / (2 cos^2 e (R tan e - h)); out of reach (or straight down the
     * hill) it leaves at full speed. The rocket adds gravity each tick before it moves (FarRocketOps.tickBallistic), which at whole ticks
     * is the smooth arc launched g/2 slower upward: so the smooth solution's vertical speed gets g/2 added back (else it falls short by
     * about g n / 2, ~6 blocks at 2 km).
     */
    static Vec3 velocity(Vec3 muzzle, Vec3 target) {
        double dx = target.x - muzzle.x, dz = target.z - muzzle.z, R = Math.sqrt(dx * dx + dz * dz), h = target.y - muzzle.y;
        if (R < 1) return new Vec3(0, MAX_SPEED, 0);
        double c = Math.cos(ELEVATION), denom = 2 * c * c * (R * Math.tan(ELEVATION) - h);
        double speed = denom > 1e-6 ? Math.sqrt(GRAVITY * R * R / denom) : MAX_SPEED;
        speed = Math.min(MAX_SPEED, speed);
        return new Vec3(dx / R * c * speed, Math.sin(ELEVATION) * speed + GRAVITY / 2, dz / R * c * speed);
    }

    /** Muzzle of tube k (0-11) on unit u's launcher turned to world yaw (radians, atan2(dx, dz)). */
    static Vec3 muzzle(CampaignUnit u, double yaw, int k) {
        Direction facing = CampaignVehicles.facing(u);
        double hull = Math.toRadians(Mth.wrapDegrees(-facing.toYRot()));
        Vec3 o = u.pos.add(.5, 0, .5), hf = new Vec3(Math.sin(hull), 0, Math.cos(hull));
        Vec3 pivot = o.add(hf.scale(-TURNTABLE_BACK)).add(0, TURNTABLE_UP, 0);
        Vec3 tf = new Vec3(Math.sin(yaw), 0, Math.cos(yaw)), side = new Vec3(tf.z, 0, -tf.x), up = new Vec3(0, 1, 0);
        Vec3 elev = pivot.add(tf.scale(-ELEV_BACK)).add(up.scale(ELEV_UP));
        double ce = Math.cos(ELEVATION), se = Math.sin(ELEVATION);
        Vec3 axis = tf.scale(ce).add(up.scale(se)), normal = up.scale(ce).subtract(tf.scale(se));
        double[] t = TUBES[Math.floorMod(k, TUBES.length)];
        return elev.add(axis.scale(TUBE)).add(normal.scale((t[1] - ELEV_PIVOT_Y) / 16.0)).add(side.scale(-t[0] / 16.0));
    }
}
