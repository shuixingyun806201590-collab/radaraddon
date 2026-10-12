package com.yourname.radaraddon.network;

import com.yourname.radaraddon.radar.RadarSightBeam;
import com.yourname.radaraddon.radar.RadarSightClimate;
import com.yourname.radaraddon.radar.RadarSightClutterBin;
import com.yourname.radaraddon.radar.RadarSightCommands;
import com.yourname.radaraddon.radar.RadarSightEcho;
import com.yourname.radaraddon.radar.RadarSightContact;
import com.yourname.radaraddon.radar.RadarSightHit;
import com.yourname.radaraddon.radar.RadarSightStamp;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** OP world overlay of live radar sweep / LOS / atlas / EM climate. Protocol 333. */
public final class RadarSightFramePacket {
    public final boolean enabled;
    public final byte mode;
    public final List<RadarSightBeam> beams;
    public final List<RadarSightHit> hits;
    public final List<RadarSightContact> contacts;
    public final List<RadarSightStamp> stamps;
    public final List<RadarSightClimate> climates;
    public final List<RadarSightClutterBin> clutter;
    public final short layers;
    public final boolean xray;
    public final RadarSightEcho echo;

    public RadarSightFramePacket(boolean enabled, byte mode,
                                 List<RadarSightBeam> beams, List<RadarSightHit> hits,
                                 List<RadarSightContact> contacts, List<RadarSightStamp> stamps) {
        this(enabled, mode, beams, hits, contacts, stamps, List.of(), List.of(),
                RadarSightCommands.LAYER_ALL, false);
    }

    public RadarSightFramePacket(boolean enabled, byte mode,
                                 List<RadarSightBeam> beams, List<RadarSightHit> hits,
                                 List<RadarSightContact> contacts, List<RadarSightStamp> stamps,
                                 List<RadarSightClimate> climates, List<RadarSightClutterBin> clutter,
                                 short layers, boolean xray) {
        this(enabled, mode, beams, hits, contacts, stamps, climates, clutter, layers, xray, null);
    }

    public RadarSightFramePacket(boolean enabled, byte mode,
                                 List<RadarSightBeam> beams, List<RadarSightHit> hits,
                                 List<RadarSightContact> contacts, List<RadarSightStamp> stamps,
                                 List<RadarSightClimate> climates, List<RadarSightClutterBin> clutter,
                                 short layers, boolean xray, RadarSightEcho echo) {
        this.enabled = enabled;
        this.mode = mode;
        this.beams = beams != null ? beams : List.of();
        this.hits = hits != null ? hits : List.of();
        this.contacts = contacts != null ? contacts : List.of();
        this.stamps = stamps != null ? stamps : List.of();
        this.climates = climates != null ? climates : List.of();
        this.clutter = clutter != null ? clutter : List.of();
        this.layers = layers;
        this.xray = xray;
        this.echo = echo;
    }

    public static RadarSightFramePacket off() {
        return new RadarSightFramePacket(false, (byte) 0, List.of(), List.of(), List.of(), List.of());
    }

