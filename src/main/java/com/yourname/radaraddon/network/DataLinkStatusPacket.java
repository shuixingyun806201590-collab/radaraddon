package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public class DataLinkStatusPacket {
    public final BlockPos pos;
    public final String currentChannel;
    public final boolean active;
    public final List<Long> targetQueue;
    public final List<Long> radarSourceIds;
    public final boolean warmingUp;
    public final int warmUpTicks;
    public final boolean coolingDown;
    public final int coolDownTicks;
    public final String manualShortName;
    public final boolean powered;
    public final boolean autoLink;
    public final List<DataLinkStatusRow> directory;

    public DataLinkStatusPacket(BlockPos pos, String currentChannel, boolean active,
                                List<Long> targetQueue, List<Long> radarSourceIds,
                                boolean warmingUp, int warmUpTicks, boolean coolingDown, int coolDownTicks,
                                String manualShortName, boolean powered) {
        this(pos, currentChannel, active, targetQueue, radarSourceIds,
                warmingUp, warmUpTicks, coolingDown, coolDownTicks, manualShortName, powered, true, List.of());
    }

    public DataLinkStatusPacket(BlockPos pos, String currentChannel, boolean active,
                                List<Long> targetQueue, List<Long> radarSourceIds,
                                boolean warmingUp, int warmUpTicks, boolean coolingDown, int coolDownTicks,
                                String manualShortName, boolean powered, boolean autoLink, List<DataLinkStatusRow> directory) {
        this.pos = pos;
        this.currentChannel = currentChannel;
        this.active = active;
        this.targetQueue = targetQueue;
        this.radarSourceIds = radarSourceIds != null ? radarSourceIds : new ArrayList<>();
        this.warmingUp = warmingUp;
        this.warmUpTicks = warmUpTicks;
        this.coolingDown = coolingDown;
        this.coolDownTicks = coolDownTicks;
        this.manualShortName = manualShortName != null ? manualShortName : "";
        this.powered = powered;
        this.autoLink = autoLink;
        this.directory = directory != null ? directory : List.of();
    }

    public static void encode(DataLinkStatusPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeUtf(pkt.currentChannel);
        buf.writeBoolean(pkt.active);
        buf.writeInt(pkt.targetQueue.size());
        for (long id : pkt.targetQueue) buf.writeLong(id);
        buf.writeInt(pkt.radarSourceIds.size());
        for (long id : pkt.radarSourceIds) buf.writeLong(id);
        buf.writeBoolean(pkt.warmingUp);
        buf.writeInt(pkt.warmUpTicks);
        buf.writeBoolean(pkt.coolingDown);
        buf.writeInt(pkt.coolDownTicks);
        buf.writeUtf(pkt.manualShortName);
        buf.writeBoolean(pkt.powered);
        buf.writeBoolean(pkt.autoLink);
        buf.writeByte(Math.min(12, pkt.directory.size()));
        int n = Math.min(12, pkt.directory.size());
        for (int i = 0; i < n; i++) {
            DataLinkStatusRow r = pkt.directory.get(i);
            buf.writeUtf(r.callsign(), 12);
            buf.writeByte(r.kind());
            buf.writeShort(r.contacts());
            buf.writeBoolean(r.sameShip());
            buf.writeBoolean(r.selected());
            buf.writeFloat(r.distM());
        }
    }

    public static DataLinkStatusPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        String channel = buf.readUtf();
        boolean active = buf.readBoolean();
        int count = buf.readInt();
        List<Long> list = new ArrayList<>();
        for (int i = 0; i < count; i++) list.add(buf.readLong());
        int rsCount = buf.readInt();
        List<Long> rsList = new ArrayList<>();
        for (int i = 0; i < rsCount; i++) rsList.add(buf.readLong());
        boolean warmingUp = buf.readBoolean();
        int warmUpTicks = buf.readInt();
        boolean coolingDown = buf.readBoolean();
        int coolDownTicks = buf.readInt();
        String manualShortName = buf.readUtf();
        boolean powered = buf.readBoolean();
        boolean autoLink = buf.readBoolean();
        int dn = buf.readUnsignedByte();
        List<DataLinkStatusRow> dir = new ArrayList<>(dn);
        for (int i = 0; i < dn; i++) {
            dir.add(new DataLinkStatusRow(buf.readUtf(12), buf.readByte(), buf.readShort(),
                    buf.readBoolean(), buf.readBoolean(), buf.readFloat()));
        }
        return new DataLinkStatusPacket(pos, channel, active, list, rsList,
                warmingUp, warmUpTicks, coolingDown, coolDownTicks, manualShortName, powered, autoLink, dir);
    }

    public static void handle(DataLinkStatusPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("dataLinkStatus", DataLinkStatusPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
