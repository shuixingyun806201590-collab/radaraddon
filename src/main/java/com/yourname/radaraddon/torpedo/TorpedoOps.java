package com.yourname.radaraddon.torpedo;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.RadarAddonLog;
import com.yourname.radaraddon.bread.block.entity.HighexplosiveguidedtorpedoblockBlockEntity;
import com.yourname.radaraddon.bread.entity.HighexplosiveguidedtorpedotansheEntity;
import com.yourname.radaraddon.bread.entity.HighexplosivetorpedotansheEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.network.MianbaosModernwarfareModVariables;
import com.yourname.radaraddon.bread.procedures.AgmVsBlastHelper;
import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import com.yourname.radaraddon.munitions.WeaponSpectacle;
import com.yourname.radaraddon.sonar.SonarHoming;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;

/**
 * 鱼雷发射 / 装填 / 起爆。管体可反复装填，不再把整根管打成空气。
 */
public final class TorpedoOps {
	public static final String NBT_GUIDED = "radar_torp_guided";
	public static final String NBT_BOOM = "radar_torp_boom";
	public static final String NBT_LAST_FIRE = "radar_torp_last_fire";
	public static final String NBT_RS = "radar_torp_rs";
	public static final float POWER = TaovHeBlast.TORPEDO_POWER;
	public static final float ENTITY_DAMAGE = 48.0F;
	public static final int FIRE_INTERVAL = 30;
	public static final int LIFE_TICKS = 1200;

	private TorpedoOps() {}

	public static boolean isGuidedAmmo(ItemStack stack) {
		return stack != null && !stack.isEmpty()
				&& stack.getItem() == MianbaosModernwarfareModItems.HIGHEXPLOSIVEGUIDEDTORPEDOITEM.get();
	}

	public static boolean isDumbAmmo(ItemStack stack) {
		return stack != null && !stack.isEmpty()
				&& stack.getItem() == MianbaosModernwarfareModItems.HIGHEXPLOSIVETORPEDOITEM.get();
	}

	public static boolean isTorpedoAmmo(ItemStack stack) {
		return isGuidedAmmo(stack) || isDumbAmmo(stack);
	}

	public static boolean isGuidedTube(BlockState state) {
		return state != null && state.getBlock() == MianbaosModernwarfareModBlocks.HIGHEXPLOSIVEGUIDEDTORPEDOBLOCK.get();
	}

	public static boolean isDumbTube(BlockState state) {
		return state != null && state.getBlock() == MianbaosModernwarfareModBlocks.HIGHEXPLOSIVETORPEDOBLOCK.get();
	}

	public static boolean insertIntoTube(Level level, BlockPos pos, Player player, InteractionHand hand) {
		if (level == null || pos == null || player == null) return false;
		ItemStack stack = player.getItemInHand(hand);
		if (!isTorpedoAmmo(stack)) return false;
		BlockEntity raw = ExistingBlockEntities.get(level, pos);
		if (!(raw instanceof HighexplosiveguidedtorpedoblockBlockEntity be)) return false;
		if (level.isClientSide()) return true;
		int max = Math.min(be.getMaxStackSize(), stack.getMaxStackSize());
		for (int i = 0; i < be.getContainerSize(); i++) {
			ItemStack slot = be.getItem(i);
			if (slot.isEmpty()) {
				ItemStack one = stack.split(1);
				be.setItem(i, one);
				be.setChanged();
				level.sendBlockUpdated(pos, be.getBlockState(), be.getBlockState(), 3);
				tell(player, "鱼雷已装填 " + countAmmo(be));
				return true;
			}
			if (ItemStack.isSameItemSameTags(slot, stack) && slot.getCount() < max) {
				slot.grow(1);
				stack.shrink(1);
				be.setChanged();
				level.sendBlockUpdated(pos, be.getBlockState(), be.getBlockState(), 3);
				tell(player, "鱼雷已装填 " + countAmmo(be));
				return true;
			}
		}
		tell(player, "鱼雷管已满");
		return false;
	}

	public static boolean fireGuidedTube(LevelAccessor world, BlockPos pos) {
		if (!(world instanceof ServerLevel sl) || pos == null) return false;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return false;
		BlockState state = sl.getBlockState(pos);
		if (!isGuidedTube(state)) return false;
		BlockEntity raw = ExistingBlockEntities.get(sl, pos);
		if (!(raw instanceof HighexplosiveguidedtorpedoblockBlockEntity be)) return false;
		long now = sl.getGameTime();
		if (now - be.getPersistentData().getLong(NBT_LAST_FIRE) < FIRE_INTERVAL) return false;
		int ammoSlot = findAmmoSlot(be);
		if (ammoSlot < 0) return false;
		ItemStack ammo = be.getItem(ammoSlot);
		boolean guided = isGuidedAmmo(ammo);
		if (!spawnFromTube(sl, pos, guided, true)) return false;
		ammo.shrink(1);
		be.setItem(ammoSlot, ammo.isEmpty() ? ItemStack.EMPTY : ammo);
		be.getPersistentData().putLong(NBT_LAST_FIRE, now);
		be.setChanged();
		return true;
	}

