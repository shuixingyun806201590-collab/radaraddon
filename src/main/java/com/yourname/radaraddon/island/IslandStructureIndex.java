package com.yourname.radaraddon.island;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Resolve {@code island.islandStructure} against {@code #taov_core:islands} and datapack NBT. */
public final class IslandStructureIndex {

	public static final TagKey<Structure> ISLANDS =
			TagKey.create(Registries.STRUCTURE, new ResourceLocation("taov_core", "islands"));

	private IslandStructureIndex() {}

	public static final class Info {
		public String raw = "";
		public boolean natural;
		public String structureId = "";
		public String templateId = "";
		public boolean templateReady;
		public Structure structure;
	}

	public static Info inspect(ServerLevel sl, String raw) {
		Info info = new Info();
		info.raw = raw == null ? "" : raw.trim();
		if (sl == null) return info;
		try {
			Registry<Structure> reg = sl.registryAccess().registryOrThrow(Registries.STRUCTURE);
			Optional<Holder.Reference<Structure>> tagged = matchTag(reg, info.raw);
			if (tagged.isPresent()) {
				Holder.Reference<Structure> h = tagged.get();
				info.natural = true;
				info.structure = h.value();
				info.structureId = h.key().location().toString();
			} else {
				ResourceLocation guessed = firstExistingStructure(reg, candidates(info.raw));
				if (guessed != null) {
					info.structureId = guessed.toString();
					info.structure = reg.get(guessed);
				}
			}
			ResourceLocation tpl = firstExistingTemplate(sl, templateCandidates(info));
			if (tpl != null) {
				info.templateId = tpl.toString();
				info.templateReady = true;
			}
		} catch (Throwable ignored) {}
		return info;
	}

	public static Optional<StructureTemplate> loadTemplate(ServerLevel sl, String id) {
		ResourceLocation rl = ResourceLocation.tryParse(id);
		if (sl == null || rl == null) return Optional.empty();
		try {
			return sl.getStructureManager().get(rl);
		} catch (Throwable t) {
			return Optional.empty();
		}
	}

	private static Optional<Holder.Reference<Structure>> matchTag(Registry<Structure> reg, String raw) {
		if (raw.isEmpty()) return Optional.empty();
		var tag = reg.getTag(ISLANDS);
		if (tag.isEmpty()) return Optional.empty();
		for (Holder<Structure> h : tag.get()) {
			ResourceLocation id = h.unwrapKey().map(ResourceKey::location).orElse(null);
			if (id != null && matches(raw, id) && h instanceof Holder.Reference<Structure> ref) {
				return Optional.of(ref);
			}
		}
		return Optional.empty();
	}

	static boolean matches(String raw, ResourceLocation id) {
		if (raw.equalsIgnoreCase(id.toString()) || raw.equalsIgnoreCase(id.getPath())) return true;
		String path = id.getPath();
		int slash = path.lastIndexOf('/');
		String last = slash >= 0 ? path.substring(slash + 1) : path;
		return raw.equalsIgnoreCase(last) || raw.toLowerCase(Locale.ROOT).endsWith(":" + last);
	}

	private static List<String> candidates(String raw) {
		List<String> out = new ArrayList<>();
		if (raw == null || raw.isBlank()) return out;
		String s = raw.trim();
		add(out, s);
		if (s.indexOf(':') < 0) {
			add(out, "warshiparise:" + s);
			add(out, "warshiparise:" + s + "/" + s);
			add(out, "taov_core:" + s);
			add(out, "taov_core:" + s + "/" + s);
		} else {
			ResourceLocation rl = ResourceLocation.tryParse(s);
			if (rl != null) {
				String last = lastPath(rl.getPath());
				add(out, rl.getNamespace() + ":" + rl.getPath() + "/" + last);
			}
		}
		return out;
	}

	private static List<String> templateCandidates(Info info) {
		List<String> out = new ArrayList<>();
		out.addAll(candidates(info.raw));
		if (!info.structureId.isBlank()) {
			ResourceLocation rl = ResourceLocation.tryParse(info.structureId);
			if (rl != null) {
				String last = lastPath(rl.getPath());
				add(out, rl.getNamespace() + ":" + rl.getPath() + "/" + last);
				add(out, info.structureId);
			}
		}
		if (!info.raw.isBlank() && info.raw.indexOf(':') < 0) {
			add(out, "warshiparise:" + info.raw + "/" + info.raw);
		}
		return out;
	}

	private static ResourceLocation firstExistingStructure(Registry<Structure> reg, List<String> ids) {
		for (String s : ids) {
			ResourceLocation rl = ResourceLocation.tryParse(s);
			if (rl != null && reg.containsKey(rl)) return rl;
		}
		return null;
	}

	private static ResourceLocation firstExistingTemplate(ServerLevel sl, List<String> ids) {
		for (String s : ids) {
			ResourceLocation rl = ResourceLocation.tryParse(s);
			if (rl == null) continue;
			try {
				if (sl.getStructureManager().get(rl).isPresent()) return rl;
			} catch (Throwable ignored) {}
		}
		return null;
	}

	private static String lastPath(String path) {
		int slash = path.lastIndexOf('/');
		return slash >= 0 ? path.substring(slash + 1) : path;
	}

	private static void add(List<String> out, String s) {
		if (s != null && !s.isBlank() && !out.contains(s)) out.add(s);
	}
}
