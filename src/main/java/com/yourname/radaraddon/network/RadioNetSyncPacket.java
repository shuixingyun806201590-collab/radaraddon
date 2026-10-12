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
        buf.writeVarInt(pkt.stations.size());
        for (RadioStationSnap s : pkt.stations) s.write(buf);
        buf.writeVarInt(pkt.marks.size());
        for (RadioMarkSnap m : pkt.marks) m.write(buf);
        buf.writeVarInt(pkt.calls.size());
        for (RadioCallSnap c : pkt.calls) c.write(buf);
    }

    public static RadioNetSyncPacket decode(FriendlyByteBuf buf) {
        BlockPos radio = buf.readBlockPos();
        boolean open = buf.readBoolean();
        RadioStationSnap self = buf.readBoolean() ? RadioStationSnap.read(buf) : null;
        int ns = buf.readVarInt();
        List<RadioStationSnap> stations = new ArrayList<>(Math.min(ns, 64));
        for (int i = 0; i < ns && i < 64; i++) stations.add(RadioStationSnap.read(buf));
        int nm = buf.readVarInt();
        List<RadioMarkSnap> marks = new ArrayList<>(Math.min(nm, 64));
        for (int i = 0; i < nm && i < 64; i++) marks.add(RadioMarkSnap.read(buf));
        int nc = buf.readVarInt();
        List<RadioCallSnap> calls = new ArrayList<>(Math.min(nc, 64));
        for (int i = 0; i < nc && i < 64; i++) calls.add(RadioCallSnap.read(buf));
        return new RadioNetSyncPacket(radio, self, stations, marks, calls, open);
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
