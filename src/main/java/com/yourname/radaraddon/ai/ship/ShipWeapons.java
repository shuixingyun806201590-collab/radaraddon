package com.yourname.radaraddon.ai.ship;

import com.yourname.radaraddon.WeaponFlightChunkSupport;
import com.yourname.radaraddon.campaign.CampaignGepardGun;
import com.yourname.radaraddon.firecontrol.FireControlSolution;
import com.yourname.radaraddon.firecontrol.FireControlSolver;
import com.yourname.radaraddon.fleet.FleetLaunch;
import com.yourname.radaraddon.fleet.FleetRound;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import rbasamoyai.createbigcannons.munitions.big_cannon.FuzedBigCannonProjectile;

/**
 * The ship AI's virtual weapons (SH-1, user 10-27 "全部虚空弹"): rounds are made out of nothing above the deck, nothing on the hull is
 * loaded or spent.
 * <ul>
 * <li>{@link #gun}: CBC HE shells with an impact fuze (as MiluStrikeCannon), FireControlSolver's CBC solution against the target's motion
 * (charge = ShipLoadout.gunSpeed blocks/tick, gravity -0.05, drag 0.01), a little DISPERSION; held while a campaign hull is in the line of
 * fire (CampaignGepardGun.friendlyInLine). The shells carry CampaignSource: CampaignCbcHits never credits them to a player and they stop on
 * campaign armour.</li>
 * <li>{@link #missiles}: fleet rounds (FleetLaunch, the fleet launcher's own entity and launch) straight up off the deck tipped toward the
 * target, {@code target_ship} written before the spawn so MissileGuidanceSystem radar-guides them to that VS hull (anti-ship at a ship,
 * surface-to-air at an aircraft). The rack position is the hull's middle: the launch context names this hull, so CampaignEvents.joined
 * lets them through (CampaignAiPilots.flies) and nothing is debited.</li>
 * </ul>
 * Top-level class.
 */
final class ShipWeapons {
	static final double GRAVITY = -0.05, DRAG = 0.01, DISPERSION = Math.toRadians(0.25), DECK = 2.0, MUZZLE_OUT = 0.3, TIP = 0.35;
	static final int MAX_TICKS = 400;
	static final ResourceLocation HE = new ResourceLocation("createbigcannons", "he_shell");
	static final ResourceLocation IMPACT = new ResourceLocation("createbigcannons", "impact_fuze");

	private ShipWeapons() {
	}

	/** One salvo of {@code n} shells at the target; null when fired, else why not. */
	static String gun(ServerLevel l, AABB hull, Vec3 ownVel, ShipTarget t, ShipLoadout lo, long source, int n) {
		Vec3 muzzle = muzzle(hull, t.pos);
		// solveCbc: gun velocity in blocks/tick (added to the muzzle velocity), target velocity in m/s (lead = vel * tof seconds)
		FireControlSolution s = FireControlSolver.solveCbc(muzzle, ownVel.scale(1 / 20.0), t.pos, t.vel, lo.gunSpeed,
				GRAVITY, DRAG, false, MAX_TICKS);
		if (s == null || !s.ok()) return "无弹道解" + (s == null ? "" : "（" + s.failReason() + "）");
		if (CampaignGepardGun.friendlyInLine(l, muzzle, t.pos, t.shipId)) return "射线上有己方船";
		EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(HE);
		if (type == null) return "没有 CBC 榴弹";
		Vec3 dir = FireControlSolver.aimDirection(s.yawDeg(), s.pitchDeg());
		int fired = 0;
		for (int i = 0; i < n; i++) {
			Vec3 d = jitter(l, dir);
			Entity shell = type.create(l);
			if (shell == null) continue;
			Vec3 vel = d.scale(lo.gunSpeed).add(ownVel.scale(1 / 20.0));
			shell.setPos(muzzle.x, muzzle.y, muzzle.z);
			shell.setNoGravity(false);
			ItemStack fuze = fuze();
			if (shell instanceof FuzedBigCannonProjectile f && !fuze.isEmpty()) f.setFuze(fuze);
			shell.setDeltaMovement(vel);
			shell.setYRot((float) Math.toDegrees(Math.atan2(-vel.x, vel.z)));
			shell.setXRot((float) Math.toDegrees(-Math.atan2(vel.y, Math.sqrt(vel.x * vel.x + vel.z * vel.z))));
			call(shell, "setOrientation", Vec3.class, d);
			call(shell, "setChargePower", float.class, 8.0F);
			shell.getPersistentData().putLong("CampaignSource", source);
			if (!l.addFreshEntity(shell)) continue;
			WeaponFlightChunkSupport.pulse(l, shell);
			fired++;
		}
		if (fired == 0) return "炮弹生成失败";
		CampaignGepardGun.effects(l, muzzle, dir);
		return null;
	}

