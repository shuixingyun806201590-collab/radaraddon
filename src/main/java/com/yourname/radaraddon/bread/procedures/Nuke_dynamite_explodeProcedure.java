package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.BlockPos;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandSource;

import com.yourname.radaraddon.bread.network.MianbaosModernwarfareModVariables;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.munitions.NukeDetonationGuard;
import com.yourname.radaraddon.munitions.WeaponSpectacle;
import com.yourname.radaraddon.vs2.VsShipCache;

import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public class Nuke_dynamite_explodeProcedure {
	private static final double FLASH_RANGE = 4000.0;
	private static final double HEAR_RANGE = 4000.0;
    public static void execute(LevelAccessor world,double x,double y,double z){execute(world,x,y,z,false,null,false);}
    public static void executeAirbomb(LevelAccessor world,double x,double y,double z){execute(world,x,y,z,true,null,false);}
    public static void execute(LevelAccessor world,double x,double y,double z,boolean announceDrop){execute(world,x,y,z,announceDrop,null,false);}
    public static void execute(LevelAccessor world,double x,double y,double z,Entity source){execute(world,x,y,z,false,source==null?null:source.getUUID(),false);}
    /** The ground-attack AI's nuke (GA-7, AiNukeTag) blasts the same but is not announced. */
    public static void executeAirbomb(LevelAccessor world,double x,double y,double z,Entity source){execute(world,x,y,z,!com.yourname.radaraddon.munitions.AiNukeTag.ai(source),source==null?null:source.getUUID(),false);}
    public static void execute(LevelAccessor world,double x,double y,double z,boolean announceDrop,java.util.UUID eventId,boolean guaranteedKill){
        if(!(world instanceof ServerLevel sl)||!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z))return;
        java.util.UUID id=eventId==null?java.util.UUID.randomUUID():eventId;
        if(!com.yourname.radaraddon.destruction.WeaponDestructionService.get(sl).claimTerminal(id))return;
        // This contract takes a world-space blast point. Storage-space hits are converted by their caller.

		double particleRadius = 0;
		double fromZ = 0;
		double angle = 0;
		double particleAmount = 0;
		double fromX = 0;
		double fromY = 0;
		double t = 0;
		double t2 = 0;
		double t3 = 0;
		NukeDetonationGuard.ensureBlastChunks(sl, x, z);

		{
			final Vec3 _center = new Vec3(x, y, z);
			List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(200 / 2d), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
			for (Entity entityiterator : _entfound) {
				entityiterator.hurt(guaranteedKill ? sl.damageSources().genericKill() : new DamageSource(world.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.EXPLOSION)), guaranteedKill ? Float.MAX_VALUE : 1000);
			}
		}
		{
			final Vec3 _center = new Vec3(x, y, z);
			List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(400 / 2d), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
			for (Entity entityiterator : _entfound) {
				entityiterator.setSecondsOnFire(10);
			}
		}
		if (announceDrop) {
			Component drop = Component.literal("有人投下了核炸弹");
			for (ServerPlayer p : sl.players()) {
				p.sendSystemMessage(drop);
			}
		}
		flashNearbyPlayers(sl, x, y, z);
		playHearFalloff(sl, x, y, z);
		sendVisibleBurst(sl, x, y, z);
		WeaponSpectacle.broadcast(sl, x, y, z, WeaponSpectacle.NUKE);
		particleAmount = 110;
		particleRadius = 28;
		for (int index0 = 0; index0 < (int) particleAmount; index0++) {
			cmd(world, x + Mth.nextDouble(RandomSource.create(), -1, 1) * particleRadius,
					y - 5 + Mth.nextDouble(RandomSource.create(), -0.5, 0.8) * particleRadius,
					z + Mth.nextDouble(RandomSource.create(), -1, 1) * particleRadius,
					"particle radaraddon:nukeexplosion_1 ~ ~ ~ 0 15 0 0.1 0 force");
			cmd(world, x + Mth.nextDouble(RandomSource.create(), -1, 1) * 16,
					y - 5 + Mth.nextDouble(RandomSource.create(), -0.5, 0.7) * 15,
					z + Mth.nextDouble(RandomSource.create(), -1, 1) * 16,
					"particle radaraddon:nukeexplosion_3 ~ ~ ~ 0 13 0 0.1 0 force");
			cmd(world, x + Mth.nextDouble(RandomSource.create(), -1, 1) * 22,
					y + Mth.nextDouble(RandomSource.create(), -2, 8),
					z + Mth.nextDouble(RandomSource.create(), -1, 1) * 22,
					"particle radaraddon:nukeexplosion_2 ~ ~ ~ 0 8 0 0.12 0 force");
		}
		for (int index1 = 0; index1 < 18; index1++) {
			cmd(world, x + Mth.nextDouble(RandomSource.create(), -2, 2), y, z + Mth.nextDouble(RandomSource.create(), -2, 2),
					"particle radaraddon:nukeexplosion_3 ~ ~ ~ 0 " + t + " 0 0.1 0 force");
			t = t + 1;
		}
		for (int index2 = 0; index2 < 80; index2++) {
			cmd(world, x + Mth.nextDouble(RandomSource.create(), -1, 1) * t3, (y + 20) - t2, z + Mth.nextDouble(RandomSource.create(), -1, 1) * t3,
					"particle radaraddon:nukeexplosion_1 ~ ~ ~ 0 -1 0 0.1 0 force");
			t2 = t2 + 0.45;
			t3 = t3 + 0.55;
		}
		cmd(world, x, y + Mth.nextInt(RandomSource.create(), 0, 5), z,
				"particle radaraddon:nukesmoke_2 ~ ~ ~ 36 -6 36 0.12 120 force");
		cmd(world, x, y + 18, z, "particle radaraddon:nukesmoke_2 ~ ~ ~ 22 -3 22 0.08 80 force");
		cmd(world, x, y + 40, z, "particle radaraddon:nukesmoke_3 ~ ~ ~ 18 4 18 0.06 70 force");
		cmd(world, x, y + 2, z, "particle radaraddon:rotor_dust ~ ~ ~ 28 2 28 0.08 90 force");
		cmd(world, x, y + 1, z, "particle radaraddon:scorchedstonesmokeparticle ~ ~ ~ 20 1 20 0.2 50 force");
		for (int index3 = 0; index3 < 96; index3++) {
			fromX = x + Math.cos(angle) * Mth.nextInt(RandomSource.create(), 40, 70);
			fromY = y;
			fromZ = z + Math.sin(angle) * Mth.nextInt(RandomSource.create(), 40, 70);
			cmd(world, fromX + Mth.nextInt(RandomSource.create(), -8, 8), fromY + 50 + Mth.nextInt(RandomSource.create(), -5, 8),
					fromZ + Mth.nextInt(RandomSource.create(), -8, 8),
					"particle radaraddon:nukesmoke_1 ~ ~ ~ " + Math.cos(angle) * 12 + " " + Mth.nextDouble(RandomSource.create(), -0.25, 0.25) + " "
							+ Math.sin(angle) * 12 + " 0.8 0 force");
			cmd(world, fromX + Mth.nextInt(RandomSource.create(), -8, 8), fromY + 5 + Mth.nextInt(RandomSource.create(), -5, 5),
					fromZ + Mth.nextInt(RandomSource.create(), -8, 8),
					"particle radaraddon:nukesmoke_1 ~ ~ ~ " + Math.cos(angle) * 18 + " " + Mth.nextDouble(RandomSource.create(), -0.25, 0.25) + " "
							+ Math.sin(angle) * 18 + " 0.8 0 force");
			cmd(world, fromX + Mth.nextInt(RandomSource.create(), -6, 6), fromY + 2, fromZ + Mth.nextInt(RandomSource.create(), -6, 6),
					"particle radaraddon:nukesmoke_3 ~ ~ ~ " + Math.cos(angle) * 8 + " 0.4 " + Math.sin(angle) * 8 + " 0.5 0 force");
			cmd(world, fromX, fromY + 1, fromZ,
					"particle radaraddon:rotor_dust ~ ~ ~ " + Math.cos(angle) * 6 + " 0.8 " + Math.sin(angle) * 6 + " 0.35 2 force");
			angle = angle + 0.06544985;
		}
	}

	/** 实体已自行引爆后，Guard 不再补爆。 */
    public static boolean recentlyExploded(ServerLevel level,java.util.UUID id){
        return com.yourname.radaraddon.destruction.WeaponDestructionService.get(level).completed(id);
    }

	private static void flashNearbyPlayers(ServerLevel sl, double x, double y, double z) {
		Vec3 at = new Vec3(x, y, z);
		double flashR2 = FLASH_RANGE * FLASH_RANGE;
		double fogR2 = 300.0 * 300.0;
		double shakeR2 = 400.0 * 400.0;
		for (ServerPlayer player : sl.players()) {
			double d2 = player.distanceToSqr(at);
			if (d2 > flashR2) continue;
			player.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null).ifPresent(cap -> {
				cap.flashed = true;
				cap.flash_time = 255;
				if (d2 <= shakeR2) {
					cap.camera_shake = true;
					cap.camera_shake_time = 400;
					cap.nuclear_camera_shake = true;
				}
				if (d2 <= fogR2) {
					cap.nuke_fog = true;
					cap.nuke_fog_time = 60;
				}
				cap.syncPlayerVariables(player);
			});
			sl.sendParticles(player, ParticleTypes.FLASH, true, x, y + 1.0, z, 16, 2.0, 1.2, 2.0, 0);
		}
	}

	/** 直发到玩家客户端，避免 VS 船上 particle 命令看不见。 */
	private static void sendVisibleBurst(ServerLevel sl, double x, double y, double z) {
		Vec3 at = new Vec3(x, y, z);
		double r2 = FLASH_RANGE * FLASH_RANGE;
		SimpleParticleType p1 = MianbaosModernwarfareModParticleTypes.NUKEEXPLOSION_1.get();
		SimpleParticleType p2 = MianbaosModernwarfareModParticleTypes.NUKEEXPLOSION_2.get();
		SimpleParticleType p3 = MianbaosModernwarfareModParticleTypes.NUKEEXPLOSION_3.get();
		SimpleParticleType smoke = MianbaosModernwarfareModParticleTypes.NUKESMOKE_2.get();
		for (ServerPlayer player : sl.players()) {
			if (player.distanceToSqr(at) > r2) continue;
			sl.sendParticles(player, ParticleTypes.EXPLOSION_EMITTER, true, x, y + 1.0, z, 3, 1.5, 0.8, 1.5, 0);
			if (p1 != null) sl.sendParticles(player, p1, true, x, y + 1.0, z, 10, 5.0, 8.0, 5.0, 0.12);
			if (p2 != null) sl.sendParticles(player, p2, true, x, y + 3.0, z, 8, 4.0, 6.0, 4.0, 0.1);
			if (p3 != null) sl.sendParticles(player, p3, true, x, y + 2.0, z, 8, 4.0, 6.0, 4.0, 0.1);
			if (smoke != null) sl.sendParticles(player, smoke, true, x, y + 10.0, z, 18, 10.0, 12.0, 10.0, 0.06);
		}
	}

	/**
	 * 原版 playSound 只按 volume×16 通知玩家（约 800 格）。这里按人发包，
	 * 近处用真实爆心，远处把声源拉到耳边 4 格并按距离衰减音量。
	 */
	private static void playHearFalloff(ServerLevel sl, double x, double y, double z) {
		SoundEvent snd = null;
		Holder<SoundEvent> holder = null;
		try {
			holder = MianbaosModernwarfareModSounds.NUKE_EXPLODE.getHolder()
					.orElseGet(() -> Holder.direct(MianbaosModernwarfareModSounds.NUKE_EXPLODE.get()));
			snd = holder.value();
		} catch (Throwable ignored) {
		}
		if (snd == null) {
			snd = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon", "nuke_explode"));
			if (snd == null) return;
			holder = Holder.direct(snd);
		}
		Vec3 at = new Vec3(x, y, z);
		double hear2 = HEAR_RANGE * HEAR_RANGE;
		float pitch = (float) Mth.nextDouble(sl.getRandom(), 0.7, 1.0);
		long seed = sl.getRandom().nextLong();
		for (ServerPlayer player : sl.players()) {
			double d2 = player.distanceToSqr(at);
			if (d2 > hear2) continue;
			double dist = Math.sqrt(d2);
			Vec3 playAt;
			float vol;
			if (dist <= 48.0) {
				playAt = at;
				vol = 8.0f;
			} else {
				Vec3 eye = player.getEyePosition();
				Vec3 dir = at.subtract(eye);
				double len = dir.length();
				playAt = len < 1.0e-4 ? eye : eye.add(dir.scale(4.0 / len));
				double linear = Math.max(0.0, 1.0 - dist / HEAR_RANGE);
				vol = (float) Mth.clamp(linear, 0.18, 1.2);
			}
			player.connection.send(new ClientboundSoundPacket(
					holder, SoundSource.WEATHER, playAt.x, playAt.y, playAt.z, vol, pitch, seed));
		}
	}

	private static void cmd(LevelAccessor world, double x, double y, double z, String command) {
		if (!(world instanceof ServerLevel level) || level.getServer() == null) return;
		level.getServer().getCommands().performPrefixedCommand(
				new CommandSourceStack(CommandSource.NULL, new Vec3(x, y, z), Vec2.ZERO, level, 4, "",
						Component.literal(""), level.getServer(), null).withSuppressedOutput(),
				command);
	}
}
