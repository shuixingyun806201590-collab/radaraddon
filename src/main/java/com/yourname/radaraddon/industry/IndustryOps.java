package com.yourname.radaraddon.industry;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.Ticket;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.FireworkRocketItem;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.entity.player.FillBucketEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.level.PistonEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 工业维运行时：世界边界、81 区块票、圈外禁搭、清 VS 船、丢掉越界票。
 * 不要在没人时卸区块：Create 应力网会把虚空桶写进 NBT，主世界同 Id 的齿轮也会坏。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class IndustryOps {

	private static final String HOME_TAG = "radaraddon_industry_home";
	private static final int TICKET_RADIUS = 2;
	private static final TicketType<ChunkPos> TICKET = TicketType.create(
			"radaraddon_industry",
			Comparator.comparingLong(ChunkPos::toLong),
			0
	);

	private static boolean ticketsHeld;

	private static Field ticketsField;
	private static Method removeTicketMethod;
	private static boolean ticketReflectFailed;

	private IndustryOps() {}

	public static ServerLevel resolve(MinecraftServer server) {
		return server == null ? null : server.getLevel(IndustryDim.KEY);
	}

	public static String toggle(ServerPlayer player) {
		if (player == null || player.server == null) return "§c无法传送";
		if (IndustryDim.is(player.level())) {
			return leave(player);
		}
		return enter(player);
	}

	public static String enter(ServerPlayer player) {
		if (player == null || player.server == null) return "§c无法传送";
		if (IndustryDim.is(player.level())) {
			return "§e已在工业维";
		}
		ServerLevel dest = resolve(player.server);
		if (dest == null) {
			return "§c找不到 radaraddon:industry（请双端重启一次让维度生成）";
		}
		saveHome(player);
		applyBorder(dest);
		holdTickets(dest);
		ensurePlatform(dest);
		BlockPos spawn = IndustryDim.spawnPos();
		player.teleportTo(dest, spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5,
				player.getYRot(), player.getXRot());
		return "§a已进入公共工业维";
	}

	public static String leave(ServerPlayer player) {
		if (player == null || player.server == null) return "§c无法传送";
		if (!IndustryDim.is(player.level())) {
			return "§e不在工业维";
		}
		restoreHome(player);
		return "§e已离开工业维";
	}

	public static String kick(ServerPlayer target) {
		if (target == null) return "§c找不到玩家";
		if (!IndustryDim.is(target.level())) {
			return "§e" + target.getGameProfile().getName() + " 不在工业维";
		}
		String msg = leave(target);
		target.displayClientMessage(Component.literal("§c已被移出工业维"), false);
		return "§a已踢出 " + target.getGameProfile().getName() + " · " + msg;
	}

	public static int kickAll(MinecraftServer server) {
		ServerLevel dim = resolve(server);
		if (dim == null) return 0;
		int n = 0;
		for (ServerPlayer p : List.copyOf(dim.players())) {
			leave(p);
			p.displayClientMessage(Component.literal("§c已被移出工业维"), false);
			n++;
		}
		return n;
	}

	@SubscribeEvent
	public static void onWorldLoad(LevelEvent.Load event) {
		if (!(event.getLevel() instanceof ServerLevel sl) || !IndustryDim.is(sl)) return;
		applyBorder(sl);
		sl.setDefaultSpawnPos(IndustryDim.spawnPos(), 0f);
		holdTickets(sl);
	}

	@SubscribeEvent
	public static void onLevelTick(TickEvent.LevelTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		if (!(event.level instanceof ServerLevel sl) || !IndustryDim.is(sl)) return;
		tick(sl);
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onJoin(EntityJoinLevelEvent event) {
		if (event.getLevel().isClientSide() || !IndustryDim.is(event.getLevel())) return;
		if (event.getEntity() instanceof Mob) {
			event.setCanceled(true);
			return;
		}
		if (event.getEntity() instanceof ThrownEnderpearl pearl) {
			if (!IndustryDim.inBlockBounds(pearl.getX(), pearl.getZ())) {
				event.setCanceled(true);
			}
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onBreak(BlockEvent.BreakEvent event) {
		if (!IndustryDim.is(event.getLevel())) return;
		BlockPos p = event.getPos();
		if (!IndustryDim.inBlockBounds(p.getX(), p.getZ())) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onPlace(BlockEvent.EntityPlaceEvent event) {
		if (!IndustryDim.is(event.getLevel())) return;
		BlockPos p = event.getPos();
		if (!IndustryDim.inBlockBounds(p.getX(), p.getZ())) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onMultiPlace(BlockEvent.EntityMultiPlaceEvent event) {
		if (!IndustryDim.is(event.getLevel())) return;
		for (var block : event.getReplacedBlockSnapshots()) {
			BlockPos p = block.getPos();
			if (!IndustryDim.inBlockBounds(p.getX(), p.getZ())) {
				event.setCanceled(true);
				return;
			}
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onFluidPlace(BlockEvent.FluidPlaceBlockEvent event) {
		if (!IndustryDim.is(event.getLevel())) return;
		BlockPos p = event.getPos();
		if (!IndustryDim.inBlockBounds(p.getX(), p.getZ())) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onBucket(FillBucketEvent event) {
		if (event.getLevel() == null || event.getLevel().isClientSide() || !IndustryDim.is(event.getLevel())) return;
		HitResult hit = event.getTarget();
		if (hit instanceof BlockHitResult bhr) {
			BlockPos p = bhr.getBlockPos();
			if (!IndustryDim.inBlockBounds(p.getX(), p.getZ())) {
				event.setCanceled(true);
			}
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
		if (event.getLevel().isClientSide() || !IndustryDim.is(event.getLevel())) return;
		BlockPos p = event.getPos();
		if (!IndustryDim.inBlockBounds(p.getX(), p.getZ())) {
			event.setCanceled(true);
			return;
		}
		BlockPos against = p.relative(event.getFace() == null ? Direction.UP : event.getFace());
		if (!IndustryDim.inBlockBounds(against.getX(), against.getZ())
				&& (event.getItemStack().getItem() instanceof BucketItem
				|| event.getItemStack().getItem() instanceof FireworkRocketItem)) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
		if (event.getLevel().isClientSide() || !IndustryDim.is(event.getLevel())) return;
		if (!(event.getItemStack().getItem() instanceof FireworkRocketItem)) return;
		if (!IndustryDim.inBlockBounds(event.getEntity().getX(), event.getEntity().getZ())) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onPiston(PistonEvent.Pre event) {
		if (!(event.getLevel() instanceof Level level) || !IndustryDim.is(level)) return;
		BlockPos pos = event.getPos();
		if (!IndustryDim.inBlockBounds(pos.getX(), pos.getZ())) {
			event.setCanceled(true);
			return;
		}
		BlockPos head = pos.relative(event.getDirection());
		if (!IndustryDim.inBlockBounds(head.getX(), head.getZ())) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onPearl(EntityTeleportEvent.EnderPearl event) {
		if (!IndustryDim.is(event.getEntity().level())) return;
		if (!IndustryDim.inBlockBounds(event.getTargetX(), event.getTargetZ())) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onChorus(EntityTeleportEvent.ChorusFruit event) {
		if (!IndustryDim.is(event.getEntity().level())) return;
		if (!IndustryDim.inBlockBounds(event.getTargetX(), event.getTargetZ())) {
			event.setCanceled(true);
		}
	}

	private static void tick(ServerLevel level) {
		applyBorder(level);
		if (!ticketsHeld || (level.getGameTime() % 100L) == 0L) {
			holdTickets(level);
		}
		int players = level.players().size();
		if (players <= 0) {
			return;
		}
		ensurePlatform(level);
		clampPlayers(level);
		if ((level.getGameTime() % 20L) == 0L) {
			stripForeignTickets(level);
			dropShips(level);
		}
	}

	static void applyBorder(ServerLevel level) {
		WorldBorder border = level.getWorldBorder();
		if (Math.abs(border.getCenterX() - IndustryDim.BORDER_CENTER) > 0.01
				|| Math.abs(border.getCenterZ() - IndustryDim.BORDER_CENTER) > 0.01
				|| Math.abs(border.getSize() - IndustryDim.BORDER_SIZE) > 0.01) {
			border.setCenter(IndustryDim.BORDER_CENTER, IndustryDim.BORDER_CENTER);
			border.setSize(IndustryDim.BORDER_SIZE);
			border.setWarningBlocks(2);
			border.setDamagePerBlock(0.2);
		}
	}

	static void ensurePlatform(ServerLevel level) {
		IndustrySavedData data = IndustrySavedData.get(level);
		if (data.platformReady && data.platformStyle >= IndustryDim.PLATFORM_STYLE) return;
		boolean restyle = data.platformReady;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int x = IndustryDim.BLOCK_MIN; x <= IndustryDim.BLOCK_MAX; x++) {
			for (int z = IndustryDim.BLOCK_MIN; z <= IndustryDim.BLOCK_MAX; z++) {
				cursor.set(x, IndustryDim.BEDROCK_Y, z);
				if (level.getBlockState(cursor).isAir()) {
					level.setBlock(cursor, Blocks.BEDROCK.defaultBlockState(), 2);
				}
				cursor.setY(IndustryDim.PLATFORM_Y);
				var here = level.getBlockState(cursor);
				if (here.isAir() || (restyle && IndustryDim.isReplaceableFloor(here))) {
					level.setBlock(cursor, IndustryDim.platformBlock(x, z), 2);
				}
			}
		}
		data.markPlatformReady(IndustryDim.PLATFORM_STYLE);
	}

	private static void holdTickets(ServerLevel level) {
		ServerChunkCache src = level.getChunkSource();
		for (int cx = IndustryDim.CHUNK_MIN; cx <= IndustryDim.CHUNK_MAX; cx++) {
			for (int cz = IndustryDim.CHUNK_MIN; cz <= IndustryDim.CHUNK_MAX; cz++) {
				ChunkPos pos = new ChunkPos(cx, cz);
				src.addRegionTicket(TICKET, pos, TICKET_RADIUS, pos, true);
			}
		}
		ticketsHeld = true;
	}

	private static void clampPlayers(ServerLevel level) {
		for (ServerPlayer p : level.players()) {
			double x = p.getX();
			double z = p.getZ();
			if (IndustryDim.inBlockBounds(x, z)) continue;
			double nx = Mth.clamp(x, IndustryDim.BLOCK_MIN + 0.5, IndustryDim.BLOCK_MAX + 0.5);
			double nz = Mth.clamp(z, IndustryDim.BLOCK_MIN + 0.5, IndustryDim.BLOCK_MAX + 0.5);
			double ny = Math.max(p.getY(), IndustryDim.SPAWN_Y);
			p.teleportTo(nx, ny, nz);
			p.displayClientMessage(Component.literal("§e已拉回工业平台"), true);
		}
	}

	private static void dropShips(ServerLevel level) {
		if (!VS2ReflectionHelper.isVS2Present()) return;
		try {
			List<Object> ships = VS2ReflectionHelper.getAllShips(level);
			if (ships == null || ships.isEmpty()) return;
			int dropped = 0;
			int skipped = 0;
			for (Object ship : new ArrayList<>(ships)) {
				// VS2 ShipWorld 全服共享：getAllShips(任意维) 会带出主世界船。
				// 认不出维度就跳过，绝不能按列表全删。
				if (!isIndustryShip(ship, level)) {
					skipped++;
					continue;
				}
				if (VS2ShipOps.deleteShip(level, ship)) dropped++;
			}
			if (dropped > 0) {
				RadarAddonMod.LOGGER.info("[industry] dropped {} VS ships in industry dim (skipped {})",
						dropped, skipped);
			} else if (skipped > 0) {
				RadarAddonMod.LOGGER.debug("[industry] no industry ships; skipped {} other-dim", skipped);
			}
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.debug("[industry] drop ships: {}", t.toString());
		}
	}

	/** 与 ArenaOps 同款：无法确认 ChunkClaim 维度时返回 false，防止误删主世界船。 */
	private static boolean isIndustryShip(Object ship, ServerLevel level) {
		if (ship == null || level == null) return false;
		try {
			ServerLevel yard = VS2ReflectionHelper.getShipyardLevel(ship);
			if (yard != null) return IndustryDim.is(yard);
		} catch (Throwable ignored) {}
		try {
			java.lang.reflect.Method m = ship.getClass().getMethod("getChunkClaimDimension");
			Object dim = m.invoke(ship);
			if (dim instanceof ResourceKey<?> rk) {
				return IndustryDim.KEY.equals(rk);
			}
			if (dim instanceof ResourceLocation rl) {
				return IndustryDim.ID.equals(rl);
			}
			if (dim != null) {
				String s = String.valueOf(dim);
				return s.equals(IndustryDim.ID.toString()) || s.endsWith("radaraddon:industry");
			}
		} catch (Throwable ignored) {}
		return false;
	}

	/**
	 * LOG-1 (0.1.4 server log): this used to look up {@code ServerChunkCache.distanceManager} by name, a field that does not exist (the
	 * distance manager lives on {@code ChunkMap}), so it threw UnableToFindFieldException on the first call and never ran again: out-of-bounds
	 * tickets in the industry dimension were never stripped. Now the distance manager comes from {@code chunkMap.getDistanceManager()} (as
	 * ActivityLiveRestore), and the private ticket map / removeTicket are resolved by production SRG name first, then the dev name (as
	 * MixinDistanceManagerNullPlayerSet / MixinDistanceManagerCensus). Anything unresolved: one WARN and the strip stays off (only cost: chunks
	 * outside the industry bounds stay loaded by whoever ticketed them).
	 */
	@SuppressWarnings("unchecked")
	private static void stripForeignTickets(ServerLevel level) {
		if (ticketReflectFailed) return;
		try {
			if (ticketsField == null) ticketsField = ticketMapField();
			if (removeTicketMethod == null) removeTicketMethod = removeTicketMethod();
			DistanceManager dm = level.getChunkSource().chunkMap.getDistanceManager();
			if (dm == null) return;
			it.unimi.dsi.fastutil.longs.Long2ObjectMap<net.minecraft.util.SortedArraySet<Ticket<?>>> map =
					(it.unimi.dsi.fastutil.longs.Long2ObjectMap<net.minecraft.util.SortedArraySet<Ticket<?>>>) ticketsField.get(dm);
			if (map == null || map.isEmpty()) return;

			List<long[]> keys = new ArrayList<>();
			List<Ticket<?>> doomed = new ArrayList<>();
			map.long2ObjectEntrySet().forEach(en -> {
				ChunkPos cp = new ChunkPos(en.getLongKey());
				if (IndustryDim.inChunkBounds(cp.x, cp.z)) return;
				for (Ticket<?> t : en.getValue()) {
					TicketType<?> type = t.getType();
					if (type == TicketType.PLAYER || type == TICKET) continue;
					keys.add(new long[]{en.getLongKey()});
					doomed.add(t);
				}
			});
			for (int i = 0; i < doomed.size(); i++) {
				try {
					removeTicketMethod.invoke(dm, keys.get(i)[0], doomed.get(i));
				} catch (Throwable ignored) {
				}
			}
		} catch (Throwable t) {
			ticketReflectFailed = true;
			RadarAddonMod.LOGGER.warn("[industry] cannot strip out-of-bounds tickets (strip disabled): {}", t.toString());
		}
	}

	/** {@code DistanceManager.tickets}: SRG f_140773_ (as ActivityLiveRestore), dev "tickets"; must be a Long2ObjectMap. */
	private static Field ticketMapField() throws NoSuchFieldException {
		for (String name : TICKETS_FIELD_NAMES) {
			try {
				Field f = DistanceManager.class.getDeclaredField(name);
				if (!it.unimi.dsi.fastutil.longs.Long2ObjectMap.class.isAssignableFrom(f.getType())) continue;
				f.setAccessible(true);
				return f;
			} catch (NoSuchFieldException ignored) {
			}
		}
		// Names unknown to this runtime: the first declared Long2ObjectMap<SortedArraySet<Ticket>> (generic signatures survive SRG renaming).
		// That is "tickets"; "forcedTickets" is declared after it, and a removeTicket on a ticket not in "tickets" changes nothing.
		for (Field f : DistanceManager.class.getDeclaredFields()) {
			if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
			if (!it.unimi.dsi.fastutil.longs.Long2ObjectMap.class.isAssignableFrom(f.getType())) continue;
			String g = f.getGenericType().getTypeName();
			if (!g.contains("SortedArraySet") || !g.contains("Ticket")) continue;
			f.setAccessible(true);
			return f;
		}
		throw new NoSuchFieldException("DistanceManager tickets " + String.join("/", TICKETS_FIELD_NAMES));
	}

	/** {@code DistanceManager.removeTicket(long, Ticket)}: SRG m_140818_, dev "removeTicket". */
	private static Method removeTicketMethod() throws NoSuchMethodException {
		for (String name : REMOVE_TICKET_NAMES) {
			try {
				Method m = DistanceManager.class.getDeclaredMethod(name, long.class, Ticket.class);
				m.setAccessible(true);
				return m;
			} catch (NoSuchMethodException ignored) {
			}
		}
		throw new NoSuchMethodException("DistanceManager removeTicket " + String.join("/", REMOVE_TICKET_NAMES));
	}

	static final String[] TICKETS_FIELD_NAMES = {"f_140773_", "tickets"};
	static final String[] REMOVE_TICKET_NAMES = {"m_140818_", "removeTicket"};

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
		data.put(HOME_TAG, home);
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
		if (data.contains(HOME_TAG)) {
			CompoundTag home = data.getCompound(HOME_TAG);
			ResourceLocation rl = ResourceLocation.tryParse(home.getString("dim"));
			if (rl != null) {
				ServerLevel found = server.getLevel(ResourceKey.create(Registries.DIMENSION, rl));
				if (found != null && !IndustryDim.is(found)) dest = found;
			}
			x = home.getDouble("x");
			y = home.getDouble("y");
			z = home.getDouble("z");
			yr = home.getFloat("yr");
			xr = home.getFloat("xr");
			data.remove(HOME_TAG);
		}
		player.teleportTo(dest, x, y, z, yr, xr);
	}
}
