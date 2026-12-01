package com.yourname.radaraddon.bread.cannon;

import com.yourname.radaraddon.AamDropSafe;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.bread.block.MediumrocketpodBlock;
import com.yourname.radaraddon.bread.block.RocketpodBlock;
import com.yourname.radaraddon.bread.entity.RocketstanshewuEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 面包火箭巢：{@code rocketpod} 14 发分块（{@code rocketpod_14} = 空巢）、{@code mediumrocketpod} NBT {@code rockets}。
 * 10-21：模型只有 14 管，原来按 15 发算、打空换成通用挂架（模型变挂架、HUD kind 变 2、空挂架被自动装填改装成火箭巢）；
 * 现在打空停在空巢，通用挂架只接受玩家手动装火箭改装。
 * 同时认 {@code radaraddon:} 与整合包里仍在的 {@code mianbaos_modernwarfare:}。
 */
public final class RocketpodOps {

	public static final byte KIND_LIGHT = 31;
	public static final byte KIND_MEDIUM = 32;
	public static final int LIGHT_FULL = 14;
	public static final int MEDIUM_FULL = 36;
	public static final String MEDIUM_NBT = "rockets";
	/** 格/tick；轻型约 68 m/s、中型约 80 m/s。 */
	public static final float LIGHT_SPEED = 3.4F;
	public static final float MEDIUM_SPEED = 4.0F;
	public static final float LIGHT_MOTOR_CAP = 4.6F;
	public static final float MEDIUM_MOTOR_CAP = 5.2F;
	public static final String NBT_MOTOR_CAP = "rk_cap";

	private static final Pattern LIGHT_PATH = Pattern.compile("^rocketpod(?:_([1-9]|1[0-4]))?$");

	private RocketpodOps() {}

	public static boolean isRocketKind(byte kind) {
		int k = kind & 0xFF;
		return k == KIND_LIGHT || k == KIND_MEDIUM;
	}

	public static float muzzleSpeed(byte kind) {
		return (kind & 0xFF) == KIND_MEDIUM ? MEDIUM_SPEED : LIGHT_SPEED;
	}

	public static float motorCap(byte kind) {
		return (kind & 0xFF) == KIND_MEDIUM ? MEDIUM_MOTOR_CAP : LIGHT_MOTOR_CAP;
	}

	public static boolean isFamily(Block block) {
		return isLight(block) || isMedium(block);
	}

	/** 轻型火箭巢（含空巢 {@code rocketpod_14}）。 */
	/** Per-block answers: Create arms classify every block of a cannon structure each tick, and the registry lookup +
	 *  regex was ~0.5% of the server thread (spark 10-21). Blocks are registry singletons, so the answer never changes. */
	private static final java.util.Map<Block, Boolean> LIGHT = new java.util.concurrent.ConcurrentHashMap<>();
	private static final java.util.Map<Block, Boolean> MEDIUM = new java.util.concurrent.ConcurrentHashMap<>();

	public static boolean isLight(Block block) {
		if (block == null) {
			return false;
		}
		return LIGHT.computeIfAbsent(block, b -> {
			if (b instanceof RocketpodBlock) {
				return true;
			}
			ResourceLocation id = ForgeRegistries.BLOCKS.getKey(b);
			return id != null && LIGHT_PATH.matcher(id.getPath()).matches();
		});
	}

	public static boolean isMedium(Block block) {
		if (block == null) {
			return false;
		}
		return MEDIUM.computeIfAbsent(block, b -> {
			if (b instanceof MediumrocketpodBlock) {
				return true;
			}
			ResourceLocation id = ForgeRegistries.BLOCKS.getKey(b);
			return id != null && "mediumrocketpod".equals(id.getPath());
		});
	}

	/** 轻型余弹；非轻型返回 0。 */
	public static int lightAmmo(Block block) {
		if (block instanceof RocketpodBlock rp) {
			return rp.ammo();
		}
		ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
		if (id == null) {
			return 0;
		}
		Matcher m = LIGHT_PATH.matcher(id.getPath());
		if (!m.matches()) {
			return 0;
		}
		String n = m.group(1);
		if (n == null) {
			return LIGHT_FULL;
		}
		try {
			return LIGHT_FULL - Integer.parseInt(n);
		} catch (NumberFormatException ignored) {
			return 0;
		}
	}

	public static int mediumAmmo(@Nullable BlockEntity be) {
		if (be == null) {
			return 0;
		}
		CompoundTag data = be.getPersistentData();
		if (!data.contains(MEDIUM_NBT)) {
			return 0;
		}
		return Math.max(0, (int) Math.floor(data.getDouble(MEDIUM_NBT)));
	}

