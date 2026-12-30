package com.yourname.radaraddon.siren;

import com.yourname.radaraddon.network.SafeClientDispatch;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

public record DiveSirenState(ResourceLocation dimension, long shipId, Vec3 pos, Vec3 vel,
                             float spool, float volumeScale) {
    static void encode(DiveSirenState p, FriendlyByteBuf b) {
        b.writeResourceLocation(p.dimension);
        b.writeVarLong(p.shipId);
        b.writeDouble(p.pos.x).writeDouble(p.pos.y).writeDouble(p.pos.z);
        b.writeFloat((float)p.vel.x).writeFloat((float)p.vel.y).writeFloat((float)p.vel.z);
        b.writeFloat(p.spool).writeFloat(p.volumeScale);
    }

    static DiveSirenState decode(FriendlyByteBuf b) {
        return new DiveSirenState(b.readResourceLocation(), b.readVarLong(),
                new Vec3(b.readDouble(), b.readDouble(), b.readDouble()),
                new Vec3(b.readFloat(), b.readFloat(), b.readFloat()), b.readFloat(), b.readFloat());
    }

    static void handle(DiveSirenState packet, Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        ctx.enqueueWork(() -> SafeClientDispatch.run("com.yourname.radaraddon.siren.client.DiveSirenAudio",
                "receive", DiveSirenState.class, packet));
        ctx.setPacketHandled(true);
    }
}
