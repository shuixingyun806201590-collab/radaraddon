package com.yourname.radaraddon.activity;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 进活动维暂存原版背包/装备/副手 + Curios（精致背包等）到玩家 NBT 与磁盘，
 * 离开、被踢、死亡离维后再还回去。顶层类，禁止内部 record。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ActivityInvStash {

	static final String HOME_TAG = "radaraddon_activity_home";
	private static final String STASH_TAG = "radaraddon_activity_inv";
	private static final String FLAG_TAG = "radaraddon_activity_held";
	private static final String INV_DIR = "_inv";

	private static final Set<UUID> PENDING_LEAVE = ConcurrentHashMap.newKeySet();

	private static Method curiosGetInventory;
	private static Method curiosWriteTag;
	private static Method curiosReadTag;
	private static Method curiosReset;
	private static Method curiosGetCurios;
	private static boolean curiosTried;
	private static boolean curiosOk;

	private ActivityInvStash() {}

	public static boolean holding(ServerPlayer player) {
		if (player == null) return false;
		CompoundTag data = player.getPersistentData();
		if (data.getBoolean(FLAG_TAG) || data.contains(STASH_TAG, Tag.TAG_COMPOUND)) return true;
		return Files.isRegularFile(fileFor(player));
	}

	public static void stashAndClear(ServerPlayer player) {
		if (player == null || player.server == null) return;
		if (holding(player)) return;
		try {
			player.stopUsingItem();
			player.closeContainer();
			CompoundTag stash = capture(player);
			player.getPersistentData().put(STASH_TAG, stash);
			player.getPersistentData().putBoolean(FLAG_TAG, true);
			writeFile(player, stash);
			clearLive(player);
			sync(player);
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.error("[activity] stash inventory failed {}", player.getGameProfile().getName(), t);
		}
	}

	public static void restore(ServerPlayer player) {
		if (player == null || player.server == null) return;
		if (!holding(player)) return;
		try {
			player.stopUsingItem();
			player.closeContainer();
			CompoundTag stash = player.getPersistentData().getCompound(STASH_TAG);
			if (stash.isEmpty()) {
				CompoundTag fromFile = readFile(player);
				if (fromFile != null) stash = fromFile;
			}
			clearLive(player);
			if (stash != null && !stash.isEmpty()) {
				apply(player, stash);
			}
			player.getPersistentData().remove(STASH_TAG);
			player.getPersistentData().putBoolean(FLAG_TAG, false);
			player.getPersistentData().remove(FLAG_TAG);
			deleteFile(player);
			sync(player);
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.error("[activity] restore inventory failed {}", player.getGameProfile().getName(), t);
		}
	}

	public static void copyToClone(Player oldPlayer, Player newPlayer) {
		if (oldPlayer == null || newPlayer == null) return;
		CompoundTag old = oldPlayer.getPersistentData();
		CompoundTag neu = newPlayer.getPersistentData();
		if (old.contains(STASH_TAG, Tag.TAG_COMPOUND)) {
			neu.put(STASH_TAG, old.getCompound(STASH_TAG).copy());
		}
		if (old.contains(HOME_TAG, Tag.TAG_COMPOUND)) {
			neu.put(HOME_TAG, old.getCompound(HOME_TAG).copy());
		}
		if (old.getBoolean(FLAG_TAG)) {
			neu.putBoolean(FLAG_TAG, true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onChangedDim(PlayerEvent.PlayerChangedDimensionEvent event) {
		if (!(event.getEntity() instanceof ServerPlayer sp)) return;
		if (ActivityDim.KEY.equals(event.getTo())) {
			if (!ActivityDim.is(sp.level()) || !ActivityOps.isEnabled(sp.server)) return;
			stashAndClear(sp);
		} else if (ActivityDim.KEY.equals(event.getFrom())) {
			restore(sp);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onClone(PlayerEvent.Clone event) {
		copyToClone(event.getOriginal(), event.getEntity());
	}

	@SubscribeEvent
	public static void onDeath(LivingDeathEvent event) {
		if (!(event.getEntity() instanceof ServerPlayer sp)) return;
		if (ActivityDim.is(sp.level())) {
			PENDING_LEAVE.add(sp.getUUID());
		}
	}

	@SubscribeEvent
	public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
		if (!(event.getEntity() instanceof ServerPlayer sp)) return;
		boolean pending = PENDING_LEAVE.remove(sp.getUUID());
		if (pending || holding(sp) || ActivityDim.is(sp.level())) {
			ActivityOps.leave(sp);
		}
	}

	@SubscribeEvent
	public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
		if (!(event.getEntity() instanceof ServerPlayer sp)) return;
		if (holding(sp) && !ActivityDim.is(sp.level())) {
			restore(sp);
		}
	}

	public static void storeExtras(ServerPlayer player, CompoundTag tag) {
		captureCurios(player, tag);
	}

	public static void resetExtras(ServerPlayer player, CompoundTag original) {
		clearCurios(player);
		if (original != null) applyCurios(player, original);
		syncCurios(player);
	}

	private static CompoundTag capture(ServerPlayer player) {
		CompoundTag stash = new CompoundTag();
		Inventory inv = player.getInventory();
		ListTag items = new ListTag();
		inv.save(items);
		stash.put("items", items);
		stash.putInt("selected", inv.selected);
		ItemStack carried = player.containerMenu.getCarried();
		if (!carried.isEmpty()) {
			stash.put("carried", carried.save(new CompoundTag()));
		}
		captureCurios(player, stash);
		return stash;
	}

	private static void apply(ServerPlayer player, CompoundTag stash) {
		Inventory inv = player.getInventory();
		inv.clearContent();
		if (stash.contains("items", Tag.TAG_LIST)) {
			inv.load(stash.getList("items", Tag.TAG_COMPOUND));
		}
		if (stash.contains("selected")) {
			int sel = stash.getInt("selected");
			if (sel >= 0 && sel < 9) {
				inv.selected = sel;
			}
		}
		if (stash.contains("carried", Tag.TAG_COMPOUND)) {
			player.containerMenu.setCarried(ItemStack.of(stash.getCompound("carried")));
		} else {
			player.containerMenu.setCarried(ItemStack.EMPTY);
		}
		applyCurios(player, stash);
	}

	private static void clearLive(ServerPlayer player) {
		player.getInventory().clearContent();
		player.containerMenu.setCarried(ItemStack.EMPTY);
		try {
			player.inventoryMenu.getCraftSlots().clearContent();
		} catch (Throwable ignored) {
		}
		clearCurios(player);
	}

	private static void sync(ServerPlayer player) {
		try {
			player.getInventory().setChanged();
			player.inventoryMenu.broadcastChanges();
			player.inventoryMenu.sendAllDataToRemote();
			if (player.containerMenu != player.inventoryMenu) {
				player.containerMenu.broadcastChanges();
			}
		} catch (Throwable ignored) {
		}
		syncCurios(player);
	}

	private static void ensureCurios() {
		if (curiosTried) return;
		curiosTried = true;
		if (!ModList.get().isLoaded("curios")) return;
		try {
			Class<?> api = Class.forName("top.theillusivec4.curios.api.CuriosApi");
			curiosGetInventory = api.getMethod("getCuriosInventory", LivingEntity.class);
			Class<?> handler = Class.forName("top.theillusivec4.curios.api.type.capability.ICuriosItemHandler");
			curiosWriteTag = handler.getMethod("writeTag");
			curiosReadTag = handler.getMethod("readTag", Tag.class);
			curiosReset = handler.getMethod("reset");
			curiosGetCurios = handler.getMethod("getCurios");
			curiosOk = true;
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.debug("[activity] curios reflect: {}", t.toString());
			curiosOk = false;
		}
	}

	private static Object curiosHandler(LivingEntity living) {
		ensureCurios();
		if (!curiosOk || living == null) return null;
		try {
			Object lo = curiosGetInventory.invoke(null, living);
			if (lo instanceof LazyOptional<?> lazy) {
				return lazy.orElse(null);
			}
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.debug("[activity] curios handler: {}", t.toString());
		}
		return null;
	}

	private static void captureCurios(ServerPlayer player, CompoundTag stash) {
		Object handler = curiosHandler(player);
		if (handler == null) return;
		try {
			Object tag = curiosWriteTag.invoke(handler);
			if (tag instanceof CompoundTag ct) {
				stash.put("curios", ct);
			} else if (tag instanceof ListTag lt) {
				stash.put("curiosList", lt);
			} else if (tag instanceof Tag t) {
				stash.put("curiosRaw", t);
			}
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.warn("[activity] curios capture: {}", t.toString());
		}
	}

	private static void applyCurios(ServerPlayer player, CompoundTag stash) {
		Object handler = curiosHandler(player);
		if (handler == null) return;
		try {
			Tag tag = null;
			if (stash.contains("curios", Tag.TAG_COMPOUND)) {
				tag = stash.getCompound("curios");
			} else if (stash.contains("curiosList", Tag.TAG_LIST)) {
				tag = stash.get("curiosList");
			} else if (stash.contains("curiosRaw")) {
				tag = stash.get("curiosRaw");
			}
			if (tag != null) {
				curiosReadTag.invoke(handler, tag);
			}
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.warn("[activity] curios restore: {}", t.toString());
		}
	}

	private static void clearCurios(ServerPlayer player) {
		Object handler = curiosHandler(player);
		if (handler == null) return;
		try {
			curiosReset.invoke(handler);
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.debug("[activity] curios clear: {}", t.toString());
		}
	}

	@SuppressWarnings("unchecked")
	private static void syncCurios(ServerPlayer player) {
		Object handler = curiosHandler(player);
		if (handler == null) return;
		try {
			Object map = curiosGetCurios.invoke(handler);
			Class<?> pktCl = Class.forName("top.theillusivec4.curios.common.network.server.sync.SPacketSyncCurios");
			Object pkt = pktCl.getConstructor(int.class, Map.class).newInstance(player.getId(), map);
			Class<?> nh = Class.forName("top.theillusivec4.curios.common.network.NetworkHandler");
			Object channel = nh.getField("INSTANCE").get(null);
			if (channel instanceof SimpleChannel ch) {
				ch.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player), pkt);
			}
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.debug("[activity] curios sync: {}", t.toString());
		}
	}

	private static Path dirFor(MinecraftServer server) {
		return ActivitySnapFiles.snapsRoot(server).resolve(INV_DIR);
	}

	private static Path fileFor(ServerPlayer player) {
		return dirFor(player.server).resolve(player.getUUID() + ".dat");
	}

	private static void writeFile(ServerPlayer player, CompoundTag stash) {
		try {
			Path f = fileFor(player);
			Files.createDirectories(f.getParent());
			NbtIo.writeCompressed(stash, f.toFile());
		} catch (Exception e) {
			RadarAddonMod.LOGGER.warn("[activity] inv file write: {}", e.toString());
		}
	}

	private static CompoundTag readFile(ServerPlayer player) {
		try {
			Path f = fileFor(player);
			if (!Files.isRegularFile(f)) return null;
			return NbtIo.readCompressed(f.toFile());
		} catch (Exception e) {
			RadarAddonMod.LOGGER.warn("[activity] inv file read: {}", e.toString());
			return null;
		}
	}

	private static void deleteFile(ServerPlayer player) {
		try {
			Files.deleteIfExists(fileFor(player));
		} catch (Exception ignored) {
		}
	}
}