	@Nullable
	public static LaserPodRackScan.Slot classify(BlockState state, BlockPos pos, @Nullable BlockEntity be) {
		if (state == null) {
			return null;
		}
		Block b = state.getBlock();
		if (isLight(b)) {
			int light = lightAmmo(b);
			return new LaserPodRackScan.Slot(pos, light > 0, light, KIND_LIGHT);
		}
		if (isMedium(b)) {
			int n = mediumAmmo(be);
			return new LaserPodRackScan.Slot(pos, n > 0, n, KIND_MEDIUM);
		}
		return null;
	}

	public static boolean fire(LevelAccessor world, double x, double y, double z) {
        if (RackNativeFire.blocked(world,BlockPos.containing(x,y,z))) return false;
		if (!(world instanceof ServerLevel sl)) {
			return false;
		}
		BlockPos pos = BlockPos.containing(x, y, z);
		BlockState state = sl.getBlockState(pos);
		LaserPodRackScan.Slot slot = classify(state, pos, sl.getBlockEntity(pos));
		if (slot == null || !slot.loaded()) {
			return false;
		}
		if (!com.yourname.radaraddon.munition.MunitionLoad.canFire(sl, pos)) {
			return false;
		}
		RackLaunchSpawn launch = RackVsLaunch.resolve(sl, x, y, z, 2.6, -1.0,
				RackVsLaunch.pitchBiasAt(sl, x, y, z));
		if (!spawnRocket(sl, launch, pos, slot.kind())) {
			return false;
		}
		if (slot.kind() == KIND_MEDIUM) {
			consumeMedium(sl, pos);
		} else {
			sl.setBlock(pos, nextLight(state), 3);
		}
		int remain = slot.kind() == KIND_MEDIUM
				? mediumAmmo(sl.getBlockEntity(pos))
				: lightAmmo(sl.getBlockState(pos).getBlock());
		com.yourname.radaraddon.munition.MunitionLoad.onRocketFired(sl, pos, remain);
		return true;
	}

	public static boolean spawnRocket(ServerLevel sl, RackLaunchSpawn launch, BlockPos tagPos, byte kind) {
		RocketstanshewuEntity arrow = new RocketstanshewuEntity(MianbaosModernwarfareModEntities.ROCKETSTANSHEWU.get(), sl);
		arrow.setBaseDamage(kind == KIND_MEDIUM ? 28 : 16);
		arrow.setKnockback(4);
		arrow.setSilent(true);
		arrow.setPos(launch.x(), launch.y(), launch.z());
		arrow.setNoGravity(true);
		arrow.getPersistentData().putFloat(NBT_MOTOR_CAP, motorCap(kind));
		float speed = muzzleSpeed(kind);
		arrow.shoot(launch.dx(), launch.dy(), launch.dz(), speed, 0.0F);
		if (launch.dir().lengthSqr() > 1.0E-8) {
			AamDropSafe.setLaunchDir(arrow, launch.dir());
		}
		AamDropSafe.markFromRack(arrow, sl, tagPos, launch.dir());
		RackVsLaunch.stampShipVelocityBeforeSpawn(arrow, sl, tagPos);
		com.yourname.radaraddon.combat.MunitionFlightBudget.resetLaunch(arrow);
		com.yourname.radaraddon.BreadMissileVsSafety.stampPodRocketFuse(arrow, sl, tagPos);
		if (!RackNativeFire.add(sl,tagPos,arrow)) {
			return false;
		}
		AamDropSafe.flushLaunchDirSync(arrow);
		var sound = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon", "rocket_launcher"));
		if (sound != null) {
			sl.playSound(null, tagPos, sound, SoundSource.BLOCKS, kind == KIND_MEDIUM ? 8.0F : 5.0F, 0.8F);
		}
		return true;
	}

	public static BlockState nextLight(BlockState current) {
		int next = Math.max(0, lightAmmo(current.getBlock()) - 1);
		ResourceLocation id = ForgeRegistries.BLOCKS.getKey(current.getBlock());
		String ns = id != null ? id.getNamespace() : "radaraddon";
		Block block = lightBlock(ns, next);
		if (block == null) {
			return current;
		}
		return MountableWeaponRack.copyFacing(current, block.defaultBlockState());
	}

	public static BlockState prevLight(BlockState current) {
		int next = lightAmmo(current.getBlock()) + 1;
		if (next > LIGHT_FULL) {
			return current;
		}
		ResourceLocation id = ForgeRegistries.BLOCKS.getKey(current.getBlock());
		String ns = id != null && isLight(current.getBlock()) ? id.getNamespace() : "radaraddon";
		Block block = lightBlock(ns, next);
		if (block == null) {
			return current;
		}
		return MountableWeaponRack.copyFacing(current, block.defaultBlockState());
	}

