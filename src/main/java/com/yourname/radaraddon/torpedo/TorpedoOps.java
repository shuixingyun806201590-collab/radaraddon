package com.yourname.radaraddon.torpedo;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.RadarAddonLog;
import com.yourname.radaraddon.bread.block.entity.HighexplosiveguidedtorpedoblockBlockEntity;
import com.yourname.radaraddon.bread.entity.HighexplosiveguidedtorpedotansheEntity;
import com.yourname.radaraddon.bread.entity.HighexplosivetorpedotansheEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.network.MianbaosModernwarfareModVariables;
import com.yourname.radaraddon.bread.procedures.AgmVsBlastHelper;
import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.destruction.BlastWorldPoint;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import com.yourname.radaraddon.munitions.WeaponSpectacle;
import com.yourname.radaraddon.sonar.SonarHoming;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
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
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 鱼雷发射 / 装填 / 起爆。管体可反复装填，不再把整根管打成空气。
 */
public final class TorpedoOps {
	public static final String NBT_GUIDED = "radar_torp_guided";
	/** 与 {@code ShipDamageEvents}/{@code IncomingMunitionFilter} 同一个键。 */
	public static final String NBT_HOST_SHIP = "radaraddon_host_ship";
	public static final String NBT_BOOM = "radar_torp_boom";
	public static final String NBT_LAST_FIRE = "radar_torp_last_fire";
	public static final String NBT_RS = "radar_torp_rs";
	public static final float POWER = TaovHeBlast.TORPEDO_POWER;
	public static final float ENTITY_DAMAGE = 48.0F;
	public static final int FIRE_INTERVAL = 30;
	public static final int LIFE_TICKS = 1200;
	/** 包线测高时向下找水面的最大格数（要能量到 TOO_HIGH，所以比判空中用的 64 深）。 */
	private static final int AIR_ALT_SCAN = 320;
	private static final double AIR_TELL_RANGE = 32.0;
	private static final long AIR_LOG_TICKS = 40L;
	private static final Map<String, Long> AIR_LOG = new HashMap<>();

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
		// PL004-W2：空投雷入水前碰到任何东西（甲板、地面、实体）都是哑弹，不起爆。
		if (src.getPersistentData().getBoolean(TorpedoAirborne.NBT_AIR)
				&& !src.getPersistentData().contains(TorpedoAirborne.NBT_WET_TICK)) {
			airLog(src, "dud", String.format(Locale.ROOT, "hit (%.1f, %.1f, %.1f) before water entry -> dud on deck", x, y, z));
			src.discard();
			return;
		}
		// 鱼雷专用保险门：空投雷从入水拍起算 ARMING_TICKS，不看 tickCount（非空投雷恒为开）。
		if (!TorpedoFlight.airGateOpen(src)) {
			src.getPersistentData().putBoolean(NBT_BOOM, false);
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
		// TK-001：onHitBlock 交来的是船坞坐标，先换世界坐标；换不了就放弃，不猜。世界坐标原样返回。
		Vec3 center = BlastWorldPoint.worldOrNull(sl, new Vec3(x, y, z));
		if (center == null) {
			airLog(src, "nopoint", String.format(Locale.ROOT, "blast at storage (%.1f, %.1f, %.1f) has no world point -> abandoned", x, y, z));
			src.discard();
			return;
		}
        if (!com.yourname.radaraddon.destruction.WeaponDestruction.beginTerminal(src,center,TaovHeBlast.aiHePower(src,TaovHeBlast.TORPEDO_POWER))) return;
		WeaponSpectacle.from(world, center.x, center.y, center.z, src);
		TorpedoExplosionEffects.sound(sl, center, 1);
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
		TorpedoExplosionEffects.particles(sl, center, src.isInWater(), 1);
		com.yourname.radaraddon.MissileChaseChunkSupport.notifyDestroyed(sl, src.getId());
		if (!src.level().isClientSide()) src.discard();
	}

