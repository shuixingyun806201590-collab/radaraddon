package com.yourname.radaraddon.activity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import com.yourname.radaraddon.blueprint.BlueprintControlCraft;
import com.yourname.radaraddon.shipyard.FullShipIO;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.FireworkRocketItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.event.entity.player.FillBucketEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.level.PistonEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 活动维运行时：边界、进出、保存/重置、总闸。不每 tick 删船。
 * EventBus 顶层类，禁止内部 record。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ActivityOps {

	private static final int RESET_WAIT_TICKS = 60;

	private static String resetSlot;
	private static int resetWait;
	private static UUID resetNotify;
	private static String bootRestoreSlot;
	private static volatile boolean cachedEnabled = false;
	private static volatile boolean swapping;
	private static Field levelsField;

	public static boolean isResetting() {
		return resetWait > 0 || swapping;
	}

	private ActivityOps() {}

	public static ServerLevel resolve(MinecraftServer server) {
		return server == null ? null : server.getLevel(ActivityDim.KEY);
	}

	public static boolean isEnabled(MinecraftServer server) {
		if (server == null) return cachedEnabled;
		try {
			boolean on = ActivityGateData.get(server).enabled;
			cachedEnabled = on;
			return on;
		} catch (Throwable t) {
			return cachedEnabled;
		}
	}

	public static boolean shouldSkipTick(ServerLevel level) {
		if (level == null || !ActivityDim.is(level)) return false;
		if (isResetting()) return false;
		if (isEnabled(level.getServer())) return false;
		if (!level.players().isEmpty()) {
			kickAll(level.getServer());
		}
		return true;
	}

	public static Iterable<ServerLevel> levelsForTick(MinecraftServer server) {
		if (server == null) return List.of();
		Map<ResourceKey<Level>, ServerLevel> map = peekLevels(server);
		if (map == null || map.isEmpty()) {
			return fallbackLevels(server);
		}
		if (isEnabled(server) || isResetting()) {
			return map.values();
		}
		List<ServerLevel> out = new ArrayList<>(map.size());
		for (ServerLevel sl : map.values()) {
			if (sl != null && !ActivityDim.is(sl)) out.add(sl);
		}
		return out;
	}

	public static String status(MinecraftServer server) {
		boolean on = isEnabled(server);
		ServerLevel dim = resolve(server);
		int players = dim == null ? 0 : dim.players().size();
		return on
				? "§a活动维：开启 §7（在维 " + players + " 人，可用 /activity enter）"
				: "§c活动维：关闭 §7（不 tick、不能进入。OP /activity on 开启）";
	}

	public static String setEnabled(MinecraftServer server, boolean on) {
		if (server == null) return "§c无服务端";
		ActivityGateData data = ActivityGateData.get(server);
		if (data.enabled == on) {
			return on ? "§e活动维已经是开启状态" : "§e活动维已经是关闭状态";
		}
		if (!on) {
			int n = kickAll(server);
			freezeShips(server, true);
			ServerLevel dim = resolve(server);
			if (dim != null) {
				try {
					dim.save(null, true, false);
					dim.getChunkSource().save(true);
				} catch (Throwable t) {
					RadarAddonMod.LOGGER.warn("[activity] save on disable: {}", t.toString());
				}
			}
			data.setEnabled(false);
			cachedEnabled = false;
			return "§c活动维已关闭（已移出 " + n + " 人，本维不再 tick）";
		}
		data.setEnabled(true);
		cachedEnabled = true;
		freezeShips(server, false);
		ServerLevel dim = resolve(server);
		if (dim != null) applyBorder(dim);
		return "§a活动维已开启，可用 /activity enter";
	}

	public static String toggle(ServerPlayer player) {
		if (player == null || player.server == null) return "§c无法传送";
		if (ActivityDim.is(player.level())) return leave(player);
		return enter(player);
	}

	public static String enter(ServerPlayer player) {
		if (player == null || player.server == null) return "§c无法传送";
		if (com.yourname.radaraddon.eventplatform.EventPlatform.enrolled(player)) return "§c请先离开红蓝活动";
		if (isResetting()) return "§c活动维正在重置，请稍候再进";
		if (!isEnabled(player.server)) return "§c活动维已关闭。OP 输入 /activity on 开启";
		if (ActivityDim.is(player.level())) return "§e已在活动维";
		ServerLevel dest = resolve(player.server);
		if (dest == null) {
			return "§c找不到 radaraddon:activity（请双端重启一次让维度生成）";
		}
		if (ActivityInvStash.holding(player)) {
			ActivityInvStash.restore(player);
		}
		saveHome(player);
		applyBorder(dest);
		BlockPos spawn = ActivityDim.spawnPos();
		player.teleportTo(dest, spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5,
				player.getYRot(), player.getXRot());
		return "§a已进入活动维（背包已暂存，离开后归还）";
	}

	public static String leave(ServerPlayer player) {
		if (player == null || player.server == null) return "§c无法传送";
		boolean inDim = ActivityDim.is(player.level());
		boolean held = ActivityInvStash.holding(player);
		if (!inDim && !held) return "§e不在活动维";
		if (inDim) {
			restoreHome(player);
		} else {
			player.getPersistentData().remove(ActivityInvStash.HOME_TAG);
		}
		ActivityInvStash.restore(player);
		return "§e已离开活动维（背包已归还）";
	}

	public static String kick(ServerPlayer target) {
		if (target == null) return "§c找不到玩家";
		if (!ActivityDim.is(target.level())) {
			return "§e" + target.getGameProfile().getName() + " 不在活动维";
		}
		String msg = leave(target);
		target.displayClientMessage(Component.literal("§c已被移出活动维"), false);
		return "§a已踢出 " + target.getGameProfile().getName() + " · " + msg;
	}

	public static int kickAll(MinecraftServer server) {
		ServerLevel dim = resolve(server);
		if (dim == null) return 0;
		int n = 0;
		for (ServerPlayer p : List.copyOf(dim.players())) {
			leave(p);
			p.displayClientMessage(Component.literal("§c已被移出活动维"), false);
			n++;
		}
		return n;
	}

	public static String save(MinecraftServer server, String rawSlot) {
		if (server == null) return "§c无服务端";
		if (resetWait > 0) return "§c正在重置，请稍候再保存";
		String slot = ActivitySnapFiles.sanitizeSlot(rawSlot);
		ServerLevel dim = resolve(server);
		if (dim == null) return "§c找不到活动维（请双端重启）";
		try {
			dim.save(null, true, false);
			dim.getChunkSource().save(true);
			Path dest = ActivitySnapFiles.slotDir(server, slot);
			Path src = ActivityLiveRestore.peekWorldDir(dim);
			if (src == null || !Files.isDirectory(src)) src = ActivitySnapFiles.dimDir(server);
			int files = ActivitySnapFiles.copyWorldFiles(src, dest);
			if (files <= 0) {
				RadarAddonMod.LOGGER.warn("[activity] save copied 0 files from {}", src);
				return "§c保存失败：没拷到区块文件（" + src + "）。请先进 /activity enter 再 save";
			}
			CompoundTag ships = captureShips(dim);
			ActivitySnapFiles.writeShips(dest, ships);
			int n = ActivitySnapFiles.shipsList(ships).size();
			RadarAddonMod.LOGGER.info("[activity] saved slot={} files={} ships={} from {}", slot, files, n, src);
			return "§a已保存活动维槽 §f" + slot + " §a· 区块文件 " + files + " · 船 " + n;
		} catch (Exception e) {
			RadarAddonMod.LOGGER.error("[activity] save failed", e);
			return "§c保存失败: " + e.getMessage();
		}
	}

	public static String list(MinecraftServer server) {
		if (server == null) return "§c无服务端";
		List<String> slots = ActivitySnapFiles.listSlots(server);
		if (slots.isEmpty()) return "§e没有活动维快照。用法 /activity save [名]";
		return "§a活动维快照: §f" + String.join("§7, §f", slots);
	}

	public static String reset(MinecraftServer server, String rawSlot, UUID notify) {
		if (server == null) return "§c无服务端";
		if (resetWait > 0) return "§c已在重置 " + resetSlot;
		String slot = ActivitySnapFiles.sanitizeSlot(rawSlot);
		if (!ActivitySnapFiles.slotExists(server, slot)) {
			return "§c没有槽 §f" + slot + "§c。先 /activity save";
		}
		if (!ActivitySnapFiles.slotHasWorldFiles(server, slot)) {
			return "§c槽 §f" + slot + "§c 没有区块文件。请再 /activity save 一次";
		}
		ServerLevel dim = resolve(server);
		if (dim == null) return "§c找不到活动维（请双端重启）";
		int kicked = kickAll(server);
		int dropped = dropShips(dim);
		discardLooseEntities(dim);
		resetSlot = slot;
		resetWait = RESET_WAIT_TICKS;
		resetNotify = notify;
		return "§e正在重置活动维 → §f" + slot + " §e（已移出 " + kicked + " 人，清船 " + dropped
				+ "）。约 " + (RESET_WAIT_TICKS / 20) + " 秒后卸块写回。";
	}

	@SubscribeEvent
	public static void onAboutToStart(ServerAboutToStartEvent event) {
		cachedEnabled = false;
		resetWait = 0;
		resetSlot = null;
		resetNotify = null;
		bootRestoreSlot = ActivitySnapFiles.applyPendingBeforeLoad(event.getServer());
	}

	@SubscribeEvent
	public static void onStarted(ServerStartedEvent event) {
		MinecraftServer server = event.getServer();
		if (bootRestoreSlot != null) {
			String slot = bootRestoreSlot;
			bootRestoreSlot = null;
			ServerLevel dim = resolve(server);
			if (dim != null) {
				try {
					dropShips(dim);
					discardLooseEntities(dim);
					int n = redeployShips(dim, ActivitySnapFiles.readShips(ActivitySnapFiles.slotDir(server, slot)));
					ActivitySnapFiles.clearPending(server);
					RadarAddonMod.LOGGER.info("[activity] boot restore slot={} ships={}", slot, n);
				} catch (Exception e) {
					RadarAddonMod.LOGGER.error("[activity] boot ship restore failed", e);
				}
			}
		}
		if (!isEnabled(server)) {
			freezeShips(server, true);
			RadarAddonMod.LOGGER.info("[activity] gate off: dimension will not tick");
		}
	}

	@SubscribeEvent
	public static void onWorldLoad(LevelEvent.Load event) {
		if (!(event.getLevel() instanceof ServerLevel sl) || !ActivityDim.is(sl)) return;
		applyBorder(sl);
		sl.setDefaultSpawnPos(ActivityDim.spawnPos(), 0f);
	}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		MinecraftServer server = event.getServer();
		if (resetWait > 0) {
			resetWait--;
			if (resetWait <= 0) {
				swapping = true;
				try {
					finishReset(server);
				} finally {
					swapping = false;
				}
			}
		}
		if (!isEnabled(server)) {
			ServerLevel dim = resolve(server);
			if (dim != null && !dim.players().isEmpty()) kickAll(server);
			return;
		}
		ServerLevel dim = resolve(server);
		if (dim == null) return;
		applyBorder(dim);
		clampPlayers(dim);
	}

	@SubscribeEvent
	public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
		if (!(event.getEntity() instanceof ServerPlayer sp)) return;
		if (ActivityDim.is(sp.level()) && !isEnabled(sp.server)) {
			leave(sp);
			sp.sendSystemMessage(Component.literal("§c活动维已关闭，已送回"));
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onChangedDim(PlayerEvent.PlayerChangedDimensionEvent event) {
		if (!(event.getEntity() instanceof ServerPlayer sp)) return;
		if (!ActivityDim.KEY.equals(event.getTo())) return;
		if (isEnabled(sp.server)) return;
		leave(sp);
		sp.sendSystemMessage(Component.literal("§c活动维已关闭"));
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onTravel(EntityTravelToDimensionEvent event) {
		if (!ActivityDim.KEY.equals(event.getDimension())) return;
		if (event.getEntity().level().isClientSide()) return;
		MinecraftServer server = event.getEntity().getServer();
		if (!isEnabled(server)) event.setCanceled(true);
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onJoin(EntityJoinLevelEvent event) {
		if (event.getLevel().isClientSide() || !ActivityDim.is(event.getLevel())) return;
		Entity e = event.getEntity();
		if (e instanceof Mob && !isValkyrienEntity(e)) {
			event.setCanceled(true);
			return;
		}
		if (e instanceof ThrownEnderpearl pearl
				&& !ActivityDim.inBlockBounds(pearl.getX(), pearl.getZ())) {
			event.setCanceled(true);
		}
	}

	/** VS 组船/物理实体会进船坞坐标；不能当普通生物拦掉，否则物理化半截崩服。 */
	private static boolean isValkyrienEntity(Entity e) {
		if (e == null) return false;
		if (VS2ShipOps.looksLikeShipyardCoord(e.position())) return true;
		String n = e.getClass().getName();
		if (n.contains("valkyrien") || n.contains("Valkyrien") || n.contains("VSPhysics")) return true;
		ResourceLocation id = EntityType.getKey(e.getType());
		return id != null && "valkyrienskies".equals(id.getNamespace());
	}

	private static boolean isShipyardBlock(BlockPos p) {
		return p != null && (Math.abs(p.getX()) > 8_000_000 || Math.abs(p.getZ()) > 8_000_000);
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onBreak(BlockEvent.BreakEvent event) {
		if (!ActivityDim.is(event.getLevel())) return;
		BlockPos p = event.getPos();
		if (!ActivityDim.inBlockBounds(p.getX(), p.getZ()) && !isShipyardBlock(p)) event.setCanceled(true);
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onPlace(BlockEvent.EntityPlaceEvent event) {
		if (!ActivityDim.is(event.getLevel())) return;
		BlockPos p = event.getPos();
		if (!ActivityDim.inBlockBounds(p.getX(), p.getZ()) && !isShipyardBlock(p)) event.setCanceled(true);
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onMultiPlace(BlockEvent.EntityMultiPlaceEvent event) {
		if (!ActivityDim.is(event.getLevel())) return;
		for (var block : event.getReplacedBlockSnapshots()) {
			BlockPos p = block.getPos();
			if (!ActivityDim.inBlockBounds(p.getX(), p.getZ()) && !isShipyardBlock(p)) {
				event.setCanceled(true);
				return;
			}
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onBucket(FillBucketEvent event) {
		if (event.getLevel() == null || event.getLevel().isClientSide() || !ActivityDim.is(event.getLevel())) return;
		if (event.getTarget() instanceof net.minecraft.world.phys.BlockHitResult bhr) {
			BlockPos p = bhr.getBlockPos();
			if (!ActivityDim.inBlockBounds(p.getX(), p.getZ())) event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
		if (event.getLevel().isClientSide() || !ActivityDim.is(event.getLevel())) return;
		BlockPos p = event.getPos();
		if (!ActivityDim.inBlockBounds(p.getX(), p.getZ())) {
			event.setCanceled(true);
			return;
		}
		BlockPos against = p.relative(event.getFace() == null ? net.minecraft.core.Direction.UP : event.getFace());
		if (!ActivityDim.inBlockBounds(against.getX(), against.getZ())
				&& (event.getItemStack().getItem() instanceof BucketItem
				|| event.getItemStack().getItem() instanceof FireworkRocketItem)) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onPiston(PistonEvent.Pre event) {
		if (!(event.getLevel() instanceof Level level) || !ActivityDim.is(level)) return;
		BlockPos pos = event.getPos();
		if (!ActivityDim.inBlockBounds(pos.getX(), pos.getZ())) {
			event.setCanceled(true);
			return;
		}
		BlockPos head = pos.relative(event.getDirection());
		if (!ActivityDim.inBlockBounds(head.getX(), head.getZ())) event.setCanceled(true);
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onPearl(EntityTeleportEvent.EnderPearl event) {
		if (!ActivityDim.is(event.getEntity().level())) return;
		if (!ActivityDim.inBlockBounds(event.getTargetX(), event.getTargetZ())) event.setCanceled(true);
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onChorus(EntityTeleportEvent.ChorusFruit event) {
		if (!ActivityDim.is(event.getEntity().level())) return;
		if (!ActivityDim.inBlockBounds(event.getTargetX(), event.getTargetZ())) event.setCanceled(true);
	}

	private static void finishReset(MinecraftServer server) {
		String slot = resetSlot;
		UUID notify = resetNotify;
		resetSlot = null;
		resetNotify = null;
		String msg;
		ServerLevel dim = resolve(server);
		if (dim == null || slot == null) {
			msg = "§c重置中断：活动维未加载";
			tell(server, notify, msg);
			return;
		}
		kickAll(server);
		dropShips(dim);
		discardLooseEntities(dim);
		Path src = ActivitySnapFiles.slotDir(server, slot);
		Path dest = ActivityLiveRestore.peekWorldDir(dim);
		if (dest == null || !Files.isDirectory(dest)) dest = ActivitySnapFiles.dimDir(server);
		try {
			boolean unloaded = ActivityLiveRestore.unloadAll(dim);
			if (!unloaded) {
				ActivitySnapFiles.writePending(server, slot);
				msg = "§e活动维内存区块没卸干净。已记下槽 §f" + slot
						+ "§e。请完全退出再开一次完成重置。";
				tell(server, notify, msg);
				return;
			}
			dim.noSave = true;
			ActivityLiveRestore.closeRegionHandles(dim);
			int files = ActivitySnapFiles.restoreWorldFiles(src, dest);
			dim.noSave = false;
			ActivityLiveRestore.reopenSpawn(dim);
			CompoundTag ships = ActivitySnapFiles.readShips(src);
			int n = redeployShips(dim, ships);
			applyBorder(dim);
			msg = "§a活动维已重置为槽 §f" + slot + " §a· 区块文件 " + files + " · 船 " + n
					+ "。请重新 /activity enter。";
			if (!isEnabled(server)) {
				freezeShips(server, true);
				msg += " §7（维仍关闭）";
			}
			RadarAddonMod.LOGGER.info("[activity] live reset slot={} files={} ships={} dest={}",
					slot, files, n, dest);
		} catch (Exception e) {
			dim.noSave = false;
			try {
				ActivityLiveRestore.reopenSpawn(dim);
			} catch (Throwable ignored) {
			}
			RadarAddonMod.LOGGER.warn("[activity] live restore locked, pending restart: {}", e.toString());
			try {
				ActivitySnapFiles.writePending(server, slot);
				msg = "§e磁盘占用中，已记下槽 §f" + slot + "§e。请完全退出再开一次，开服会自动还原。";
			} catch (Exception e2) {
				msg = "§c重置失败: " + e.getMessage();
			}
		}
		tell(server, notify, msg);
	}

	private static void tell(MinecraftServer server, UUID id, String msg) {
		if (msg == null) return;
		RadarAddonMod.LOGGER.info("[activity] {}", msg.replaceAll("§.", ""));
		if (id != null) {
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			if (p != null) p.sendSystemMessage(Component.literal(msg));
		}
		for (ServerPlayer op : server.getPlayerList().getPlayers()) {
			if (op.hasPermissions(2) && (id == null || !op.getUUID().equals(id))) {
				op.sendSystemMessage(Component.literal(msg));
			}
		}
	}

	static void applyBorder(ServerLevel level) {
		WorldBorder border = level.getWorldBorder();
		if (Math.abs(border.getCenterX() - ActivityDim.BORDER_CENTER) > 0.01
				|| Math.abs(border.getCenterZ() - ActivityDim.BORDER_CENTER) > 0.01
				|| Math.abs(border.getSize() - ActivityDim.BORDER_SIZE) > 0.01) {
			border.setCenter(ActivityDim.BORDER_CENTER, ActivityDim.BORDER_CENTER);
			border.setSize(ActivityDim.BORDER_SIZE);
			border.setWarningBlocks(8);
			border.setDamagePerBlock(0.2);
		}
	}

	private static void clampPlayers(ServerLevel level) {
		for (ServerPlayer p : level.players()) {
			if (ActivityDim.inBlockBounds(p.getX(), p.getZ())) continue;
			double nx = net.minecraft.util.Mth.clamp(p.getX(), -ActivityDim.BLOCK_LIMIT + 0.5,
					ActivityDim.BLOCK_LIMIT + 0.5);
			double nz = net.minecraft.util.Mth.clamp(p.getZ(), -ActivityDim.BLOCK_LIMIT + 0.5,
					ActivityDim.BLOCK_LIMIT + 0.5);
			p.teleportTo(nx, Math.max(p.getY(), ActivityDim.SPAWN_Y), nz);
			p.displayClientMessage(Component.literal("§e已拉回活动海边界"), true);
		}
	}

	private static CompoundTag captureShips(ServerLevel level) {
		CompoundTag root = new CompoundTag();
		ListTag list = new ListTag();
		root.put("ships", list);
		if (!VS2ReflectionHelper.isVS2Present()) return root;
		try {
			List<Object> ships = VS2ReflectionHelper.getAllShips(level);
			if (ships == null || ships.isEmpty()) return root;
			Set<Long> skip = new HashSet<>();
			for (Object ship : new ArrayList<>(ships)) {
				if (!isActivityShip(ship, level)) continue;
				long id = VS2ReflectionHelper.getShipId(ship);
				if (id > 0 && skip.contains(id)) continue;
				try {
					AircraftBlueprint bp = FullShipIO.snapshotKeepItems(level, ship, "activity-" + id);
					if (bp == null) continue;
					for (BlueprintControlCraft.CompanionPart c : bp.companions) {
						if (c != null && c.oldShipId > 0) skip.add(c.oldShipId);
					}
					CompoundTag one = new CompoundTag();
					Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
					if (pos == null) pos = new Vec3(bp.captureWorldX, bp.captureWorldY, bp.captureWorldZ);
					one.putDouble("x", pos.x);
					one.putDouble("y", pos.y);
					one.putDouble("z", pos.z);
					double yaw = VS2ReflectionHelper.getShipYawRadians(ship);
					one.putDouble("yaw", Double.isNaN(yaw) ? bp.yawRad : yaw);
					one.put("bp", bp.save());
					list.add(one);
				} catch (Throwable t) {
					RadarAddonMod.LOGGER.warn("[activity] snapshot ship {}: {}", id, t.toString());
				}
			}
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.warn("[activity] capture ships: {}", t.toString());
		}
		return root;
	}

	private static int redeployShips(ServerLevel level, CompoundTag root) {
		if (root == null) return 0;
		ListTag list = ActivitySnapFiles.shipsList(root);
		int n = 0;
		for (int i = 0; i < list.size(); i++) {
			CompoundTag one = list.getCompound(i);
			try {
				AircraftBlueprint bp = AircraftBlueprint.load(one.getCompound("bp"));
				if (bp == null || bp.blocks.isEmpty()) continue;
				double x = one.getDouble("x");
				double y = one.getDouble("y");
				double z = one.getDouble("z");
				double yaw = one.contains("yaw") ? one.getDouble("yaw") : bp.yawRad;
				if (!Double.isFinite(x) || !Double.isFinite(z)) {
					x = 0;
					y = ActivityDim.SPAWN_Y;
					z = 0;
				}
				BlockPos origin = FullShipIO.originAbovePlayer(new Vec3(x, y, z), bp, level);
				Object ship = FullShipIO.deployKeepItems(level, bp, origin, Rotation.NONE);
				if (ship == null) continue;
				if (Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z)) {
					VS2ShipOps.teleportShipPose(level, ship, new Vec3(x, y, z),
							Double.isNaN(yaw) ? Double.NaN : yaw);
				}
				n++;
			} catch (Throwable t) {
				RadarAddonMod.LOGGER.warn("[activity] redeploy ship {}: {}", i, t.toString());
			}
		}
		return n;
	}

	private static int dropShips(ServerLevel level) {
		if (!VS2ReflectionHelper.isVS2Present()) return 0;
		int dropped = 0;
		try {
			List<Object> ships = VS2ReflectionHelper.getAllShips(level);
			if (ships == null) return 0;
			for (Object ship : new ArrayList<>(ships)) {
				if (!isActivityShip(ship, level)) continue;
				if (VS2ShipOps.deleteShip(level, ship)) dropped++;
			}
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.debug("[activity] drop ships: {}", t.toString());
		}
		return dropped;
	}

	private static boolean isActivityShip(Object ship, ServerLevel level) {
		if (ship == null || level == null) return false;
		try {
			ServerLevel yard = VS2ReflectionHelper.getShipyardLevel(ship);
			if (yard != null) return ActivityDim.is(yard);
		} catch (Throwable ignored) {}
		try {
			java.lang.reflect.Method m = ship.getClass().getMethod("getChunkClaimDimension");
			Object dim = m.invoke(ship);
			if (dim instanceof ResourceKey<?> rk) {
				return ActivityDim.KEY.equals(rk);
			}
			if (dim instanceof ResourceLocation rl) {
				return ActivityDim.ID.equals(rl);
			}
			if (dim != null) {
				String s = String.valueOf(dim);
				return s.equals(ActivityDim.ID.toString()) || s.endsWith("radaraddon:activity");
			}
		} catch (Throwable ignored) {}
		return false;
	}

	private static void discardLooseEntities(ServerLevel level) {
		List<Entity> copy = new ArrayList<>();
		for (Entity e : level.getAllEntities()) {
			copy.add(e);
		}
		for (Entity e : copy) {
			if (e instanceof Player) continue;
			String n = e.getClass().getName();
			if (n.contains("valkyrien") || n.contains("Valkyrien") || n.contains("VSPhysics")) continue;
			try {
				e.discard();
			} catch (Throwable ignored) {
			}
		}
	}

	private static void freezeShips(MinecraftServer server, boolean frozen) {
		if (!VS2ReflectionHelper.isVS2Present()) return;
		ServerLevel dim = resolve(server);
		if (dim == null) return;
		try {
			List<Object> ships = VS2ReflectionHelper.getAllShips(dim);
			if (ships == null || ships.isEmpty()) return;
			int n = 0;
			for (Object ship : new ArrayList<>(ships)) {
				if (!isActivityShip(ship, dim)) continue;
				if (VsPhysics.setStatic(ship, frozen)) n++;
			}
			RadarAddonMod.LOGGER.info("[activity] ships static={} count={}", frozen, n);
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.debug("[activity] freeze ships: {}", t.toString());
		}
	}

	@SuppressWarnings("unchecked")
	private static Map<ResourceKey<Level>, ServerLevel> peekLevels(MinecraftServer server) {
		Field f = levelsField;
		if (f == null) {
			f = findLevelsField();
			levelsField = f;
		}
		if (f == null) return null;
		try {
			Object raw = f.get(server);
			if (raw instanceof Map<?, ?> map) {
				return (Map<ResourceKey<Level>, ServerLevel>) map;
			}
		} catch (Throwable ignored) {}
		return null;
	}

	private static Field findLevelsField() {
		for (String name : new String[]{"levels", "f_129762_"}) {
			try {
				Field f = MinecraftServer.class.getDeclaredField(name);
				f.setAccessible(true);
				return f;
			} catch (Throwable ignored) {}
		}
		for (Field f : MinecraftServer.class.getDeclaredFields()) {
			if (Map.class.isAssignableFrom(f.getType()) && f.getName().contains("level")) {
				f.setAccessible(true);
				return f;
			}
		}
		return null;
	}

	private static Iterable<ServerLevel> fallbackLevels(MinecraftServer server) {
		List<ServerLevel> out = new ArrayList<>();
		boolean on = isEnabled(server) || isResetting();
		for (ServerLevel sl : new ServerLevel[]{
				server.overworld(),
				server.getLevel(Level.NETHER),
				server.getLevel(Level.END),
				resolve(server)
		}) {
			if (sl == null) continue;
			if (!on && ActivityDim.is(sl)) continue;
			if (!out.contains(sl)) out.add(sl);
		}
		return out;
	}

	private static void saveHome(ServerPlayer player) {
		CompoundTag data = player.getPersistentData();
		CompoundTag home = new CompoundTag();
		ResourceLocation dim = player.level().dimension().location();
		home.putString("dim", dim.toString());
		home.putDouble("x", player.getX());
		home.putDouble("y", player.getY());
		home.putDouble("z", player.getZ());
		home.putFloat("yr", player.getYRot());
		home.putFloat("xr", player.getXRot());
		data.put(ActivityInvStash.HOME_TAG, home);
	}

	private static void restoreHome(ServerPlayer player) {
		MinecraftServer server = player.server;
		CompoundTag data = player.getPersistentData();
		ServerLevel dest = server.overworld();
		double x = dest.getSharedSpawnPos().getX() + 0.5;
		double y = dest.getSharedSpawnPos().getY();
		double z = dest.getSharedSpawnPos().getZ() + 0.5;
		float yr = player.getYRot();
		float xr = player.getXRot();
		if (data.contains(ActivityInvStash.HOME_TAG)) {
			CompoundTag home = data.getCompound(ActivityInvStash.HOME_TAG);
			ResourceLocation rl = ResourceLocation.tryParse(home.getString("dim"));
			if (rl != null) {
				ServerLevel found = server.getLevel(ResourceKey.create(Registries.DIMENSION, rl));
				if (found != null && !ActivityDim.is(found)) dest = found;
			}
			x = home.getDouble("x");
			y = home.getDouble("y");
			z = home.getDouble("z");
			yr = home.getFloat("yr");
			xr = home.getFloat("xr");
			data.remove(ActivityInvStash.HOME_TAG);
		}
		player.teleportTo(dest, x, y, z, yr, xr);
	}
}