	/** Up to {@code n} fleet rounds of {@code round} at the VS hull {@code target}; the number launched. */
	static int missiles(ServerLevel l, AABB hull, BlockPos rack, long sid, long target, String round, int n) {
		FleetRound r;
		try {
			r = FleetRound.valueOf(round);
		} catch (IllegalArgumentException e) {
			return 0;
		}
		Object ts = com.yourname.radaraddon.vs2.VsPhysics.shipById(l, target);
		Vec3 tp = ts == null ? null : com.yourname.radaraddon.vs2.VsPhysics.worldPos(ts);
		if (tp == null || rack == null) return 0;
		Vec3 c = hull.getCenter(), flat = new Vec3(tp.x - c.x, 0, tp.z - c.z);
		Vec3 u = flat.lengthSqr() < 1.0e-6 ? new Vec3(0, 0, 1) : flat.normalize(), side = new Vec3(u.z, 0, -u.x);
		Vec3 dir = new Vec3(u.x * TIP, 1, u.z * TIP).normalize();
		int launched = 0;
		for (int i = 0; i < n; i++) {
			Projectile p = FleetLaunch.create(l, r);
			if (p == null) continue;
			p.getPersistentData().putLong("target_ship", target);
			p.getPersistentData().putLong("radaraddon_host_ship", sid);
			Vec3 at = new Vec3(c.x, hull.maxY + DECK + 1, c.z).add(side.scale((i - (n - 1) / 2.0) * 4));
			if (FleetLaunch.spawn(l, p, rack, at, dir)) launched++;
		}
		return launched;
	}

	/** Above the deck, a little out toward the target: the shell leaves clear of the superstructure. */
	static Vec3 muzzle(AABB hull, Vec3 target) {
		Vec3 c = hull.getCenter();
		Vec3 flat = new Vec3(target.x - c.x, 0, target.z - c.z);
		double half = Math.min(hull.getXsize(), hull.getZsize()) / 2 * MUZZLE_OUT;
		Vec3 out = flat.lengthSqr() < 1.0e-6 ? Vec3.ZERO : flat.normalize().scale(half);
		return new Vec3(c.x + out.x, hull.maxY + DECK, c.z + out.z);
	}

	private static Vec3 jitter(ServerLevel l, Vec3 d) {
		Vec3 a = Math.abs(d.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
		Vec3 p = d.cross(a).normalize(), q = d.cross(p).normalize();
		double e1 = l.random.nextGaussian() * DISPERSION, e2 = l.random.nextGaussian() * DISPERSION;
		return d.add(p.scale(e1)).add(q.scale(e2)).normalize();
	}

	private static ItemStack fuze() {
		Item impact = ForgeRegistries.ITEMS.getValue(IMPACT);
		return impact == null ? ItemStack.EMPTY : new ItemStack(impact);
	}

	/** CBC builds differ in which setters they expose; a missing one only costs that setting. */
	private static void call(Object target, String name, Class<?> arg, Object value) {
		try {
			target.getClass().getMethod(name, arg).invoke(target, value);
		} catch (ReflectiveOperationException | RuntimeException ignored) {
		}
	}
}
