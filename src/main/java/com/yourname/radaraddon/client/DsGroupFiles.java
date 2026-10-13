package com.yourname.radaraddon.client;

import com.yourname.radaraddon.deadlystrike.DsBuiltinGroups;
import com.yourname.radaraddon.deadlystrike.DsFileWrite;
import com.yourname.radaraddon.deadlystrike.DsGraphProgram;
import com.yourname.radaraddon.deadlystrike.DsGroupPreserve;
import com.yourname.radaraddon.deadlystrike.DsLibraryEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 本地积木群：{@code .minecraft/radaraddon/ai_groups/*.dsgroup} */
@OnlyIn(Dist.CLIENT)
public final class DsGroupFiles {

	public static final String EXT = ".dsgroup";
	public static final String PRESET_AGM = "AGM攻击";
	private static final String LEGACY_AGM = "轰炸机AGM";

	private DsGroupFiles() {
	}

	public static Path dir() {
		Minecraft mc = Minecraft.getInstance();
		Path root = mc.gameDirectory.toPath().resolve("radaraddon").resolve("ai_groups");
		try {
			Files.createDirectories(root);
		} catch (IOException ignored) {
		}
		return root;
	}

	public static String sanitize(String raw) {
		return DsProgramFiles.sanitize(raw);
	}

	public static void ensurePreset() {
		if (!DsGroupPreserve.mayDeleteWhileListing(LEGACY_AGM + EXT)) {
			return;
		}
		try {
			Files.deleteIfExists(dir().resolve(sanitize(LEGACY_AGM) + EXT));
		} catch (IOException ignored) {
		}
	}

	public static List<DsLibraryEntry> list() {
		ensurePreset();
		List<DsLibraryEntry> out = new ArrayList<>();
		java.util.LinkedHashMap<String, DsLibraryEntry> byName = new java.util.LinkedHashMap<>();
		for (DsLibraryEntry builtin : DsBuiltinGroups.all()) {
			if (builtin != null && builtin.name != null && !builtin.name.isBlank()
					&& !DsBuiltinGroups.MANEUVER39.equals(builtin.name)) {
				byName.put(builtin.name, builtin);
			}
		}
		try {
			if (Files.isDirectory(dir())) {
				try (var stream = Files.list(dir())) {
					stream.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(EXT))
							.forEach(p -> {
								try {
									DsLibraryEntry e = read(p);
									if (e != null) {
										e.source = DsLibraryEntry.SRC_GROUP;
										e.local = true;
										if (e.name == null || e.name.isBlank()) {
											String fn = p.getFileName().toString();
											e.name = fn.substring(0, fn.length() - EXT.length());
										}
										if (!DsBuiltinGroups.MANEUVER39.equals(e.name)
												&& !LEGACY_AGM.equals(e.name)) {
											byName.put(e.name, e);
										}
									}
								} catch (Exception ignored) {
								}
							});
				}
			}
		} catch (IOException ignored) {
		}
		out.addAll(byName.values());
		out.sort((a, b) -> {
			int ra = rank(a);
			int rb = rank(b);
			if (ra != rb) {
				return Integer.compare(ra, rb);
			}
			String na = a.name == null ? "" : a.name;
			String nb = b.name == null ? "" : b.name;
			return na.compareToIgnoreCase(nb);
		});
		return out;
	}

	private static int rank(DsLibraryEntry e) {
		if (e == null || e.name == null) {
			return 9;
		}
		if (DsBuiltinGroups.BOMB39.equals(e.name)) {
			return 0;
		}
		if (DsBuiltinGroups.AGM.equals(e.name) || PRESET_AGM.equals(e.name)) {
			return 1;
		}
		if (DsBuiltinGroups.TAIL.equals(e.name)) {
			return 2;
		}
		if (DsBuiltinGroups.GUN.equals(e.name)) {
			return 3;
		}
		if (DsBuiltinGroups.ENGAGE.equals(e.name)) {
			return 4;
		}
		return 5;
	}

	public static void write(String name, DsGraphProgram program) throws IOException {
		if (program == null) {
			return;
		}
		DsLibraryEntry e = new DsLibraryEntry();
		e.name = sanitize(name);
		e.program = program;
		e.source = DsLibraryEntry.SRC_GROUP;
		e.local = true;
		e.time = System.currentTimeMillis();
		e.note = "group";
		Path dest = dir().resolve(e.name + EXT);
		if (!DsFileWrite.write(dest, toBytes(e.save()))) {
			throw new IOException("group write failed");
		}
	}

	public static void delete(String name) {
		try {
			Files.deleteIfExists(dir().resolve(sanitize(name) + EXT));
		} catch (IOException ignored) {
		}
	}

	public static void rename(String from, String to) {
		String a = sanitize(from);
		String b = sanitize(to);
		if (a.equals(b) || b.isBlank()) {
			return;
		}
		Path src = dir().resolve(a + EXT);
		Path dest = dir().resolve(b + EXT);
		try {
			if (!Files.isRegularFile(src)) {
				DsGraphProgram builtin = DsBuiltinGroups.program(from);
				if (builtin != null) {
					write(to, builtin);
				}
				return;
			}
			DsLibraryEntry e = read(src);
			if (e == null) {
				return;
			}
			e.name = b;
			e.time = System.currentTimeMillis();
			Files.write(dest, toBytes(e.save()));
			if (!src.equals(dest)) {
				Files.deleteIfExists(src);
			}
		} catch (IOException ignored) {
		}
	}

	public static void copy(String from, String to) {
		try {
			DsGraphProgram program = program(from);
			if (program == null || program.isEmpty()) {
				return;
			}
			write(to, program);
		} catch (IOException ignored) {
		}
	}

	public static DsGraphProgram program(String name) {
		try {
			Path p = dir().resolve(sanitize(name) + EXT);
			if (Files.isRegularFile(p)) {
				DsLibraryEntry e = read(p);
				if (e != null && e.program != null && !e.program.isEmpty()) {
					return e.program;
				}
			}
		} catch (IOException ignored) {
		}
		return DsBuiltinGroups.program(name);
	}

	public static DsLibraryEntry read(Path path) throws IOException {
		byte[] raw = Files.readAllBytes(path);
		CompoundTag tag = NbtIo.readCompressed(new ByteArrayInputStream(raw));
		DsLibraryEntry e = DsLibraryEntry.load(tag);
		e.source = DsLibraryEntry.SRC_GROUP;
		e.local = true;
		return e;
	}

	private static byte[] toBytes(CompoundTag tag) throws IOException {
		ByteArrayOutputStream bos = new ByteArrayOutputStream();
		NbtIo.writeCompressed(tag, bos);
		return bos.toByteArray();
	}
}
