package com.yourname.radaraddon.sensor;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.JammingRegistry;
import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.ew.EwBurnThrough;
import com.yourname.radaraddon.ew.EwJamSpot;
import com.yourname.radaraddon.ew.GroundEwIndex;
import com.yourname.radaraddon.radar.ScanContext;
import com.yourname.radaraddon.radar.SensorPlatform;
import com.yourname.radaraddon.radar.SensorScanOps;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;
import java.util.Random;

/** K3 jam consistency. Calls production classes. MC types here are test stubs. */
public final class RadarK3Jam {
    private static int fails;
    private static double bandY = 100;
    private static double bandR = 800;

    private RadarK3Jam() {}

    public static void main(String[] args) {
        if (!findBand()) {
            bad("no unsaturated in-beam SNR pair");
        } else {
            scenes();
        }
        covers5000();
        hdnSamples();
        domeTable();
        lockSamples();
        mergeCarries();
        searchPaths();
        wirePaths();
        emptySnow();
        if (fails == 0) {
            System.out.println("PASS k3 jam");
        } else {
            System.out.println("FAIL k3 jam " + fails);
        }
        System.exit(fails == 0 ? 0 : 1);
    }

    private static void bad(String msg) {
        fails++;
        System.out.println("FAIL " + msg);
    }

    private static boolean findBand() {
        for (double y : new double[] {70, 100, 140, 180}) {
            for (double r = 250; r <= 5000; r += 250) {
                bandY = y;
                bandR = r;
                SensorJamSource jam = beam(7L, -200, y, 0, 0, y, 0, 12, 480, 480, 2.4, false, 0, 0, 0);
                float clean = peak(0, y, 0, null, RadarQueryMode.RWS, false, 0, 1L, false);
                float jammed = peak(0, y, 0, new SensorJamSource[] {jam}, RadarQueryMode.RWS, false, 0, 1L, false);
                if (clean > 2f && clean < 50f && jammed > 0f && jammed < clean) {
                    System.out.println("snr band y=" + y + " r=" + r + " clean=" + clean + " jammed=" + jammed);
                    return true;
                }
            }
        }
        return false;
    }

