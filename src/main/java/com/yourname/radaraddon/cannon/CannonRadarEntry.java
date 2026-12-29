package com.yourname.radaraddon.cannon;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Unconverged bore axis and shifted muzzle, both in the same shipyard frame as the ship centre. */
public record CannonRadarEntry(BlockPos pos, AircraftCannonProfile profile, Direction facing,
                               Vec3 muzzle, int meters, int rounds, @Nullable CannonAmmo nextAmmo,
                               int heat, int cooling) {
    public Vec3 forward() { return Vec3.atLowerCornerOf(facing.getNormal()); }

    void write(FriendlyByteBuf buf) {
        buf.writeBlockPos(pos);
        buf.writeEnum(profile);
        buf.writeEnum(facing);
        // Half-pixel offsets are exact in local floats even at large VS shipyard coordinates.
        buf.writeFloat((float)(muzzle.x - pos.getX()));
        buf.writeFloat((float)(muzzle.y - pos.getY()));
        buf.writeFloat((float)(muzzle.z - pos.getZ()));
        buf.writeVarInt(meters);
        buf.writeVarInt(rounds);
        buf.writeByte(nextAmmo == null ? 0 : nextAmmo.code);
        buf.writeVarInt(heat);
        buf.writeVarInt(cooling);
    }

    static CannonRadarEntry read(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        var profile = buf.readEnum(AircraftCannonProfile.class);
        var facing = buf.readEnum(Direction.class);
        Vec3 muzzle = Vec3.atLowerCornerOf(pos).add(buf.readFloat(), buf.readFloat(), buf.readFloat());
        int meters = buf.readVarInt(), rounds = buf.readVarInt(), ammo = buf.readUnsignedByte();
        return new CannonRadarEntry(pos, profile, facing, muzzle, meters, rounds,
                ammo == 0 ? null : CannonAmmo.decode(ammo), buf.readVarInt(), buf.readVarInt());
    }
}
