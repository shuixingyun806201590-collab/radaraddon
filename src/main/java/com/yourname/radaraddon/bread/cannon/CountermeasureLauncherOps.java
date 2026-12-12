package com.yourname.radaraddon.bread.cannon;

import com.yourname.radaraddon.bread.block.CountermeasurelauncherBlock;
import com.yourname.radaraddon.bread.block.entity.CountermeasurelauncherBlockEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.guidance.aam.CountermeasureCloud;
import com.yourname.radaraddon.guidance.aam.DecoyCloudIndex;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * 热诱弹发射器：红石抛洒箔条+热焰合一诱饵；手持弹药右键装填。
 */
public final class CountermeasureLauncherOps {

	public static final int MAX_AMMO = 36;
	public static final int FIRE_INTERVAL = 8;
	/** 抛洒后禁止装填（玩家 / 漏斗 / Create 机械臂）。再抛洒会重置。 */
	public static final int RELOAD_LOCK_TICKS = 240 * 20;

	private CountermeasureLauncherOps() {}

	/** Per-block answer (registry singletons): this ran for every structure block an arm looked at (spark 10-21). */
	private static final java.util.Map<Block, Boolean> LAUNCHER = new java.util.concurrent.ConcurrentHashMap<>();

	public static boolean isLauncher(Block block) {
		if (block == null) {
			return false;
		}
		return LAUNCHER.computeIfAbsent(block, b -> {
			if (b instanceof CountermeasurelauncherBlock) {
				return true;
			}
			var id = ForgeRegistries.BLOCKS.getKey(b);
			return id != null && "countermeasurelauncher".equals(id.getPath());
		});
	}

	public static boolean isAmmo(Item item) {
		if (item == null) {
			return false;
		}
		if (item instanceof com.yourname.radaraddon.bread.item.CountermeasureammoItem) {
			return true;
		}
		var id = ForgeRegistries.ITEMS.getKey(item);
		return id != null && "countermeasureammo".equals(id.getPath());
	}

	public static boolean isAmmo(ItemStack stack) {
		return stack != null && !stack.isEmpty() && isAmmo(stack.getItem());
	}

	public static boolean tryFireWorld(Level level, BlockPos pos) {
		return tryFire(level, pos, true);
	}

	/** ESM 自动/指令开火：不需要红石。 */
	public static boolean tryFireCommanded(Level level, BlockPos pos) {
		return tryFire(level, pos, false);
	}

	private static boolean tryFire(Level level, BlockPos pos, boolean needRedstone) {
		if (RackNativeFire.blocked(level,pos)) return false;
		if (!(level instanceof ServerLevel sl)) {
			return false;
		}
		BlockState state = sl.getBlockState(pos);
		if (!isLauncher(state.getBlock())) {
			return false;
		}
		BlockEntity raw = sl.getBlockEntity(pos);
		if (!(raw instanceof CountermeasurelauncherBlockEntity be)) {
			return false;
		}
		if (needRedstone && !sl.hasNeighborSignal(pos)) {
			return false;
		}
		if (be.getAmmo() < 1) {
			return false;
		}
		long now = sl.getGameTime();
		if (be.getLastFireTick() <= now && now - be.getLastFireTick() < FIRE_INTERVAL) {
			return false;
		}
		RackLaunchSpawn launch = RackVsLaunch.resolve(sl, pos.getX(), pos.getY(), pos.getZ(), 1.0, 0.5, 0.0);
		float speed = (float) Mth.nextDouble(sl.random, 2.0, 3.0);
		sl.playSound(null, launch.x(), launch.y(), launch.z(),
				MianbaosModernwarfareModSounds.COUNTERMEASURE_LAUNCHER.get(),
				SoundSource.BLOCKS, 5.0F, 0.8F);
		sl.sendParticles(ParticleTypes.POOF, launch.x(), launch.y(), launch.z(), 2, 0.5, 0.5, 0.5, 0.2);
		sl.sendParticles(MianbaosModernwarfareModParticleTypes.SPARK.get(),
				launch.x(), launch.y(), launch.z(), 2, 0.5, 0.5, 0.5, 0.2);

		Vec3 dir = launch.dir();
		if (dir.lengthSqr() < 1.0E-8) {
			dir = new Vec3(0.0, 1.0, 0.0);
		} else {
			dir = dir.normalize();
		}
		Vec3 vel = DecoyCloudIndex.shootVel(sl, dir, speed, 8.0F);
		long sid = 0L;
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, pos);
		if (ship != null) {
			sid = VS2ReflectionHelper.getShipId(ship);
			Vec3 sv = VS2ReflectionHelper.getPointWorldVelocity(ship, launch.pos()).scale(1.0 / 20.0);
			vel = vel.add(sv);
			vel = vel.add(dir.scale(0.32 + Math.min(1.8, sv.length() * 0.55)));
		} else {
			vel = vel.add(dir.scale(0.32));
		}
		Vec3 at = launch.pos().add(dir.scale(0.55));
		if (DecoyCloudIndex.spawn(sl, at, vel, CountermeasureCloud.TYPE_BOTH, sid) == null) return false;
		RackNativeFire.effect(sl,pos);
		be.abortPendingLoad();
		be.setLastFireTick(now);
		be.setReloadLockUntil(now + RELOAD_LOCK_TICKS);
		be.setAmmo(be.getAmmo() - 1);
		sl.sendBlockUpdated(pos, state, state, 3);

