package com.yourname.radaraddon.ecs2;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * ECS-2 picture for the open console screen (only sent to its menu viewers). Every list has an explicit
 * bound; decode rejects oversized counts, unknown codes and non-finite numbers.
 */
public final class Ecs2FramePacket {
    public final BlockPos console;
    public final Ecs2Frame frame;

    public Ecs2FramePacket(BlockPos console, Ecs2Frame frame) {
        this.console = console;
        this.frame = frame == null ? Ecs2Frame.empty() : frame;
    }

    private static void f(FriendlyByteBuf b, double v) {
        b.writeFloat((float) v);
    }

    private static float rf(FriendlyByteBuf b) {
        float v = b.readFloat();
        if (!Float.isFinite(v)) throw new IllegalArgumentException("ECS-2 non-finite");
        return v;
    }

    private static int count(FriendlyByteBuf b, int max) {
        int n = b.readVarInt();
        if (n < 0 || n > max) throw new IllegalArgumentException("ECS-2 list count " + n);
        return n;
    }

    private static int code(int v, int max) {
        if (v < 0 || v > max) throw new IllegalArgumentException("ECS-2 code " + v);
        return v;
    }

    private static <T> List<T> cap(List<T> l, int max) {
        return l.size() > max ? l.subList(0, max) : l;
    }

    public static void encode(Ecs2FramePacket p, FriendlyByteBuf b) {
        Ecs2Frame fr = p.frame;
        b.writeBlockPos(p.console);
        b.writeByte(fr.doctrine().length);
        for (int v : fr.doctrine()) b.writeInt(v);
        b.writeByte(fr.mode());
        b.writeBoolean(fr.customSaved());
        List<EcsFrameTrack> tracks = cap(fr.tracks(), Ecs2Frame.MAX_TRACKS);
        b.writeVarInt(tracks.size());
        for (EcsFrameTrack t : tracks) {
            b.writeUUID(t.id());
            b.writeByte(t.cls());
            b.writeByte(Math.max(0, Math.min(255, t.value())));
            b.writeByte(t.reason());
            b.writeByte(t.intentMask() & 15);
            b.writeByte(t.liveMask() & 15);
            b.writeByte(Math.max(-1, Math.min(9, t.opportunities())));
            b.writeByte(Math.max(0, Math.min(127, t.fired())));
        }
        List<EcsFrameCard> cards = cap(fr.cards(), Ecs2Frame.MAX_CARDS);
        b.writeVarInt(cards.size());
        for (EcsFrameCard c : cards) {
            b.writeUUID(c.threat());
            b.writeByte(c.kind());
            b.writeByte(Math.max(-1, Math.min(127, c.shooterIndex())));
            b.writeByte(c.cls());
            b.writeVarInt(Math.max(0, c.ageTicks()));
            b.writeVarInt(Math.max(0, c.timeoutTicks()));
            b.writeBoolean(c.confirmed());
        }
        List<EcsShooterState> sh = cap(fr.shooters(), Ecs2Frame.MAX_SHOOTERS);
        b.writeVarInt(sh.size());
        for (EcsShooterState s : sh) {
            b.writeByte(s.index());
            b.writeByte(s.kind().code);
            b.writeLong(s.key());
            String label = s.label() == null ? "" : s.label();
            b.writeUtf(label.length() > 16 ? label.substring(0, 16) : label, 16);
            f(b, s.x()); f(b, s.y()); f(b, s.z());
            b.writeVarInt(Math.max(0, s.ready()));
            b.writeVarInt(Math.max(0, s.loaded()));
            b.writeVarInt(Math.max(0, s.cooldown()));
            b.writeVarInt(Math.max(0, s.inFlight()));
            b.writeByte(Math.max(0, Math.min(100, s.health())));
            b.writeBoolean(s.enabled());
            b.writeFloat(s.yawDeg());
            b.writeBoolean(s.firing());
            f(b, s.minRange()); f(b, s.maxRange());
            b.writeBoolean(s.target() != null);
            if (s.target() != null) b.writeUUID(s.target());
        }
        List<EcsFrameInterceptor> ic = cap(fr.interceptors(), Ecs2Frame.MAX_INTERCEPTORS);
        b.writeVarInt(ic.size());
        for (EcsFrameInterceptor i : ic) {
            b.writeUUID(i.threat());
            b.writeByte(i.kind());
            b.writeFloat(i.x()); b.writeFloat(i.y()); b.writeFloat(i.z()); b.writeFloat(i.vx()); b.writeFloat(i.vz());
            b.writeBoolean(i.pip());
            b.writeFloat(i.px()); b.writeFloat(i.pz());
        }
        List<EcsFlash> fl = cap(fr.flashes(), Ecs2Frame.MAX_FLASHES);
        b.writeVarInt(fl.size());
        for (EcsFlash x : fl) {
            b.writeByte(x.code().code);
            b.writeFloat(x.dx()); b.writeFloat(x.dy()); b.writeFloat(x.dz());
            b.writeLong(x.tick());
        }
        List<EcsLogEntry> lg = cap(fr.log(), Ecs2Frame.MAX_LOG);
        b.writeVarInt(lg.size());
        for (EcsLogEntry e : lg) {
            b.writeLong(e.tick());
            b.writeByte(e.code().code);
            b.writeByte(e.kind() + 1);
            b.writeByte(e.cls() + 1);
            b.writeUtf(e.target() == null ? "" : e.target(), 4);
            b.writeInt(e.arg());
        }
        for (int i = 0; i < Ecs2Frame.STATS; i++) b.writeLong(i < fr.stats().length ? fr.stats()[i] : 0);
        int[] tally = fr.tally();
        int tn = Math.min(Ecs2Frame.MAX_TALLY, tally.length);
        b.writeByte(tn);
        for (int i = 0; i < tn; i++) b.writeVarInt(Math.max(0, tally[i]));
        List<EcsAntennaOption> an = cap(fr.antennas(), Ecs2Frame.MAX_ANTENNAS);
        b.writeVarInt(an.size());
        for (EcsAntennaOption a : an) {
            b.writeLong(a.key());
            String cs = a.callsign() == null ? "" : a.callsign();
            b.writeUtf(cs.length() > 16 ? cs.substring(0, 16) : cs, 16);
            b.writeFloat(a.distM()); b.writeFloat(a.rangeM());
            b.writeByte(a.drive());
            b.writeByte((a.sameShip() ? 1 : 0) | (a.feed() ? 2 : 0) | (a.busy() ? 4 : 0) | (a.canBind() ? 8 : 0) | (a.bound() ? 16 : 0));
            b.writeInt(a.score());
            b.writeByte(a.reason());
        }
        b.writeLong(fr.logSeq());
        // v2 (ECS-UI): own hull footprint for the deployment plan.
        EcsHullPlan hp = fr.hull();
        boolean has = hp.present() && hp.cols() <= EcsHullPlan.MAX && hp.rows() <= EcsHullPlan.MAX;
        b.writeByte(has ? hp.cols() : 0);
        b.writeByte(has ? hp.rows() : 0);
        if (has) {
            b.writeFloat(hp.cell()); b.writeFloat(hp.ox()); b.writeFloat(hp.oy()); b.writeFloat(hp.oz());
            b.writeFloat(hp.exX()); b.writeFloat(hp.exZ()); b.writeFloat(hp.ezX()); b.writeFloat(hp.ezZ());
            b.writeBytes(hp.h());
        }
        b.writeByte(fr.vsFlags() & 3);
    }

