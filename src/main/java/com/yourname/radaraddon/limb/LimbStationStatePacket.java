package com.yourname.radaraddon.limb;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * LIMB-11 (limb_drive id 4, server to a helmet wearer): what the control HUD shows - the station, the link's status
 * (LimbStationRules); linked: the legs (count, LimbDriveLogic state), the ship's speed (blocks/s) and heading (degrees,
 * Minecraft yaw), each tentacle's task (LimbTentacle TASK_*) and hold (LimbTentacleWheel HOLD_*). LIMB-12 (protocol 5):
 * the crawl - its grips (-1: not crawling), metres to its goal (NaN: none) and why it waits (WHY index). Top-level class.
 */
public final class LimbStationStatePacket {
	/** The most tentacles sent (the HUD lists these). */
	public static final int MAX_TENTACLES = 16;
	public final long station;
	public float pitch, roll, load;
	public String footHint="";
    public int failed, planted;
	public byte nav;
	public float span;
	public final byte status, legs, walk;
	public final float speed, heading;
	public final byte[] tasks, holds, roles;
	// One measured tip for the viewer. Flags apply to the matching arm in the sorted snapshot.
	public int focus=-1;
	public double tipX,tipY,tipZ;
	public float extension, reach, error;
	/** LIMB-12: why a crawl waits, as sent (LimbCrawlPlan OK, FEW_ARMS, BLOCKED, NO_HOLDS). */
	public static final String[] WHY = {LimbCrawlPlan.OK, LimbCrawlPlan.FEW_ARMS, LimbCrawlPlan.BLOCKED, LimbCrawlPlan.NO_HOLDS};
	public final byte crawlGrips, crawlWhy;
	public final float crawlLeft;

	public LimbStationStatePacket(long station, byte status, byte legs, byte walk, float speed, float heading, byte[] tasks, byte[] holds) {
		this(station, status, legs, walk, speed, heading, tasks, holds, (byte) -1, Float.NaN, (byte) 0);
	}

	public LimbStationStatePacket(long station, byte status, byte legs, byte walk, float speed, float heading, byte[] tasks, byte[] holds,
			byte crawlGrips, float crawlLeft, byte crawlWhy) {
		this.crawlGrips = crawlGrips;
		this.crawlLeft = crawlLeft;
		this.crawlWhy = crawlWhy;
		this.station = station;
		this.status = status;
		this.legs = legs;
		this.walk = walk;
		this.speed = speed;
		this.heading = heading;
		this.tasks = tasks;
		this.roles = new byte[tasks.length];
		this.holds = holds;
	}

	public static void encode(LimbStationStatePacket m, FriendlyByteBuf buf) {
		buf.writeUtf(m.footHint,96);
        buf.writeLong(m.station);
		buf.writeByte(m.status);
		buf.writeByte(m.legs);
		buf.writeByte(m.walk);
		buf.writeFloat(m.speed);
		buf.writeFloat(m.heading);
		buf.writeByte(m.tasks.length);
		for (int i = 0; i < m.tasks.length; i++) {
			buf.writeByte(m.tasks[i]);
			buf.writeByte(m.holds[i]);
			buf.writeByte(m.roles[i]);
		}
		buf.writeByte(m.crawlGrips);
		buf.writeFloat(m.crawlLeft);
		buf.writeByte(m.crawlWhy);
		buf.writeFloat(m.pitch);
		buf.writeFloat(m.roll);
		buf.writeFloat(m.load);
		buf.writeInt(m.failed);
		buf.writeInt(m.planted);
		buf.writeByte(m.nav);
		buf.writeFloat(m.span);
		buf.writeByte(m.focus);
		if (m.focus>=0) {
			buf.writeDouble(m.tipX); buf.writeDouble(m.tipY); buf.writeDouble(m.tipZ);
			buf.writeFloat(m.extension); buf.writeFloat(m.reach); buf.writeFloat(m.error);
		}
	}

	/** LIMB-12: a WHY index for a plan's reason (0: none or unknown). */
	public static byte why(String w) {
		for (int i = 1; i < WHY.length; i++) {
			if (WHY[i].equals(w)) {
				return (byte) i;
			}
		}
		return 0;
	}

	public static LimbStationStatePacket decode(FriendlyByteBuf buf) {
		String footHint=buf.readUtf(96);
        long station = buf.readLong();
		byte status = buf.readByte(), legs = buf.readByte(), walk = buf.readByte();
		float speed = buf.readFloat(), heading = buf.readFloat();
		int n=buf.readUnsignedByte();
		if (n>MAX_TENTACLES) throw new IllegalArgumentException("Too many arm states");
		byte[] roles=new byte[n];
		byte[] tasks = new byte[n], holds = new byte[n];
		for (int i = 0; i < n; i++) {
			tasks[i] = buf.readByte();
			holds[i] = buf.readByte();
			roles[i]=buf.readByte();
		}
		byte cg = buf.readByte();
		float cl = buf.readFloat();
		byte cw = buf.readByte();
		var m = new LimbStationStatePacket(station, status, legs, walk, speed, heading, tasks, holds, cg, cl,
				(byte) Math.max(0, Math.min(WHY.length - 1, cw)));
		m.pitch=buf.readFloat();
		m.roll=buf.readFloat();
		m.load=buf.readFloat();
		m.failed=buf.readInt();
		m.planted=buf.readInt();
		m.nav=buf.readByte();
		m.span=buf.readFloat();
		System.arraycopy(roles,0,m.roles,0,n);
		m.focus=buf.readByte();
		if (m.focus < -1 || m.focus>=n) throw new IllegalArgumentException("Invalid arm index");
		if (m.focus>=0) {
			m.tipX=buf.readDouble(); m.tipY=buf.readDouble(); m.tipZ=buf.readDouble();
			m.extension=buf.readFloat(); m.reach=buf.readFloat(); m.error=buf.readFloat();
			if (!Double.isFinite(m.tipX+m.tipY+m.tipZ+m.extension+m.reach+m.error)
					|| !(m.reach>0) || m.extension<0 || m.error<0) throw new IllegalArgumentException("Invalid grip");
		}
		m.footHint=footHint;
        return m;
	}

	public static void handle(LimbStationStatePacket m, Supplier<NetworkEvent.Context> ctx) {
		NetworkEvent.Context c = ctx.get();
		c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.yourname.radaraddon.client.LimbStationClient.accept(m)));
		c.setPacketHandled(true);
	}
}
