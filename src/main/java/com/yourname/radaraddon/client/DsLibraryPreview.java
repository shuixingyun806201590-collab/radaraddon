package com.yourname.radaraddon.client;

import com.yourname.radaraddon.arena.AiSchematicMesh;
import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import com.yourname.radaraddon.client.lesson.LessonCell;
import com.yourname.radaraddon.client.lesson.LessonTaovNbt;
import com.yourname.radaraddon.client.screen.RadarGuiTheme;
import com.yourname.radaraddon.client.screen.SchematicGui3dRenderer;
import com.yourname.radaraddon.deadlystrike.DsLibraryEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.io.InputStream;
import java.io.File;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * 程序库右侧机体预览。只读 sidecar / 本地 radarship / datapack nbt，不走出库。
 */
@OnlyIn(Dist.CLIENT)
public final class DsLibraryPreview {

	private static String key = "";
	private static AiSchematicMesh mesh;
	private static AircraftBlueprint blueprint;
	private static float yaw;
	private static String hint = "";

	private DsLibraryPreview() {
	}

	public static void bind(DsLibraryEntry entry) {
		String next = entry == null ? "" : ((entry.source) + "/" + (entry.note == null ? "" : entry.note)
				+ "/" + (entry.name == null ? "" : entry.name) + "/" + entry.shipId);
		if (next.equals(key)) {
			return;
		}
		key = next;
		mesh = null;
		blueprint = null;
		hint = "";
		if (entry == null || entry.name == null || entry.name.isBlank()) {
			hint = "未选中";
			return;
		}
		if (entry.source == DsLibraryEntry.SRC_GROUP) {
			hint = "积木群";
			return;
		}
		AircraftBlueprint bp = loadLocal(entry.name);
		if (bp == null) {
			bp = loadTaovSchematic(entry);
		}
		if (bp == null && entry.note != null && !entry.note.isBlank()) {
			bp = loadDatapack(entry.note, entry.name);
		}
		if (bp == null) {
			bp = loadDatapack("", entry.name);
		}
		if (bp == null || bp.blocks == null || bp.blocks.isEmpty()) {
			if (entry.source == DsLibraryEntry.SRC_LIVE) {
				hint = "保存蓝图后可预览";
			} else {
				hint = "无网格，占位剪影";
			}
			return;
		}
		blueprint = bp;
		try {
			mesh = AiSchematicMesh.fromBlueprint(bp);
		} catch (Throwable t) {
			mesh = null;
			hint = "网格解析失败";
		}
	}

	public static void render(GuiGraphics g, Font font, int x, int y, int w, int h, float pt) {
		yaw += 0.35f * Math.max(0.2f, pt);
		if (yaw > 360.0f) {
			yaw -= 360.0f;
		}
		g.fill(x, y, x + w, y + h, 0xE0061018);
		RadarGuiTheme.drawBorder(g, x, y, w, h, RadarGuiTheme.C_BORDER);
		int split = Math.max(36, h * 28 / 100);
		int topH = h - split - 2;
		if (mesh != null && !mesh.isEmpty()) {
			SchematicGui3dRenderer.render(g, mesh, x + 2, y + 2, w - 4, topH - 2, yaw, 18.0f, 1.0f);
		} else {
			drawSilhouette(g, x + 8, y + 8, w - 16, topH - 12);
			if (hint != null && !hint.isBlank()) {
				g.drawCenteredString(font, hint, x + w / 2, y + topH / 2 + 14, RadarGuiTheme.C_MUTED);
			}
		}
		int ty = y + topH + 1;
		g.fill(x + 2, ty, x + w - 2, y + h - 2, 0xCC041018);
		if (blueprint != null && blueprint.previewTop != null
				&& blueprint.previewTop.length >= AircraftBlueprint.PREVIEW_BYTES) {
			paintTop(g, x + 4, ty + 1, w - 8, split - 4, blueprint.previewTop);
		} else {
			g.drawCenteredString(font, "无顶视", x + w / 2, ty + Math.max(2, (split - 12) / 2), RadarGuiTheme.C_MUTED);
		}
	}

