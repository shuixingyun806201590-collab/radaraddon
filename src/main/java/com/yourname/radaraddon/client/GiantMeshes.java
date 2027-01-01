package com.yourname.radaraddon.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import org.slf4j.Logger;

/** GT-1 巨型履带网格（渲染线程第一次用时读，读不到记一次警告、以后不画那一件）。 */
public final class GiantMeshes {
	private static final Logger LOG = LogUtils.getLogger();
	public static final String SPROCKET = "sprocket", IDLER = "idler", ROAD = "road", SUSP = "susp", SUSP_ROD = "susp_rod", PAD = "pad";
	private static final Map<String, GiantMesh> CACHE = new HashMap<>();
	private static final Map<String, Boolean> MISSING = new HashMap<>();

	private GiantMeshes() {
	}

	static void clear() {
		CACHE.clear();
		MISSING.clear();
	}

	@Nullable
	public static GiantMesh get(String name) {
		GiantMesh m = CACHE.get(name);
		if (m != null || MISSING.containsKey(name)) return m;
		ResourceLocation id = new ResourceLocation("radaraddon", "giant_track/" + name + ".json");
		try {
			Optional<Resource> res = Minecraft.getInstance().getResourceManager().getResource(id);
			if (res.isEmpty()) {
				LOG.warn("GT-1 giant track mesh missing: {}", id);
				MISSING.put(name, true);
				return null;
			}
			try (Reader r = new InputStreamReader(res.get().open(), StandardCharsets.UTF_8)) {
				JsonObject root = JsonParser.parseReader(r).getAsJsonObject();
				m = GiantMesh.parse(root);
			}
			CACHE.put(name, m);
			return m;
		} catch (Exception e) {
			LOG.warn("GT-1 giant track mesh {} failed to load", id, e);
			MISSING.put(name, true);
			return null;
		}
	}
}
