package com.yourname.radaraddon.tank;

import net.minecraft.network.FriendlyByteBuf;

public record TankWeaponEntry(String key, String label, int icon, int count) {
	public static void encode(TankWeaponEntry e, FriendlyByteBuf b) {
		b.writeUtf(e.key, 32);
		b.writeUtf(e.label, 32);
		b.writeByte(e.icon);
		b.writeVarInt(e.count);
	}

	public static TankWeaponEntry decode(FriendlyByteBuf b) {
		return new TankWeaponEntry(b.readUtf(32), b.readUtf(32), b.readUnsignedByte(), b.readVarInt());
	}
}
