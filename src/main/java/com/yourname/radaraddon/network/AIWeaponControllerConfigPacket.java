package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Retired with ai_weapon_controller. Kept so protocol 269 packet ids do not shift. */
public class AIWeaponControllerConfigPacket {
    public final BlockPos pos;
    public final int missileMode, salvoSize, cooldownTicks, lockTimeTicks, priorityMode;
    public final boolean isVLS, seaSkimming, burnThrough, selfDefensePriority;

    public AIWeaponControllerConfigPacket(BlockPos pos, int missileMode, int salvoSize, int cooldownTicks, int lockTimeTicks, boolean isVLS, boolean seaSkimming, boolean burnThrough, boolean selfDefensePriority, int priorityMode) {
        this.pos = pos; this.missileMode = missileMode; this.salvoSize = salvoSize; this.cooldownTicks = cooldownTicks; this.lockTimeTicks = lockTimeTicks; this.priorityMode = priorityMode;
        this.isVLS = isVLS; this.seaSkimming = seaSkimming; this.burnThrough = burnThrough; this.selfDefensePriority = selfDefensePriority;
    }

    public static void encode(AIWeaponControllerConfigPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos); buf.writeInt(pkt.missileMode); buf.writeInt(pkt.salvoSize); buf.writeInt(pkt.cooldownTicks); buf.writeInt(pkt.lockTimeTicks);
        buf.writeBoolean(pkt.isVLS); buf.writeBoolean(pkt.seaSkimming); buf.writeBoolean(pkt.burnThrough); buf.writeBoolean(pkt.selfDefensePriority); buf.writeInt(pkt.priorityMode);
    }

    public static AIWeaponControllerConfigPacket decode(FriendlyByteBuf buf) {
        return new AIWeaponControllerConfigPacket(buf.readBlockPos(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readInt());
    }

    public static void handle(AIWeaponControllerConfigPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().setPacketHandled(true);
    }
}