    public static void encode(RadarSightFramePacket p, FriendlyByteBuf buf) {
        buf.writeBoolean(p.enabled);
        buf.writeByte(p.mode);
        buf.writeByte(Math.min(255, p.beams.size()));
        int n = Math.min(255, p.beams.size());
        for (int i = 0; i < n; i++) {
            RadarSightBeam b = p.beams.get(i);
            buf.writeFloat(b.ox);
            buf.writeFloat(b.oy);
            buf.writeFloat(b.oz);
            buf.writeFloat(b.headingDeg);
            buf.writeFloat(b.prevHeadingDeg);
            buf.writeFloat(b.halfDeg);
            buf.writeFloat(b.range);
            buf.writeByte(b.kind);
            buf.writeBoolean(b.lookDown);
            buf.writeBoolean(b.dwell);
            buf.writeFloat(b.pitchDeg);
            buf.writeFloat(b.halfElDeg);
            buf.writeFloat(b.elBelowDeg);
            buf.writeByte(b.elPattern);
            buf.writeFloat(b.unambRange);
            buf.writeFloat(b.mpNullR);
            buf.writeShort(packGhz(b.freqGhz));
            buf.writeByte(clampi((int) Math.round(b.feedHpbw), 0, 90));
            buf.writeByte(clampi(b.apW, 0, 255));
            buf.writeByte(clampi(b.apH, 0, 255));
            buf.writeByte(clampi((int) Math.round(b.apertureEff * 10.0), 0, 255));
        }
        buf.writeByte(Math.min(255, p.hits.size()));
        int nh = Math.min(255, p.hits.size());
        for (int i = 0; i < nh; i++) {
            RadarSightHit h = p.hits.get(i);
            buf.writeFloat(h.ox);
            buf.writeFloat(h.oy);
            buf.writeFloat(h.oz);
            buf.writeFloat(h.hx);
            buf.writeFloat(h.hy);
            buf.writeFloat(h.hz);
            buf.writeByte(h.kind);
            buf.writeFloat(h.clarity);
        }
        buf.writeByte(Math.min(255, p.contacts.size()));
        int nc = Math.min(255, p.contacts.size());
        for (int i = 0; i < nc; i++) {
            RadarSightContact c = p.contacts.get(i);
            buf.writeFloat(c.ox);
            buf.writeFloat(c.oy);
            buf.writeFloat(c.oz);
            buf.writeFloat(c.tx);
            buf.writeFloat(c.ty);
            buf.writeFloat(c.tz);
            buf.writeByte(c.kind);
            buf.writeFloat(c.snr);
            buf.writeFloat(c.pd);
            buf.writeShort(Math.min(32767, c.coastAge));
            buf.writeShort(packVr(c.vrBpt));
            buf.writeByte(c.flags);
        }
        buf.writeShort(Math.min(512, p.stamps.size()));
        int ns = Math.min(512, p.stamps.size());
        for (int i = 0; i < ns; i++) {
            RadarSightStamp s = p.stamps.get(i);
            buf.writeFloat(s.x);
            buf.writeFloat(s.y);
            buf.writeFloat(s.z);
        }
        buf.writeByte(Math.min(255, p.climates.size()));
        int ncl = Math.min(255, p.climates.size());
        for (int i = 0; i < ncl; i++) {
            p.climates.get(i).encode(buf);
        }
        buf.writeByte(Math.min(4, p.clutter.size()));
        int ncb = Math.min(4, p.clutter.size());
        for (int i = 0; i < ncb; i++) {
            p.clutter.get(i).encode(buf);
        }
        buf.writeShort(p.layers);
        buf.writeBoolean(p.xray);
        buf.writeBoolean(p.echo != null);
        if (p.echo != null) {
            buf.writeFloat(p.echo.x);
            buf.writeFloat(p.echo.y);
            buf.writeFloat(p.echo.z);
            buf.writeFloat(p.echo.fx);
            buf.writeFloat(p.echo.fy);
            buf.writeFloat(p.echo.fz);
            buf.writeFloat(p.echo.ux);
            buf.writeFloat(p.echo.uy);
            buf.writeFloat(p.echo.uz);
            buf.writeByteArray(p.echo.gloss);
            float[] hullX = p.echo.hullX;
            float[] hullZ = p.echo.hullZ;
            for (int i = 0; i < RadarSightEcho.AZ; i++) {
                float x = hullX != null && i < hullX.length ? hullX[i] : 0f;
                float z = hullZ != null && i < hullZ.length ? hullZ[i] : 0f;
                buf.writeFloat(Float.isFinite(x) ? x : 0f);
                buf.writeFloat(Float.isFinite(z) ? z : 0f);
            }
            int slots = RadarSightEcho.AZ * RadarSightEcho.BANDS;
            int[] range = p.echo.rangeM;
            for (int i = 0; i < slots; i++) {
                int m = range != null && i < range.length ? range[i] : 0;
                if (m < 0) m = 0;
                if (m > 65535) m = 65535;
                buf.writeShort(m);
            }
        }
    }

