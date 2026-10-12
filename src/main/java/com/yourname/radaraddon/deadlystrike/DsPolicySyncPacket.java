package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.network.SafeClientDispatch;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

/**
 * 服务端把指挥台策略、程序图和武备列表推给打开面板的玩家。
 */
public final class DsPolicySyncPacket {

	public final BlockPos pos;
	public final long shipId;
	public final boolean customProgram;
	public final boolean airConsole;
	public final DsEngagePolicy policy;
	public final DsGraphProgram program;
	public final List<DsWeaponBrief> weapons;

	public DsPolicySyncPacket(BlockPos pos, long shipId, boolean customProgram, boolean airConsole,
			DsEngagePolicy policy, DsGraphProgram program, List<DsWeaponBrief> weapons) {
		this.pos = pos == null ? BlockPos.ZERO : pos.immutable();
		this.shipId = shipId;
		this.customProgram = customProgram;
		this.airConsole = airConsole;
		this.policy = policy == null ? DsEngagePolicy.fromDifficulty(2) : policy;
		this.program = program == null
				? (airConsole ? DsGraphProgram.gunDefault() : DsGraphProgram.starter())
				: program;
		this.weapons = weapons == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(weapons));
	}

	public static DsPolicySyncPacket capture(BlockPos pos, long shipId, DsEngagePolicy policy, boolean custom,
			DsGraphProgram program, DsLoadout load, boolean airConsole) {
		List<DsWeaponBrief> lines = new ArrayList<>();
		if (load != null) {
			int n = 0;
			for (DsWeaponSlot slot : load.slots) {
				if (n++ >= 48) {
					break;
				}
				lines.add(DsWeaponBrief.from(slot));
			}
		}
		DsGraphProgram fallback = airConsole ? DsGraphProgram.airDefault() : DsGraphProgram.starter();
		DsGraphProgram shown = program != null && !program.isEmpty() ? program : fallback;
		return new DsPolicySyncPacket(pos, shipId, custom, airConsole, copyPolicy(policy), shown, lines);
	}

	public static void encode(DsPolicySyncPacket pkt, FriendlyByteBuf buf) {
		buf.writeBlockPos(pkt.pos);
		buf.writeLong(pkt.shipId);
		buf.writeBoolean(pkt.customProgram);
		buf.writeBoolean(pkt.airConsole);
		writePolicy(buf, pkt.policy);
		pkt.program.write(buf);
		int n = Math.min(pkt.weapons.size(), 48);
		buf.writeVarInt(n);
		for (int i = 0; i < n; i++) {
			pkt.weapons.get(i).write(buf);
		}
	}

	public static DsPolicySyncPacket decode(FriendlyByteBuf buf) {
		BlockPos pos = buf.readBlockPos();
		long shipId = buf.readLong();
		boolean custom = buf.readBoolean();
		boolean air = buf.readBoolean();
		DsEngagePolicy policy = readPolicy(buf);
		DsGraphProgram program = DsGraphProgram.read(buf);
		int n = buf.readVarInt();
		if (n < 0 || n > 48) {
			throw new IllegalArgumentException("ds loadout");
		}
		List<DsWeaponBrief> weapons = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			weapons.add(DsWeaponBrief.read(buf));
		}
		return new DsPolicySyncPacket(pos, shipId, custom, air, policy, program, weapons);
	}

	public static void handle(DsPolicySyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> SafeClientDispatch.run(
				"com.yourname.radaraddon.client.DsConsoleClientHooks",
				"open",
				DsPolicySyncPacket.class,
				pkt));
		ctx.get().setPacketHandled(true);
	}

	static void writePolicy(FriendlyByteBuf buf, DsEngagePolicy policy) {
		DsEngagePolicy p = policy == null ? DsEngagePolicy.fromDifficulty(2) : policy;
		buf.writeInt(Mth.clamp(p.difficulty, 1, 5));
		buf.writeInt(Mth.clamp(p.lockTicks, 1, 200));
		buf.writeInt(Mth.clamp(p.cooldownTicks, 1, 200));
		buf.writeInt(Mth.clamp(p.salvo, 1, 8));
		buf.writeDouble(p.minRange);
		buf.writeDouble(p.maxRange);
		buf.writeBoolean(p.allowRack);
		buf.writeBoolean(p.allowOrdinance);
		buf.writeBoolean(p.allowAam);
		buf.writeBoolean(p.allowSam);
		buf.writeBoolean(p.allowAgm);
		buf.writeBoolean(p.noseOn);
	}

	static DsEngagePolicy readPolicy(FriendlyByteBuf buf) {
		DsEngagePolicy p = new DsEngagePolicy();
		p.difficulty = Mth.clamp(buf.readInt(), 1, 5);
		p.lockTicks = Mth.clamp(buf.readInt(), 1, 200);
		p.cooldownTicks = Mth.clamp(buf.readInt(), 1, 200);
		p.salvo = Mth.clamp(buf.readInt(), 1, 8);
		p.minRange = buf.readDouble();
		p.maxRange = buf.readDouble();
		p.allowRack = buf.readBoolean();
		p.allowOrdinance = buf.readBoolean();
		p.allowAam = buf.readBoolean();
		p.allowSam = buf.readBoolean();
		p.allowAgm = buf.readBoolean();
		p.noseOn = buf.readBoolean();
		return clampRanges(p);
	}

	static DsEngagePolicy copyPolicy(DsEngagePolicy policy) {
		return policy == null ? DsEngagePolicy.fromDifficulty(2) : DsEngagePolicy.load(policy.save());
	}

	private static DsEngagePolicy clampRanges(DsEngagePolicy p) {
		if (!Double.isFinite(p.minRange)) {
			p.minRange = 80.0;
		}
		if (!Double.isFinite(p.maxRange)) {
			p.maxRange = 1600.0;
		}
		p.minRange = Mth.clamp(p.minRange, 0.0, 8000.0);
		p.maxRange = Mth.clamp(p.maxRange, p.minRange, 16000.0);
		return p;
	}
}
