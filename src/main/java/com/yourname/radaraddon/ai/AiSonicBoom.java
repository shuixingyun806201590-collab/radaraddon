package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.init.ModParticles;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * 战斗机音爆：2000 格内直发冲击环/白烟/分档音爆包。顶层类，勿写内部类型。
 */
public final class AiSonicBoom {

	public static final double SEE = 2000.0;

	private AiSonicBoom() {
	}

	public static void play(ServerLevel sl, Object ship) {
		Vec3 pos = ship == null ? null : VS2ReflectionHelper.getRawPositionInWorld(ship);
		if (pos == null && ship != null) {
			pos = VS2ReflectionHelper.getShipPos(ship);
		}
		Vec3 vel = ship == null ? null : VS2ReflectionHelper.getShipVelocity(ship);
		play(sl, pos, vel);
	}

	public static void play(ServerLevel sl, Vec3 pos, Vec3 vel) {
		if (sl == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		if (pos == null || !Double.isFinite(pos.x)) {
			return;
		}
		Vec3 dir = vel != null && vel.lengthSqr() > 1.0e-6 ? vel.normalize() : new Vec3(0.0, 0.0, 1.0);
		Vec3 shock = pos.add(dir.scale(8.0));
		SimpleParticleType ring = ModParticles.WARIUM_SHOCK_RING.get();
		SimpleParticleType vapor = ModParticles.SONIC_BOOM_VAPOR.get();
		if (ring == null) {
			return;
		}
		double r2 = SEE * SEE;
		for (ServerPlayer player : sl.players()) {
			if (player == null || player.connection == null) {
				continue;
			}
			double d2 = player.distanceToSqr(pos.x, pos.y, pos.z);
			if (d2 > r2) {
				continue;
			}
			double dist = Math.sqrt(d2);
			player.connection.send(new ClientboundLevelParticlesPacket(
					ring, true, shock.x, shock.y, shock.z, 1.0f, 0.0f, 0.0f, 1.0f, 0));
			if (vapor != null && dist < 480.0) {
				for (int i = 0; i < 8; i++) {
					double t = (i + 1) / 8.0;
					double s = -t * 14.0;
					double size = 7.0 + t * 12.0;
					player.connection.send(new ClientboundLevelParticlesPacket(
							vapor, true,
							pos.x + dir.x * s, pos.y + dir.y * s, pos.z + dir.z * s,
							(float) size, 0.0f, 0.0f, 1.0f, 0));
				}
			}
			net.minecraftforge.registries.RegistryObject<SoundEvent> reg;
			float vol;
			if (dist < 72.0) {
				reg = ModSounds.SONIC_BOOM_NEAR;
				vol = 1.15f;
			} else if (dist < 280.0) {
				reg = ModSounds.SONIC_BOOM_MID;
				vol = 0.95f;
			} else {
				reg = ModSounds.SONIC_BOOM_FAR;
				vol = 0.88f;
			}
			if (reg != null && reg.get() != null) {
				player.connection.send(new ClientboundSoundPacket(
						reg.getHolder().orElseGet(() -> net.minecraft.core.Holder.direct(reg.get())),
						SoundSource.WEATHER,
						pos.x, pos.y, pos.z, vol, 0.97f, sl.getRandom().nextLong()));
			}
		}
	}
}
