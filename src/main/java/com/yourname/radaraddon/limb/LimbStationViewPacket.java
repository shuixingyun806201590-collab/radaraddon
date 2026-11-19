package com.yourname.radaraddon.limb;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * LIMB-13 (user 11-19 「gui还需要一点可视化 你可以看反导系统站的gui他是怎么做可视化的 在此基础上需要创新」; limb_drive id 5,
 * server to a player with a station's screen open, every LimbStationView#SEND_TICKS): what the station's tactical page
 * draws, in the hull's own frame - forward (the station's facing), right, up, blocks from the hull's centre of mass: the
 * hull (heading as Minecraft yaw, tilt, half extents), each tentacle (base, claw, reach, task, its crawl state and hold,
 * what it holds), the crawl (grips, why it waits, goal, how far the centre is inside its holds, metres left) and the
 * living things round it the automatic grab could take (where, what). NaN: none. Top-level class.
 */
public final class LimbStationViewPacket {
	/** The most tentacles and living things sent. */
	public static final int MAX_ARMS = 16, MAX_TARGETS = 12;
	/** A living thing's kind: hostile, another mob, a player, held by a tentacle. */
	public static final int HOSTILE = 0, OTHER = 1, PLAYER = 2, HELD = 3;

	public final long station;
	public final boolean onShip;
	public final float heading, tilt, halfF, halfR, halfU, ground;
	/** Per arm: base f r u, claw f r u, hold f r u (NaN none) - 9 floats an arm. */
	public final float[] arms;
	public final float[] reach;
	/** Per arm: task (LimbTentacle TASK_*), crawl state (LimbCrawlPlan state, -1 not crawling), holding (LimbTentacleWheel HOLD_*). */
	public final byte[] task, crawl, holding;
	public final byte grips, why;
	public final float goalF, goalR, goalU, margin, left;
	/** Per living thing: f r u - 3 floats each; and its kind. */
	public final float[] targets;
	public final byte[] kinds;
	public final float autoRange;
	public final byte auto;

	public LimbStationViewPacket(long station, boolean onShip, float heading, float tilt, float halfF, float halfR, float halfU, float ground,
			float[] arms, float[] reach, byte[] task, byte[] crawl, byte[] holding, byte grips, byte why, float goalF, float goalR, float goalU,
			float margin, float left, float[] targets, byte[] kinds, float autoRange, byte auto) {
		this.station = station;
		this.onShip = onShip;
		this.heading = heading;
		this.tilt = tilt;
		this.halfF = halfF;
		this.halfR = halfR;
		this.halfU = halfU;
		this.ground = ground;
		this.arms = arms;
		this.reach = reach;
		this.task = task;
		this.crawl = crawl;
		this.holding = holding;
		this.grips = grips;
		this.why = why;
		this.goalF = goalF;
		this.goalR = goalR;
		this.goalU = goalU;
		this.margin = margin;
		this.left = left;
		this.targets = targets;
		this.kinds = kinds;
		this.autoRange = autoRange;
		this.auto = auto;
	}

	public int armCount() {
		return reach.length;
	}

	public int targetCount() {
		return kinds.length;
	}

	public static void encode(LimbStationViewPacket m, FriendlyByteBuf buf) {
		buf.writeLong(m.station);
		buf.writeBoolean(m.onShip);
		buf.writeFloat(m.heading);
		buf.writeFloat(m.tilt);
		buf.writeFloat(m.halfF);
		buf.writeFloat(m.halfR);
		buf.writeFloat(m.halfU);
		buf.writeFloat(m.ground);
		buf.writeByte(m.reach.length);
		for (int i = 0; i < m.reach.length; i++) {
			for (int k = 0; k < 9; k++) {
				buf.writeFloat(m.arms[9 * i + k]);
			}
			buf.writeFloat(m.reach[i]);
			buf.writeByte(m.task[i]);
			buf.writeByte(m.crawl[i]);
			buf.writeByte(m.holding[i]);
		}
		buf.writeByte(m.grips);
		buf.writeByte(m.why);
		buf.writeFloat(m.goalF);
		buf.writeFloat(m.goalR);
		buf.writeFloat(m.goalU);
		buf.writeFloat(m.margin);
		buf.writeFloat(m.left);
		buf.writeByte(m.kinds.length);
		for (int i = 0; i < m.kinds.length; i++) {
			buf.writeFloat(m.targets[3 * i]);
			buf.writeFloat(m.targets[3 * i + 1]);
			buf.writeFloat(m.targets[3 * i + 2]);
			buf.writeByte(m.kinds[i]);
		}
		buf.writeFloat(m.autoRange);
		buf.writeByte(m.auto);
	}

	public static LimbStationViewPacket decode(FriendlyByteBuf buf) {
		long station = buf.readLong();
		boolean onShip = buf.readBoolean();
		float heading = buf.readFloat(), tilt = buf.readFloat(), halfF = buf.readFloat(), halfR = buf.readFloat(), halfU = buf.readFloat();
		float ground = buf.readFloat();
		int n = buf.readUnsignedByte();
		if (n > MAX_ARMS) {
			throw new IllegalArgumentException("limb station view: " + n + " arms (at most " + MAX_ARMS + ")");   // a bad packet, not read on
		}
		float[] arms = new float[9 * n], reach = new float[n];
		byte[] task = new byte[n], crawl = new byte[n], holding = new byte[n];
		for (int i = 0; i < n; i++) {
			for (int k = 0; k < 9; k++) {
				arms[9 * i + k] = buf.readFloat();
			}
			reach[i] = buf.readFloat();
			task[i] = buf.readByte();
			crawl[i] = buf.readByte();
			holding[i] = buf.readByte();
		}
		byte grips = buf.readByte(), why = buf.readByte();
		float goalF = buf.readFloat(), goalR = buf.readFloat(), goalU = buf.readFloat(), margin = buf.readFloat(), left = buf.readFloat();
		int t = buf.readUnsignedByte();
		if (t > MAX_TARGETS) {
			throw new IllegalArgumentException("limb station view: " + t + " targets (at most " + MAX_TARGETS + ")");
		}
		float[] targets = new float[3 * t];
		byte[] kinds = new byte[t];
		for (int i = 0; i < t; i++) {
			targets[3 * i] = buf.readFloat();
			targets[3 * i + 1] = buf.readFloat();
			targets[3 * i + 2] = buf.readFloat();
			kinds[i] = buf.readByte();
		}
		float autoRange = buf.readFloat();
		byte auto = buf.readByte();
		return new LimbStationViewPacket(station, onShip, heading, tilt, halfF, halfR, halfU, ground, arms, reach, task, crawl, holding, grips,
				(byte) Math.max(0, Math.min(LimbStationStatePacket.WHY.length - 1, why)), goalF, goalR, goalU, margin, left, targets, kinds,
				autoRange, auto);
	}

	public static void handle(LimbStationViewPacket m, Supplier<NetworkEvent.Context> ctx) {
		NetworkEvent.Context c = ctx.get();
		c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.yourname.radaraddon.client.LimbStationClient.acceptView(m)));
		c.setPacketHandled(true);
	}
}