	public static boolean fireDumbTube(LevelAccessor world, BlockPos pos) {
		if (!(world instanceof ServerLevel sl) || pos == null) return false;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return false;
		BlockState state = sl.getBlockState(pos);
		if (!isDumbTube(state)) return false;
		if (!spawnFromTube(sl, pos, false, false)) return false;
		sl.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
		return true;
	}

	public static boolean tryHandheld(Level level, Player player, InteractionHand hand, boolean guided) {
		if (!(level instanceof ServerLevel sl) || player == null) return false;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return false;
		ItemStack stack = player.getItemInHand(hand);
		if (guided ? !isGuidedAmmo(stack) : !isDumbAmmo(stack)) return false;
		if (!player.isInWater() && !player.isUnderWater()) {
			tell(player, "需要在水里投放，或右键鱼雷管装填");
			return false;
		}
		Vec3 look = player.getViewVector(1.0F);
		Vec3 eye = player.getEyePosition();
		Vec3 spawn = eye.add(look.scale(1.6));
		if (!inWater(sl, spawn)) spawn = player.position().add(look.x, 0.2, look.z);
		AbstractArrow arrow = createArrow(sl, guided);
		if (arrow == null) return false;
		arrow.setPos(spawn.x, spawn.y, spawn.z);
		arrow.shoot(look.x, look.y, look.z, 0.85F, 0.0F);
		BlockPos stampPos = BlockPos.containing(player.getX(), player.getY(), player.getZ());
		if (!finishSpawn(sl, arrow, stampPos, guided, null)) {
			tell(player, "鱼雷生成失败，未消耗弹药");
			return false;
		}
		if (!player.getAbilities().instabuild) stack.shrink(1);
		player.getCooldowns().addCooldown(guided
				? MianbaosModernwarfareModItems.HIGHEXPLOSIVEGUIDEDTORPEDOITEM.get()
				: MianbaosModernwarfareModItems.HIGHEXPLOSIVETORPEDOITEM.get(), 40);
		tell(player, guided ? "制导鱼雷已投放" : "直航鱼雷已投放");
		return true;
	}

	public static void onRedstone(Level world, BlockPos pos, boolean guidedTube) {
		if (world == null || world.isClientSide() || pos == null) return;
		int sig = world.getBestNeighborSignal(pos);
		BlockEntity raw = ExistingBlockEntities.get(world, pos);
		int prev = 0;
		if (raw != null) {
			prev = raw.getPersistentData().getInt(NBT_RS);
			raw.getPersistentData().putInt(NBT_RS, sig);
		}
		if (sig <= 0) return;
		if (guidedTube) {
			fireGuidedTube(world, pos);
		} else if (prev <= 0) {
			fireDumbTube(world, pos);
		}
	}

	public static void detonate(LevelAccessor world, double x, double y, double z, Entity src) {
		if (src == null) return;
		if (com.yourname.radaraddon.munitions.WeaponFxGate.skipForeign(src)) return;
		if (src.getPersistentData().getBoolean(NBT_BOOM)) return;
		src.getPersistentData().putBoolean(NBT_BOOM, true);
		TorpedoAcousticIndex.drop(src);
		if (!(world instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			if (!src.level().isClientSide()) src.discard();
			return;
		}
		if (!BreadMissileVsSafety.isArmed(src) && src.tickCount < BreadMissileVsSafety.ARMING_TICKS) {
			src.getPersistentData().putBoolean(NBT_BOOM, false);
			return;
		}
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
			src.discard();
			return;
		}
		Vec3 center = new Vec3(x, y, z);
        if (!com.yourname.radaraddon.destruction.WeaponDestruction.beginTerminal(src,center,TaovHeBlast.aiHePower(src,TaovHeBlast.TORPEDO_POWER))) return;
		WeaponSpectacle.from(world, x, y, z, src);
		playBoom(sl, x, y, z);
		long shipId = AgmVsBlastHelper.targetShipId(src);
		if (shipId <= 0L) shipId = src.getPersistentData().getLong(SonarHoming.NBT_SHIP);
		if (shipId <= 0L) shipId = TaovHeBlast.nearestShipId(sl, center, 28.0);
		Vec3 impulse = src.getDeltaMovement();
		if (impulse.lengthSqr() < 1.0e-8) impulse = new Vec3(0.0, -1.0, 0.0);
		float power = TaovHeBlast.aiHePower(src, TaovHeBlast.TORPEDO_POWER);
		try {
			AgmVsBlastHelper.sphereBlast(sl, src, center, power, shipId, impulse);
		} catch (Throwable t) {
			RadarAddonLog.warn("[Torpedo] blast failed: " + t.getClass().getSimpleName());
		}
		hurtLiving(sl, src, center, power / POWER);
		splashFx(sl, center, src.isInWater());
		com.yourname.radaraddon.MissileChaseChunkSupport.notifyDestroyed(sl, src.getId());
		if (!src.level().isClientSide()) src.discard();
	}