	/** 发射舰号写进 {@code radaraddon_host_ship}：船损事件攻击方（EW-06 保险外人判定）与本舰来袭过滤都读它。岸基管不写。 */
	static void stampHostShip(ServerLevel sl, Entity torpedo, BlockPos tubePos) {
		long host = BreadMissileVsSafety.launchShipId(torpedo);
		if (host <= 0L) host = VS2ReflectionHelper.getShipId(VS2ReflectionHelper.getShipManagingPos(sl, tubePos));
		if (host > 0L) torpedo.getPersistentData().putLong(NBT_HOST_SHIP, host);
	}

	/** AI 空投入口：仍走包线；拒发不扣弹。 */
	public static boolean tryAirDrop(ServerLevel sl, BlockPos tubePos) {
		if (sl == null || tubePos == null) return false;
		BlockState state = sl.getBlockState(tubePos);
		if (isGuidedTube(state)) return fireGuidedTube(sl, tubePos);
		if (isDumbTube(state)) return fireDumbTube(sl, tubePos);
		return false;
	}

	/** 伊尔-28torpedo：无鱼雷管时从机头虚拟空投，仍走同一包线。 */
	public static boolean spawnAiAirDrop(ServerLevel sl, BlockPos brainPos, Object carrier,
			RackLaunchSpawn spawn, long targetShip) {
		if (sl == null || brainPos == null || carrier == null || spawn == null) return false;
		return airDrop(sl, brainPos, true, false, spawn, carrier, targetShip);
	}

	public static boolean envelopeOk(ServerLevel sl, Object carrier, Vec3 pos) {
		return evaluateCarrier(sl, carrier, pos) == DropVerdict.OK;
	}

	public static DropVerdict evaluateCarrier(ServerLevel sl, Object carrier, Vec3 pos) {
		if (sl == null || carrier == null || pos == null) return DropVerdict.NO_WATER_AHEAD;
		Vec3 dir = VS2ReflectionHelper.getShipNose(carrier);
		if (dir == null) dir = VS2ReflectionHelper.getShipForward(carrier);
		if (dir == null || dir.lengthSqr() < 1.0e-8) dir = new Vec3(0.0, 0.0, 1.0);
		else dir = dir.normalize();
		Vec3 v0 = dir.scale(TorpedoDropEnvelope.SEPARATION_SPEED)
				.add(VS2ReflectionHelper.getPointWorldVelocity(carrier, pos).scale(1.0 / 20.0));
		double speed = v0.length();
		double pitch = TorpedoDropEnvelope.pitchDeg(v0.x, v0.y, v0.z);
		Vec3 heading = v0.x * v0.x + v0.z * v0.z > 1.0e-6 ? v0 : dir;
		double[] water = waterAhead(sl, pos, heading);
		double altitude = Double.isNaN(water[1]) ? Double.NaN : pos.y - water[1];
		return TorpedoDropEnvelope.evaluate(altitude, speed, pitch, water[0]);
	}

	private static boolean spawnFromTube(ServerLevel sl, BlockPos tubePos, boolean guided, boolean copyGps) {
		RackLaunchSpawn spawn = RackVsLaunch.resolve(sl, tubePos.getX(), tubePos.getY(), tubePos.getZ(),
				2.1, -0.45, 0.0);
		Object carrier = airborneCarrier(sl, tubePos, spawn.pos());
		if (carrier != null) return airDrop(sl, tubePos, guided, copyGps, spawn, carrier);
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
		return finishSpawn(sl, arrow, stampPos, guided, gpsSrc, false);
	}

