package com.yourname.radaraddon.contraption.weapon;

import java.util.function.Supplier;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

/** Exact UUID/local identity plus the native client's hit point, independently verified by the server. */
public record WeaponClick(WeaponAddress address,InteractionHand hand,Direction side,Vec3 localHit) {
    public static void encode(WeaponClick message,FriendlyByteBuf buffer) {
        message.address.write(buffer);buffer.writeEnum(message.hand);buffer.writeEnum(message.side);
        buffer.writeDouble(message.localHit.x);buffer.writeDouble(message.localHit.y);buffer.writeDouble(message.localHit.z);
    }
    public static WeaponClick decode(FriendlyByteBuf buffer) {
        return new WeaponClick(WeaponAddress.read(buffer),buffer.readEnum(InteractionHand.class),buffer.readEnum(Direction.class),
            new Vec3(buffer.readDouble(),buffer.readDouble(),buffer.readDouble()));
    }
    public static void handle(WeaponClick message,Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context=supplier.get();
        context.enqueueWork(()->ContraptionWeapons.click(context.getSender(),message));
        context.setPacketHandled(true);
    }
}