    public static RadarSightFramePacket decode(FriendlyByteBuf buf) {
        boolean on = buf.readBoolean();
        byte mode = buf.readByte();
        int nb = buf.readUnsignedByte();
        List<RadarSightBeam> beams = new ArrayList<>(nb);
        for (int i = 0; i < nb; i++) {
            beams.add(new RadarSightBeam(
                    buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readByte(), buf.readBoolean(), buf.readBoolean(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readByte(),
                    buf.readFloat(), buf.readFloat(),
                    buf.readShort() / 100f,
                    buf.readUnsignedByte(),
                    buf.readUnsignedByte(),
                    buf.readUnsignedByte(),
                    buf.readUnsignedByte() / 10f));
        }
        int nh = buf.readUnsignedByte();
        List<RadarSightHit> hits = new ArrayList<>(nh);
        for (int i = 0; i < nh; i++) {
            hits.add(new RadarSightHit(
                    buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readByte(), buf.readFloat()));
        }
        int nc = buf.readUnsignedByte();
        List<RadarSightContact> contacts = new ArrayList<>(nc);
        for (int i = 0; i < nc; i++) {
            contacts.add(new RadarSightContact(
                    buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readByte(), buf.readFloat(), buf.readFloat(), buf.readUnsignedShort(),
                    buf.readShort() / 100f, buf.readByte()));
        }
        int ns = buf.readUnsignedShort();
        List<RadarSightStamp> stamps = new ArrayList<>(ns);
        for (int i = 0; i < ns; i++) {
            stamps.add(new RadarSightStamp(buf.readFloat(), buf.readFloat(), buf.readFloat()));
        }
        int ncl = buf.readUnsignedByte();
        List<RadarSightClimate> climates = new ArrayList<>(ncl);
        for (int i = 0; i < ncl; i++) {
            climates.add(RadarSightClimate.decode(buf));
        }
        int ncb = buf.readUnsignedByte();
        List<RadarSightClutterBin> clutter = new ArrayList<>(ncb);
        for (int i = 0; i < ncb; i++) {
            clutter.add(RadarSightClutterBin.decode(buf));
        }
        short layers = buf.readShort();
        boolean xray = buf.readBoolean();
        RadarSightEcho echo = null;
        if (buf.readableBytes() > 0 && buf.readBoolean()) {
            float x = buf.readFloat();
            float y = buf.readFloat();
            float z = buf.readFloat();
            float fx = buf.readFloat();
            float fy = buf.readFloat();
            float fz = buf.readFloat();
            float ux = buf.readFloat();
            float uy = buf.readFloat();
            float uz = buf.readFloat();
            byte[] gloss = buf.readByteArray();
            float[] hullX = new float[RadarSightEcho.AZ];
            float[] hullZ = new float[RadarSightEcho.AZ];
            for (int i = 0; i < hullX.length && buf.readableBytes() >= 8; i++) {
                hullX[i] = buf.readFloat();
                hullZ[i] = buf.readFloat();
            }
            int slots = RadarSightEcho.AZ * RadarSightEcho.BANDS;
            int[] rangeM = new int[slots];
            for (int i = 0; i < slots && buf.readableBytes() >= 2; i++) {
                rangeM[i] = buf.readUnsignedShort();
            }
            echo = new RadarSightEcho(x, y, z, fx, fy, fz, ux, uy, uz, gloss, hullX, hullZ, rangeM);
        }
        return new RadarSightFramePacket(on, mode, beams, hits, contacts, stamps,
                climates, clutter, layers, xray, echo);
    }

    public static void handle(RadarSightFramePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run(
                "radarSightFrame", RadarSightFramePacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }

    private static int packGhz(float ghz) {
        return clampi((int) Math.round(ghz * 100.0), 0, 32767);
    }

    private static int packVr(float vr) {
        return clampi((int) Math.round(vr * 100.0), -32768, 32767);
    }

    private static int clampi(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
