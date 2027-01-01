package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.cannon.naval.NavalGunFxKinds;
import com.yourname.radaraddon.cannon.naval.NavalRecoilAnimState;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.network.NavalGunFxPacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 巨炮表现客户端（NG-D2/D3）。顶层类，禁止内部类型。收 {@link NavalGunFxPacket}：
 * <ul>
 * <li>开火：炮口焰 3 tick、烟环、贴水冲击尘；炮管后坐复进（记 {@link NavalRecoilAnimState}）；
 * 炮声近/中/远三层只放一层、按 340 m/s 延迟、类别 BLOCKS；抖屏随声波到达，近 20 格满强度、160 格到 0，只走这一套。</li>
 * <li>落水：HE 粗矮水柱、AP 细高水柱。命中：HE 火球、AP 舱内爆火球+火花、AP 碎裂/穿板火花。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class NavalGunFxClient {

	static final int WHAT_SOUND = 0;
	static final int WHAT_SHAKE = 1;
	static final int WHAT_FLASH = 2;
	private static final int MAX_PENDING = 256;
	private static final List<NavalGunFxPending> PENDING = new ArrayList<>();

	private NavalGunFxClient() {}

	public static void handle(NavalGunFxPacket p) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null || p == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
		double dist = Math.sqrt(cam.distanceToSqr(p.x, p.y, p.z));
		if (dist <= 256) com.yourname.radaraddon.weather.client.WonderAtmosphereClient.combat();
		long now = level.getGameTime();
		switch (p.kind) {
			case NavalGunFxKinds.FIRE -> fire(level, p, dist, now);
			case NavalGunFxKinds.SPLASH_HE, NavalGunFxKinds.SPLASH_AP -> splash(level, p, dist, now);
			case NavalGunFxKinds.IMPACT_HE, NavalGunFxKinds.IMPACT_AP, NavalGunFxKinds.SPARK_AP -> impact(level, p, dist);
			default -> {
			}
		}
	}

	private static void fire(ClientLevel level, NavalGunFxPacket p, double dist, long now) {
		NavalRecoilAnimState.fired(p.entity, now);
		if (dist < NavalGunFxKinds.VISUAL_RANGE) {
			flash(level, p.x, p.y, p.z, p.dx, p.dy, p.dz, 1.0F);
			queue(new NavalGunFxPending(now + 1, WHAT_FLASH, p.kind, 0, p.x, p.y, p.z, p.dx, p.dy, p.dz, 0.6F));
			queue(new NavalGunFxPending(now + 2, WHAT_FLASH, p.kind, 0, p.x, p.y, p.z, p.dx, p.dy, p.dz, 0.3F));
			smokeRing(level, p);
			waterDust(level, p);
		}
		long delay = NavalGunFxKinds.soundDelayTicks(dist);
		int layer = NavalGunFxKinds.soundLayer(dist);
		queue(new NavalGunFxPending(now + delay, WHAT_SOUND, p.kind, layer, p.x, p.y, p.z, p.dx, p.dy, p.dz, 1.0F));
		float shake = (float) NavalGunFxKinds.shakeFactor(dist);
		if (shake > 0.0F) {
			queue(new NavalGunFxPending(now + delay, WHAT_SHAKE, p.kind, 0, p.x, p.y, p.z, 0, 0, 0, shake));
		}
	}

	private static void flash(ClientLevel level, double x, double y, double z, float dx, float dy, float dz, float k) {
		RandomSource r = level.random;
		Vec3 d = new Vec3(dx, dy, dz);
		Vec3 m = new Vec3(x, y, z).add(d.scale(1.5));
		if (k >= 0.99F) {
			level.addParticle(ParticleTypes.FLASH, true, m.x, m.y, m.z, 0, 0, 0);
		}
		int n = Math.max(4, (int) (28 * k));
		for (int i = 0; i < n; i++) {
			double s = 0.6 + r.nextDouble() * 1.6;
			double jx = (r.nextDouble() - 0.5) * 0.35, jy = (r.nextDouble() - 0.5) * 0.35, jz = (r.nextDouble() - 0.5) * 0.35;
			level.addParticle(ParticleTypes.FLAME, true, m.x, m.y, m.z, (d.x + jx) * s, (d.y + jy) * s, (d.z + jz) * s);
		}
	}

	/** 炮口前 3 格一圈向外扩的烟环，垂直于炮口方向。 */
	private static void smokeRing(ClientLevel level, NavalGunFxPacket p) {
		Vec3 d = new Vec3(p.dx, p.dy, p.dz);
		Vec3 c = new Vec3(p.x, p.y, p.z).add(d.scale(3.0));
		Vec3 a = Math.abs(d.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
		Vec3 u = d.cross(a).normalize();
		Vec3 v = d.cross(u).normalize();
		int n = 28;
		for (int i = 0; i < n; i++) {
			double t = Math.PI * 2 * i / n;
			Vec3 o = u.scale(Math.cos(t)).add(v.scale(Math.sin(t)));
			Vec3 at = c.add(o.scale(1.2));
			Vec3 vel = o.scale(0.18).add(d.scale(0.12));
			level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, at.x, at.y, at.z, vel.x, vel.y, vel.z);
		}
		for (int i = 0; i < 10; i++) {
			Vec3 at = c.add(d.scale(level.random.nextDouble() * 4.0));
			level.addParticle(ParticleTypes.LARGE_SMOKE, true, at.x, at.y, at.z, d.x * 0.25, d.y * 0.25 + 0.02, d.z * 0.25);
		}
	}

	/** 炮口离水面 8 格内：冲击波在水面吹出一圈白沫。 */
	private static void waterDust(ClientLevel level, NavalGunFxPacket p) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		double surface = Double.NaN;
		for (int i = 1; i <= 8; i++) {
			pos.set(p.x, p.y - i, p.z);
			if (level.getFluidState(pos).is(FluidTags.WATER)) {
				surface = pos.getY() + 1.0;
				break;
			}
			if (!level.getBlockState(pos).isAir() && !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
				break;
			}
		}
		if (Double.isNaN(surface)) {
			return;
		}
		RandomSource r = level.random;
		for (int i = 0; i < 36; i++) {
			double t = r.nextDouble() * Math.PI * 2;
			double rad = 1.0 + r.nextDouble() * 2.0;
			double vx = Math.cos(t) * (0.35 + r.nextDouble() * 0.3) + p.dx * 0.3;
			double vz = Math.sin(t) * (0.35 + r.nextDouble() * 0.3) + p.dz * 0.3;
			level.addParticle(ParticleTypes.CLOUD, true, p.x + Math.cos(t) * rad, surface + 0.1, p.z + Math.sin(t) * rad,
					vx, 0.02, vz);
			if (i % 3 == 0) {
				level.addParticle(ParticleTypes.SPLASH, true, p.x + Math.cos(t) * rad, surface + 0.1,
						p.z + Math.sin(t) * rad, vx * 0.5, 0.3, vz * 0.5);
			}
		}
	}

	private static void splash(ClientLevel level, NavalGunFxPacket p, double dist, long now) {
		boolean he = p.kind == NavalGunFxKinds.SPLASH_HE;
		RandomSource r = level.random;
		double radius = he ? 2.6 : 0.9;
		double rise = he ? 1.1 : 1.9;
		int n = he ? 70 : 45;
		for (int i = 0; i < n; i++) {
			double t = r.nextDouble() * Math.PI * 2;
			double rad = radius * Math.sqrt(r.nextDouble());
			double vy = rise * (0.55 + r.nextDouble() * 0.45);
			double out = he ? 0.12 : 0.04;
			level.addParticle(ParticleTypes.CLOUD, true, p.x + Math.cos(t) * rad, p.y, p.z + Math.sin(t) * rad,
					Math.cos(t) * out, vy, Math.sin(t) * out);
			if (i % 2 == 0) {
				level.addParticle(ParticleTypes.SPLASH, true, p.x + Math.cos(t) * rad, p.y + vy * 2, p.z + Math.sin(t) * rad,
						0, vy * 0.6, 0);
			}
		}
		queue(new NavalGunFxPending(now + NavalGunFxKinds.soundDelayTicks(dist), WHAT_SOUND, p.kind, 0,
				p.x, p.y, p.z, 0, 0, 0, he ? 1.0F : 0.7F));
	}

	private static void impact(ClientLevel level, NavalGunFxPacket p, double dist) {
		if (dist > NavalGunFxKinds.VISUAL_RANGE) {
			return;
		}
		RandomSource r = level.random;
		boolean fireball = p.kind != NavalGunFxKinds.SPARK_AP;
		boolean sparks = p.kind != NavalGunFxKinds.IMPACT_HE;
		if (fireball) {
			int n = p.kind == NavalGunFxKinds.IMPACT_HE ? 48 : 30;
			double s = p.kind == NavalGunFxKinds.IMPACT_HE ? 0.55 : 0.4;
			for (int i = 0; i < n; i++) {
				Vec3 v = new Vec3(r.nextGaussian(), r.nextGaussian() + 0.4, r.nextGaussian()).normalize().scale(s * (0.4 + r.nextDouble()));
				level.addParticle(ParticleTypes.FLAME, true, p.x, p.y, p.z, v.x, v.y, v.z);
				if (i % 3 == 0) {
					level.addParticle(ParticleTypes.LAVA, true, p.x, p.y, p.z, 0, 0, 0);
				}
			}
		}
		if (sparks) {
			Vec3 d = new Vec3(p.dx, p.dy, p.dz);
			for (int i = 0; i < 26; i++) {
				Vec3 v = d.scale(0.6).add(r.nextGaussian() * 0.5, r.nextGaussian() * 0.5 + 0.2, r.nextGaussian() * 0.5);
				level.addParticle(ParticleTypes.ELECTRIC_SPARK, true, p.x, p.y, p.z, v.x, v.y, v.z);
				if (i % 2 == 0) {
					level.addParticle(ParticleTypes.CRIT, true, p.x, p.y, p.z, v.x * 1.4, v.y * 1.4, v.z * 1.4);
				}
			}
		}
	}

	private static void queue(NavalGunFxPending e) {
		synchronized (PENDING) {
			if (PENDING.size() < MAX_PENDING) {
				PENDING.add(e);
			}
		}
	}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		long now = level.getGameTime();
		List<NavalGunFxPending> due = new ArrayList<>();
		synchronized (PENDING) {
			if (PENDING.isEmpty()) {
				return;
			}
			Iterator<NavalGunFxPending> it = PENDING.iterator();
			while (it.hasNext()) {
				NavalGunFxPending e = it.next();
				if (e.due() <= now) {
					due.add(e);
					it.remove();
				} else if (e.due() - now > 1200) {
					it.remove();
				}
			}
		}
		for (NavalGunFxPending e : due) {
			try {
				run(level, e);
			} catch (Throwable ignored) {
			}
		}
	}

	private static void run(ClientLevel level, NavalGunFxPending e) {
		switch (e.what()) {
			case WHAT_SOUND -> sound(level, e);
			case WHAT_SHAKE -> ClientRecoilHandler.triggerScreenShake(NavalGunFxKinds.SHAKE_MAX * e.f(),
					Math.max(8, Math.round(NavalGunFxKinds.SHAKE_TICKS_MAX * e.f())));
			case WHAT_FLASH -> flash(level, e.x(), e.y(), e.z(), e.dx(), e.dy(), e.dz(), e.f());
			default -> {
			}
		}
	}

	/** 只放一层；类别 BLOCKS；不再叠 notify。近/中层用近距开火素材，远层用独立远距素材（10-29 Squad 44）。 */
	private static void sound(ClientLevel level, NavalGunFxPending e) {
		if (e.kind() == NavalGunFxKinds.FIRE) {
			int layer = e.layer();
			SoundEvent ev = layer == NavalGunFxKinds.LAYER_FAR ? ModSounds.NAVAL_CANNON_FIRE_FAR.get()
					: ModSounds.NAVAL_CANNON_FIRE.get();
			float pitch = NavalGunFxKinds.layerPitch(layer) + (level.random.nextFloat() - 0.5F) * 0.06F;
			level.playLocalSound(e.x(), e.y(), e.z(), ev, SoundSource.BLOCKS, NavalGunFxKinds.layerVolume(layer), pitch, false);
			return;
		}
		boolean he = e.kind() == NavalGunFxKinds.SPLASH_HE;
		// SFX-HIT-1 M2: with the new sounds on, the water entry is heard from the onImpactFluid event only; this is the fallback
		if (!HitSfxClientConfig.enabled()) level.playLocalSound(e.x(), e.y(), e.z(), SoundEvents.GENERIC_SPLASH, SoundSource.BLOCKS,
				he ? 4.0F : 2.5F, he ? 0.55F : 0.8F, false);
	}

	@SubscribeEvent
	public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
		synchronized (PENDING) {
			PENDING.clear();
		}
		NavalRecoilAnimState.clear();
	}
}