    public static Ecs2FramePacket decode(FriendlyByteBuf b) {
        BlockPos pos = b.readBlockPos();
        int dl = b.readUnsignedByte();
        if (dl != EcsDoctrine.LENGTH) throw new IllegalArgumentException("ECS-2 doctrine length");
        int[] doctrine = new int[dl];
        for (int i = 0; i < dl; i++) doctrine[i] = b.readInt();
        int mode = code(b.readUnsignedByte(), 3);
        boolean custom = b.readBoolean();
        int n = count(b, Ecs2Frame.MAX_TRACKS);
        List<EcsFrameTrack> tracks = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            UUID id = b.readUUID();
            int cls = code(b.readUnsignedByte(), EcsThreatClass.COUNT - 1);
            int value = b.readUnsignedByte();
            int reason = code(b.readUnsignedByte(), EcsRejectReason.values().length - 1);
            int intent = code(b.readUnsignedByte(), 15), live = code(b.readUnsignedByte(), 15);
            int opp = b.readByte();
            if (opp < -1 || opp > 9) throw new IllegalArgumentException("ECS-2 opportunities");
            int fired = code(b.readUnsignedByte(), 127);
            tracks.add(new EcsFrameTrack(id, cls, value, reason, intent, live, opp, fired));
        }
        n = count(b, Ecs2Frame.MAX_CARDS);
        List<EcsFrameCard> cards = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            UUID id = b.readUUID();
            int kind = code(b.readUnsignedByte(), EcsShooterKind.values().length - 1);
            int idx = b.readByte();
            int cls = code(b.readUnsignedByte(), EcsThreatClass.COUNT - 1);
            int age = b.readVarInt(), timeout = b.readVarInt();
            if (age < 0 || timeout < 0) throw new IllegalArgumentException("ECS-2 card time");
            cards.add(new EcsFrameCard(id, kind, idx, cls, age, timeout, b.readBoolean()));
        }
        n = count(b, Ecs2Frame.MAX_SHOOTERS);
        List<EcsShooterState> sh = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            int index = b.readUnsignedByte();
            EcsShooterKind kind = EcsShooterKind.fromCode(code(b.readUnsignedByte(), EcsShooterKind.values().length - 1));
            long key = b.readLong();
            String label = b.readUtf(16);
            float x = rf(b), y = rf(b), z = rf(b);
            int ready = b.readVarInt(), loaded = b.readVarInt(), cd = b.readVarInt(), fl = b.readVarInt();
            if (ready < 0 || loaded < 0 || cd < 0 || fl < 0) throw new IllegalArgumentException("ECS-2 shooter counts");
            int health = code(b.readUnsignedByte(), 100);
            boolean enabled = b.readBoolean();
            float yaw = rf(b);
            boolean firing = b.readBoolean();
            float min = rf(b), max = rf(b);
            UUID target = b.readBoolean() ? b.readUUID() : null;
            sh.add(new EcsShooterState(index, kind, key, label, x, y, z, ready, loaded, cd, fl, health, enabled, yaw, firing, min, max, target));
        }
        n = count(b, Ecs2Frame.MAX_INTERCEPTORS);
        List<EcsFrameInterceptor> ic = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            UUID th = b.readUUID();
            int kind = code(b.readUnsignedByte(), EcsShooterKind.values().length - 1);
            float x = rf(b), y = rf(b), z = rf(b), vx = rf(b), vz = rf(b);
            boolean pip = b.readBoolean();
            ic.add(new EcsFrameInterceptor(th, kind, x, y, z, vx, vz, pip, rf(b), rf(b)));
        }
        n = count(b, Ecs2Frame.MAX_FLASHES);
        List<EcsFlash> fl = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            EcsLogCode c = EcsLogCode.fromCode(code(b.readUnsignedByte(), EcsLogCode.values().length - 1));
            fl.add(new EcsFlash(c, rf(b), rf(b), rf(b), b.readLong()));
        }
        n = count(b, Ecs2Frame.MAX_LOG);
        List<EcsLogEntry> lg = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            long tick = b.readLong();
            EcsLogCode c = EcsLogCode.fromCode(code(b.readUnsignedByte(), EcsLogCode.values().length - 1));
            int kind = code(b.readUnsignedByte(), EcsShooterKind.values().length) - 1;
            int cls = code(b.readUnsignedByte(), EcsThreatClass.COUNT) - 1;
            lg.add(new EcsLogEntry(tick, c, kind, cls, b.readUtf(4), b.readInt()));
        }
        long[] stats = new long[Ecs2Frame.STATS];
        for (int i = 0; i < stats.length; i++) stats[i] = b.readLong();
        int tn = b.readUnsignedByte();
        if (tn > Ecs2Frame.MAX_TALLY) throw new IllegalArgumentException("ECS-2 tally");
        int[] tally = new int[tn];
        for (int i = 0; i < tn; i++) {
            tally[i] = b.readVarInt();
            if (tally[i] < 0) throw new IllegalArgumentException("ECS-2 tally value");
        }
        n = count(b, Ecs2Frame.MAX_ANTENNAS);
        List<EcsAntennaOption> an = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            long key = b.readLong();
            String cs = b.readUtf(16);
            float dist = rf(b), range = rf(b);
            int drive = code(b.readUnsignedByte(), 2);
            int flags = code(b.readUnsignedByte(), 31);
            int score = b.readInt();
            int reason = code(b.readUnsignedByte(), EcsAntennaPick.REASONS.length - 1);
            an.add(new EcsAntennaOption(key, cs, dist, range, drive, (flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0,
                    (flags & 8) != 0, (flags & 16) != 0, score, reason));
        }
        long seq = b.readLong();
        int hc = code(b.readUnsignedByte(), EcsHullPlan.MAX), hr = code(b.readUnsignedByte(), EcsHullPlan.MAX);
        EcsHullPlan hull = EcsHullPlan.NONE;
        if (hc > 0 || hr > 0) {
            if (hc == 0 || hr == 0) throw new IllegalArgumentException("ECS-2 hull shape");
            float cell = rf(b), ox = rf(b), oy = rf(b), oz = rf(b), exX = rf(b), exZ = rf(b), ezX = rf(b), ezZ = rf(b);
            if (!(cell > 0f) || cell > 4096f) throw new IllegalArgumentException("ECS-2 hull cell");
            byte[] h = new byte[hc * hr];
            b.readBytes(h);
            hull = new EcsHullPlan(hc, hr, cell, ox, oy, oz, exX, exZ, ezX, ezZ, h);
        }
        int vsFlags = code(b.readUnsignedByte(), 3);
        return new Ecs2FramePacket(pos, new Ecs2Frame(doctrine, mode, custom, tracks, cards, sh, ic, fl, lg, stats, tally, an, seq, hull, vsFlags));
    }

    public static void handle(Ecs2FramePacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> com.yourname.radaraddon.network.SafeClientDispatch.run(
                Ecs2Network.CLIENT_HOOKS, "onFrame", Ecs2FramePacket.class, p));
        ctx.get().setPacketHandled(true);
    }
}