	/**
	 * @param air PL004-W2 空投：只叠载机点速度（{@code barrelBoost=false}，不再叠管口推力），记投放速率，
	 *            生成时不上声纳（干段不 publish）。
	 */
	private static boolean finishSpawn(ServerLevel sl, AbstractArrow arrow, BlockPos stampPos,
									 boolean guided, @Nullable BlockEntity gpsSrc, boolean air) {
		arrow.setSilent(true);
		arrow.setBaseDamage(20.0);
		arrow.setKnockback(4);
		arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
		arrow.getPersistentData().putBoolean(NBT_GUIDED, guided);
		if (gpsSrc != null) copyGps(gpsSrc, arrow);
		if (air) {
			RackVsLaunch.stampShipVelocityBeforeSpawn(arrow, sl, stampPos, false);
			arrow.getPersistentData().putDouble(TorpedoAirborne.NBT_DROP_V, arrow.getDeltaMovement().length());
		} else {
			RackVsLaunch.stampShipVelocityBeforeSpawn(arrow, sl, stampPos);
		}
		stampHostShip(sl, arrow, stampPos);
		if (guided) {
			SonarHoming.stamp(arrow, sl, stampPos);
			BreadMissileVsSafety.rejectOwnShipTarget(arrow);
		}
		if (!sl.addFreshEntity(arrow)) {
			return false;
		}
        long aiHost = com.yourname.radaraddon.deadlystrike.DsLaunchContext.aiHost();
        if (aiHost > 0L) {
            long shot = com.yourname.radaraddon.deadlystrike.DsShotReceipts.admitted(sl, aiHost, 0L, arrow.getUUID(), "torpedo");
            com.yourname.radaraddon.deadlystrike.DsLearnHits.stamp(arrow, shot);
        }
		if (!air) TorpedoAcousticIndex.publish(arrow, BreadMissileVsSafety.launchShipId(arrow));
		return true;
	}