	private static boolean spawnFromTube(ServerLevel sl, BlockPos tubePos, boolean guided, boolean copyGps) {
		RackLaunchSpawn spawn = RackVsLaunch.resolve(sl, tubePos.getX(), tubePos.getY(), tubePos.getZ(),
				2.1, -0.45, 0.0);
		Vec3 pos = sinkToWater(sl, spawn.pos());
		Vec3 dir = spawn.dir();
		if (dir.lengthSqr() < 1.0e-8) dir = new Vec3(0.0, 0.0, 1.0);
		dir = dir.normalize();
		AbstractArrow arrow = createArrow(sl, guided);
		if (arrow == null) return false;
		arrow.setPos(pos.x, pos.y, pos.z);
		arrow.shoot(dir.x, dir.y, dir.z, 0.9F, 0.0F);
		if (!finishSpawn(sl, arrow, tubePos, guided,
				copyGps ? ExistingBlockEntities.get(sl, tubePos) : null)) {
			return false;
		}
		SoundEvent launch = sound("block.fire.extinguish");
		if (launch != null) {
			sl.playSound(null, tubePos, launch, SoundSource.BLOCKS, 2.4F, 0.75F);
		}
		return true;
	}

	private static boolean finishSpawn(ServerLevel sl, AbstractArrow arrow, BlockPos stampPos,
									 boolean guided, @Nullable BlockEntity gpsSrc) {
		arrow.setSilent(true);
		arrow.setBaseDamage(20.0);
		arrow.setKnockback(4);
		arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
		arrow.getPersistentData().putBoolean(NBT_GUIDED, guided);
		if (gpsSrc != null) copyGps(gpsSrc, arrow);
		RackVsLaunch.stampShipVelocityBeforeSpawn(arrow, sl, stampPos);
		if (guided) {
			SonarHoming.stamp(arrow, sl, stampPos);
			BreadMissileVsSafety.rejectOwnShipTarget(arrow);
		}
		if (!sl.addFreshEntity(arrow)) {
			return false;
		}
		TorpedoAcousticIndex.publish(arrow, BreadMissileVsSafety.launchShipId(arrow));
		return true;
	}

	@SuppressWarnings("unchecked")
	private static AbstractArrow createArrow(ServerLevel sl, boolean guided) {
		if (guided) {
			return new HighexplosiveguidedtorpedotansheEntity(
					(EntityType<? extends HighexplosiveguidedtorpedotansheEntity>) MianbaosModernwarfareModEntities.HIGHEXPLOSIVEGUIDEDTORPEDOTANSHE.get(),
					sl);
		}
		return new HighexplosivetorpedotansheEntity(
				(EntityType<? extends HighexplosivetorpedotansheEntity>) MianbaosModernwarfareModEntities.HIGHEXPLOSIVETORPEDOTANSHE.get(),
				sl);
	}

	private static void copyGps(BlockEntity src, Entity dst) {
		CompoundTag nbt = src.getPersistentData();
		CompoundTag out = dst.getPersistentData();
		boolean coord = nbt.getBoolean("\u5750\u6807\u6a21\u5f0f");
		if (coord) {
			out.putBoolean("\u5750\u6807\u6a21\u5f0f", true);
			double tx = nbt.getDouble("target_x");
			double ty = nbt.getDouble("target_y");
			double tz = nbt.getDouble("target_z");
			out.putDouble("target_x", tx);
			out.putDouble("target_y", ty);
			out.putDouble("target_z", tz);
			out.putDouble("target_X", tx);
			out.putDouble("target_Y", ty);
			out.putDouble("target_Z", tz);
		}
	}

