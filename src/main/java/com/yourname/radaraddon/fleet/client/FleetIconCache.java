package com.yourname.radaraddon.fleet.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.perf.GpuProbe;
import com.yourname.radaraddon.client.TieredAirborneRadarItemRenderer;
import com.yourname.radaraddon.client.TieredAirborneRadarModels;
import com.yourname.radaraddon.item.TieredAirborneRadarBlockItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;

import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Fleet item icons (SAM parts, launchers, rounds, mines: FleetItemRenderer meshes of up to thousands of quads) are drawn once into
 * an atlas and then blitted as one quad per slot (user 10-24 "物品图标渲染一次存成纹理"). Same pixels: each icon is rendered by the
 * vanilla GuiGraphics item path into a 1:1 pixel cell (16 GUI units plus a margin, times the GUI scale) and blitted back pixel for
 * pixel; the meshes only use cutout render types, so a covered pixel is opaque and an empty one is discarded by position_tex. The
 * baked icon uses the full mesh, not the GUI LOD mesh. Anything this cannot reproduce exactly (scaled or rotated pose, fractional GUI
 * scale, enchant glint, a resource pack model without the custom renderer) renders the normal way. Top-level class, no lambdas.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class FleetIconCache {
	static final ResourceLocation ATLAS = new ResourceLocation("radaraddon", "dynamic/fleet_icon_atlas");
	/** GUI units around the 16-unit slot that are kept, for meshes that reach past the slot. */
	static final int MARGIN = 4, CELL_GUI = 16 + 2 * MARGIN;
	private static final int NONE = -1, PER_FRAME = 4;

	private static final Map<Item, Integer> CELL = new IdentityHashMap<>();
	private static final Set<Item> QUEUE = new LinkedHashSet<>();
	private static boolean baking, failed, dirty;
	private static int atlasScale, px, cols, side, next;
	private static TextureTarget scratch;
	private static NativeImage atlas;
	private static DynamicTexture texture;

	private FleetIconCache() {}

	static boolean baking() {
		return baking;
	}

	/** Resource reload: models or textures may have changed. */
	static void invalidate() {
		dirty = true;
	}

	static boolean fleet(Item item) {
		var renderer = IClientItemExtensions.of(item).getCustomRenderer();
		return renderer instanceof FleetItemRenderer
				|| (renderer instanceof TieredAirborneRadarItemRenderer && item instanceof TieredAirborneRadarBlockItem);
	}

	/** GuiGraphics.renderItem head (MixinGuiGraphicsFleetIcon): true when the cached icon was drawn and the call is done. */
	public static boolean draw(GuiGraphics g, Level level, LivingEntity entity, ItemStack stack, int x, int y, int seed, int guiOffset) {
		if (baking || failed || stack.isEmpty() || GpuProbe.off(GpuProbe.AB_ICONS)) return false;
		Item item = stack.getItem();
		if (!fleet(item) || stack.hasFoil()) return false;
		// The GUI version has no block entity, motion or per-stack state.
		// Custom/animated resource packs retain their original renderer.
		if (item instanceof TieredAirborneRadarBlockItem radar
				&& (stack.hasTag() || !TieredAirborneRadarModels.INSTANCE.staticIcon(radar.hardware()))) return false;
		Minecraft mc = Minecraft.getInstance();
		int scale = scale(mc);
		if (scale <= 0 || !aligned(g.pose().last().pose())) return false;
		Integer cell = CELL.get(item);
		if (dirty || scale != atlasScale || cell == null) {
			QUEUE.add(item);
			return false;
		}
		if (cell == NONE) return false;
		BakedModel model = mc.getItemRenderer().getModel(stack, level, entity, seed);
		if (!model.isCustomRenderer()) return false;
		int u = (cell % cols) * px, v = (cell / cols) * px;
		// No flush of our own: under ImmediatelyFast's HUD batching one per icon broke the hotbar batch (10-25 /gpuprobe ab icons: cache
		// on +0.7 ms GPU, +1.0 ms CPU); the blit goes through GuiGraphics like any other and keeps its place in the order.
		g.pose().pushPose();
		g.pose().translate(0, 0, 150 + (model.isGui3d() ? guiOffset : 0));
		RenderSystem.enableDepthTest(); // the item itself is depth tested and leaves the test off
		g.blit(ATLAS, x - MARGIN, y - MARGIN, CELL_GUI, CELL_GUI, u, v, px, px, side, side);
		RenderSystem.disableDepthTest();
		g.pose().popPose();
		return true;
	}

	/** Integral GUI scale, else 0 (a fractional scale has no 1:1 cell). */
	private static int scale(Minecraft mc) {
		double s = mc.getWindow().getGuiScale();
		int i = (int) s;
		return i >= 1 && i == s ? i : 0;
	}

	/** Pose is a pure translation by whole GUI units in x/y: the cell lands on whole pixels. */
	private static boolean aligned(Matrix4f m) {
		return m.m00() == 1 && m.m11() == 1 && m.m01() == 0 && m.m10() == 0 && m.m03() == 0 && m.m13() == 0
				&& m.m30() == Math.rint(m.m30()) && m.m31() == Math.rint(m.m31());
	}

	@SubscribeEvent
	public static void onRenderTick(TickEvent.RenderTickEvent e) {
		if (e.phase != TickEvent.Phase.START || QUEUE.isEmpty()) return;
		Minecraft mc = Minecraft.getInstance();
		if (failed) {
			QUEUE.clear();
			return;
		}
		int scale = scale(mc);
		if (scale <= 0) {
			QUEUE.clear();
			return;
		}
		GpuProbe.begin(GpuProbe.ICON_BAKE);
		PoseStack mv = RenderSystem.getModelViewStack();
		boolean changed = false, pushed = false;
		try {
			if (dirty || scale != atlasScale) reset(mc, scale);
			float far = ForgeHooksClient.getGuiFarPlane();
			RenderSystem.backupProjectionMatrix();
			mv.pushPose();
			pushed = true;
			mv.setIdentity();
			mv.translate(0, 0, 1000F - far);
			RenderSystem.applyModelViewMatrix();
			// The vanilla GUI projection, narrowed to one cell: 1 GUI unit = scale pixels, exactly as on screen.
			RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(-MARGIN, 16 + MARGIN, 16 + MARGIN, -MARGIN, 1000F, far), VertexSorting.ORTHOGRAPHIC_Z);
			Lighting.setupFor3DItems();
			RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
			GuiGraphics gg = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
			baking = true;
			Iterator<Item> it = QUEUE.iterator();
			for (int n = 0; n < PER_FRAME && it.hasNext(); n++) {
				Item item = it.next();
				it.remove();
				if (CELL.containsKey(item)) continue;
				if (next >= cols * cols) {
					CELL.put(item, NONE);
					continue;
				}
				scratch.setClearColor(0f, 0f, 0f, 0f);
				scratch.clear(Minecraft.ON_OSX);
				scratch.bindWrite(true);
				SamModels.missed = false;
				gg.renderItem(new ItemStack(item), 0, 0);
				gg.flush();
				if (SamModels.missed) continue; // model still parsing in the background: the next draw asks again
				copy(item);
				changed = true;
			}
		} catch (Throwable t) {
			failed = true;
			RadarAddonMod.LOGGER.warn("[radaraddon] fleet icon cache off, icons render the normal way: {}", t.toString());
		} finally {
			baking = false;
			if (pushed) {
				mv.popPose();
				RenderSystem.applyModelViewMatrix();
				RenderSystem.restoreProjectionMatrix();
			}
			mc.getMainRenderTarget().bindWrite(true);
			if (changed && !failed) texture.upload();
			GpuProbe.end(GpuProbe.ICON_BAKE);
		}
	}

	/** Cell pixels into the atlas, flipped to image order; covered pixels opaque (cutout meshes write no partial cover). */
	private static void copy(Item item) {
		NativeImage img = new NativeImage(px, px, false);
		try {
			RenderSystem.bindTexture(scratch.getColorTextureId());
			img.downloadTexture(0, false);
			if (item instanceof TieredAirborneRadarBlockItem) {
				boolean visible = false;
				for (int y = 0; y < px; y++) for (int x = 0; x < px; x++) {
					int alpha = img.getPixelRGBA(x, y) >>> 24;
					if (alpha == 0) continue;
					// Never cache an oversized, clipped or translucent replacement.
					if (alpha != 255 || x == 0 || y == 0 || x == px - 1 || y == px - 1) {
						CELL.put(item, NONE);
						return;
					}
					visible = true;
				}
				if (!visible) return;
			}
			int idx = next++, cx = (idx % cols) * px, cy = (idx / cols) * px;
			for (int y = 0; y < px; y++) {
				for (int x = 0; x < px; x++) {
					int c = img.getPixelRGBA(x, px - 1 - y);
					atlas.setPixelRGBA(cx + x, cy + y, (c >>> 24) == 0 ? 0 : c | 0xFF000000);
				}
			}
			CELL.put(item, idx);
		} finally {
			img.close();
		}
	}

	private static void reset(Minecraft mc, int scale) {
		CELL.clear();
		next = 0;
		dirty = false;
		int count = 0;
		for (Item item : ForgeRegistries.ITEMS.getValues()) if (fleet(item)) count++;
		px = CELL_GUI * scale;
		cols = Math.max(1, Math.min((int) Math.ceil(Math.sqrt(Math.max(1, count))), RenderSystem.maxSupportedTextureSize() / px));
		side = cols * px;
		if (scratch != null) scratch.destroyBuffers();
		scratch = new TextureTarget(px, px, true, Minecraft.ON_OSX);
		atlas = new NativeImage(side, side, true);
		texture = new DynamicTexture(atlas);
		mc.getTextureManager().register(ATLAS, texture); // closes the previous atlas
		atlasScale = scale;
		RadarAddonMod.LOGGER.info("[radaraddon] fleet icon atlas {}x{} px for {} items at GUI scale {}", side, side, count, scale);
	}
}