    private static void scenes() {
        double y = bandY;
        SensorJamSource far = beam(7L, -1000, y, 0, 0, y, 0, 12, 480, 480, 2.4, false, 0, 0, 0);
        EwJamSpot farSpot = new EwJamSpot(7L, 0, y, 0, 480, 2.4f, 5000L, -1000, y, 0, 12, 480);
        boolean farCover = farSpot.covers(new Vec3(0, y, 0), 1L);
        scene("none", 0, y, 0, null, RadarQueryMode.RWS, false, 0, 1L, false, false, false,
                JamLockState.CLEAR, false, false);
        scene("A", 0, y, 0, new SensorJamSource[] {far}, RadarQueryMode.RWS, false, 0, 1L, false, false, false,
                JamLockState.CLEAR, false, false);
        if (farCover) bad("A covers should be false, was true");
        else System.out.println("A covers=false");

        SensorJamSource off = beam(7L, 0, y, 0, 480, y, 0, 12, 480, 480, 2.4, false, 0, 0, 0);
        EwJamSpot offSpot = new EwJamSpot(7L, 480, y, 0, 480, 2.4f, 5000L, 0, y, 0, 12, 480);
        boolean offCover = offSpot.covers(new Vec3(200, y, 200), 1L);
        scene("B", 200, y, 200, new SensorJamSource[] {off}, RadarQueryMode.RWS, false, 0, 1L, false, false, false,
                JamLockState.CLEAR, false, false);
        if (offCover) bad("B covers should be false");
        else System.out.println("B covers=false");

        SensorJamSource friendly = dome(9L, 0, y, 0, 5);
        scene("C-iff", 300, y, 0, new SensorJamSource[] {friendly}, RadarQueryMode.RWS, true, 5, 4L, false,
                false, false, JamLockState.CLEAR, false, false);
        SensorJamSource near = dome(9L, 0, y, 0, 7);
        scene("C-near", 60, y, 0, new SensorJamSource[] {near}, RadarQueryMode.RWS, true, 1, 4L, false,
                false, false, JamLockState.CLEAR, false, false);

        SensorJamSource shipDome = dome(9L, 0, y, 0, 7);
        scene("D", 300, y, 0, new SensorJamSource[] {shipDome}, RadarQueryMode.RWS, false, 1, 4L, false,
                false, false, JamLockState.CLEAR, false, false);
        ServerLevel sl = new ServerLevel();
        GroundEwIndex.clearDimension(sl.dimension());
        IffRegistry.code = 1;
        GroundEwIndex.upsert(sl, new BlockPos(1, 64, 1), new Vec3(0, y, 0), 7, 9L);
        boolean airLive = GroundEwIndex.isAirJammed(sl, new Vec3(300, y, 0), 4L);
        if (!airLive) bad("D aircraft index should be jammed");
        else System.out.println("D ship dome=false while aircraft index=true");
        GroundEwIndex.clearDimension(sl.dimension());

        SensorJamSource enemy = dome(9L, 0, y, 0, 7);
        scene("air300", 300, y, 0, new SensorJamSource[] {enemy}, RadarQueryMode.RWS, true, 1, 4L, false,
                true, false, JamLockState.DOME, true, true);

        Vec3 radar = new Vec3(0, y, 0);
        Vec3 target = new Vec3(200, y, 0);
        Vec3 closing = new Vec3(-10, 0, 0);
        boolean lock = EwBurnThrough.lockBurn(radar, target, closing);
        boolean lampDead = EwBurnThrough.epGst(200, 0, false) < 0.28f;
        if (!lock) bad("E lockBurn expected true");
        if (lampDead) bad("E display epGst(d,0,false)<0.28 expected false");
        System.out.println("E lockBurn=" + lock + " displayFormula=" + lampDead);
        scene("E", 0, y, 0, null, RadarQueryMode.RWS, false, 0, 1L, false, false, lock,
                JamLockState.CLEAR, false, false);

        SensorJamSource inBeam = beam(7L, -200, y, 0, 0, y, 0, 12, 480, 480, 2.4, false, 0, 0, 0);
        scene("F", 0, y, 0, new SensorJamSource[] {inBeam}, RadarQueryMode.RWS, false, 0, 1L, false,
                true, false, JamLockState.BEAM, true, true);
        scene("G", 0, y, 0, new SensorJamSource[] {inBeam}, RadarQueryMode.STT, false, 0, 1L, false,
                true, false, JamLockState.BEAM, true, true);

        SensorJamSource hdn = beam(11L, -200, y, 0, 0, y, 0, 12, 480, 480, 2.4, true, 20, 0, 0);
        scene("H", 0, y, 0, new SensorJamSource[] {hdn}, RadarQueryMode.RWS, false, 0, 1L, false,
                true, true, JamLockState.CLEAR, false, true);

        scene("blind", 0, y, 0, null, RadarQueryMode.RWS, false, 0, 1L, true, false, false,
                JamLockState.BLIND, true, true);
        scene("pitbullA", 0, y, 0, new SensorJamSource[] {far}, RadarQueryMode.PITBULL, false, 0, 1L, false,
                true, false, JamLockState.CLEAR, false, false);

        SensorJamSource shortRange = beam(7L, -20, y, 0, 480, y, 0, 12, 480, 50, 2.4, false, 0, 0, 0);
        EwJamSpot shortSpot = new EwJamSpot(7L, 480, y, 0, 50, 2.4f, 5000L, -20, y, 0, 12, 480);
        if (!shortSpot.covers(new Vec3(0, y, 0), 1L)) bad("past-range beam should still cover");
        scene("pastRange", 0, y, 0, new SensorJamSource[] {shortRange}, RadarQueryMode.RWS, false, 0, 1L, false,
                false, false, JamLockState.BEAM, true, true);
    }

