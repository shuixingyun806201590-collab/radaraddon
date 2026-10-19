package com.yourname.radaraddon.bread.cannon;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.entity.AntiairmissiletansheEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModMobEffects;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.bread.world.inventory.PortableantiairmissilelaunchermodeMenu;
import com.yourname.radaraddon.item.LaserPointerOps;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.UUID;

/**
 * 肩射防空：按住瞄准、左键发射。弹药 {@code portableantiairmissile} / {@code _2}。
 * 禁止内部类。不走 RadarAddonNetwork。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ManpadsLauncherOps {

	private static final Logger LOG = LoggerFactory.getLogger("radaraddon/manpads");
	private static boolean clipWarned;

	public static final String NBT_AIMMING = "aimming";
	public static final String NBT_JAMED = "jamed";
	public static final String NBT_LOW = "lowspeed";
	public static final String NBT_HIGH = "highspeed";
	public static final String NBT_MODE = "mode";
	/** 客户端 HUD 可读：物品 NBT 会随手持同步，玩家 PD 不会。 */
	public static final String NBT_LOCKED_VIEW = "radaraddon_manpads_locked";
	public static final String NBT_MANPADS = "radaraddon_manpads";
	public static final String PD_LOCKTIME = "locktime";
	public static final String PD_LOCKTIME2 = "locktime2";
	public static final String PD_LOCKED = "locked";
	public static final String PD_TARGET = "AAtarget";
	public static final String PD_CANDIDATE = "radaraddon_manpads_candidate";
	public static final String PD_LOST_TICKS = "radaraddon_manpads_lost";
	public static final String PD_SWING = "radaraddon_manpads_swing";
	public static final String PD_LOCK_SFX = "radaraddon_manpads_lock_sfx";
	public static final String PD_SHIP = "radaraddon_manpads_ship";
	/** 导引头捕获的热源（IR-R2）：发射时交给导弹当初始指向。 */
	public static final String PD_CUE = "radaraddon_manpads_cue_";
	/** 单兵导引头的会话键（挂架位用一个固定值，玩家键区分不同人）。 */
	public static final long SEEKER_RACK_KEY = 0x4d414e5041445300L;

	public static final double LOCK_RANGE = 400.0;
	public static final double LOCK_HALF_CONE_DEG = 5.0;
	/** 右键对 VS 船：准星不必钉死碰撞体中心。 */
	private static final double SHIP_AIM_HALF_DEG = 8.0;
	/** 已经跟上的船：准星在船体附近晃一下仍算盯着。 */
	private static final double SHIP_HOLD_HALF_DEG = 16.0;
	public static final int COOLDOWN_TICKS = 100;
	public static final int LOCK_CYCLES = 3;
	public static final int LOCK_CYCLE_TICKS = 10;
	public static final int LOCK_BREAK_GRACE_TICKS = 10;

	private ManpadsLauncherOps() {}

	public static boolean isLauncher(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return false;
		}
		ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
		if (id == null || !"portableantiairmissilelauncher".equals(id.getPath())) {
			return false;
		}
		return "radaraddon".equals(id.getNamespace()) || "mianbaos_modernwarfare".equals(id.getNamespace());
	}

	public static boolean isSpent(ItemStack stack) {
		return stack != null && !stack.isEmpty() && stack.isDamageableItem()
				&& stack.getDamageValue() >= stack.getMaxDamage();
	}

	public static void ensureNbt(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return;
		}
		CompoundTag tag = stack.getOrCreateTag();
		if (!tag.contains(NBT_AIMMING)) {
			tag.putBoolean(NBT_AIMMING, false);
		}
		if (!tag.contains(NBT_JAMED)) {
			tag.putDouble(NBT_JAMED, 0.0);
		}
		if (!tag.contains(NBT_LOCKED_VIEW)) {
			tag.putBoolean(NBT_LOCKED_VIEW, false);
		}
		tag.putBoolean(NBT_LOW, true);
		tag.putBoolean(NBT_HIGH, false);
		tag.putString(NBT_MODE, "MISSILE 1");
	}

	public static String modeLabel(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return "";
		}
		String mode = stack.getOrCreateTag().getString(NBT_MODE);
		return mode == null ? "" : mode;
	}

	public static boolean isHighSpeed(ItemStack stack) {
		ensureNbt(stack);
		return stack.getOrCreateTag().getBoolean(NBT_HIGH)
				&& !stack.getOrCreateTag().getBoolean(NBT_LOW);
	}

	public static void setMissile1(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return;
		}
		CompoundTag tag = stack.getOrCreateTag();
		tag.putBoolean(NBT_LOW, true);
		tag.putBoolean(NBT_HIGH, false);
		tag.putString(NBT_MODE, "MISSILE 1");
	}

	public static void setMissile2(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return;
		}
		CompoundTag tag = stack.getOrCreateTag();
		tag.putBoolean(NBT_LOW, false);
		tag.putBoolean(NBT_HIGH, true);
		tag.putString(NBT_MODE, "MISSILE 2");
	}

	public static void beginAim(Player player, ItemStack stack) {
		if (player == null || stack == null) {
			return;
		}
		ensureNbt(stack);
		stack.getOrCreateTag().putBoolean(NBT_AIMMING, true);
		stack.getOrCreateTag().putBoolean(NBT_LOCKED_VIEW, false);
		if (player.level().isClientSide) {
			return;
		}
		clearLock(player, stack);
		playSound(player.level(), player.blockPosition().above(),
				"minecraft", "block.stone_button.click_on", 1.0F, 1.0F);
		player.displayClientMessage(Component.literal("开始锁定/SEARCHING"), true);
	}

	public static void endAim(Player player, ItemStack stack) {
		if (player == null || stack == null) {
			return;
		}
		stack.getOrCreateTag().putBoolean(NBT_AIMMING, false);
		stack.getOrCreateTag().putBoolean(NBT_LOCKED_VIEW, false);
		stack.getOrCreateTag().putDouble(NBT_JAMED, 0.0);
		clearLock(player, stack);
		if (player.level().isClientSide) {
			return;
		}
		playSound(player.level(), player.blockPosition().above(),
				"minecraft", "block.stone_button.click_off", 1.0F, 1.0F);
		player.displayClientMessage(Component.literal("关闭锁定/STOP SEARCHING"), true);
	}

	public static void clearLock(Player player) {
		clearLock(player, player == null ? null : player.getMainHandItem());
	}

	public static void clearLock(Player player, @Nullable ItemStack stack) {
		if (player == null) {
			return;
		}
		CompoundTag pd = player.getPersistentData();
		pd.putDouble(PD_LOCKTIME, 0.0);
		pd.putDouble(PD_LOCKTIME2, 0.0);
		pd.putBoolean(PD_LOCKED, false);
		pd.putString(PD_TARGET, "");
		pd.putLong(PD_SHIP, 0L);
		pd.remove(PD_CANDIDATE);
		pd.remove(PD_LOST_TICKS);
		pd.remove(PD_LOCK_SFX);
		for (String k : new String[]{"k", "s", "c", "e", "x", "y", "z"}) pd.remove(PD_CUE + k);
		if (stack != null && isLauncher(stack)) {
			stack.getOrCreateTag().putBoolean(NBT_LOCKED_VIEW, false);
		}
	}

	private static void playSound(Level level, BlockPos pos, String ns, String path, float vol, float pitch) {
		if (level == null || pos == null) {
			return;
		}
		var snd = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation(ns, path));
		if (snd == null) {
			return;
		}
		level.playSound(null, pos, snd, SoundSource.PLAYERS, vol, pitch);
	}

	public static void tickAim(Level level, Player player, ItemStack stack) {
		if (level == null || player == null || stack == null || stack.isEmpty()) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level) || level.isClientSide) {
			return;
		}
		ensureNbt(stack);
		if (!stack.getOrCreateTag().getBoolean(NBT_AIMMING)) {
			return;
		}
		if (player.hasEffect(MianbaosModernwarfareModMobEffects.JAMED.get())) {
			clearLock(player, stack);
			player.displayClientMessage(Component.literal("§c被干扰，无法锁定"), true);
			return;
		}
		if (!(level instanceof ServerLevel sl)) {
			return;
		}
		// IR-R2: the launcher's own IR seeker (same heat model as the missile) looks along the sight line.
		// It locks whatever is hot enough: aircraft, ships, players, mobs, burning things, flares, the sun.
		CompoundTag pd = player.getPersistentData();
		Object standing = VS2ReflectionHelper.getShipManagingPos(level, player.blockPosition());
		long own = standing == null ? 0L : VS2ReflectionHelper.getShipId(standing);
		var view = com.yourname.radaraddon.guidance.ir.IrRackSeeker.observe(sl,
				new com.yourname.radaraddon.guidance.aam.IrCaptureKey(
						com.yourname.radaraddon.guidance.aam.IrCaptureSession.playerKey(player.getUUID()), SEEKER_RACK_KEY),
				player.getEyePosition(), player.getLookAngle(), null,
				com.yourname.radaraddon.guidance.ir.IrSeekerSpec.MANPADS, own, player.getUUID());
		int sfx = pd.getInt(PD_LOCK_SFX) + 1;
		pd.putInt(PD_LOCK_SFX, sfx);
		if (view.captured()) {
			String key = view.cue.key();
			boolean fresh = !pd.getBoolean(PD_LOCKED) || !key.equals(pd.getString(PD_CANDIDATE));
			pd.putBoolean(PD_LOCKED, true);
			pd.putString(PD_CANDIDATE, key);
			pd.putString(PD_TARGET, view.cue.entity == null ? "" : view.cue.entity.toString());
			pd.putLong(PD_SHIP, view.cue.shipOrZero());
			view.cue.save(pd, PD_CUE);
			pd.putInt(PD_LOST_TICKS, 0);
			setLockedView(player, stack, true);
			if (fresh) {
				playSound(level, player.blockPosition(), "radaraddon", "aps_on", 1.0F, 1.6F);
				player.displayClientMessage(Component.literal("§a已锁定/LOCKED"), true);
			} else if (sfx % 3 == 0) {
				playSound(level, player.blockPosition(), "radaraddon", "aps_on", 0.6F, 1.9F);
			}
			return;
		}
		if (pd.getBoolean(PD_LOCKED)) {
			int lost = pd.getInt(PD_LOST_TICKS) + 1;
			pd.putInt(PD_LOST_TICKS, lost);
			if (lost <= LOCK_BREAK_GRACE_TICKS) {
				return;
			}
			clearLock(player, stack);
		}
		setLockedView(player, stack, false);
		// Growl: pitch and volume follow the heat in the seeker's view; silence when there is none.
		if (view.signal > 0.04 && sfx % 4 == 0) {
			float sig = (float) view.signal;
			playSound(level, player.blockPosition(), "radaraddon", "aps_on", 0.2F + 0.4F * sig, 0.6F + 0.8F * sig);
		}
		if (view.code == com.yourname.radaraddon.guidance.aam.IrCaptureRules.WARMUP && sfx % 10 == 1) {
			player.displayClientMessage(Component.literal("正在锁定/LOCKING"), true);
		}
	}

	private static void setLockedView(Player player, ItemStack stack, boolean locked) {
		if (stack == null) {
			return;
		}
		CompoundTag tag = stack.getOrCreateTag();
		if (tag.getBoolean(NBT_LOCKED_VIEW) == locked) {
			return;
		}
		tag.putBoolean(NBT_LOCKED_VIEW, locked);
		if (player instanceof ServerPlayer sp) {
			sp.inventoryMenu.broadcastChanges();
		}
	}

	public static void tryFire(Player player) {
		if (player == null || player.level() == null || player.level().isClientSide) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(player.level())) {
			return;
		}
		ItemStack stack = player.getMainHandItem();
		if (!isLauncher(stack)) {
			return;
		}
		if (isSpent(stack)) {
			player.displayClientMessage(Component.literal("§e发射器已空，用防空导弹合成装填"), true);
			return;
		}
		if (player.getCooldowns().isOnCooldown(stack.getItem())) {
			return;
		}
		if (player.hasEffect(MianbaosModernwarfareModMobEffects.JAMED.get())) {
			player.displayClientMessage(Component.literal("§c被干扰，无法发射"), true);
			return;
		}
		ensureNbt(stack);
		if (!stack.getOrCreateTag().getBoolean(NBT_AIMMING)) {
			player.displayClientMessage(Component.literal("§e先右键瞄准再锁定发射"), true);
			return;
		}
		if (!player.getPersistentData().getBoolean(PD_LOCKED)) {
			player.displayClientMessage(Component.literal("§e尚未锁定目标"), true);
			return;
		}
		com.yourname.radaraddon.guidance.ir.IrCue cue = com.yourname.radaraddon.guidance.ir.IrCue.load(player.getPersistentData(), PD_CUE);
		if (cue == null) {
			clearLock(player, stack);
			player.displayClientMessage(Component.literal("§e目标已丢失，需要重新锁定"), true);
			return;
		}
		boolean creative = player instanceof ServerPlayer sp
				&& sp.gameMode.getGameModeForPlayer() == GameType.CREATIVE;
		Level level = player.level();
		if (!(level instanceof ServerLevel server)) {
			return;
		}
		Vec3 look = player.getLookAngle();
		Vec3 from = player.getEyePosition().add(look.scale(2.0));

		AbstractArrow arrow = new AntiairmissiletansheEntity(
				MianbaosModernwarfareModEntities.ANTIAIRMISSILETANSHE.get(), player, server);
		arrow.setOwner(player);
		arrow.setBaseDamage(20.0);
		arrow.setKnockback(5);
		arrow.setSilent(true);
		arrow.setPos(from.x, from.y, from.z);
		float speed = 2.0F;
		arrow.shoot(look.x, look.y, look.z, speed, 0.0F);
		AaLauncherAmmo.tagMissile(arrow, 1);
		arrow.getPersistentData().putBoolean(NBT_MANPADS, true);
		// The captured heat source is only the missile seeker's initial pointing, never an identity lock.
		com.yourname.radaraddon.guidance.ir.IrSeekerFlight.cue(arrow, cue);
		RackVsLaunch.stampShipVelocityBeforeSpawn(arrow, server, player.blockPosition());
		Object ship = VS2ReflectionHelper.getShipManagingPos(server, player.blockPosition());
		if (ship != null) {
			long sid = VS2ReflectionHelper.getShipId(ship);
			if (sid != 0L) {
				arrow.getPersistentData().putLong("launch_ship", sid);
				int iff = IffRegistry.get(server, sid);
				if (iff != 0) {
					arrow.getPersistentData().putInt(LaserPointerOps.NBT_LAUNCH_IFF, iff);
				}
			}
		}
		if (!server.addFreshEntity(arrow)) {
			player.displayClientMessage(Component.literal("§c导弹生成失败，未消耗弹药"), true);
			return;
		}

		playSound(level, player.blockPosition(), "radaraddon", "rocket_launcher", 2.0F, 0.6F);
		player.push(look.x * -0.2, look.y * -0.2, look.z * -0.2);
		clearLock(player, stack);
		if (!creative) {
			stack.setDamageValue(stack.getMaxDamage());
		}
		player.displayClientMessage(Component.literal("§a发射"), true);
	}

	private static int countAmmo(Player player, Item ammo) {
		if (player == null || ammo == null) {
			return 0;
		}
		int n = 0;
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack s = player.getInventory().getItem(i);
			if (!s.isEmpty() && s.getItem() == ammo) {
				n += s.getCount();
			}
		}
		return n;
	}

	private static boolean consumeAmmo(Player player, Item ammo) {
		if (player == null || ammo == null) {
			return false;
		}
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack s = player.getInventory().getItem(i);
			if (!s.isEmpty() && s.getItem() == ammo) {
				s.shrink(1);
				return true;
			}
		}
		return false;
	}

	@SubscribeEvent
	public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
		if (event.phase != TickEvent.Phase.END) {
			return;
		}
		Player player = event.player;
		if (player == null || player.level() == null || player.level().isClientSide) {
			return;
		}
		onSwing(player);
	}

	public static void onSwing(Player player) {
		if (player == null || player.level().isClientSide) {
			return;
		}
		CompoundTag pd = player.getPersistentData();
		if (!player.swinging) {
			pd.putBoolean(PD_SWING, false);
			return;
		}
		if (pd.getBoolean(PD_SWING)) {
			return;
		}
		pd.putBoolean(PD_SWING, true);
		if (isLauncher(player.getMainHandItem())) {
			tryFire(player);
		}
	}

	public static void openModeGui(Player player) {
		if (!(player instanceof ServerPlayer sp)) {
			return;
		}
		ItemStack stack = player.getMainHandItem();
		if (!isLauncher(stack)) {
			return;
		}
		ensureNbt(stack);
		BlockPos pos = sp.blockPosition();
		NetworkHooks.openScreen(sp, new SimpleMenuProvider(
				(id, inv, p) -> new PortableantiairmissilelaunchermodeMenu(id, inv, pos),
				Component.translatable("item.radaraddon.portableantiairmissilelauncher")), pos);
		playSound(sp.level(), pos, "minecraft", "block.snow.place", 1.0F, 1.0F);
	}

	public static boolean applyModeButton(Player player, int button) {
		if (player == null) {
			return false;
		}
		ItemStack stack = player.getMainHandItem();
		if (!isLauncher(stack)) {
			return false;
		}
		if (button == 0) {
			setMissile1(stack);
			player.displayClientMessage(Component.literal("MISSILE 1  红外"), true);
			return true;
		}
		if (button == 1) {
			setMissile2(stack);
			player.displayClientMessage(Component.literal("MISSILE 2  红外+雷达"), true);
			return true;
		}
		return false;
	}

	@Nullable
	public static Entity resolveLocked(Level level, String uuid) {
		if (level == null || uuid == null || uuid.isEmpty() || !(level instanceof ServerLevel sl)) {
			return null;
		}
		try {
			return sl.getEntity(UUID.fromString(uuid));
		} catch (Exception ignored) {
			return null;
		}
	}
}