	/** 弹量 → 方块：14 = {@code rocketpod}，0 = 空巢 {@code rocketpod_14}；该命名空间缺块时用本模组的。 */
	@Nullable
	static Block lightBlock(String ns, int ammo) {
		int a = Math.max(0, Math.min(LIGHT_FULL, ammo));
		String path = a >= LIGHT_FULL ? "rocketpod" : "rocketpod_" + (LIGHT_FULL - a);
		Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(ns, path));
		if (block == null || block == net.minecraft.world.level.block.Blocks.AIR) {
			block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("radaraddon", path));
		}
		return block == net.minecraft.world.level.block.Blocks.AIR ? null : block;
	}

	public static void consumeMedium(LevelAccessor world, BlockPos pos) {
		consumeMediumBe(world.getBlockEntity(pos));
	}

	public static void consumeMediumBe(@Nullable BlockEntity be) {
		if (be == null) {
			return;
		}
		int n = mediumAmmo(be);
		be.getPersistentData().putDouble(MEDIUM_NBT, Math.max(0, n - 1));
		be.setChanged();
		syncMediumModel(be);
	}

	/** 中型巢模型跟弹量走：有弹满挂、没弹空巢（只同步真实世界里的方块，组装件里的不动）。 */
	public static void syncMediumModel(@Nullable BlockEntity be) {
		Level lv = be == null ? null : be.getLevel();
		if (lv == null || lv.isClientSide) {
			return;
		}
		BlockPos pos = be.getBlockPos();
		if (lv.getBlockEntity(pos) != be) {
			return;
		}
		// 读世界里的方块（不是 BE 缓存的）：拆除时 onRemove 掉落物品会走到这里，此时世界里已是新方块，不能把巢放回去
		BlockState st = lv.getBlockState(pos);
		if (!(st.getBlock() instanceof MediumrocketpodBlock) || !st.hasProperty(MediumrocketpodBlock.LOADED)) {
			return;
		}
		boolean loaded = mediumAmmo(be) > 0;
		if (st.getValue(MediumrocketpodBlock.LOADED) != loaded) {
			lv.setBlock(pos, st.setValue(MediumrocketpodBlock.LOADED, loaded), 3);
		}
	}

	/** Create / CBC 组装件：只生成弹并扣中型 NBT，轻型换块由调用方 `afterAssembledFire`。 */
	public static boolean fireAssembled(ServerLevel sl, BlockState state, @Nullable BlockEntity be,
			RackLaunchSpawn launch, BlockPos tagPos) {
		if (sl == null || state == null || launch == null) {
			return false;
		}
		LaserPodRackScan.Slot slot = classify(state, tagPos, be);
		if (slot == null || !slot.loaded()) {
			return false;
		}
		if (!spawnRocket(sl, launch, tagPos, slot.kind())) {
			return false;
		}
		if (slot.kind() == KIND_MEDIUM) {
			consumeMediumBe(be);
		}
		return true;
	}

	public static BlockState afterAssembledFire(BlockState current) {
		if (current == null) {
			return current;
		}
		if (isMedium(current.getBlock())) {
			return current;
		}
		if (isLight(current.getBlock()) && lightAmmo(current.getBlock()) > 0) {
			return nextLight(current);
		}
		return current;
	}

	public static int remainingAfterAssembledFire(BlockState next, @Nullable BlockEntity be) {
		if (next != null && isMedium(next.getBlock())) {
			return mediumAmmo(be);
		}
		return next != null ? Math.max(0, lightAmmo(next.getBlock())) : 0;
	}

	public static boolean tryInsertMedium(@Nullable BlockEntity be, ItemStack stack, boolean simulate) {
		if (be == null || !isMedium(be.getBlockState().getBlock()) || !isRocketAmmo(stack)) {
			return false;
		}
		int n = mediumAmmo(be);
		if (n >= MEDIUM_FULL) {
			return false;
		}
		if (!simulate) {
			be.getPersistentData().putDouble(MEDIUM_NBT, n + 1);
			be.setChanged();
			syncMediumModel(be);
		}
		return true;
	}

	public static void ensureMediumLoaded(BlockEntity be) {
		if (be == null) {
			return;
		}
		CompoundTag data = be.getPersistentData();
		if (!data.contains(MEDIUM_NBT)) {
			data.putDouble(MEDIUM_NBT, 0);
			be.setChanged();
		}
		syncMediumModel(be);
	}

	public static boolean reload(LevelAccessor world, BlockPos pos, @Nullable Player player) {
		if (world == null || pos == null) {
			return false;
		}
		if (reloadLocked(player, world)) {
			return false;
		}
		BlockState state = world.getBlockState(pos);
		if (isMedium(state.getBlock())) {
			return reloadMedium(world, pos, player);
		}
		boolean bareRack = state.getBlock() == MianbaosModernwarfareModBlocks.RACK.get();
		if (!isLight(state.getBlock()) && !bareRack) {
			return false;
		}
		// 空通用挂架只接受玩家手里的火箭弹（改装成 1 发的火箭巢）；创造模式也不能用导弹把挂架变成火箭巢
		if (bareRack && !heldRocketAmmo(player)) {
			return false;
		}
		if (!bareRack && lightAmmo(state.getBlock()) >= LIGHT_FULL) {
			return false;
		}
		if (!takeRocket(player, world)) {
			return false;
		}
		if (bareRack) {
			Block one = lightBlock("radaraddon", 1);
			if (one == null) {
				return false;
			}
			world.setBlock(pos, MountableWeaponRack.copyFacing(state, one.defaultBlockState()), 3);
		} else {
			world.setBlock(pos, prevLight(state), 3);
		}
		markReloaded(player, world);
		if (world instanceof Level lv && !lv.isClientSide) {
			com.yourname.radaraddon.munition.MunitionLoad.onInserted(world, pos);
		}
		return true;
	}

	private static boolean reloadMedium(LevelAccessor world, BlockPos pos, @Nullable Player player) {
		BlockEntity be = world.getBlockEntity(pos);
		if (be == null) {
			return false;
		}
		int n = mediumAmmo(be);
		if (n >= MEDIUM_FULL) {
			return false;
		}
		if (!takeRocket(player, world)) {
			return false;
		}
		be.getPersistentData().putDouble(MEDIUM_NBT, n + 1);
		be.setChanged();
		syncMediumModel(be);
		markReloaded(player, world);
		if (world instanceof Level lv && !lv.isClientSide) {
			com.yourname.radaraddon.munition.MunitionLoad.onInserted(world, pos);
		}
		return true;
	}

	private static final String RELOAD_LOCK = "radar_rk_rl";
	private static final int RELOAD_LOCK_TICKS = 10;

	private static boolean reloadLocked(@Nullable Player player, LevelAccessor world) {
		if (player == null || !(world instanceof Level lv)) {
			return false;
		}
		return player.getPersistentData().getLong(RELOAD_LOCK) > lv.getGameTime();
	}

	private static void markReloaded(@Nullable Player player, LevelAccessor world) {
		if (player == null || !(world instanceof Level lv)) {
			return;
		}
		player.getPersistentData().putLong(RELOAD_LOCK, lv.getGameTime() + RELOAD_LOCK_TICKS);
	}

	private static boolean takeRocket(@Nullable Player player, LevelAccessor world) {
		if (player == null) {
			return world instanceof Level lv && !lv.isClientSide;
		}
		ItemStack held = rocketInHand(player);
		if (held.isEmpty()) {
			return false;
		}
		if (player.isCreative() || (player instanceof net.minecraft.server.level.ServerPlayer sp
				&& sp.gameMode.getGameModeForPlayer() == GameType.CREATIVE)) {
			return true;
		}
		held.shrink(1);
		return true;
	}

	private static boolean heldRocketAmmo(@Nullable Player player) {
		return player != null && !rocketInHand(player).isEmpty();
	}

	private static ItemStack rocketInHand(@Nullable Player player) {
		if (player == null) {
			return ItemStack.EMPTY;
		}
		ItemStack held = player.getMainHandItem();
		if (isRocketAmmo(held)) {
			return held;
		}
		held = player.getOffhandItem();
		return isRocketAmmo(held) ? held : ItemStack.EMPTY;
	}

	public static boolean isRocketAmmo(@Nullable ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return false;
		}
		if (stack.getItem() == MianbaosModernwarfareModItems.ROCKETS.get()) {
			return true;
		}
		ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
		return id != null && "rockets".equals(id.getPath());
	}

	@Nullable
	public static BlockState nextLoaded(BlockState current, ItemStack stack) {
		if (!isRocketAmmo(stack) || current == null) {
			return null;
		}
		Block cur = current.getBlock();
		// 自动装填只给已经是火箭巢的补弹；空通用挂架不会被改装成火箭巢（原来打空的导弹挂架会被装上火箭）
		if (isLight(cur) && lightAmmo(cur) < LIGHT_FULL) {
			return prevLight(current);
		}
		return null;
	}
}