    private static void scene(String name, double rx, double ry, double rz, SensorJamSource[] jams,
                              RadarQueryMode mode, boolean air, int iff, long own, boolean blind,
                              boolean expectDown, boolean targetBurn, JamLockState state,
                              boolean suppressed, boolean anyJam) {
        float clean = peak(rx, ry, rz, null, mode, air, iff, own, blind);
        float jammed = peak(rx, ry, rz, jams, mode, air, iff, own, blind);
        RadarQuery q = query(rx, ry, rz, mode, air, iff, own, blind);
        RadarJamVerdict v = RadarKernel.jamVerdict(jams, q);
        boolean down = clean > 0f && jammed >= 0f && jammed < clean;
        boolean same = clean == jammed && clean > 0f;
        if (expectDown && !down) bad(name + " expected SNR drop clean=" + clean + " jammed=" + jammed);
        if (!expectDown && !same) bad(name + " expected SNR unchanged clean=" + clean + " jammed=" + jammed);
        if (RadarJamRules.lockState(v) != state) bad(name + " state " + RadarJamRules.lockState(v) + " != " + state);
        if (RadarJamRules.suppressed(v) != suppressed) bad(name + " suppressed " + RadarJamRules.suppressed(v));
        if (RadarJamRules.anyJam(v) != anyJam) bad(name + " anyJam " + RadarJamRules.anyJam(v));
        boolean lamp = RadarJamRules.burnLamp(v, targetBurn);
        if (name.equals("E") && !lamp) bad("E burn lamp off");
        if (name.equals("F") || name.equals("G") || name.equals("blind")) {
            if (RadarJamRules.burnLamp(v, true)) bad(name + " burn lamp should stay off");
        }
        if (name.equals("H") && !v.hdn) bad("H hdn false");
        if (name.equals("H") && !lamp) bad("H burn lamp off");
        if (name.equals("air300") && !v.dome) bad("air300 dome false");
        if ((name.equals("A") || name.equals("B") || name.equals("D") || name.equals("C-iff") || name.equals("C-near"))
                && (v.inBeam || v.dome)) {
            bad(name + " unexpected inBeam/dome");
        }
        if (RadarJamRules.suppressed(v) && state == JamLockState.CLEAR) bad(name + " suppressed but CLEAR");
        System.out.println(name
                + " inBeam=" + v.inBeam
                + " hdn=" + v.hdn
                + " dome=" + v.dome
                + " blind=" + v.forcedBlind
                + " state=" + RadarJamRules.lockState(v)
                + " suppressed=" + RadarJamRules.suppressed(v)
                + " anyJam=" + RadarJamRules.anyJam(v)
                + " burn=" + lamp
                + " clean=" + clean
                + " jammed=" + jammed
                + (expectDown ? " ratio<1" : " ratio=1"));
    }

