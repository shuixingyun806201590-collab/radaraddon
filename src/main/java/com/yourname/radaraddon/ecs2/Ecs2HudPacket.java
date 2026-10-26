package com.yourname.radaraddon.ecs2;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** On-board HUD picture of one console, for players aboard its ship (every 10 ticks while threats exist). */
public final class Ecs2HudPacket {
    public final BlockPos console;
    public final Ecs2Hud hud;

    public Ecs2HudPacket(BlockPos console, Ecs2Hud hud) {
        this.console = console;
        this.hud = hud;
    }

    public static void encode(Ecs2HudPacket p, FriendlyByteBuf b) {
        b.writeBlockPos(p.console);
        b.writeByte(p.hud.mode());
        b.writeByte(p.hud.alert());
        b.writeByte(Math.min(EcsConfirmQueue.MAX, p.hud.pending()));
        b.writeLong(p.hud.hitSeq());
        List<EcsHudThreat> t = p.hud.threats();
        int n = Math.min(Ecs2Hud.MAX_THREATS, t.size());
        b.writeByte(n);
        for (int i = 0; i < n; i++) {
            EcsHudThreat h = t.get(i);
            b.writeFloat(h.bearingDeg());
            b.writeFloat(h.distance());
            b.writeFloat(h.ttiSec());
            b.writeByte(h.cls());
            b.writeByte(Math.max(0, Math.min(255, h.value())));
            b.writeBoolean(h.inbound());
        }
    }

    private static float rf(FriendlyByteBuf b) {
        float v = b.readFloat();
        if (!Float.isFinite(v)) throw new IllegalArgumentException("ECS-2 HUD non-finite");
        return v;
    }

    public static Ecs2HudPacket decode(FriendlyByteBuf b) {
        BlockPos pos = b.readBlockPos();
        int mode = b.readUnsignedByte(), alert = b.readUnsignedByte(), pending = b.readUnsignedByte();
        if (mode > 3 || alert > 3 || pending > EcsConfirmQueue.MAX) throw new IllegalArgumentException("ECS-2 HUD header");
        long seq = b.readLong();
        int n = b.readUnsignedByte();
        if (n > Ecs2Hud.MAX_THREATS) throw new IllegalArgumentException("ECS-2 HUD count");
        List<EcsHudThreat> t = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            float brg = rf(b), dist = rf(b), tti = rf(b);
            int cls = b.readUnsignedByte();
            if (cls >= EcsThreatClass.COUNT) throw new IllegalArgumentException("ECS-2 HUD class");
            t.add(new EcsHudThreat(brg, dist, tti, cls, b.readUnsignedByte(), b.readBoolean()));
        }
        return new Ecs2HudPacket(pos, new Ecs2Hud(mode, alert, pending, seq, t));
    }

    public static void handle(Ecs2HudPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> com.yourname.radaraddon.network.SafeClientDispatch.run(
                Ecs2Network.CLIENT_HOOKS, "onHud", Ecs2HudPacket.class, p));
        ctx.get().setPacketHandled(true);
    }
}
