package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.LaserPodRackScan;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

/**
 * 面板上的一行武备。由 {@link DsHooks#loadout} 转来，不再扫船。
 */
public final class DsWeaponBrief {

	public final int channel;
	public final int kind;
	public final boolean loaded;

	public DsWeaponBrief(int channel, int kind, boolean loaded) {
		this.channel = channel == 1 ? 1 : 0;
		this.kind = kind;
		this.loaded = loaded;
	}

	public static DsWeaponBrief from(DsWeaponSlot slot) {
		if (slot == null) {
			return new DsWeaponBrief(0, 0, false);
		}
		int channel = slot.channel == DsWeaponChannel.ORDINANCE ? 1 : 0;
		return new DsWeaponBrief(channel, slot.rackKind, slot.loaded);
	}

	public String label() {
		if (channel == 1) {
			return loaded ? "弹道药心" : "空 · 弹道药心";
		}
		String name = LaserPodRackScan.zhName((byte) kind, 1);
		DsWeaponSlot slot = new DsWeaponSlot(DsWeaponChannel.RACK, BlockPos.ZERO, kind, loaded);
		String band = slot.airToAir() ? "AAM" : slot.samLike() ? "SAM" : "AGM";
		return band + "  " + (loaded ? name : ("空 · " + name));
	}

	public void write(FriendlyByteBuf buf) {
		buf.writeByte(channel);
		buf.writeInt(kind);
		buf.writeBoolean(loaded);
	}

	public static DsWeaponBrief read(FriendlyByteBuf buf) {
		return new DsWeaponBrief(buf.readByte(), buf.readInt(), buf.readBoolean());
	}
}
