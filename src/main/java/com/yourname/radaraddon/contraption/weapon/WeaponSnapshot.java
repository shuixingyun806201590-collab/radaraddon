package com.yourname.radaraddon.contraption.weapon;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/** The complete authoritative contents of one entity/local weapon cell, S2C only. */
public record WeaponSnapshot(WeaponAddress address, BlockState state, CompoundTag tag) {
    public WeaponSnapshot { tag=tag.copy(); }
    public static void encode(WeaponSnapshot message,FriendlyByteBuf buffer) {
        message.address.write(buffer);buffer.writeVarInt(Block.getId(message.state));buffer.writeNbt(message.tag);
    }
    public static WeaponSnapshot decode(FriendlyByteBuf buffer) {
        WeaponAddress address=WeaponAddress.read(buffer);
        BlockState state=Block.stateById(buffer.readVarInt());
        CompoundTag tag=buffer.readNbt();
        return new WeaponSnapshot(address,state,tag==null?new CompoundTag():tag);
    }
    public static void handle(WeaponSnapshot message,Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context=supplier.get();
        context.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->WeaponClient.apply(message)));
        context.setPacketHandled(true);
    }
}

