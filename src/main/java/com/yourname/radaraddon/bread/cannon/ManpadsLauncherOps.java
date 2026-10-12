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
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.vs2.WorldShipRayKind;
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

	/** 便携防空已指定目标身份；飞行中仍须服从红外 FOV、记忆、诱饵与过靶规则。 */
	public static boolean isDesignated(Entity missile) {
		if (missile == null) {
			return false;
		}
		CompoundTag tag = missile.getPersistentData();
		if (!tag.getBoolean(NBT_MANPADS)) {
			return false;
		}
		return tag.getLong("target_ship") != 0L || !tag.getString("target").isEmpty();
	}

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
		Entity target = findAirTarget(level, player);
		long shipId = target == null ? findAimedShip(level, player) : 0L;
		CompoundTag pd = player.getPersistentData();
		if (target == null && shipId == 0L) {
			pd.putBoolean(PD_LOCKED, false);
			pd.putString(PD_TARGET, "");
			pd.putLong(PD_SHIP, 0L);
			setLockedView(player, stack, false);
			int lost = pd.getInt(PD_LOST_TICKS) + 1;
			pd.putInt(PD_LOST_TICKS, lost);
			if (lost > LOCK_BREAK_GRACE_TICKS) {
				clearLock(player, stack);
			}
			return;
		}
		String targetId = target != null ? target.getStringUUID() : "ship:" + shipId;
		String label = target != null ? target.getDisplayName().getString() : "VS舰";
		String candidate = pd.getString(PD_CANDIDATE);
		if (!targetId.equals(candidate)) {
			pd.putDouble(PD_LOCKTIME, 0.0);
			pd.putDouble(PD_LOCKTIME2, 0.0);
			pd.putBoolean(PD_LOCKED, false);
			pd.putString(PD_TARGET, "");
			pd.putLong(PD_SHIP, 0L);
			setLockedView(player, stack, false);
			pd.putString(PD_CANDIDATE, targetId);
		}
		pd.putInt(PD_LOST_TICKS, 0);
		if (target instanceof LivingEntity living && !living.level().isClientSide) {
			living.addEffect(new net.minecraft.world.effect.MobEffectInstance(
					net.minecraft.world.effect.MobEffects.GLOWING, 5, 1, false, false));
			living.addEffect(new net.minecraft.world.effect.MobEffectInstance(
					MianbaosModernwarfareModMobEffects.RADAR_LOCKON.get(), 5, 1, false, false));
		}
		if (pd.getBoolean(PD_LOCKED)) {
			pd.putString(PD_TARGET, targetId);
			pd.putLong(PD_SHIP, shipId);
			setLockedView(player, stack, true);
			int sfx = pd.getInt(PD_LOCK_SFX) + 1;
			pd.putInt(PD_LOCK_SFX, sfx);
			if (sfx % 10 == 1) {
				playSound(level, player.blockPosition(), "radaraddon", "aps_on", 0.8F, 1.2F);
				player.displayClientMessage(Component.literal("已锁定/LOCKED :" + label), true);
			}
			return;
		}
		pd.putDouble(PD_LOCKTIME, pd.getDouble(PD_LOCKTIME) + 1.0);
		if (pd.getDouble(PD_LOCKTIME) >= LOCK_CYCLE_TICKS) {
			pd.putDouble(PD_LOCKTIME, 0.0);
			pd.putDouble(PD_LOCKTIME2, pd.getDouble(PD_LOCKTIME2) + 1.0);
			playSound(level, player.blockPosition(), "radaraddon", "aps_on", 0.5F, 1.2F);
			player.displayClientMessage(Component.literal("正在锁定/LOCKING :" + label), true);
		}
		if (pd.getDouble(PD_LOCKTIME2) >= LOCK_CYCLES) {
			pd.putBoolean(PD_LOCKED, true);
			pd.putString(PD_TARGET, targetId);
			pd.putLong(PD_SHIP, shipId);
			setLockedView(player, stack, true);
			pd.putInt(PD_LOCK_SFX, 0);
			playSound(level, player.blockPosition(), "radaraddon", "aps_on", 1.0F, 1.4F);
			player.displayClientMessage(Component.literal("§a已锁定/LOCKED :" + label), true);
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

	@Nullable
	private static Entity findAirTarget(Level level, Player player) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		AABB box = player.getBoundingBox().inflate(2.0).expandTowards(look.scale(LOCK_RANGE));
		List<Entity> found = level.getEntities(player, box, e -> isLockCandidate(player, e));
		Entity best = null;
		double bestAng = LOCK_HALF_CONE_DEG;
		for (Entity e : found) {
			Vec3 to = e.getEyePosition().subtract(eye);
			double dist = to.length();
			if (dist < 1.0 || dist > LOCK_RANGE) {
				continue;
			}
			double ang = Math.toDegrees(Math.acos(Mth.clamp(look.dot(to.scale(1.0 / dist)), -1.0, 1.0)));
			if (ang < bestAng) {
				bestAng = ang;
				best = e;
			}
		}
		return best;
	}

	/** 准星附近的 VS 船体素。空 AABB 不算。站着的本船跳过。 */
	private static long findAimedShip(Level level, Player player) {
		if (level == null || player == null || !VS2ReflectionHelper.isVS2Present()) {
			return 0L;
		}
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		if (look.lengthSqr() < 1.0e-8) {
			return 0L;
		}
		look = look.normalize();
		long own = 0L;
		Object standing = VS2ReflectionHelper.getShipManagingPos(level, player.blockPosition());
		if (standing != null) {
			own = VS2ReflectionHelper.getShipId(standing);
		}
		long hit = clipShipAlong(level, eye, look, own);
		if (hit != 0L) {
			return hit;
		}
		Vec3 side = new Vec3(-look.z, 0.0, look.x);
		if (side.lengthSqr() < 1.0e-6) {
			side = new Vec3(1.0, 0.0, 0.0);
		}
		side = side.normalize();
		Vec3 up = look.cross(side).normalize();
		hit = clipShipFan(level, eye, look, side, up, own, 4.0, 4);
		if (hit != 0L) {
			return hit;
		}
		hit = clipShipFan(level, eye, look, side, up, own, SHIP_AIM_HALF_DEG, 8);
		if (hit != 0L) {
			return hit;
		}
		long held = heldShipId(player);
		if (held != 0L && held != own && shipInLookCone(level, eye, look, held, SHIP_HOLD_HALF_DEG)) {
			return held;
		}
		return 0L;
	}

	private static long heldShipId(Player player) {
		CompoundTag pd = player.getPersistentData();
		long id = pd.getLong(PD_SHIP);
		if (id != 0L) {
			return id;
		}
		String cand = pd.getString(PD_CANDIDATE);
		if (cand == null || !cand.startsWith("ship:")) {
			return 0L;
		}
		try {
			return Long.parseLong(cand.substring(5));
		} catch (NumberFormatException ignored) {
			return 0L;
		}
	}

	private static long clipShipFan(Level level, Vec3 eye, Vec3 look, Vec3 side, Vec3 up,
			long own, double halfDeg, int spokes) {
		double rad = Math.toRadians(halfDeg);
		double along = Math.cos(rad);
		double out = Math.sin(rad);
		for (int i = 0; i < spokes; i++) {
			double a = i * (Math.PI * 2.0 / spokes);
			Vec3 dir = look.scale(along)
					.add(side.scale(out * Math.cos(a)))
					.add(up.scale(out * Math.sin(a)));
			long id = clipShipAlong(level, eye, dir, own);
			if (id != 0L) {
				return id;
			}
		}
		return 0L;
	}

	private static long clipShipAlong(Level level, Vec3 eye, Vec3 dir, long own) {
		if (dir.lengthSqr() < 1.0e-8) {
			return 0L;
		}
		try {
			WorldShipRayHit hit = WorldShipRayClip.clip(level, eye, eye.add(dir.normalize().scale(LOCK_RANGE)), own);
			if (hit == null || hit.kind() != WorldShipRayKind.SHIP || hit.shipId() == 0L || hit.shipId() == own) {
				return 0L;
			}
			return hit.shipId();
		} catch (Throwable t) {
			if (!clipWarned) {
				clipWarned = true;
				LOG.warn("[radaraddon] manpads ship aim skipped: {}", t.toString());
			}
			return 0L;
		}
	}

	private static boolean shipInLookCone(Level level, Vec3 eye, Vec3 look, long shipId, double halfDeg) {
		Object ship = VS2ReflectionHelper.getShipById(level, shipId);
		if (ship == null) {
			return false;
		}
		AABB box = VS2ReflectionHelper.getShipAABB(ship);
		if (box == null) {
			return false;
		}
		box = box.inflate(3.0);
		Vec3 near = new Vec3(
				Mth.clamp(eye.x, box.minX, box.maxX),
				Mth.clamp(eye.y, box.minY, box.maxY),
				Mth.clamp(eye.z, box.minZ, box.maxZ));
		Vec3 to = near.subtract(eye);
		double dist = to.length();
		if (dist < 1.0) {
			return true;
		}
		if (dist > LOCK_RANGE * 1.05) {
			return false;
		}
		double ang = Math.toDegrees(Math.acos(Mth.clamp(look.dot(to.scale(1.0 / dist)), -1.0, 1.0)));
		return ang <= halfDeg;
	}

	private static boolean isLockCandidate(Player shooter, Entity e) {
		if (e == null || e == shooter || !e.isAlive()) {
			return false;
		}
		if ("CameraBoundFakePlayer".equals(e.getDisplayName().getString())) {
			return false;
		}
		if (!(e instanceof LivingEntity living)) {
			return false;
		}
		if (living.onGround()) {
			return false;
		}
		if (living.hasEffect(MianbaosModernwarfareModMobEffects.JAMED.get())) {
			return false;
		}
		if (e instanceof Player other && (other.isSpectator() || other.isCreative() && other.isShiftKeyDown())) {
			return false;
		}
		String cn = e.getClass().getName().toLowerCase();
		if (cn.contains("tanshe") || cn.contains("laserpoint") || cn.contains("smokelauncher")
				|| cn.contains("countermeasure") || cn.contains("mortargas")) {
			return false;
		}
		String a = teamName(shooter);
		String b = teamName(e);
		return a.isEmpty() || b.isEmpty() || !a.equals(b);
	}

	private static String teamName(Entity e) {
		if (!(e instanceof LivingEntity living) || living.level() == null) {
			return "";
		}
		String key = e instanceof Player p ? p.getGameProfile().getName() : e.getStringUUID();
		var team = living.level().getScoreboard().getPlayersTeam(key);
		return team == null ? "" : team.getName();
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
		String lockedTarget = player.getPersistentData().getString(PD_TARGET);
		long shipLock = player.getPersistentData().getLong(PD_SHIP);
		Entity lockedEntity = shipLock != 0L ? null : resolveLocked(player.level(), lockedTarget);
		if (shipLock == 0L && (lockedEntity == null || !lockedEntity.isAlive())) {
			clearLock(player, stack);
			player.displayClientMessage(Component.literal("§e目标已丢失，需要重新锁定"), true);
			return;
		}
		if (shipLock != 0L) {
			if (!aimedShipInRange(player, shipLock)) {
				clearLock(player, stack);
				player.displayClientMessage(Component.literal("§e目标超出射程，需要重新锁定"), true);
				return;
			}
		} else {
			double dist = player.getEyePosition().distanceTo(lockedEntity.getEyePosition());
			if (dist > LOCK_RANGE * 1.15) {
				clearLock(player, stack);
				player.displayClientMessage(Component.literal("§e目标超出射程，需要重新锁定"), true);
				return;
			}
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
		arrow.getPersistentData().putString("radaraddon_guidance", "PURSUIT");
		if (shipLock != 0L) {
			arrow.getPersistentData().putLong("target_ship", shipLock);
		} else {
			arrow.getPersistentData().putString("target", lockedTarget);
		}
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

	private static boolean aimedShipInRange(Player player, long shipId) {
		if (player == null || shipId == 0L || player.level() == null) {
			return false;
		}
		Object ship = VS2ReflectionHelper.getShipById(player.level(), shipId);
		if (ship == null) {
			return false;
		}
		net.minecraft.world.phys.AABB box = VS2ReflectionHelper.getShipAABB(ship);
		if (box == null) {
			return false;
		}
		double max = LOCK_RANGE * 1.15;
		return box.inflate(4.0).distanceToSqr(player.getEyePosition()) <= max * max;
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