		if (be.getAmmo() <= 0) {
			be.setAmmo(0);
			sl.playSound(null, pos, MianbaosModernwarfareModSounds.APS_OFF.get(),
					SoundSource.BLOCKS, 5.0F, 0.8F);
		}
		return true;
	}

	public static boolean isReloadLocked(CountermeasurelauncherBlockEntity be, long now) {
		return be != null && now < be.getReloadLockUntil();
	}

	public static int remainingLockSeconds(CountermeasurelauncherBlockEntity be, long now) {
		if (be == null) {
			return 0;
		}
		long left = be.getReloadLockUntil() - now;
		if (left <= 0L) {
			return 0;
		}
		return (int) Math.max(1L, (left + 19L) / 20L);
	}

	/** 世界格 / 组装件 BE 共用。冷却中原样退回。 */
	public static ItemStack insertInto(CountermeasurelauncherBlockEntity be, ItemStack stack, boolean simulate, long now) {
		if (be == null || !isAmmo(stack)) {
			return stack == null ? ItemStack.EMPTY : stack;
		}
		if (isReloadLocked(be, now) || be.getAmmo() >= MAX_AMMO) {
			return stack;
		}
		if (!simulate) {
			be.setAmmo(be.getAmmo() + 1);
		}
		ItemStack left = stack.copy();
		left.shrink(1);
		return left.isEmpty() ? ItemStack.EMPTY : left;
	}

	/**
	 * 玩家 / 漏斗 / Create 机械臂共用。冷却中原样退回。
	 */
	public static ItemStack insertStack(Level level, BlockPos pos, ItemStack stack, boolean simulate) {
		if (level == null || pos == null || !isAmmo(stack)) {
			return stack == null ? ItemStack.EMPTY : stack;
		}
		BlockEntity raw = level.getBlockEntity(pos);
		if (!(raw instanceof CountermeasurelauncherBlockEntity be)) {
			return stack;
		}
		ItemStack left = insertInto(be, stack, simulate, level.getGameTime());
		if (!simulate && left.getCount() < stack.getCount()) {
			level.sendBlockUpdated(pos, level.getBlockState(pos), level.getBlockState(pos), 3);
		}
		return left;
	}

	public static void tryReload(Level level, BlockPos pos, Player player) {
		if (level.isClientSide() || player == null) {
			return;
		}
		BlockEntity raw = level.getBlockEntity(pos);
		if (!(raw instanceof CountermeasurelauncherBlockEntity be)) {
			return;
		}
		ItemStack held = player.getMainHandItem();
		int ammo = be.getAmmo();
		if (held.isEmpty()) {
			int lock = remainingLockSeconds(be, level.getGameTime());
			if (lock > 0) {
				player.displayClientMessage(Component.literal("已装填" + ammo + "发，装填冷却 " + lock + " 秒"), true);
			} else {
				player.displayClientMessage(Component.literal("已装填" + ammo + "发"), true);
			}
			return;
		}
		if (!isAmmo(held)) {
			return;
		}
		int lock = remainingLockSeconds(be, level.getGameTime());
		if (lock > 0) {
			player.displayClientMessage(Component.literal("抛洒后 " + lock + " 秒内无法装填"), true);
			return;
		}
		if (ammo >= MAX_AMMO) {
			be.setAmmo(MAX_AMMO);
			player.displayClientMessage(Component.literal("装填完成"), true);
			level.sendBlockUpdated(pos, level.getBlockState(pos), level.getBlockState(pos), 3);
			return;
		}
		ItemStack left = insertStack(level, pos, held, false);
		if (left.getCount() >= held.getCount()) {
			return;
		}
		if (!player.getAbilities().instabuild) {
			held.setCount(left.getCount());
		} else {
			// 创造栏：insertStack 已 +1，再补满
			be.setAmmo(MAX_AMMO);
		}
		level.playSound(null, pos, SoundEvents.CANDLE_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
		int now = be.getAmmo();
		player.displayClientMessage(Component.literal("已装填" + now + "发"), true);
		if (now >= MAX_AMMO) {
			player.displayClientMessage(Component.literal("装填完成"), true);
		}
	}
}
