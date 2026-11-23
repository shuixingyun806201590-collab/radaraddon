package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundAskPacket;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.dhground.DhGroundNetwork;
import com.yourname.radaraddon.dhground.DhGroundRings;
import com.yourname.radaraddon.dhground.DhGroundTile;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.commands.Commands;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/**
 * FAR-MESH (PL-025 7d/7e, a sample; off by default, /radar_farmesh): the rough ground far about the camera drawn by this mod
 * itself, as one sloped surface, ring by ring ({@link DhGroundRings}; the same tiles from the server as the boxes, up to nine
 * tiers), behind everything else.
 * <p>
 * How it is drawn: right after the sky (RenderLevelStageEvent AFTER_SKY), with a projection of its own whose far plane is past
 * the rings (the game's ends at the render distance), in buffers of its own (one a tier), and then the depth buffer is cleared:
 * whatever is drawn after it, Distant Horizons' far terrain and the real chunks, is drawn over it, with no need to ask Distant
 * Horizons where it has terrain. A vertex is the middle of a cell (the tile's extra row joins it to its neighbours of the same
 * tier); between tiers, skirts hang down from the tile edges to hide the cracks. Colour by biome, lit by the slope, with fog
 * into the sky's colour by distance (shader far_mesh). The two nearest tiers get bumps and flecks of their own (meshDetail).
 * The finest tiers are left out the higher the camera is.
 * <p>
 * Not with a shader pack (Oculus): it is not drawn then, said once. Client thread only (ticks and rendering).
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DhGroundMesh {
	private static final Map<Long, DhGroundTile> HAVE = new HashMap<>();
	private static final Map<Long, Long> ASKED = new HashMap<>();
	private static Set<Long> wanted = new HashSet<>();
	private static final VertexBuffer[] BUFFERS = new VertexBuffer[DhGroundTile.TIERS];
	private static final double[][] ORIGIN = new double[DhGroundTile.TIERS][];
	private static final boolean[] DIRTY = new boolean[DhGroundTile.TIERS];
	private static final int[] VERTICES = new int[DhGroundTile.TIERS];
	private static final Map<Integer, DhGroundLook> LOOKS = new HashMap<>();
	private static ClientLevel level;
	private static int tick, from, top;
	private static long asked, answered, rebuilds, rebuildNanos, rebuildMost, draws;
	private static boolean saidPack, saidShader;
	private static final long ASK_AGAIN = 4_000_000_000L;
	private static final int OWED = 256;

	private DhGroundMesh() {
	}

	public static boolean on() {
		return DhGroundConfig.mesh();
	}

	/** Client tick, when the mesh is on (DhGroundClient hands over). */
	static void tick(Minecraft mc, Vec3 cam, long now) {
		if (mc.level != level) {
			forget();
			level = mc.level;
		}
		if (level == null || level.dimensionType().hasCeiling()) return;
		tick++;
		if (tick % 10 == 0) rings(cam);
		if ((tick & 1) == 0) ask(now);
	}

	private static void rings(Vec3 cam) {
		int cells = DhGroundConfig.meshCells();
		double height = Math.max(1, cam.y - level.getSeaLevel());
		// (the higher the camera, the coarser the finest tier drawn: a ring at least twice as wide as the camera is high)
		from = 0;
		while (from < DhGroundTile.TIERS - 1 && (double) DhGroundTile.cell(from) * cells < 2 * height) from++;
		top = from;
		while (top < DhGroundTile.TIERS - 1 && (double) DhGroundTile.cell(top) * cells < DhGroundConfig.meshKm() * 1000.0) top++;
		double[] radius = new double[top + 1];
		double[] all = DhGroundRings.radii(top + 1, from, cells);
		System.arraycopy(all, 0, radius, 0, radius.length);
		long[] keys = DhGroundRings.tiers(cam.x, cam.z, radius);
		Set<Long> now = new HashSet<>(keys.length * 2);
		for (long k : keys) now.add(k);
		for (Iterator<Map.Entry<Long, DhGroundTile>> it = HAVE.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<Long, DhGroundTile> e = it.next();
			if (now.contains(e.getKey())) continue;
			DIRTY[DhGroundTile.keyTier(e.getKey())] = true;
			it.remove();
		}
		ASKED.keySet().retainAll(now);
		wanted = now;
		order = keys;
	}

	private static long[] order = new long[0];

	private static void ask(long now) {
		long[] ask = new long[DhGroundAskPacket.MOST];
		int n = 0, owed = 0;
		for (Long since : ASKED.values()) if (now - since < ASK_AGAIN) owed++;
		for (long key : order) {
			if (n >= ask.length || owed >= OWED) break;
			if (HAVE.containsKey(key)) continue;
			Long since = ASKED.get(key);
			if (since != null && now - since < ASK_AGAIN) continue;
			ASKED.put(key, now);
			ask[n++] = key;
			owed++;
		}
		if (n == 0) return;
		asked += n;
		DhGroundNetwork.CHANNEL.sendToServer(new DhGroundAskPacket(java.util.Arrays.copyOf(ask, n)));
	}

	/** The server's answer (client thread). */
	static void accept(DhGroundTile[] tiles) {
		for (DhGroundTile t : tiles) {
			answered++;
			long key = t.key();
			ASKED.remove(key);
			if (!wanted.contains(key)) continue;
			HAVE.put(key, t);
			DIRTY[t.tier] = true;
		}
	}

	@SubscribeEvent
	public static void onRender(RenderLevelStageEvent e) {
		if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY || !on() || level == null || Minecraft.getInstance().level != level) return;
		if (shaderPack()) {
			if (!saidPack) {
				saidPack = true;
				RadarAddonMod.LOGGER.info("[DhGround] FAR-MESH: a shader pack is in use; the mesh is not drawn with one (not tried yet)");
			}
			return;
		}
		ShaderInstance shader = DhGroundMeshShader.get();
		if (shader == null) {
			if (!saidShader) {
				saidShader = true;
				RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: its shader did not load; nothing drawn");
			}
			return;
		}
		Vec3 cam = e.getCamera().getPosition();
		// one tier made anew a frame at the most (the nearest that is out of date)
		for (int t = 0; t < DhGroundTile.TIERS; t++) {
			if (!DIRTY[t]) continue;
			DIRTY[t] = false;
			build(t, cam);
			break;
		}
		float far = (float) (DhGroundConfig.meshKm() * 1000.0 * 1.5), near = 16f;
		Matrix4f proj = new Matrix4f(e.getProjectionMatrix());
		proj.m22((far + near) / (near - far));
		proj.m32(2 * far * near / (near - far));
		float[] fog = RenderSystem.getShaderFogColor();
		shader.safeGetUniform("FarFogColor").set(fog[0], fog[1], fog[2], 1f);
		shader.safeGetUniform("FarFog").set((float) (DhGroundConfig.meshKm() * 1000.0 * 0.35), (float) (DhGroundConfig.meshKm() * 1000.0));
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(true);
		RenderSystem.disableCull();
		RenderSystem.disableBlend();
		int drawn = 0;
		for (int t = 0; t < DhGroundTile.TIERS; t++) {
			VertexBuffer vb = BUFFERS[t];
			if (vb == null || VERTICES[t] == 0) continue;
			double[] o = ORIGIN[t];
			Matrix4f mv = new Matrix4f(e.getPoseStack().last().pose()).translate((float) (o[0] - cam.x), (float) (o[1] - cam.y), (float) (o[2] - cam.z));
			vb.bind();
			vb.drawWithShader(mv, proj, shader);
			drawn++;
		}
		VertexBuffer.unbind();
		RenderSystem.enableCull();
		draws = drawn;
		// (everything drawn after this is drawn over the mesh)
		RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
	}

	/** Tier t's buffer anew, from the tiles of it there are (vertices relative to an origin near the camera: floats). */
	private static void build(int t, Vec3 cam) {
		long t0 = System.nanoTime();
		double ox = Math.floor(cam.x), oy = level.getSeaLevel(), oz = Math.floor(cam.z);
		Registry<Biome> biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
		BufferBuilder bb = new BufferBuilder(1 << 16);
		bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
		int quads = 0;
		boolean detail = DhGroundConfig.meshDetail() && t <= from + 1;
		for (DhGroundTile tile : HAVE.values()) {
			if (tile.tier != t) continue;
			quads += DhGroundMeshBuild.tile(bb, tile, biomes, LOOKS, ox, oy, oz, detail, HAVE::containsKey);
		}
		BufferBuilder.RenderedBuffer done = bb.end();
		if (BUFFERS[t] == null) BUFFERS[t] = new VertexBuffer(VertexBuffer.Usage.STATIC);
		BUFFERS[t].bind();
		BUFFERS[t].upload(done);
		VertexBuffer.unbind();
		VERTICES[t] = quads * 4;
		ORIGIN[t] = new double[] {ox, oy, oz};
		long took = System.nanoTime() - t0;
		rebuilds++;
		rebuildNanos += took;
		rebuildMost = Math.max(rebuildMost, took);
	}

	static void forget() {
		HAVE.clear();
		ASKED.clear();
		wanted = new HashSet<>();
		order = new long[0];
		LOOKS.clear();
		for (int t = 0; t < BUFFERS.length; t++) {
			if (BUFFERS[t] != null) BUFFERS[t].close();
			BUFFERS[t] = null;
			VERTICES[t] = 0;
			DIRTY[t] = false;
		}
		level = null;
	}

	private static Boolean packApi;
	private static java.lang.reflect.Method packInUse;
	private static Object packInstance;

	/** Is an Oculus / Iris shader pack in use? (by name; not installed: no) */
	private static boolean shaderPack() {
		try {
			if (packApi == null) {
				Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
				packInstance = api.getMethod("getInstance").invoke(null);
				packInUse = api.getMethod("isShaderPackInUse");
				packApi = true;
			}
			return packApi && (Boolean) packInUse.invoke(packInstance);
		} catch (Throwable notThere) {
			packApi = false;
			return false;
		}
	}

	@SubscribeEvent
	public static void onCommands(RegisterClientCommandsEvent e) {
		e.getDispatcher().register(Commands.literal("radar_farmesh")
			.then(Commands.literal("on").executes(c -> {
				DhGroundConfig.setMesh(true);
				c.getSource().sendSuccess(() -> Component.literal("[DhGround] FAR-MESH on (written to the config)"), false);
				return 1;
			}))
			.then(Commands.literal("off").executes(c -> {
				DhGroundConfig.setMesh(false);
				forget();
				c.getSource().sendSuccess(() -> Component.literal("[DhGround] FAR-MESH off (written to the config)"), false);
				return 1;
			}))
			.then(Commands.literal("status").executes(c -> {
				c.getSource().sendSuccess(() -> Component.literal(status()), false);
				return 1;
			})));
	}

	public static String status() {
		int verts = 0;
		StringBuilder by = new StringBuilder();
		for (int t = 0; t < DhGroundTile.TIERS; t++) {
			verts += VERTICES[t];
			if (VERTICES[t] > 0) by.append(' ').append(DhGroundTile.cell(t)).append("m:").append(VERTICES[t]);
		}
		return String.format(Locale.ROOT, "[DhGround] FAR-MESH %s; tiers %d..%d (cells %d..%d m), out to %d km; tiles %d of %d wanted, asked %d, answered %d; vertices %d (%s); draw calls %d; buffers made %d (%.2f ms each, %.2f ms at most)%s",
			on() ? "on" : "off", from, top, DhGroundTile.cell(from), DhGroundTile.cell(top), DhGroundConfig.meshKm(), HAVE.size(), wanted.size(), asked, answered, verts, by.toString().trim(), draws,
			rebuilds, rebuilds == 0 ? 0 : rebuildNanos / 1e6 / rebuilds, rebuildMost / 1e6, shaderPack() ? "; a shader pack is in use: not drawn" : "");
	}
}
