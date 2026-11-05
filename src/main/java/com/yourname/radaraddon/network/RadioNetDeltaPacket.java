package com.yourname.radaraddon.network;

import com.yourname.radaraddon.radionet.RadioMarkSnap;
import com.yourname.radaraddon.radionet.RadioStationSnap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * S2C 按网增量态势（通道 {@code radaraddon:radionet} v1，PL-014 R2/D5）：只发变了的站点/标记与删掉的键。
 * 站点键 = 方块坐标 asLong；标记键 = 网内两位代号。每类上限 {@link #MAX_LIST}，解码读完声明条目保持对齐。
 */
public class RadioNetDeltaPacket {

    public static final int MAX_LIST = 64;
    private static final int MAX_DECLARED = 4096;

    public final int iff;
    /** true：客户端先清空本网站点/标记再套用（订阅换网或首次）。 */
    public final boolean reset;
    public final List<RadioStationSnap> stationUps;
    public final List<Long> stationGone;
    public final List<RadioMarkSnap> markUps;
    public final List<Integer> markGone;

    public RadioNetDeltaPacket(int iff, boolean reset, List<RadioStationSnap> stationUps, List<Long> stationGone,
                               List<RadioMarkSnap> markUps, List<Integer> markGone) {
        this.iff = iff;
        this.reset = reset;
        this.stationUps = stationUps == null ? List.of() : stationUps;
        this.stationGone = stationGone == null ? List.of() : stationGone;
        this.markUps = markUps == null ? List.of() : markUps;
        this.markGone = markGone == null ? List.of() : markGone;
    }

    public boolean isEmpty() {
        return !reset && stationUps.isEmpty() && stationGone.isEmpty() && markUps.isEmpty() && markGone.isEmpty();
    }

    public static void encode(RadioNetDeltaPacket p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.iff);
        buf.writeBoolean(p.reset);
        int ns = Math.min(p.stationUps.size(), MAX_LIST);
        buf.writeVarInt(ns);
        for (int i = 0; i < ns; i++) p.stationUps.get(i).write(buf);
        int ng = Math.min(p.stationGone.size(), MAX_DECLARED);
        buf.writeVarInt(ng);
        for (int i = 0; i < ng; i++) buf.writeLong(p.stationGone.get(i));
        int nm = Math.min(p.markUps.size(), MAX_LIST);
        buf.writeVarInt(nm);
        for (int i = 0; i < nm; i++) p.markUps.get(i).write(buf);
        int nk = Math.min(p.markGone.size(), MAX_DECLARED);
        buf.writeVarInt(nk);
        for (int i = 0; i < nk; i++) buf.writeVarInt(p.markGone.get(i));
    }

    public static RadioNetDeltaPacket decode(FriendlyByteBuf buf) {
        int iff = buf.readVarInt();
        boolean reset = buf.readBoolean();
        int ns = count(buf.readVarInt());
        List<RadioStationSnap> st = new ArrayList<>(Math.min(ns, MAX_LIST));
        for (int i = 0; i < ns; i++) {
            RadioStationSnap s = RadioStationSnap.read(buf);
            if (i < MAX_LIST) st.add(s);
        }
        int ng = count(buf.readVarInt());
        List<Long> gone = new ArrayList<>(Math.min(ng, MAX_LIST));
        for (int i = 0; i < ng; i++) gone.add(buf.readLong());
        int nm = count(buf.readVarInt());
        List<RadioMarkSnap> mk = new ArrayList<>(Math.min(nm, MAX_LIST));
        for (int i = 0; i < nm; i++) {
            RadioMarkSnap m = RadioMarkSnap.read(buf);
            if (i < MAX_LIST) mk.add(m);
        }
        int nk = count(buf.readVarInt());
        List<Integer> mgone = new ArrayList<>(Math.min(nk, MAX_LIST));
        for (int i = 0; i < nk; i++) mgone.add(buf.readVarInt());
        return new RadioNetDeltaPacket(iff, reset, st, gone, mk, mgone);
    }

    private static int count(int declared) {
        if (declared < 0 || declared > MAX_DECLARED) {
            throw new IllegalArgumentException("radio net delta list size " + declared);
        }
        return declared;
    }

    public static void handle(RadioNetDeltaPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            if (FMLEnvironment.dist == Dist.CLIENT) {
                try {
                    Class.forName("com.yourname.radaraddon.client.RadioNetClient")
                            .getMethod("applyDelta", RadioNetDeltaPacket.class)
                            .invoke(null, pkt);
                } catch (Throwable t) {
                    t.printStackTrace();
                }
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
