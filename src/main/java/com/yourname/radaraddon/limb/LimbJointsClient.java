package com.yourname.radaraddon.limb;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * LIMB-7b, client only: a walker's joint angles from the server ({@link LimbJointsPacket}) into its bases here - they
 * hold them {@link #HOLD_TICKS} (the next packet comes the next tick), then are their own again. Loaded only on the client
 * (DistExecutor). Top-level class.
 */
public final class LimbJointsClient {
	static final long HOLD_TICKS = 4;

	private LimbJointsClient() {}

	static void apply(LimbJointsPacket m) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		long until = level.getGameTime() + HOLD_TICKS;
		for (int i = 0; i < m.bases.length; i++) {
			BlockEntity be = level.getBlockEntity(BlockPos.of(m.bases[i]));
			if (be instanceof LimbBaseBlockEntity base) {
				int code=m.slides[i], seg=code>>>20, sections=(code>>>15)&31;
				if (sections<=16 && (sections==0 || seg+1<base.jointCount())) {
					var slide=base.slide;
					slide.previous=slide.mm;
					slide.mm=Math.min(code&32767,sections*1000);
					slide.segment=sections==0?-1:seg;
					slide.sections=sections;
				}
				float[] r = m.rows[i];
				double[] t = new double[r.length];
				for (int j = 0; j < r.length; j++) {
					t[j] = r[j];
				}
				base.coreSpeed(Float.isFinite(m.speeds[i]) ? m.speeds[i] : Double.NaN);   // LIMB-14: the server's joint speed
				base.coreContact((m.flags[i] & LimbJointsPacket.CONTACT) != 0);   // LIMB-14: a strike / press - no clearance
				base.coreDrive(t, until);
				if (Float.isFinite(m.claws[i])) {
					base.clawTo(m.claws[i]);   // LIMB-10
					base.heldTo(m.held[i]);
				}
			}
		}
	}
}