    private static void searchPaths() {
        ServerLevel sl = new ServerLevel();
        sl.time = 200;
        long dim = SensorPlatform.dimKey(sl);
        JammingRegistry.victims.clear();
        JammingRegistry.victims.add(new EwJamSpot(7L, 0, 70, 0, 480, 2.4f, 9000L, -200, 70, 0, 12, 480));
        VsShipCache.ship = Optional.of(new VsShipCache.CachedShip(
                7L, new Vec3(-200, 70, 0), Vec3.ZERO, 20, 8, 4, 200));
        SensorCore.publish(new SensorSnapshot(dim, 1, 1, 1, 200, 1, 63,
                new SensorBody[0], SensorHeightGrid.empty(63), new SensorJamSource[0]));
        RadarQuery q = new RadarQuery();
        q.dimKey = dim;
        q.ox = 0;
        q.oy = 70;
        q.oz = 0;
        q.ownId = 1;
        q.mode = RadarQueryMode.RWS;
        RadarJamVerdict fresh = SensorScanOps.jamVerdict(sl, q);
        if (fresh.inBeam) bad("same-tick empty snapshot still counted the live beam");
        else System.out.println("same-tick snapshot ignores live collect");

        SensorCore.publish(new SensorSnapshot(dim, 1, 1, 1, 10, 1, 63,
                new SensorBody[0], SensorHeightGrid.empty(63), new SensorJamSource[0]));
        RadarJamVerdict stale = SensorScanOps.jamVerdict(sl, q);
        if (!stale.inBeam || stale.jammerShipId != 7L) bad("stale snapshot did not collect the live beam");
        else System.out.println("stale snapshot uses collectJams inBeam=true jammer=" + stale.jammerShipId);

        ScanContext ctx = new ScanContext();
        ctx.origin = new Vec3(0, 70, 0);
        ctx.maxRange = 8000;
        ctx.halfAngleDeg = 180;
        ctx.halfElDeg = 80;
        ctx.elBelowDeg = 80;
        ctx.ownShipId = 1;
        ctx.seaLevel = 63;
        ctx.band = RadarBand.S;
        ctx.apertureEff = 9;
        SearchRadarBlockEntity be = new SearchRadarBlockEntity();
        if (!SensorScanOps.fillSearch(be, sl, new BlockPos(0, 70, 0), ctx)) bad("fillSearch returned false");
        RadarQuery again = SensorScanOps.queryFrom(ctx, sl, RadarQueryMode.RWS);
        RadarJamVerdict direct = SensorScanOps.jamVerdict(sl, again);
        if (!same(be.getLastJam(), direct)) {
            bad("fillSearch lastJam != jamVerdict inBeam " + be.getLastJam().inBeam + "/" + direct.inBeam);
        } else {
            System.out.println("fillSearch lastJam == jamVerdict inBeam=" + be.getLastJam().inBeam
                    + " suppressed=" + RadarJamRules.suppressed(be.getLastJam()));
        }
    }

    private static void wirePaths() {
        ServerLevel sl = new ServerLevel();
        ScanContext ctx = new ScanContext();
        ctx.origin = new Vec3(0, 70, 0);
        ctx.ownShipId = 4L;
        ctx.seaLevel = 63;
        ctx.band = RadarBand.S;
        com.yourname.radaraddon.ew.AiGroundEwIndex.jammed = true;
        RadarQuery track = SensorScanOps.trackingQuery(sl, ctx.origin, 2L, ctx);
        if (track.jamAirPlatform || !track.jamForcedBlind || track.mode != RadarQueryMode.STT) {
            bad("tracking query air=" + track.jamAirPlatform + " blind=" + track.jamForcedBlind
                    + " mode=" + track.mode);
        }
        RadarQuery air = SensorScanOps.queryFrom(ctx, sl, RadarQueryMode.RWS);
        SensorScanOps.fillJamFields(air, sl, ctx.ownShipId, ctx.origin, true, true);
        if (!air.jamAirPlatform || !air.jamForcedBlind) bad("airborne jam flags were not applied");
        com.yourname.radaraddon.ew.AiGroundEwIndex.jammed = false;
        RadarQuery search = SensorScanOps.queryFrom(ctx, sl, RadarQueryMode.RWS);
        if (search.jamAirPlatform || search.jamForcedBlind) bad("search query picked up air or blind");

        RadarSpan span = new RadarSpan(2L, 0, 1, 10, 20, 1, 1, 100, 70, 0,
                0, 0, 0, 1, 0, 0, 1, "ship", false, true, false);
        RadarJamVerdict beam = new RadarJamVerdict(true, false, false, false, 1f, 7L);
        var hidden = SensorScanOps.toAirborne(new RadarFrame(java.util.List.of(span), java.util.List.of(),
                SensorQuality.empty(), java.util.List.of(), beam), ctx.origin, beam);
        RadarJamVerdict hdn = new RadarJamVerdict(true, true, false, false, 1f, 7L);
        var shown = SensorScanOps.toAirborne(new RadarFrame(java.util.List.of(span), java.util.List.of(),
                SensorQuality.empty(), java.util.List.of(), hdn), ctx.origin, hdn);
        if (hidden.size() != 1 || !hidden.get(0).jammed() || shown.size() != 1 || shown.get(0).jammed()) {
            bad("toAirborne jammed flags diverged from suppressed");
        } else {
            System.out.println("tracking air=false blind=true; toAirborne follows suppressed");
        }
    }

