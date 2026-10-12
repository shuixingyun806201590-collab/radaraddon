package com.yourname.radaraddon.network;

import com.yourname.radaraddon.navalfc.NavalFcActions;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class BatteryTelescopeMarkPacket {
    public final float lx, ly, lz;
    public final int rangeZero;

    public BatteryTelescopeMarkPacket(float lx, float ly, float lz, int rangeZero) {
        this.lx = lx;
        this.ly = ly;
        this.lz = lz;
        this.rangeZero = rangeZero;
    }

    public static void encode(BatteryTelescopeMarkPacket p, FriendlyByteBuf buf) {
        buf.writeFloat(p.lx);
        buf.writeFloat(p.ly);
        buf.writeFloat(p.lz);
        buf.writeVarInt(p.rangeZero);
    }

    public static BatteryTelescopeMarkPacket decode(FriendlyByteBuf buf) {
        return new BatteryTelescopeMarkPacket(buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt());
    }

    public static void handle(BatteryTelescopeMarkPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sp = ctx.get().getSender();
            if (sp == null || !(sp.level() instanceof ServerLevel sl)) return;
            Vec3 look = new Vec3(pkt.lx, pkt.ly, pkt.lz);
            if (!NetworkGuards.isFiniteVec(look)) return;
            NavalFcActions.markFromTelescope(sp, sl, look, pkt.rangeZero);
        });
        ctx.get().setPacketHandled(true);
    }
}
