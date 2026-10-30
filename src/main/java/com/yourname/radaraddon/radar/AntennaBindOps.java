package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.block.entity.AesaArrayBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.console.ConsoleCoreBlockEntity;
import com.yourname.radaraddon.network.AntennaDirectoryPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import com.yourname.radaraddon.network.AntennaDirectoryRow;

/**
 * 分体天线绑定：IFF / SHARE / EXCL / 目录包。
 */
public final class AntennaBindOps {

    public enum Mode { UNBIND, SHARE, EXCL }

    /** 只追加：天线 BE 以 name() 存 ExclKind。CONSOLE = DIY 雷达操作台核心（TK-007 1.3）。 */
    public enum Kind { SEARCH, FCR, AIRBORNE, ECS, CONSOLE }

    public enum Result {
        NONE((byte) 0, ""),
        OK((byte) 1, "OK"),
        DENY_IFF((byte) 2, "DENY IFF"),
        DENY_RANGE((byte) 3, "DENY RANGE"),
        BUSY((byte) 4, "BUSY"),
        LOST((byte) 5, "LOST"),
        NOT_FOUND((byte) 6, "NOT FOUND"),
        TAKEN((byte) 7, "TAKEN");

        public final byte id;
        public final String label;

        Result(byte id, String label) {
            this.id = id;
            this.label = label;
        }

        public static Result from(byte id) {
            for (Result r : values()) {
                if (r.id == id) return r;
            }
            return NONE;
        }
    }

    private AntennaBindOps() {}

    /**
     * PL-008 FC-4：操作台火控席已核过"坐在席位上且本台绑的就是这台火控"，借它的天线部件操作火控天线页时，
     * {@link #operatesConsole} 对这台火控放行（地面火控原规则只认开着界面）。只在本线程这一次调用里有效。
     */
    private static final ThreadLocal<BlockPos> CONSOLE_GRANT = new ThreadLocal<>();

    public static <T> T withConsoleGrant(BlockPos console, java.util.function.Supplier<T> op) {
        BlockPos was = CONSOLE_GRANT.get();
        CONSOLE_GRANT.set(console);
        try {
            return op.get();
        } finally {
            if (was == null) CONSOLE_GRANT.remove();
            else CONSOLE_GRANT.set(was);
        }
    }

    public static boolean iffAllows(ServerLevel sl, BlockPos console, BlockPos dish,
                                    @Nullable ServerPlayer player) {
        boolean remote = sl != null && console != null && dish != null
                && !AntennaIndex.inWorldRange(sl, console, dish);
        return iffAllows(sl, console, dish, player, remote);
    }

    /**
     * 同舰：放行。双方地面且近距（≤96m）：放行。
     * 跨船 / 地面↔船 / 远程地面：双方 IFF 非 0 且相同，或 OP。
     * 旧规则「近距任一方 IFF=0 即可」能把别人船上的碟拉过来用。
     */
    public static boolean iffAllows(ServerLevel sl, BlockPos console, BlockPos dish,
                                    @Nullable ServerPlayer player, boolean remote) {
        if (player != null && player.hasPermissions(2)) return true;
        if (sl == null || console == null || dish == null) return false;
        long a = ScanContext.ownShipId(sl, console);
        long b = ScanContext.ownShipId(sl, dish);
        if (a == b && a != 0L) return true;
        if (a == 0L && b == 0L && !remote) return true;
        int ia = iffOf(sl, console, a);
        int ib = iffOf(sl, dish, b);
        return ia != 0 && ib != 0 && ia == ib;
    }

