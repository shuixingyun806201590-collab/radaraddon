package com.yourname.radaraddon.client;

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
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** 本地程序：{@code .minecraft/radaraddon/ai_programs/*.dsai} */
@OnlyIn(Dist.CLIENT)
public final class DsProgramFiles {

	public static final String EXT = ".dsai";

	private DsProgramFiles() {
	}

	public static Path dir() {
		Minecraft mc = Minecraft.getInstance();
		Path root = mc.gameDirectory.toPath().resolve("radaraddon").resolve("ai_programs");
		try {
			Files.createDirectories(root);
		} catch (IOException ignored) {
		}
		return root;
	}

	public static Path sidecarDir() {
		Minecraft mc = Minecraft.getInstance();
		Path root = mc.gameDirectory.toPath().resolve("radaraddon").resolve("blueprints");
		try {
			Files.createDirectories(root);
		} catch (IOException ignored) {
		}
		return root;
	}

	public static String sanitize(String raw) {
		return BlueprintLocalFiles.sanitize(raw);
	}

	public static List<DsLibraryEntry> list() {
		List<DsLibraryEntry> out = new ArrayList<>();
		try {
			if (!Files.isDirectory(dir())) {
				return out;
			}
			try (var stream = Files.list(dir())) {
				stream.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(EXT))
						.forEach(p -> {
							try {
								DsLibraryEntry e = read(p);
								if (e != null) {
									e.local = true;
									if (e.name == null || e.name.isBlank()) {
										String fn = p.getFileName().toString();
										e.name = fn.substring(0, fn.length() - EXT.length());
									}
									out.add(e);
								}
							} catch (Exception ignored) {
							}
						});
			}
		} catch (IOException ignored) {
		}
		out.sort(Comparator.comparingLong((DsLibraryEntry e) -> e.time).reversed());
		return out;
	}

	public static void write(DsLibraryEntry entry) throws IOException {
		if (entry == null) {
			return;
		}
		String base = sanitize(entry.name);
		Path dest = dir().resolve(base + EXT);
		byte[] raw = toBytes(entry.save());
		Path tmp = dest.resolveSibling(dest.getFileName().toString() + ".tmp");
		Files.write(tmp, raw);
		try {
			Files.move(tmp, dest, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
		} catch (java.nio.file.AtomicMoveNotSupportedException ex) {
			Files.move(tmp, dest, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		}
	}

	public static void writeSidecar(String blueprintName, DsLibraryEntry entry) throws IOException {
		if (entry == null) {
			return;
		}
		String base = sanitize(blueprintName == null || blueprintName.isBlank() ? entry.name : blueprintName);
		Path dest = sidecarDir().resolve(base + EXT);
		Files.write(dest, toBytes(entry.save()));
	}

	public static void delete(String name) {
		try {
			Files.deleteIfExists(dir().resolve(sanitize(name) + EXT));
		} catch (IOException ignored) {
		}
	}

	public static DsLibraryEntry read(Path path) throws IOException {
		byte[] raw = Files.readAllBytes(path);
		CompoundTag tag = NbtIo.readCompressed(new ByteArrayInputStream(raw));
		return DsLibraryEntry.load(tag);
	}

	private static byte[] toBytes(CompoundTag tag) throws IOException {
		ByteArrayOutputStream bos = new ByteArrayOutputStream();
		NbtIo.writeCompressed(tag, bos);
		return bos.toByteArray();
	}
}
