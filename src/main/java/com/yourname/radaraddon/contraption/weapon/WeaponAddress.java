package com.yourname.radaraddon.contraption.weapon;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

/** Entity id is only a lookup hint; UUID and local cell are the authority. */
public record WeaponAddress(int entityId, UUID entityUuid, BlockPos local) {
    public WeaponAddress { local = local.immutable(); }
    public void write(FriendlyByteBuf buffer) {
        buffer.writeVarInt(entityId); buffer.writeUUID(entityUuid); buffer.writeBlockPos(local);
    }
    public static WeaponAddress read(FriendlyByteBuf buffer) {
        return new WeaponAddress(buffer.readVarInt(), buffer.readUUID(), buffer.readBlockPos());
    }
}

