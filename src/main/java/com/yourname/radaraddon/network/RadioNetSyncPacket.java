package com.yourname.radaraddon.network;

import com.yourname.radaraddon.radionet.RadioCallSnap;
import com.yourname.radaraddon.radionet.RadioMarkSnap;
import com.yourname.radaraddon.radionet.RadioStationSnap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public class RadioNetSyncPacket {

    /** 每类上限，与 {@code RadioNetView.MAX_PER_LIST} 一致。 */
    public static final int MAX_LIST = 64;
    /** 解码时声明数量的硬上限；超过视为坏包，不按声明分配。 */
    private static final int MAX_DECLARED = 4096;

    public final BlockPos radio;
    public final RadioStationSnap self;
    public final List<RadioStationSnap> stations;
    public final List<RadioMarkSnap> marks;
    public final List<RadioCallSnap> calls;
    public final boolean openGui;

    public RadioNetSyncPacket(BlockPos radio, RadioStationSnap self, List<RadioStationSnap> stations,
                               List<RadioMarkSnap> marks, List<RadioCallSnap> calls, boolean openGui) {
        this.radio = radio == null ? BlockPos.ZERO : radio.immutable();
        this.self = self;
        this.stations = stations == null ? List.of() : stations;
        this.marks = marks == null ? List.of() : marks;
        this.calls = calls == null ? List.of() : calls;
        this.openGui = openGui;
    }

    public static void encode(RadioNetSyncPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.radio);
        buf.writeBoolean(pkt.openGui);
        buf.writeBoolean(pkt.self != null);
        if (pkt.self != null) pkt.self.write(buf);
        // 每类最多 MAX_LIST 条：旧客户端解码只读前 64 条且不跳过剩余字节，超过就错位（PL-014 B1）。
        int ns = Math.min(pkt.stations.size(), MAX_LIST);
        buf.writeVarInt(ns);
        for (int i = 0; i < ns; i++) pkt.stations.get(i).write(buf);
        int nm = Math.min(pkt.marks.size(), MAX_LIST);
        buf.writeVarInt(nm);
        for (int i = 0; i < nm; i++) pkt.marks.get(i).write(buf);
        int nc = Math.min(pkt.calls.size(), MAX_LIST);
        buf.writeVarInt(nc);
        for (int i = 0; i < nc; i++) pkt.calls.get(i).write(buf);
    }

    public static RadioNetSyncPacket decode(FriendlyByteBuf buf) {
        BlockPos radio = buf.readBlockPos();
        boolean open = buf.readBoolean();
        RadioStationSnap self = buf.readBoolean() ? RadioStationSnap.read(buf) : null;
        int ns = count(buf.readVarInt());
        List<RadioStationSnap> stations = new ArrayList<>(Math.min(ns, MAX_LIST));
        for (int i = 0; i < ns; i++) {
            RadioStationSnap s = RadioStationSnap.read(buf);
            if (i < MAX_LIST) stations.add(s);
        }
        int nm = count(buf.readVarInt());
        List<RadioMarkSnap> marks = new ArrayList<>(Math.min(nm, MAX_LIST));
        for (int i = 0; i < nm; i++) {
            RadioMarkSnap m = RadioMarkSnap.read(buf);
            if (i < MAX_LIST) marks.add(m);
        }
        int nc = count(buf.readVarInt());
        List<RadioCallSnap> calls = new ArrayList<>(Math.min(nc, MAX_LIST));
        for (int i = 0; i < nc; i++) {
            RadioCallSnap c = RadioCallSnap.read(buf);
            if (i < MAX_LIST) calls.add(c);
        }
        return new RadioNetSyncPacket(radio, self, stations, marks, calls, open);
    }

    /** 读完声明的全部条目（超出 MAX_LIST 的丢弃），保证后续字段对齐。 */
    private static int count(int declared) {
        if (declared < 0 || declared > MAX_DECLARED) {
            throw new IllegalArgumentException("radio net sync list size " + declared);
        }
        return declared;
    }

    public static void handle(RadioNetSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            if (FMLEnvironment.dist == Dist.CLIENT) {
                try {
                    Class.forName("com.yourname.radaraddon.client.GuiPacketClientHooks")
                            .getMethod("radioNetSync", RadioNetSyncPacket.class)
                            .invoke(null, pkt);
                } catch (Throwable t) {
                    t.printStackTrace();
                }
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