	/**
	 * PL004-W2 判"空中"：只看载机船体。管不在 VS 船上（岸基、地面）→ null；载机骑在另一艘船上
	 * （炮塔子船、停在甲板上的飞机）→ null；船体世界 AABB 底面比正下方水面高 ≥ {@link TorpedoAirborne#AIR_GAP}
	 * 或 {@link TorpedoAirborne#WATER_SCAN_DOWN} 格内无水 → 返回载机。null 时调用方一行不变地走 sinkToWater。
	 */
	@Nullable
	private static Object airborneCarrier(ServerLevel sl, BlockPos tubePos, Vec3 muzzle) {
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, tubePos);
		if (ship == null) return null;
		AABB hull = VS2ReflectionHelper.getShipAABB(ship);
		if (hull == null) return null;
		double cx = (hull.minX + hull.maxX) * 0.5;
		double cz = (hull.minZ + hull.maxZ) * 0.5;
		// 船体中心与管口两列取较高水面：任一列船体接触水面都不算空中（泊在码头边的船）。
		double water = higherSurface(
				waterSurfaceBelow(sl, cx, hull.minY, cz, TorpedoAirborne.WATER_SCAN_DOWN),
				waterSurfaceBelow(sl, muzzle.x, hull.minY, muzzle.z, TorpedoAirborne.WATER_SCAN_DOWN));
		if (!TorpedoAirborne.isAirborne(hull.minY, water)) return null;
		long self = VS2ReflectionHelper.getShipId(ship);
		double probeY = hull.minY - 1.0;
		if (ridingOnShip(sl, self, new Vec3(cx, probeY, cz)) || ridingOnShip(sl, self, new Vec3(muzzle.x, probeY, muzzle.z))) {
			return null;
		}
		return ship;
	}

	private static boolean ridingOnShip(ServerLevel sl, long self, Vec3 probe) {
		for (VsShipCache.CachedShip cached : VsShipCache.queryAround(sl, probe, 512.0, Double.NEGATIVE_INFINITY)) {
			if (cached.id() <= 0L || cached.id() == self) continue;
			Object other = VS2ReflectionHelper.getShipById(sl, cached.id());
			AABB box = other == null ? null : VS2ReflectionHelper.getShipAABB(other);
			if (box != null && box.contains(probe)) return true;
		}
		return false;
	}

	private static double higherSurface(double a, double b) {
		if (Double.isNaN(a)) return b;
		if (Double.isNaN(b)) return a;
		return Math.max(a, b);
	}

	/** 从 fromY 向下最多 maxDown 格找水，返回水面（最上一格水的顶面）；先碰到实心方块、未加载或找不到为 NaN。 */
	private static double waterSurfaceBelow(Level level, double x, double fromY, double z, int maxDown) {
		int bx = Mth.floor(x);
		int bz = Mth.floor(z);
		if (!level.getChunkSource().hasChunk(bx >> 4, bz >> 4)) return Double.NaN;
		int top = Mth.floor(fromY);
		for (int i = 0; i <= maxDown; i++) {
			BlockPos p = new BlockPos(bx, top - i, bz);
			if (p.getY() < level.getMinBuildHeight()) break;
			if (level.getFluidState(p).is(FluidTags.WATER)) return p.getY() + 1.0;
			if (level.getBlockState(p).blocksMotion()) return Double.NaN;
		}
		return Double.NaN;
	}

	/** 沿水平航向逐格找前方第一处水面：{水平距离, 水面 Y}；{@link TorpedoDropEnvelope#WATER_AHEAD_MAX} 内无水为 {NaN, NaN}。 */
	private static double[] waterAhead(Level level, Vec3 from, Vec3 heading) {
		double hx = heading.x;
		double hz = heading.z;
		double h = Math.sqrt(hx * hx + hz * hz);
		int steps = (int) Math.ceil(TorpedoDropEnvelope.WATER_AHEAD_MAX);
		if (h < 1.0e-6) {
			steps = 0;
		} else {
			hx /= h;
			hz /= h;
		}
		for (int d = 0; d <= steps; d++) {
			double y = waterSurfaceBelow(level, from.x + hx * d, from.y, from.z + hz * d, AIR_ALT_SCAN);
			if (!Double.isNaN(y)) return new double[] {d, y};
		}
		return new double[] {Double.NaN, Double.NaN};
	}

	/**
	 * PL004-W2 空投生成：管口世界位姿同 {@link #spawnFromTube}，不 sinkToWater；初速只给沿管口的分离速度，
	 * 载机速度由 finishSpawn 的 {@code stampShipVelocityBeforeSpawn(…, false)} 叠加。包线先判，拒发不生成、不扣弹。
	 */
	private static boolean airDrop(ServerLevel sl, BlockPos tubePos, boolean guided, boolean copyGps,
								   RackLaunchSpawn spawn, Object carrier) {
		return airDrop(sl, tubePos, guided, copyGps, spawn, carrier, 0L);
	}

	private static boolean airDrop(ServerLevel sl, BlockPos tubePos, boolean guided, boolean copyGps,
								   RackLaunchSpawn spawn, Object carrier, long lockShip) {
		Vec3 pos = spawn.pos();
		Vec3 dir = spawn.dir();
		if (dir.lengthSqr() < 1.0e-8) dir = new Vec3(0.0, 0.0, 1.0);
		dir = dir.normalize();
		// 与 applyLaunchInertia 同一速度源：发射舰在出生点的点速度（米/秒 → 格/拍）。
		Vec3 v0 = dir.scale(TorpedoDropEnvelope.SEPARATION_SPEED)
				.add(VS2ReflectionHelper.getPointWorldVelocity(carrier, pos).scale(1.0 / 20.0));
		double speed = v0.length();
		double pitch = TorpedoDropEnvelope.pitchDeg(v0.x, v0.y, v0.z);
		Vec3 heading = v0.x * v0.x + v0.z * v0.z > 1.0e-6 ? v0 : dir;
		double[] water = waterAhead(sl, pos, heading);
		double altitude = Double.isNaN(water[1]) ? Double.NaN : pos.y - water[1];
		DropVerdict verdict = TorpedoDropEnvelope.evaluate(altitude, speed, pitch, water[0]);
		String text = TorpedoDropEnvelope.describe(verdict, altitude, speed, pitch, water[0]);
		if (verdict != DropVerdict.OK) {
			refuseDrop(sl, tubePos, pos, text);
			return false;
		}
		AbstractArrow arrow = createArrow(sl, guided);
		if (arrow == null) return false;
		arrow.setPos(pos.x, pos.y, pos.z);
		arrow.shoot(dir.x, dir.y, dir.z, (float) TorpedoDropEnvelope.SEPARATION_SPEED, 0.0F);
		CompoundTag tag = arrow.getPersistentData();
		tag.putBoolean(TorpedoAirborne.NBT_AIR, true);
		tag.putDouble(TorpedoAirborne.NBT_DROP_Y, pos.y);
		if (!finishSpawn(sl, arrow, tubePos, guided,
				copyGps ? ExistingBlockEntities.get(sl, tubePos) : null, true)) {
			return false;
		}
		if (lockShip > 0L) {
			SonarHoming.stampShip(arrow, sl, lockShip);
		}
		RadarAddonLog.info(String.format(Locale.ROOT, "[torpedo-air] drop tube %s at (%.1f, %.1f, %.1f) %s dropV=%.2f -> released",
				tubePos.toShortString(), pos.x, pos.y, pos.z, text, tag.getDouble(TorpedoAirborne.NBT_DROP_V)));
		return true;
	}

	/** 包线拒发：不扣弹；制导管写 NBT_LAST_FIRE 防 ticker 每拍重试；日志与 32 格内玩家聊天栏各一行（同一管 2 秒一次）。 */
	private static void refuseDrop(ServerLevel sl, BlockPos tubePos, Vec3 at, String reason) {
		BlockEntity raw = ExistingBlockEntities.get(sl, tubePos);
		if (raw instanceof HighexplosiveguidedtorpedoblockBlockEntity be) {
			be.getPersistentData().putLong(NBT_LAST_FIRE, sl.getGameTime());
			be.setChanged();
		}
		if (!airLogDue("tube:" + sl.dimension().location() + ":" + tubePos.asLong(), sl.getGameTime())) return;
		RadarAddonLog.info(String.format(Locale.ROOT, "[torpedo-air] drop tube %s at (%.1f, %.1f, %.1f) -> %s",
				tubePos.toShortString(), at.x, at.y, at.z, reason));
		Component line = Component.literal("鱼雷空投拒发：" + reason);
		for (ServerPlayer player : sl.players()) {
			if (player.distanceToSqr(at) <= AIR_TELL_RANGE * AIR_TELL_RANGE) player.displayClientMessage(line, false);
		}
	}

	/** 空投/引爆失败路径的一行日志，同一枚同一事件 2 秒内只记一次。 */
	static void airLog(Entity e, String event, String msg) {
		if (e == null || e.level() == null) return;
		if (!airLogDue("torp:" + e.getUUID() + ":" + event, e.level().getGameTime())) return;
		RadarAddonLog.info(String.format(Locale.ROOT, "[torpedo-air] torpedo %d at (%.1f, %.1f, %.1f) %s",
				e.getId(), e.getX(), e.getY(), e.getZ(), msg));
	}

	/** 只在服务端线程调用。超过 256 条时清掉过期项。 */
	static boolean airLogDue(String key, long now) {
		Long last = AIR_LOG.get(key);
		if (last != null && now >= last && now - last < AIR_LOG_TICKS) return false;
		if (AIR_LOG.size() > 256) AIR_LOG.values().removeIf(t -> now < t || now - t >= AIR_LOG_TICKS);
		AIR_LOG.put(key, now);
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

	public static int countAmmo(HighexplosiveguidedtorpedoblockBlockEntity be) {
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

	private static SoundEvent sound(String id) {
		return ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation(id));
	}

	private static void tell(Player player, String msg) {
		if (player != null && !player.level().isClientSide()) {
			player.displayClientMessage(Component.literal(msg), true);
		}
	}
}