	private static void drawSilhouette(GuiGraphics g, int x, int y, int w, int h) {
		int midX = x + w / 2;
		int midY = y + h / 2;
		g.fill(midX - w / 10, y + 6, midX + w / 10, y + h - 8, 0xFF1A3A32);
		g.fill(x + 10, midY - 3, x + w - 10, midY + 4, 0xFF1A3A32);
		g.fill(midX - 4, y + h - 18, midX + 4, y + h - 6, 0xFF2A5A48);
		RadarGuiTheme.drawBorder(g, x, y, w, h, 0x663CFF6A);
	}

	private static void paintTop(GuiGraphics g, int px, int py, int pw, int ph, byte[] bits) {
		int gw = AircraftBlueprint.PREVIEW_W;
		int gh = AircraftBlueprint.PREVIEW_H;
		if (pw < 8 || ph < 8) {
			return;
		}
		for (int c = 0; c < gw; c += 2) {
			for (int r = 0; r < gh; r += 2) {
				if (!AircraftBlueprint.getBit(bits, c, r, gw)) {
					continue;
				}
				int x0 = px + c * pw / gw;
				int x1 = px + (c + 2) * pw / gw;
				int y0 = py + r * ph / gh;
				int y1 = py + (r + 2) * ph / gh;
				if (x1 <= x0) {
					x1 = x0 + 1;
				}
				if (y1 <= y0) {
					y1 = y0 + 1;
				}
				g.fill(x0, y0, x1, y1, 0xFF4CB820);
			}
		}
	}

	private static AircraftBlueprint loadTaovSchematic(DsLibraryEntry entry) {
		String name = entry == null ? "" : entry.name;
		if (name == null || name.isBlank()) {
			return null;
		}
		String ns = entry.note;
		String[] files = {
				ns != null && !ns.isBlank() && !"null".equals(ns) ? ns + "-" + name + ".nbt" : null,
				"default-" + name + ".nbt",
				name + ".nbt"
		};
		for (String file : files) {
			if (file == null) {
				continue;
			}
			AircraftBlueprint bp = fromLessonNbt(file, name);
			if (bp != null) {
				return bp;
			}
		}
		return findTaovBySlug(name);
	}

	private static AircraftBlueprint fromLessonNbt(String fileName, String name) {
		try {
			List<LessonCell> cells = LessonTaovNbt.load(fileName, Integer.MAX_VALUE);
			if (cells == null || cells.isEmpty()) {
				return null;
			}
			AircraftBlueprint bp = new AircraftBlueprint(UUID.randomUUID(), name);
			int maxX = 0;
			int maxY = 0;
			int maxZ = 0;
			for (LessonCell cell : cells) {
				if (cell == null || cell.state == null) {
					continue;
				}
				bp.blocks.add(new AircraftBlueprint.BlockEntry(cell.x, cell.y, cell.z, cell.state, null));
				maxX = Math.max(maxX, cell.x);
				maxY = Math.max(maxY, cell.y);
				maxZ = Math.max(maxZ, cell.z);
			}
			if (bp.blocks.isEmpty()) {
				return null;
			}
			bp.sizeX = maxX + 1;
			bp.sizeY = maxY + 1;
			bp.sizeZ = maxZ + 1;
			bp.blockCount = bp.blocks.size();
			bp.rebuildPreview();
			return bp;
		} catch (Throwable ignored) {
			return null;
		}
	}

	private static AircraftBlueprint findTaovBySlug(String name) {
		Minecraft mc = Minecraft.getInstance();
		if (mc == null || mc.gameDirectory == null || name == null || name.length() < 2) {
			return null;
		}
		String needle = name.toLowerCase(Locale.ROOT);
		File parent = mc.gameDirectory.getParentFile();
		File[] dirs = {
				new File(mc.gameDirectory, "ai_schematics"),
				parent == null ? null : new File(parent, "TAOV2 Sea Power/ai_schematics")
		};
		for (File dir : dirs) {
			if (dir == null || !dir.isDirectory()) {
				continue;
			}
			File[] kids = dir.listFiles();
			if (kids == null) {
				continue;
			}
			for (File f : kids) {
				String fn = f.getName().toLowerCase(Locale.ROOT);
				if (!fn.endsWith(".nbt") || !fn.contains(needle) || f.length() < 64) {
					continue;
				}
				AircraftBlueprint bp = fromLessonNbt(f.getName(), name);
				if (bp != null) {
					return bp;
				}
			}
		}
		return null;
	}