    private static void emptySnow() {
        Vec3 radar = new Vec3(0, 70, 0);
        RadarJamVerdict beam = new RadarJamVerdict(true, false, false, false, 1f, 7L);
        java.util.ArrayList<com.yourname.radaraddon.block.entity.AirborneRadarTarget> empty =
                new java.util.ArrayList<>();
        SensorScanOps.ensureSuppressedContact(empty, radar, beam);
        com.yourname.radaraddon.block.entity.AirborneRadarTarget snow = empty.size() == 1 ? empty.get(0) : null;
        if (snow == null || !snow.jammed() || snow.shipId() != 0L || snow.distance() != 120000) {
            bad("suppressed empty scan has no jammed contact");
        }
        java.util.ArrayList<com.yourname.radaraddon.block.entity.AirborneRadarTarget> hdnList =
                new java.util.ArrayList<>();
        SensorScanOps.ensureSuppressedContact(hdnList, radar,
                new RadarJamVerdict(true, true, false, false, 1f, 7L));
        if (!hdnList.isEmpty()) bad("hdn empty scan added snow");
        java.util.ArrayList<com.yourname.radaraddon.block.entity.AirborneRadarTarget> have =
                new java.util.ArrayList<>();
        have.add(new com.yourname.radaraddon.block.entity.AirborneRadarTarget(2L, radar, Vec3.ZERO, 10, true, false));
        SensorScanOps.ensureSuppressedContact(have, radar, beam);
        if (have.size() != 1) bad("existing jammed contact was duplicated");
        if (fails == 0) System.out.println("suppressed empty scan keeps one jammed contact");
    }

    private static void covers5000() {
        Random rnd = new Random(20261016L);
        int miss = 0;
        for (int i = 0; i < 5000; i++) {
            boolean sphere = i < 2500;
            double ox = rnd.nextDouble() * 2000 - 1000;
            double oy = 40 + rnd.nextDouble() * 80;
            double oz = rnd.nextDouble() * 2000 - 1000;
            EwJamSpot spot;
            if (sphere) {
                double radius = 30 + rnd.nextDouble() * 600;
                spot = new EwJamSpot(3L, ox, oy, oz, radius, 2.4f, 9000L);
            } else {
                double ang = rnd.nextDouble() * Math.PI * 2;
                double length = 480;
                spot = new EwJamSpot(4L, ox + Math.cos(ang) * length, oy, oz + Math.sin(ang) * length,
                        480, 2.4f, 9000L, ox, oy, oz, 12, length);
            }
            double px;
            double py;
            double pz;
            if (i % 17 == 0) {
                px = spot.ox + rnd.nextDouble() * 3;
                py = spot.oy;
                pz = spot.oz + rnd.nextDouble() * 3;
            } else if (sphere) {
                px = ox + (rnd.nextDouble() * 2 - 1) * spot.radius * 1.3;
                py = oy + (rnd.nextDouble() * 2 - 1) * spot.radius * 1.3;
                pz = oz + (rnd.nextDouble() * 2 - 1) * spot.radius * 1.3;
            } else {
                double ang = Math.atan2(spot.z - spot.oz, spot.x - spot.ox);
                double t = rnd.nextDouble() * spot.length * 1.15;
                px = spot.ox + Math.cos(ang) * t + (rnd.nextDouble() - 0.5) * 180;
                py = spot.oy + (rnd.nextDouble() - 0.5) * 40;
                pz = spot.oz + Math.sin(ang) * t + (rnd.nextDouble() - 0.5) * 180;
            }
            boolean live = spot.covers(new Vec3(px, py, pz), 1L);
            SensorJamSource src = new SensorJamSource(SensorJamSource.KIND_VICTIM, spot.jammerShipId,
                    spot.x, spot.y, spot.z, spot.power, spot.radius,
                    spot.ox, spot.oy, spot.oz, spot.halfDeg, spot.length,
                    false, 0, 0, 0, 0, 0, 0, EwBurnThrough.FAST_CLOSING, 0, 0);
            RadarJamVerdict v = RadarKernel.jamVerdict(new SensorJamSource[] {src}, query(px, py, pz,
                    RadarQueryMode.RWS, false, 0, 1L, false));
            if (v.inBeam != live) miss++;
        }
        if (miss != 0) bad("covers mismatches " + miss);
        else System.out.println("covers 5000 match");
    }

