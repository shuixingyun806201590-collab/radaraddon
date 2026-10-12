package com.yourname.radaraddon.ordnance;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 弹道导弹发动机尾烟：只走客户端 {@code addParticle}（垂发同一套大贴图 NEWSMOKE_4 / TRAIL_4）。
 * 刚离架时不再竖直叠柱；垫子外扩白烟由 {@link OrdinanceLaunchDust} 和扬尘同一盘喷。
 */
public final class OrdinanceTrail {

	private OrdinanceTrail() {}

    /** Detached logical proxy: body axis comes from the authoritative quaternion, not old launch NBT. */
    public static void logical(OrdinanceMissileEntity missile,Vec3 axis) {
        if(missile==null || !missile.level().isClientSide() || !missile.engineLit())return;
        Level level=missile.level();
        Vec3 n=missile.position().subtract(axis.scale(Math.max(1,missile.segmentCount()*.5)));
        if(!com.yourname.radaraddon.munition.MissileSmokeBudget.tryReserve(level,level.getGameTime(),
                missile.getUUID(),n.x,n.y,n.z,3,200))return;
        level.addParticle(MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_4.get(),n.x,n.y,n.z,0,0,0);
        for(int i=0;i<2;i++)level.addParticle(MianbaosModernwarfareModParticleTypes.NEWSMOKE_4.get(),
            n.x-axis.x*(.25+i*.35),n.y-axis.y*(.25+i*.35),n.z-axis.z*(.25+i*.35),
            -axis.x*8,-axis.y*8,-axis.z*8);
    }

	public static void puff(OrdinanceMissileEntity missile) {
		if (missile == null || !missile.engineLit() || !missile.isAlive()) {
			return;
		}
		Level level = missile.level();
		if (level == null || !level.isClientSide()) {
			return;
		}
		Vec3 n = OrdinanceBallisticFlight.nozzle(missile);
		int age = missile.tickCount;
		RandomSource rand = level.random;
		level.addParticle(MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_4.get(),
				n.x, n.y, n.z, 0, 0, 0);
		if (age <= OrdinanceBallisticFlight.railUntil()) {
			return;
		}
		if (!com.yourname.radaraddon.munition.MissileSmokeBudget.tryReserve(level, level.getGameTime(),
				missile.getId(), n.x, n.y, n.z, 2, 200)) return;
		Vec3 back = OrdinanceBallisticFlight.launchDir(missile).scale(-1.0);
		if (back.lengthSqr() < 1.0e-8) {
			Vec3 vel = missile.getDeltaMovement();
			back = vel.lengthSqr() > 1.0e-8 ? vel.normalize().scale(-1.0) : new Vec3(0.0, -1.0, 0.0);
		}
		for (int i = 0; i < 2; i++) {
			double ox = n.x + back.x * (0.25 + i * 0.35);
			double oy = n.y + back.y * (0.25 + i * 0.35);
			double oz = n.z + back.z * (0.25 + i * 0.35);
			level.addParticle(MianbaosModernwarfareModParticleTypes.NEWSMOKE_4.get(),
					ox, oy, oz,
					back.x * 8.0 + Mth.nextDouble(rand, -4.0, 4.0),
					back.y * 8.0 + Mth.nextDouble(rand, -2.0, 2.0),
					back.z * 8.0 + Mth.nextDouble(rand, -4.0, 4.0));
		}
	}
}