	private static AircraftBlueprint loadLocal(String name) {
		String base = BlueprintLocalFiles.sanitize(name);
		Path dir = BlueprintLocalFiles.dir();
		Path[] guesses = {
				dir.resolve(base + BlueprintLocalFiles.EXT),
				dir.resolve(name + BlueprintLocalFiles.EXT)
		};
		for (Path p : guesses) {
			AircraftBlueprint bp = readRadarship(p);
			if (bp != null) {
				return bp;
			}
		}
		try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*" + BlueprintLocalFiles.EXT)) {
			String needle = base.toLowerCase(Locale.ROOT);
			for (Path p : stream) {
				String fn = p.getFileName().toString().toLowerCase(Locale.ROOT);
				if (fn.contains(needle) && needle.length() >= 2) {
					AircraftBlueprint bp = readRadarship(p);
					if (bp != null) {
						return bp;
					}
				}
			}
		} catch (Exception ignored) {
		}
		return null;
	}

	private static AircraftBlueprint readRadarship(Path path) {
		try {
			if (path == null || !Files.isRegularFile(path)) {
				return null;
			}
			byte[] raw = Files.readAllBytes(path);
			if (raw.length < 16) {
				return null;
			}
			CompoundTag tag = BlueprintLocalFiles.readNbt(raw);
			AircraftBlueprint bp = AircraftBlueprint.load(tag);
			if (bp == null || bp.blocks == null || bp.blocks.isEmpty()) {
				return null;
			}
			return bp;
		} catch (Exception ignored) {
			return null;
		}
	}

	private static AircraftBlueprint loadDatapack(String ns, String name) {
		Minecraft mc = Minecraft.getInstance();
		if (mc == null) {
			return null;
		}
		String safeName = name.toLowerCase(Locale.ROOT).replace(' ', '_');
		String[] paths = {
				"structures/" + safeName + ".nbt",
				"ai_vehicles/" + safeName + ".nbt",
				safeName + ".nbt"
		};
		if (ns != null && !ns.isBlank() && !"null".equals(ns)) {
			for (String p : paths) {
				AircraftBlueprint bp = readResource(ns, p);
				if (bp != null) {
					return bp;
				}
			}
		}
		Path kube = mc.gameDirectory.toPath().resolve("kubejs").resolve("data");
		AircraftBlueprint fromKube = walkKube(kube, safeName);
		if (fromKube != null) {
			return fromKube;
		}
		return null;
	}

	private static AircraftBlueprint readResource(String ns, String path) {
		try {
			ResourceLocation id = new ResourceLocation(ns, path.endsWith(".nbt")
					? path.substring(0, path.length() - 4) : path);
			Optional<Resource> res = Minecraft.getInstance().getResourceManager().getResource(id);
			if (res.isEmpty()) {
				return null;
			}
			try (InputStream in = res.get().open()) {
				CompoundTag tag = NbtIo.readCompressed(in);
				AircraftBlueprint bp = AircraftBlueprint.load(tag);
				if (bp != null && bp.blocks != null && !bp.blocks.isEmpty()) {
					return bp;
				}
			}
		} catch (Exception ignored) {
		}
		return null;
	}

	private static AircraftBlueprint walkKube(Path root, String needle) {
		if (!Files.isDirectory(root) || needle == null || needle.length() < 2) {
			return null;
		}
		try (var stream = Files.walk(root, 6)) {
			return stream.filter(p -> {
				String fn = p.getFileName().toString().toLowerCase(Locale.ROOT);
				return fn.endsWith(".nbt") || fn.endsWith(BlueprintLocalFiles.EXT);
			}).filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).contains(needle))
					.map(p -> {
						if (p.toString().toLowerCase(Locale.ROOT).endsWith(BlueprintLocalFiles.EXT)) {
							return readRadarship(p);
						}
						try {
							CompoundTag tag = NbtIo.readCompressed(Files.newInputStream(p));
							AircraftBlueprint bp = AircraftBlueprint.load(tag);
							if (bp != null && bp.blocks != null && !bp.blocks.isEmpty()) {
								return bp;
							}
						} catch (Exception ignored) {
						}
						return null;
					})
					.filter(bp -> bp != null)
					.findFirst()
					.orElse(null);
		} catch (Exception ignored) {
			return null;
		}
	}
}