    private static void hdnSamples() {
        Random rnd = new Random(7L);
        int n = 0;
        for (int i = 0; i < 200; i++) {
            double ox = rnd.nextDouble() * 400;
            double oy = 80;
            double oz = rnd.nextDouble() * 400;
            double rx = ox + 80 + rnd.nextDouble() * 200;
            double rz = oz;
            double jvx = rnd.nextDouble() * 30 - 5;
            SensorJamSource src = beam(8L, ox, oy, oz, rx, oy, rz, 12, 480, 480, 2.4, true, jvx, 0, 0);
            Vec3 from = new Vec3(ox, oy, oz);
            Vec3 radar = new Vec3(rx, oy, rz);
            boolean expect = EwBurnThrough.closing(from, radar, new Vec3(jvx, 0, 0), Vec3.ZERO) > EwBurnThrough.FAST_CLOSING;
            RadarJamVerdict v = RadarKernel.jamVerdict(new SensorJamSource[] {src}, query(rx, oy, rz,
                    RadarQueryMode.RWS, false, 0, 1L, false));
            if (!v.inBeam) bad("hdn sample not in beam");
            if (v.hdn != expect) bad("hdn " + v.hdn + " != closing " + expect);
            if (v.jammerShipId != 8L) bad("jammerShipId " + v.jammerShipId);
            n++;
        }
        SensorJamSource slow = beam(1L, 0, 80, 0, 200, 80, 0, 12, 480, 480, 5, true, 1, 0, 0);
        SensorJamSource fastWeak = beam(2L, 0, 80, 0, 200, 80, 0, 12, 480, 480, 1, true, 30, 0, 0);
        RadarJamVerdict weak = RadarKernel.jamVerdict(new SensorJamSource[] {fastWeak, slow},
                query(200, 80, 0, RadarQueryMode.RWS, false, 0, 9L, false));
        if (weak.hdn || weak.jammerShipId != 1L) bad("stronger slow source should win hdn");
        SensorJamSource fastStrong = beam(3L, 0, 80, 0, 200, 80, 0, 12, 480, 480, 5, true, 30, 0, 0);
        RadarJamVerdict strong = RadarKernel.jamVerdict(new SensorJamSource[] {fastWeak, fastStrong},
                query(200, 80, 0, RadarQueryMode.RWS, false, 0, 9L, false));
        if (!strong.hdn || strong.jammerShipId != 3L) bad("stronger fast source should be hdn");
        SensorJamSource unknown = beam(4L, 0, 80, 0, 200, 80, 0, 12, 480, 480, 5, false, 30, 0, 0);
        RadarJamVerdict hidden = RadarKernel.jamVerdict(new SensorJamSource[] {unknown},
                query(200, 80, 0, RadarQueryMode.RWS, false, 0, 9L, false));
        if (hidden.hdn) bad("unknown jammer cannot be hdn");
        System.out.println("hdn " + n + " match strongest-power");
    }

