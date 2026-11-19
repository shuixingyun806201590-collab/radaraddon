package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * CREW-P3S user 11-18 "两种都要" (card 3.4), C2S on {@code radaraddon:crew} (message 4, protocol 3): set a T0 gun scope's zero
 * range. {@code target} {@link CrewGunRules#ZT_GUN}: the scope on the gun the sender lays from his crew seat (crew view, X +
 * wheel; {@code hand} unused); {@link CrewGunRules#ZT_HAND}: the T0 scope item in the sender's {@code hand} (its settings screen).
 * The server checks everything ({@link CrewGun#onZero}): who, the rate, the item in that hand on receipt, the clamp. One packet
 * for both, so the main channel stays as it is (card 3.4: its scope packets are not touched). Top-level.
 */
public final class CrewGunZeroPacket {
    final byte target;
    final InteractionHand hand;
    final int rangeZero;

    public CrewGunZeroPacket(int target, InteractionHand hand, int rangeZero) {
        this.target = (byte) target;
        this.hand = hand == null ? InteractionHand.MAIN_HAND : hand;
        this.rangeZero = rangeZero;
    }

    public static void encode(CrewGunZeroPacket p, FriendlyByteBuf b) {
        b.writeByte(p.target);
        b.writeEnum(p.hand);
        b.writeInt(p.rangeZero);
    }

    public static CrewGunZeroPacket decode(FriendlyByteBuf b) {
        return new CrewGunZeroPacket(b.readByte(), b.readEnum(InteractionHand.class), b.readInt());
    }

    public static void handle(CrewGunZeroPacket p, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        ServerPlayer sender = c.getSender();
        c.enqueueWork(() -> {
            if (sender != null) CrewGun.onZero(sender, p.target, p.hand, p.rangeZero);
        });
        c.setPacketHandled(true);
    }
}