    /**
     * 发包人须真的在操作这台控制台：开着它的界面（船坞/世界坐标都认），
     * 或人在控制台所在那条船上。岸基控制台只认界面。
     * 操作台核心另认 96 格内（TK-007 1.3；席位由 D5 加在 {@code ConsoleCoreBlockEntity.mayOperateAntenna}）。
     */
    public static boolean operatesConsole(@Nullable ServerPlayer player, @Nullable BlockEntity console,
                                          @Nullable BlockPos asked) {
        if (player == null || console == null || !(console.getLevel() instanceof ServerLevel sl)) return false;
        if (console instanceof ConsoleCoreBlockEntity core && ConsoleCoreBlockEntity.mayOperateAntenna(player, core)) {
            return true;
        }
        BlockPos cp = console.getBlockPos();
        if (cp.equals(CONSOLE_GRANT.get())) return true;
        BlockPos mp = menuPos(player);
        if (mp != null) {
            if (mp.equals(cp) || mp.equals(asked)) return true;
            Object ship = VS2ReflectionHelper.getShipManagingPos(sl, cp);
            if (ship != null && cp.equals(VS2ReflectionHelper.worldToShipyard(ship, mp))) return true;
        }
        long sid = ScanContext.ownShipId(sl, cp);
        if (sid == 0L) return false;
        Object at = com.yourname.radaraddon.world.ExistingBlockEntities.playerShip(player);
        return at != null && VS2ReflectionHelper.getShipId(at) == sid;
    }

    @Nullable
    private static BlockPos menuPos(ServerPlayer player) {
        var m = player.containerMenu;
        if (m instanceof com.yourname.radaraddon.menu.SearchRadarMenu x) return x.getBlockPos();
        if (m instanceof com.yourname.radaraddon.menu.TrackingRadarMenu x) return x.getBlockPos();
        if (m instanceof com.yourname.radaraddon.menu.AirborneRadarMenu x) return x.getBlockPos();
        if (m instanceof com.yourname.radaraddon.menu.MissileWarningMenu x) return x.getBlockPos();
        if (m instanceof com.yourname.radaraddon.console.ConsoleCoreMenu x) return x.getBlockPos();
        return null;
    }

    /** EXCL 只给本舰碟，或独占位空着（失效的已在 dropStaleClaims 清掉）的地面碟。 */
    private static boolean exclAllowed(ServerLevel sl, BlockPos console, BlockPos dish, RadarAntennaBlockEntity ant) {
        long a = ScanContext.ownShipId(sl, console);
        long b = ScanContext.ownShipId(sl, dish);
        if (b != 0L) return a == b;
        ant.dropStaleClaims();
        return !ant.isExclusive() || ant.isOwner(console);
    }

    public static int iffOf(ServerLevel sl, BlockPos pos, long shipId) {
        if (shipId != 0L) {
            int r = IffRegistry.get(sl, shipId);
            if (r != 0) return r;
        }
        if (sl == null || pos == null) return 0;
        BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.get(sl, pos);
        if (be instanceof SearchRadarBlockEntity s) return s.getIffCode();
        if (be instanceof TrackingRadarBlockEntity t) return t.getIffCode();
        if (be instanceof AirborneRadarBlockEntity ab) return ab.getIffCode();
        // 地面碟本身没有 IFF：认它已登记控制台的 IFF
        if (shipId == 0L && be instanceof RadarAntennaBlockEntity ant) {
            for (BlockPos c : ant.linkConsoles()) {
                int r = iffOf(sl, c, 0L);
                if (r != 0) return r;
            }
        }
        return 0;
    }