    private static void domeTable() {
        double[] dist = {60, 79, 80, 81, 300, 479, 480, 481};
        int[][] iff = {{5, 5}, {5, 9}, {0, 5}};
        long[][] ships = {{9L, 9L}, {9L, 4L}};
        ServerLevel sl = new ServerLevel();
        int n = 0;
        for (double d : dist) {
            for (int[] pair : iff) {
                for (long[] ship : ships) {
                    GroundEwIndex.clearDimension(sl.dimension());
                    IffRegistry.code = pair[1];
                    GroundEwIndex.upsert(sl, new BlockPos(2, 70, 2), new Vec3(0, 64, 0), pair[0], ship[0]);
                    boolean live = GroundEwIndex.isAirJammed(sl, new Vec3(d, 64, 0), ship[1]);
                    RadarQuery q = query(d, 64, 0, RadarQueryMode.RWS, true, pair[1], ship[1], false);
                    RadarJamVerdict v = RadarKernel.jamVerdict(new SensorJamSource[] {dome(ship[0], 0, 64, 0, pair[0])}, q);
                    if (v.dome != live) {
                        bad("dome d=" + d + " iff=" + pair[0] + "/" + pair[1]
                                + " ship=" + ship[0] + "/" + ship[1] + " index=" + live + " kernel=" + v.dome);
                    }
                    n++;
                }
            }
        }
        GroundEwIndex.clearDimension(sl.dimension());
        IffRegistry.code = 3;
        GroundEwIndex.upsert(sl, new BlockPos(3, 70, 3), new Vec3(0, 64, 0), 0, 0L);
        boolean zeroOwn = GroundEwIndex.isAirJammed(sl, new Vec3(300, 64, 0), 0L);
        RadarQuery q0 = query(300, 64, 0, RadarQueryMode.RWS, true, 3, 0L, false);
        boolean kernelZero = RadarKernel.jamVerdict(new SensorJamSource[] {dome(0L, 0, 64, 0, 0)}, q0).dome;
        if (!zeroOwn || kernelZero != zeroOwn) bad("ownId 0 does not exempt dome");
        GroundEwIndex.clearDimension(sl.dimension());
        if (fails == 0) System.out.println("dome table " + n + " match GroundEwIndex");
    }

    private static void lockSamples() {
        Random rnd = new Random(11L);
        int n = 0;
        for (int i = 0; i < 300; i++) {
            Vec3 radar = new Vec3(rnd.nextDouble() * 400, 40 + rnd.nextDouble() * 80, rnd.nextDouble() * 400);
            Vec3 target = new Vec3(radar.x + rnd.nextDouble() * 500, radar.y + rnd.nextDouble() * 40 - 20,
                    radar.z + rnd.nextDouble() * 200 - 100);
            Vec3 vel = i % 5 == 0 ? null : new Vec3(rnd.nextDouble() * 40 - 20, rnd.nextDouble() * 20 - 10, rnd.nextDouble() * 10);
            boolean lock = EwBurnThrough.lockBurn(radar, target, vel);
            double distance = radar.distanceTo(target);
            boolean expr = EwBurnThrough.epGst(distance,
                    EwBurnThrough.closing(radar, target, Vec3.ZERO, vel),
                    EwBurnThrough.man39(vel)) < 0.28f;
            if (lock != expr) bad("lockBurn diverged at " + i);
            n++;
        }
        Vec3 radar = new Vec3(0, 80, 0);
        Vec3 dive = new Vec3(0, -10, 0);
        if (!EwBurnThrough.man39(dive)) bad("dive should be man39");
        if (EwBurnThrough.lockBurn(radar, new Vec3(200, 80, 0), dive)) bad("man39 at 200 should not burn");
        System.out.println("lockBurn " + n + " match epGst expression");
    }

    private static void mergeCarries() {
        RadarQuery q = query(0, bandY, 0, RadarQueryMode.RWS, false, 0, 1L, false);
        q.jamAirPlatform = true;
        q.jamOwnIff = 4;
        q.jamForcedBlind = true;
        RadarQuery copy = q.copy();
        if (!copy.jamAirPlatform || copy.jamOwnIff != 4 || !copy.jamForcedBlind) bad("query copy dropped jam fields");
        SensorJamSource jam = beam(7L, -200, bandY, 0, 0, bandY, 0, 12, 480, 480, 2.4, true, 20, 0, 0);
        SensorSnapshot snap = snap(q, new SensorJamSource[] {jam});
        RadarFrame frame = RadarKernel.query(snap, q);
        if (frame.jam == null) bad("frame.jam null");
        if (!same(frame.jam, RadarKernel.jamVerdict(snap.jams, q))) bad("frame.jam != jamVerdict");
        SensorDisplayField field = new SensorDisplayField();
        RadarFrame merged = field.merge(frame, 10L);
        if (!same(merged.jam, frame.jam)) bad("merge dropped jam");
        System.out.println("merge keeps jam");
    }