	private static int findAmmoSlot(HighexplosiveguidedtorpedoblockBlockEntity be) {
		for (int i = 0; i < be.getContainerSize(); i++) {
			ItemStack slot = be.getItem(i);
			if (!isTorpedoAmmo(slot)) continue;
			return i;
		}
		return -1;
	}

	private static int countAmmo(HighexplosiveguidedtorpedoblockBlockEntity be) {
		int n = 0;
		for (int i = 0; i < be.getContainerSize(); i++) {
			ItemStack slot = be.getItem(i);
			if (isTorpedoAmmo(slot)) n += slot.getCount();
		}
		return n;
	}

	private static Vec3 sinkToWater(ServerLevel sl, Vec3 start) {
		if (inWater(sl, start)) return start;
		Vec3 best = start;
		for (int i = 1; i <= 18; i++) {
			Vec3 p = start.add(0.0, -0.7 * i, 0.0);
			if (inWater(sl, p)) return p;
			best = p;
		}
		return best;
	}

	static boolean inWater(Level level, Vec3 pos) {
		if (level == null || pos == null) return false;
		BlockPos bp = BlockPos.containing(pos);
		if (!level.getChunkSource().hasChunk(bp.getX() >> 4, bp.getZ() >> 4)) return false;
		return level.getFluidState(bp).is(FluidTags.WATER);
	}

	private static void hurtLiving(ServerLevel sl, Entity source, Vec3 center, float scale) {
		final Vec3 _world = com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(sl, center);
		final Vec3 _at = _world != null ? _world : center;
		final Vec3 _ray = com.yourname.radaraddon.destruction.LegacyBlastShield.center(sl, source, center.x, center.y, center.z);
		double r = 10.0;
		AABB box = new AABB(_at, _at).inflate(r);
		float dmg = ENTITY_DAMAGE * Math.max(0.3F, scale);
		for (LivingEntity ent : sl.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive)) {
			double dist = ent.position().distanceTo(_at);
			if (dist > r) continue;
			float falloff = (float) (1.0 - dist / r);
			float s = 0f;
			if (_world != null && _ray != null) s = com.yourname.radaraddon.destruction.LegacyBlastShield.seen(sl, _ray, ent);
			if (s > 0f) ent.hurt(new DamageSource(sl.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
							.getHolderOrThrow(DamageTypes.EXPLOSION)),
					(float) com.yourname.radaraddon.destruction.LegacyBlastShield.scale(dmg * (0.4F + 0.6F * falloff), s));
			if (ent instanceof Player) {
				ent.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null).ifPresent(cap -> {
					cap.camera_shake = true;
					cap.camera_shake_time = 50;
					cap.syncPlayerVariables(ent);
				});
			}
		}
	}

	private static void splashFx(ServerLevel sl, Vec3 center, boolean water) {
		SimpleParticleType large = MianbaosModernwarfareModParticleTypes.EXPLOSIONLARGE.get();
		SimpleParticleType small = MianbaosModernwarfareModParticleTypes.EXPLOSIONSMALL.get();
		for (ServerPlayer player : sl.players()) {
			if (player.distanceToSqr(center) > 220 * 220) continue;
			sl.sendParticles(player, large, true, center.x, center.y, center.z, 5, 0.7, 0.5, 0.7, 0.08);
			sl.sendParticles(player, small, true, center.x, center.y, center.z, 8, 1.0, 0.8, 1.0, 0.1);
			if (water) {
				sl.sendParticles(player, ParticleTypes.BUBBLE, true, center.x, center.y, center.z, 18, 1.4, 1.0, 1.4, 0.12);
				sl.sendParticles(player, ParticleTypes.CLOUD, true, center.x, center.y + 0.6, center.z, 6, 0.8, 0.3, 0.8, 0.02);
			}
		}
	}

	private static void playBoom(Level level, double x, double y, double z) {
		SoundEvent a = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon", "bomb_explode_3"));
		SoundEvent b = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon", "explode_far_sound4"));
		BlockPos bp = BlockPos.containing(x, y, z);
		if (a != null) {
			level.playSound(null, bp, a, SoundSource.NEUTRAL, 14.0F,
					(float) Mth.nextDouble(RandomSource.create(), 0.8, 1.0));
		}
		if (b != null) {
			level.playSound(null, bp, b, SoundSource.NEUTRAL, 28.0F,
					(float) Mth.nextDouble(RandomSource.create(), 0.7, 1.0));
		}
	}

	private static SoundEvent sound(String id) {
		return ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation(id));
	}

	private static void tell(Player player, String msg) {
		if (player != null && !player.level().isClientSide()) {
			player.displayClientMessage(Component.literal(msg), true);
		}
	}
}