    public static String sanitizeCallsign(String raw) {
        if (raw == null) return "";
        String s = raw.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9\\-]", "");
        if (s.length() > 8) s = s.substring(0, 8);
        if (s.length() < 2) return "";
        return s;
    }

    public static String defaultCallsign(BlockPos pos) {
        int h = pos.getX() * 734287 + pos.getY() * 9973 + pos.getZ() * 131;
        return "D" + String.format("%04X", Math.abs(h) & 0xFFFF);
    }

    public static String allocateCallsign(Level level, BlockPos pos) {
        String base = defaultCallsign(pos);
        if (!AntennaIndex.callsignTaken(level, base, pos)) return base;
        int start = 0;
        try {
            start = Integer.parseInt(base.substring(1), 16);
        } catch (NumberFormatException ignored) {
        }
        for (int i = 1; i < 65536; i++) {
            String cs = "D" + String.format("%04X", (start + i) & 0xFFFF);
            if (!AntennaIndex.callsignTaken(level, cs, pos)) return cs;
        }
        return base;
    }

    public static String shipLabel(Level level, BlockPos dish) {
        if (level == null || dish == null) return "GROUND";
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, dish);
        if (ship == null) return "GROUND";
        String slug = VS2ReflectionHelper.getShipSlug(ship);
        if (slug == null || slug.isBlank()) return "SHIP";
        return slug.length() > 10 ? slug.substring(0, 10) : slug;
    }

    @Nullable
    public static Kind kindOf(BlockEntity be) {
        if (be instanceof com.yourname.radaraddon.block.entity.MissileWarningBlockEntity) return Kind.ECS;
        if (be instanceof TrackingRadarBlockEntity) return Kind.FCR;
        if (be instanceof AirborneRadarBlockEntity) return Kind.AIRBORNE;
        if (be instanceof SearchRadarBlockEntity) return Kind.SEARCH;
        if (be instanceof ConsoleCoreBlockEntity) return Kind.CONSOLE;
        return null;
    }

    public static Result apply(ServerPlayer player, BlockPos console, @Nullable BlockPos dish, Mode mode) {
        if (player == null || console == null || mode == null) return Result.NOT_FOUND;
        BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.sensorFor(player, console);
        if (be == null || !(be.getLevel() instanceof ServerLevel sl)) return Result.NOT_FOUND;
        Kind kind = kindOf(be);
        if (kind == null) return Result.NOT_FOUND;
        if (!operatesConsole(player, be, console)) return Result.DENY_IFF;

        BlockPos current = boundOf(be);
        if (mode == Mode.UNBIND) {
            BlockPos target = current;
            if (target != null) {
                AntennaIndex.releaseConsole(sl, target, console);
            }
            setBind(be, null, false);
            pushConsole(sl, be);
            syncDirectory(sl, console, kind, Result.OK);
            return Result.OK;
        }
        if (dish == null) {
            syncDirectory(sl, console, kind, Result.NOT_FOUND);
            return Result.NOT_FOUND;
        }
        if (!AntennaIndex.inWorldRange(sl, console, dish)) {
            syncDirectory(sl, console, kind, Result.DENY_RANGE);
            return Result.DENY_RANGE;
        }
        if (!iffAllows(sl, console, dish, player, false)) {
            syncDirectory(sl, console, kind, Result.DENY_IFF);
            return Result.DENY_IFF;
        }
        return bindDish(sl, player, be, kind, current, dish, mode, false);
    }

    public static Result applyByCallsign(ServerPlayer player, BlockPos console, String code, Mode mode) {
        if (player == null || console == null || mode == null || mode == Mode.UNBIND) return Result.NOT_FOUND;
        BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.sensorFor(player, console);
        if (be == null || !(be.getLevel() instanceof ServerLevel sl)) return Result.NOT_FOUND;
        Kind kind = kindOf(be);
        if (kind == null) return Result.NOT_FOUND;
        if (!operatesConsole(player, be, console)) return Result.DENY_IFF;
        BlockPos dish = AntennaIndex.findPosByCallsign(sl, code);
        if (dish == null) {
            syncDirectory(sl, console, kind, Result.NOT_FOUND);
            return Result.NOT_FOUND;
        }
        if (!AntennaIndex.inBindRange(sl, console, dish)) {
            syncDirectory(sl, console, kind, Result.DENY_RANGE);
            return Result.DENY_RANGE;
        }
        boolean remote = !AntennaIndex.inWorldRange(sl, console, dish);
        if (!iffAllows(sl, console, dish, player, remote)) {
            syncDirectory(sl, console, kind, Result.DENY_IFF);
            return Result.DENY_IFF;
        }
        return bindDish(sl, player, be, kind, boundOf(be), dish, mode, remote);
    }

    private static Result bindDish(ServerLevel sl, ServerPlayer player, BlockEntity be, Kind kind,
                                   @Nullable BlockPos current, BlockPos dish, Mode mode, boolean remote) {
        AesaArrayBlockEntity aesa = AntennaIndex.getAesaIfPresent(sl, dish);
        if (aesa != null) {
            if (kind != Kind.AIRBORNE) {
                syncDirectory(sl, be.getBlockPos(), kind, Result.LOST);
                return Result.LOST;
            }
            BlockPos console = be.getBlockPos();
            if (current != null && !current.equals(dish)) AntennaIndex.releaseConsole(sl, current, console);
            // 登记在阵面上：他舰/地面阵面只认登记过的控制台（复制/放出的飞机带着旧绝对坐标）。
            aesa.addConsoleUser(console);
            setBind(be, dish.immutable(), mode == Mode.EXCL);
            pushConsole(sl, be);
            syncDirectory(sl, console, kind, Result.OK);
            return Result.OK;
        }
        RadarAntennaBlockEntity ant = AntennaIndex.getIfPresent(sl, dish);
        if (ant == null) {
            syncDirectory(sl, be.getBlockPos(), kind, Result.LOST);
            return Result.LOST;
        }
        BlockPos console = be.getBlockPos();
        if (mode == Mode.EXCL && !exclAllowed(sl, console, dish, ant)
                && !(player != null && player.hasPermissions(2))) {
            syncDirectory(sl, console, kind, Result.BUSY);
            return Result.BUSY;
        }
        boolean ok = mode == Mode.EXCL
                ? ant.tryExclusive(console, kind)
                : ant.tryShare(console);
        if (!ok) {
            syncDirectory(sl, console, kind, Result.BUSY);
            return Result.BUSY;
        }
        if (current != null && !current.equals(dish)) AntennaIndex.releaseConsole(sl, current, console);
        setBind(be, dish.immutable(), mode == Mode.EXCL);
        pushConsole(sl, be);
        syncDirectory(sl, console, kind, Result.OK);
        return Result.OK;
    }

    public static Result setCallsign(ServerPlayer player, BlockPos console, BlockPos dish, String raw) {
        if (player == null || console == null || dish == null) return Result.NOT_FOUND;
        if (!(player.level() instanceof ServerLevel sl)) return Result.NOT_FOUND;
        BlockEntity cbe = com.yourname.radaraddon.world.ExistingBlockEntities.get(sl, console);
        Kind kind = kindOf(cbe);
        if (kind == null) return Result.NOT_FOUND;
        if (!operatesConsole(player, cbe, console)) return Result.DENY_IFF;
        if (!AntennaIndex.inWorldRange(sl, console, dish)) {
            syncDirectory(sl, console, kind, Result.DENY_RANGE);
            return Result.DENY_RANGE;
        }
        if (!iffAllows(sl, console, dish, player, false)) {
            syncDirectory(sl, console, kind, Result.DENY_IFF);
            return Result.DENY_IFF;
        }
        RadarAntennaBlockEntity ant = AntennaIndex.getIfPresent(sl, dish);
        AesaArrayBlockEntity aesa = AntennaIndex.getAesaIfPresent(sl, dish);
        if (ant == null && aesa == null) {
            syncDirectory(sl, console, kind, Result.LOST);
            return Result.LOST;
        }
        String cs = sanitizeCallsign(raw);
        if (cs.isEmpty()) {
            syncDirectory(sl, console, kind, Result.NOT_FOUND);
            return Result.NOT_FOUND;
        }
        if (AntennaIndex.callsignTaken(sl, cs, dish)) {
            syncDirectory(sl, console, kind, Result.TAKEN);
            return Result.TAKEN;
        }
        if (aesa != null) aesa.setCallsign(cs);
        else ant.setDishCallsign(cs);
        syncDirectory(sl, console, kind, Result.OK);
        return Result.OK;
    }

    public static AntennaDirectoryPacket buildDirectory(ServerLevel sl, BlockPos console, Kind kind,
                                                        @Nullable BlockPos bound, boolean exclusive) {
        return buildDirectory(sl, console, kind, bound, exclusive, Result.NONE);
    }

    public static AntennaDirectoryPacket buildDirectory(ServerLevel sl, BlockPos console, Kind kind,
                                                        @Nullable BlockPos bound, boolean exclusive,
                                                        Result result) {
        List<AntennaDirectoryRow> rows = new ArrayList<>();
        boolean lost = false;
        if (bound != null) {
            AesaArrayBlockEntity aesaBound = AntennaIndex.getAesaIfPresent(sl, bound);
            if (aesaBound != null) {
                // 与实际选阵面同一判据（本机，或登记 + 距离 + IFF）
                lost = kind != Kind.AIRBORNE
                        || AntennaIndex.findAesaForConsole(sl, console) != aesaBound;
            } else {
                RadarAntennaBlockEntity ant = AntennaIndex.getIfPresent(sl, bound);
                lost = ant == null
                        || !AntennaIndex.inBindRange(sl, console, bound)
                        || !iffAllows(sl, console, bound, null)
                        || (ant.isExclusive() && !ant.isOwner(console));
            }
        }
        boolean sawBound = false;
        if (kind == Kind.AIRBORNE) {
            for (AntennaIndex.AesaNearby n : AntennaIndex.listNearbyAesa(sl, console)) {
                boolean mine = bound != null && bound.equals(n.pos());
                if (mine) sawBound = true;
                boolean canBind = iffAllows(sl, console, n.pos(), null, false);
                rows.add(new AntennaDirectoryRow(
                        n.pos(),
                        n.aesa().effectiveCallsign(),
                        (float) n.distM(),
                        shipLabel(sl, n.pos()),
                        (byte) 0,
                        "AESA",
                        mine,
                        mine && exclusive,
                        false,
                        mine && !exclusive,
                        canBind));
                if (rows.size() >= 16) break;
            }
        }
        for (AntennaIndex.Nearby n : AntennaIndex.listNearbyWorld(sl, console)) {
            if (rows.size() >= 16) break;
            RadarAntennaBlockEntity ant = n.ant();
            boolean mine = bound != null && bound.equals(n.pos());
            if (mine) sawBound = true;
            boolean otherExcl = ant.isExclusive() && !ant.isOwner(console);
            boolean canBind = iffAllows(sl, console, n.pos(), null, false) && !otherExcl;
            byte drive = switch (ant.driveMode()) {
                case SECTOR -> (byte) 1;
                case STARE -> (byte) 2;
                default -> (byte) 0;
            };
            rows.add(new AntennaDirectoryRow(
                    n.pos(),
                    ant.effectiveCallsign(),
                    (float) n.distM(),
                    shipLabel(sl, n.pos()),
                    drive,
                    ant.occupantLabel(sl),
                    mine,
                    mine && exclusive,
                    otherExcl,
                    ant.isShareUser(console) || (mine && !exclusive),
                    canBind));
        }
        if (bound != null && !sawBound) {
            AesaArrayBlockEntity aesa = AntennaIndex.getAesaIfPresent(sl, bound);
            if (aesa != null) {
                double dist = AntennaIndex.worldDist(sl, console, bound);
                boolean remoteOk = !lost && dist <= AntennaIndex.REMOTE_RANGE;
                rows.add(0, new AntennaDirectoryRow(
                        bound,
                        aesa.effectiveCallsign(),
                        remoteOk ? (float) dist : 9999f,
                        remoteOk ? shipLabel(sl, bound) : "REMOTE",
                        (byte) 0,
                        remoteOk ? "AESA" : "LOST",
                        true,
                        exclusive,
                        false,
                        remoteOk && !exclusive,
                        remoteOk));
                if (!remoteOk) lost = true;
            } else {
                RadarAntennaBlockEntity ant = AntennaIndex.getIfPresent(sl, bound);
                double dist = AntennaIndex.worldDist(sl, console, bound);
                boolean remoteOk = ant != null && !lost && dist <= AntennaIndex.REMOTE_RANGE;
                byte drive = 0;
                if (ant != null) {
                    drive = switch (ant.driveMode()) {
                        case SECTOR -> (byte) 1;
                        case STARE -> (byte) 2;
                        default -> (byte) 0;
                    };
                }
                rows.add(0, new AntennaDirectoryRow(
                        bound,
                        ant != null ? ant.effectiveCallsign() : "----",
                        remoteOk ? (float) dist : 9999f,
                        remoteOk ? shipLabel(sl, bound) : "REMOTE",
                        drive,
                        remoteOk ? ant.occupantLabel(sl) : "LOST",
                        true,
                        exclusive,
                        false,
                        remoteOk && !exclusive,
                        remoteOk));
                if (!remoteOk) lost = true;
            }
        }
        boolean remoteRf = bound != null && AntennaIndex.worldDist(sl, console, bound) > AntennaIndex.WORLD_RANGE;
        byte res = result == null ? Result.NONE.id : result.id;
        if (lost && res == Result.NONE.id) res = Result.LOST.id;
        BlockPos active = AntennaIndex.activeDishOf(sl, console);
        return new AntennaDirectoryPacket(console, bound, exclusive, lost, rows, res, remoteRf, active);
    }

    public static void syncDirectory(ServerLevel sl, BlockPos console, Kind kind) {
        syncDirectory(sl, console, kind, Result.NONE);
    }

    public static void syncDirectory(ServerLevel sl, BlockPos console, Kind kind, Result result) {
        if (sl == null || console == null) return;
        BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.get(sl, console);
        BlockPos bound = boundOf(be);
        boolean excl = exclusiveOf(be);
        AntennaDirectoryPacket pkt = buildDirectory(sl, console, kind, bound, excl, result);
        RadarAddonNetwork.sendToNearbyPlayers(sl, console, pkt);
    }

    /**
     * 周期刷新用：只发给开着这台控制台界面的人，不再全维度广播。
     * 没人看就不建表；内容哈希没变且不到心跳就不发。返回本次内容哈希（无人看返回 0）。
     */
    public static int syncDirectoryToViewers(ServerLevel sl, BlockPos console, Kind kind,
                                             int lastHash, boolean heartbeat) {
        if (sl == null || console == null) return 0;
        List<ServerPlayer> viewers = new ArrayList<>();
        for (ServerPlayer p : sl.players()) {
            if (console.equals(menuPos(p))) viewers.add(p);
        }
        if (viewers.isEmpty()) return 0;
        BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.get(sl, console);
        AntennaDirectoryPacket pkt = buildDirectory(sl, console, kind, boundOf(be), exclusiveOf(be), Result.NONE);
        int h = java.util.Objects.hash(pkt.bound, pkt.exclusive, pkt.lost, pkt.rows, pkt.bindResult, pkt.remoteRf,
                pkt.active);
        if (h == 0) h = 1;
        if (h == lastHash && !heartbeat) return h;
        for (ServerPlayer p : viewers) RadarAddonNetwork.sendToClient(p, pkt);
        return h;
    }

    @Nullable
    public static BlockPos boundOf(BlockEntity be) {
        if (be instanceof com.yourname.radaraddon.block.entity.MissileWarningBlockEntity e) return e.getBoundAntennaPos();
        if (be instanceof SearchRadarBlockEntity s) return s.getBoundAntennaPos();
        if (be instanceof TrackingRadarBlockEntity t) return t.getBoundAntennaPos();
        if (be instanceof AirborneRadarBlockEntity a) return a.getBoundAntennaPos();
        if (be instanceof ConsoleCoreBlockEntity c) return c.getBoundAntennaPos();
        return null;
    }

    private static boolean exclusiveOf(BlockEntity be) {
        if (be instanceof com.yourname.radaraddon.block.entity.MissileWarningBlockEntity e) return e.isAntennaExclusive();
        if (be instanceof SearchRadarBlockEntity s) return s.isAntennaExclusive();
        if (be instanceof TrackingRadarBlockEntity t) return t.isAntennaExclusive();
        if (be instanceof AirborneRadarBlockEntity a) return a.isAntennaExclusive();
        if (be instanceof ConsoleCoreBlockEntity c) return c.isAntennaExclusive();
        return false;
    }

    private static void setBind(BlockEntity be, @Nullable BlockPos dish, boolean exclusive) {
        if (be instanceof com.yourname.radaraddon.block.entity.MissileWarningBlockEntity e) e.setAntennaBind(dish, exclusive);
        else if (be instanceof SearchRadarBlockEntity s) s.setAntennaBind(dish, exclusive);
        else if (be instanceof TrackingRadarBlockEntity t) t.setAntennaBind(dish, exclusive);
        else if (be instanceof AirborneRadarBlockEntity a) a.setAntennaBind(dish, exclusive);
        else if (be instanceof ConsoleCoreBlockEntity c) c.setAntennaBind(dish, exclusive);
    }

    private static void pushConsole(ServerLevel sl, BlockEntity be) {
        if (be == null) return;
        be.setChanged();
        sl.sendBlockUpdated(be.getBlockPos(), be.getBlockState(), be.getBlockState(), 3);
    }
}
