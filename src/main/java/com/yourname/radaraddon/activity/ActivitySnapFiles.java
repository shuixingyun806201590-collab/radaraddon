package com.yourname.radaraddon.activity;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import javax.annotation.Nullable;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 活动维快照目录：{@code world/radaraddon_activity/<slot>/}。
 * 只拷世界坐标 region/entities/poi，排除 VS 船坞那种超大区号。顶层类。
 */
public final class ActivitySnapFiles {

	public static final String ROOT_NAME = "radaraddon_activity";
	public static final String DEFAULT_SLOT = "default";
	public static final String PENDING_NAME = "_pending.txt";
	public static final String SHIPS_NAME = "ships.dat";
	public static final int REGION_MAX = 64;
	private static final String[] FOLDERS = {"region", "entities", "poi"};

	private ActivitySnapFiles() {}

	public static String sanitizeSlot(String raw) {
		if (raw == null || raw.isBlank()) return DEFAULT_SLOT;
		String s = raw.trim().toLowerCase(Locale.ROOT);
		if (s.startsWith("_")) return DEFAULT_SLOT;
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < s.length() && b.length() < 32; i++) {
			char c = s.charAt(i);
			if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-') {
				b.append(c);
			}
		}
		return b.length() == 0 ? DEFAULT_SLOT : b.toString();
	}

	public static Path worldRoot(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT);
	}

	public static Path snapsRoot(MinecraftServer server) {
		return worldRoot(server).resolve(ROOT_NAME);
	}

	public static Path slotDir(MinecraftServer server, String slot) {
		return snapsRoot(server).resolve(sanitizeSlot(slot));
	}

	public static Path dimDir(MinecraftServer server) {
		Path via = fromStorageSource(server);
		if (via != null) return via;
		return worldRoot(server).resolve("dimensions").resolve("radaraddon").resolve("activity");
	}

	@Nullable
	private static Path fromStorageSource(MinecraftServer server) {
		if (server == null) return null;
		try {
			Object access = null;
			Class<?> c = server.getClass();
			while (c != null && c != Object.class && access == null) {
				for (String n : new String[]{"storageSource", "f_129744_"}) {
					try {
						Field f = c.getDeclaredField(n);
						f.setAccessible(true);
						access = f.get(server);
						break;
					} catch (NoSuchFieldException ignored) {
					}
				}
				c = c.getSuperclass();
			}
			if (access == null) return null;
			Method m = access.getClass().getMethod("getDimensionPath", ResourceKey.class);
			Object p = m.invoke(access, ActivityDim.KEY);
			return p instanceof Path path ? path : null;
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.debug("[activity] dimDir reflect: {}", t.toString());
			return null;
		}
	}

	public static Path pendingFile(MinecraftServer server) {
		return snapsRoot(server).resolve(PENDING_NAME);
	}

	public static boolean slotExists(MinecraftServer server, String slot) {
		Path dir = slotDir(server, slot);
		return Files.isDirectory(dir) && Files.isRegularFile(dir.resolve(SHIPS_NAME));
	}

	public static boolean slotHasWorldFiles(MinecraftServer server, String slot) {
		Path region = slotDir(server, slot).resolve("region");
		if (!Files.isDirectory(region)) return false;
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(region)) {
			for (Path p : ds) {
				if (Files.isRegularFile(p) && isWorldRegionFile(p.getFileName().toString())) return true;
			}
		} catch (IOException ignored) {
		}
		return false;
	}

	public static List<String> listSlots(MinecraftServer server) {
		List<String> out = new ArrayList<>();
		Path root = snapsRoot(server);
		if (!Files.isDirectory(root)) return out;
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(root)) {
			for (Path p : ds) {
				if (!Files.isDirectory(p)) continue;
				String name = p.getFileName().toString();
				if (name.startsWith("_")) continue;
				if (Files.isRegularFile(p.resolve(SHIPS_NAME))) out.add(name);
			}
		} catch (IOException ignored) {
		}
		out.sort(String::compareTo);
		return out;
	}

	public static boolean isWorldRegionFile(String filename) {
		if (filename == null) return false;
		if (!filename.startsWith("r.")) return false;
		String lower = filename.toLowerCase(Locale.ROOT);
		if (!lower.endsWith(".mca") && !lower.endsWith(".mcc") && !lower.endsWith(".linear")) return false;
		String core = filename.substring(2, filename.lastIndexOf('.'));
		int split = core.lastIndexOf('.');
		if (split <= 0) return false;
		try {
			int rx = Integer.parseInt(core.substring(0, split));
			int rz = Integer.parseInt(core.substring(split + 1));
			return Math.abs(rx) <= REGION_MAX && Math.abs(rz) <= REGION_MAX;
		} catch (NumberFormatException e) {
			return false;
		}
	}

	public static int copyWorldFiles(Path fromDim, Path toSlot) throws IOException {
		Files.createDirectories(toSlot);
		int n = 0;
		for (String folder : FOLDERS) {
			Path src = fromDim.resolve(folder);
			Path dst = toSlot.resolve(folder);
			n += copyFolderWorldOnly(src, dst, true);
		}
		n += copyDataFolder(fromDim.resolve("data"), toSlot.resolve("data"), true);
		return n;
	}

	public static int restoreWorldFiles(Path fromSlot, Path toDim) throws IOException {
		Files.createDirectories(toDim);
		int n = 0;
		for (String folder : FOLDERS) {
			Path src = fromSlot.resolve(folder);
			Path dst = toDim.resolve(folder);
			deleteWorldRegionFiles(dst);
			n += copyFolderWorldOnly(src, dst, false);
		}
		n += copyDataFolder(fromSlot.resolve("data"), toDim.resolve("data"), true);
		return n;
	}

	private static int copyFolderWorldOnly(Path src, Path dst, boolean replaceDest) throws IOException {
		if (!Files.isDirectory(src)) return 0;
		Files.createDirectories(dst);
		if (replaceDest) {
			deleteWorldRegionFiles(dst);
		}
		int n = 0;
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(src)) {
			for (Path file : ds) {
				if (!Files.isRegularFile(file)) continue;
				String name = file.getFileName().toString();
				if (!isWorldRegionFile(name)) continue;
				copyReplace(file, dst.resolve(name));
				n++;
			}
		}
		return n;
	}

	private static int copyDataFolder(Path src, Path dst, boolean replaceDest) throws IOException {
		if (!Files.isDirectory(src)) {
			if (replaceDest && Files.isDirectory(dst)) deleteDataFiles(dst);
			return 0;
		}
		Files.createDirectories(dst);
		if (replaceDest) deleteDataFiles(dst);
		int n = 0;
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(src)) {
			for (Path file : ds) {
				if (!Files.isRegularFile(file)) continue;
				String name = file.getFileName().toString();
				if ("session.lock".equals(name)) continue;
				copyReplace(file, dst.resolve(name));
				n++;
			}
		}
		return n;
	}

	private static void deleteDataFiles(Path dir) throws IOException {
		if (!Files.isDirectory(dir)) return;
		List<Path> doomed = new ArrayList<>();
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir)) {
			for (Path file : ds) {
				if (!Files.isRegularFile(file)) continue;
				String name = file.getFileName().toString();
				if ("session.lock".equals(name)) continue;
				doomed.add(file);
			}
		}
		for (Path p : doomed) {
			Files.deleteIfExists(p);
		}
	}

	private static void copyReplace(Path src, Path dst) throws IOException {
		Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING);
	}

	private static void deleteWorldRegionFiles(Path dir) throws IOException {
		if (!Files.isDirectory(dir)) return;
		List<Path> doomed = new ArrayList<>();
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir)) {
			for (Path file : ds) {
				if (!Files.isRegularFile(file)) continue;
				if (isWorldRegionFile(file.getFileName().toString())) doomed.add(file);
			}
		}
		for (Path p : doomed) {
			Files.deleteIfExists(p);
		}
	}

	public static void writeShips(Path slot, CompoundTag tag) throws IOException {
		Files.createDirectories(slot);
		NbtIo.writeCompressed(tag, slot.resolve(SHIPS_NAME).toFile());
	}

	public static CompoundTag readShips(Path slot) throws IOException {
		Path f = slot.resolve(SHIPS_NAME);
		if (!Files.isRegularFile(f)) return new CompoundTag();
		return NbtIo.readCompressed(f.toFile());
	}

	public static ListTag shipsList(CompoundTag root) {
		if (root == null || !root.contains("ships", Tag.TAG_LIST)) return new ListTag();
		return root.getList("ships", Tag.TAG_COMPOUND);
	}

	public static void writePending(MinecraftServer server, String slot) throws IOException {
		Path f = pendingFile(server);
		Files.createDirectories(f.getParent());
		Files.writeString(f, sanitizeSlot(slot) + "\n");
	}

	public static String readPending(MinecraftServer server) {
		Path f = pendingFile(server);
		if (!Files.isRegularFile(f)) return null;
		try {
			String line = Files.readString(f).trim();
			int nl = line.indexOf('\n');
			if (nl >= 0) line = line.substring(0, nl).trim();
			return line.isEmpty() ? null : sanitizeSlot(line);
		} catch (IOException e) {
			return null;
		}
	}

	public static void clearPending(MinecraftServer server) {
		try {
			Files.deleteIfExists(pendingFile(server));
		} catch (IOException ignored) {
		}
	}

	/** 开服、出 chunk 之前换盘。成功返回槽名，无待办返回 null。 */
	public static String applyPendingBeforeLoad(MinecraftServer server) {
		String slot = readPending(server);
		if (slot == null) return null;
		Path src = slotDir(server, slot);
		Path dim = dimDir(server);
		if (!Files.isDirectory(src)) {
			RadarAddonMod.LOGGER.warn("[activity] pending restore {} missing", slot);
			clearPending(server);
			return null;
		}
		try {
			int n = restoreWorldFiles(src, dim);
			RadarAddonMod.LOGGER.info("[activity] pending restore slot={} files={}", slot, n);
			return slot;
		} catch (IOException e) {
			RadarAddonMod.LOGGER.error("[activity] pending restore failed: {}", e.toString());
			return slot;
		}
	}
}
