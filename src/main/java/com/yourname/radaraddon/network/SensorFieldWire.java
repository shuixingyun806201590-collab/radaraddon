package com.yourname.radaraddon.network;

import com.yourname.radaraddon.sensor.ClutterSample;
import com.yourname.radaraddon.sensor.RadarFrame;
import com.yourname.radaraddon.sensor.RadarSpan;
import com.yourname.radaraddon.sensor.SensorQuality;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;

/** Append-only span/clutter payload for ScanData / AirborneRadar packets (protocol 292+). */
public final class SensorFieldWire {
    public static final int MAX_SPANS = 64;
    public static final int MAX_CLUTTER = 192;

    private SensorFieldWire() {}

    public static void write(FriendlyByteBuf buf, RadarFrame frame) {
        if (frame == null) {
            buf.writeVarInt(0);
            buf.writeVarInt(0);
            buf.writeByte(0);
            return;
        }
        write(buf, frame.spans, frame.clutter, frame.quality);
    }

    public static void write(FriendlyByteBuf buf, List<RadarSpan> spans, List<ClutterSample> clutter, SensorQuality q) {
        int n = spans == null ? 0 : Math.min(MAX_SPANS, spans.size());
        buf.writeVarInt(n);
        for (int i = 0; i < n; i++) {
            RadarSpan s = spans.get(i);
            buf.writeLong(s.shipId);
            buf.writeFloat(s.minAz);
            buf.writeFloat(s.maxAz);
            buf.writeFloat(s.minRange);
            buf.writeFloat(s.maxRange);
            buf.writeFloat(s.peakPower);
            buf.writeFloat(s.snr);
        }
        int c = clutter == null ? 0 : Math.min(MAX_CLUTTER, clutter.size());
        buf.writeVarInt(c);
        for (int i = 0; i < c; i++) {
            ClutterSample s = clutter.get(i);
            buf.writeByte(s.azBin);
            buf.writeByte(s.rangeBin);
            buf.writeByte(s.power);
        }
        int flags = 0;
        if (q != null && q.budgetExhausted) flags |= 1;
        if (q != null && q.lookDown) flags |= 2;
        if (q != null && q.raining) flags |= 4;
        if (q != null && q.ducting) flags |= 8;
        if (q != null && q.thunderNoise) flags |= 16;
        buf.writeByte(flags);
    }

    public static SensorFieldParsed read(FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        List<RadarSpan> spans = new ArrayList<>(Math.min(n, MAX_SPANS));
        int lim = Math.min(n, MAX_SPANS);
        for (int i = 0; i < lim; i++) {
            long id = buf.readLong();
            float minAz = buf.readFloat();
            float maxAz = buf.readFloat();
            float minR = buf.readFloat();
            float maxR = buf.readFloat();
            float pwr = buf.readFloat();
            float snr = buf.readFloat();
            spans.add(new RadarSpan(id, minAz, maxAz, minR, maxR, pwr, snr,
                    0, 0, 0, 0, 0, 0, 1, 1, 1, 1, "小型目标", false, true, false));
        }
        for (int i = lim; i < n; i++) {
            buf.readLong();
            buf.readFloat();
            buf.readFloat();
            buf.readFloat();
            buf.readFloat();
            buf.readFloat();
            buf.readFloat();
        }
        int c = buf.readVarInt();
        List<ClutterSample> clutter = new ArrayList<>(Math.min(c, MAX_CLUTTER));
        int clim = Math.min(c, MAX_CLUTTER);
        for (int i = 0; i < clim; i++) {
            clutter.add(new ClutterSample(buf.readByte() & 0xFF, buf.readByte() & 0xFF, buf.readByte() & 0xFF));
        }
        for (int i = clim; i < c; i++) {
            buf.readByte();
            buf.readByte();
            buf.readByte();
        }
        int flags = buf.readUnsignedByte();
        return new SensorFieldParsed(spans, clutter, (flags & 1) != 0, (flags & 2) != 0,
                (flags & 4) != 0, (flags & 8) != 0, (flags & 16) != 0);
    }
}