    private static boolean same(RadarJamVerdict a, RadarJamVerdict b) {
        return a.inBeam == b.inBeam && a.hdn == b.hdn && a.dome == b.dome && a.forcedBlind == b.forcedBlind
                && a.jammerShipId == b.jammerShipId
                && Float.floatToIntBits(a.strength) == Float.floatToIntBits(b.strength);
    }

    private static float peak(double rx, double ry, double rz, SensorJamSource[] jams, RadarQueryMode mode,
                              boolean air, int iff, long own, boolean blind) {
        RadarQuery q = query(rx, ry, rz, mode, air, iff, own, blind);
        SensorSnapshot snap = snap(q, jams);
        RadarFrame frame = RadarKernel.query(snap, q);
        if (frame.jam == null || !same(frame.jam, RadarKernel.jamVerdict(snap.jams, q))) {
            bad("query jam != jamVerdict");
        }
        RadarSpan span = frame.spanOf(2L);
        return span == null ? -1f : span.peakPower;
    }

    private static SensorSnapshot snap(RadarQuery q, SensorJamSource[] jams) {
        SensorBody body = new SensorBody(2L, q.ox + bandR, q.oy, q.oz, 0, 0, 0, 20, 16, 40, 0,
                SensorAabbFaces.box(20, 16, 40), false, false, false, "ship");
        return new SensorSnapshot(0, 1, 1, 1, 0, 1, 63, new SensorBody[] {body},
                SensorHeightGrid.empty(63), jams == null ? new SensorJamSource[0] : jams);
    }

    private static RadarQuery query(double x, double y, double z, RadarQueryMode mode,
                                    boolean air, int iff, long own, boolean blind) {
        RadarQuery q = new RadarQuery();
        q.ox = x;
        q.oy = y;
        q.oz = z;
        q.headingDeg = 0;
        q.halfAzDeg = 180;
        q.halfElDeg = 80;
        q.elBelowDeg = 80;
        q.maxRange = 8000;
        q.minRange = 16;
        q.peakPower = 1;
        q.gain = 28;
        q.lambda = 0.10;
        q.rayBudget = 8;
        q.ownId = own;
        q.seaLevel = 63;
        q.detectSnr = 0.2;
        q.cfarK = 0;
        q.mode = mode;
        q.focusId = (mode == RadarQueryMode.STT || mode == RadarQueryMode.PITBULL) ? 2L : 0L;
        q.jamAirPlatform = air;
        q.jamOwnIff = iff;
        q.jamForcedBlind = blind;
        return q;
    }

    private static SensorJamSource beam(long ship, double ox, double oy, double oz,
                                        double ax, double ay, double az,
                                        double half, double length, double radius, double power,
                                        boolean known, double jvx, double jvy, double jvz) {
        return new SensorJamSource(SensorJamSource.KIND_VICTIM, ship, ax, ay, az, power, radius,
                ox, oy, oz, half, length, known, ox, oy, oz, jvx, jvy, jvz,
                EwBurnThrough.FAST_CLOSING, 0, 0);
    }

    private static SensorJamSource dome(long ship, double x, double y, double z, int iff) {
        return new SensorJamSource(SensorJamSource.KIND_DOME, ship, x, y, z, 3.2, GroundEwIndex.DOME_M,
                0, 0, 0, 0, 1, false, 0, 0, 0, 0, 0, 0, 0, iff, GroundEwIndex.BURN_THROUGH_M);
    }
}
