package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.yourname.radaraddon.parachute.ParachuteEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * PA-3 (CREW's container probe 11-18: a canopy in view 775 frames, 31 of them not drawn): vanilla LevelRenderer.renderLevel
 * draws an entity only if the world render section at its block position is compiled (isChunkCompiled, inside the build
 * height). A sky section that was never in view is not compiled, and gets compiled only a few frames after it comes into
 * view - a canopy drifting or carried into one blinks out meanwhile (its rider is redrawn by para.client.ParatrooperShipDraw).
 * Here, after the entity pass, a ParachuteEntity the dispatcher wants drawn (frustum, its renderer's own rules) that vanilla
 * skipped for exactly that reason is drawn with vanilla's transform, into this class's own buffer. Vanilla's test, not a
 * guess: the sections are compiled before the entity pass and not again before this stage, so nothing is drawn twice; one
 * skipped for any other reason is left alone. Forge bus, client. Top-level.
 */
@Mod.EventBusSubscriber(modid = com.yourname.radaraddon.RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class ParachuteSkippedDraw {
	private ParachuteSkippedDraw() {}

	private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new BufferBuilder(1 << 16));
	private static int extra;

	/** Canopies drawn here since the start (probes, tests). */
	public static int extraDraws() {
		return extra;
	}

	/** Vanilla skipped it only for its uncompiled section: in view, inside the build height, the section not compiled. */
	static boolean skippedForSection(boolean inView, boolean outsideBuildHeight, boolean sectionCompiled) {
		return inView && !outsideBuildHeight && !sectionCompiled;
	}

	@SubscribeEvent
	public static void stage(RenderLevelStageEvent e) {
		if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		EntityRenderDispatcher d = mc.getEntityRenderDispatcher();
		Vec3 cam = e.getCamera().getPosition();
		float pt = e.getPartialTick();
		boolean any = false;
		for (Entity en : level.entitiesForRendering()) {
			if (!(en instanceof ParachuteEntity)) {
				continue;
			}
			BlockPos at = en.blockPosition();
			if (!skippedForSection(d.shouldRender(en, e.getFrustum(), cam.x, cam.y, cam.z), level.isOutsideBuildHeight(at.getY()),
					mc.levelRenderer.isChunkCompiled(at))) {
				continue;
			}
			double x = Mth.lerp(pt, en.xOld, en.getX()), y = Mth.lerp(pt, en.yOld, en.getY()), z = Mth.lerp(pt, en.zOld, en.getZ());
			float yaw = Mth.lerp(pt, en.yRotO, en.getYRot());
			d.render(en, x - cam.x, y - cam.y, z - cam.z, yaw, pt, e.getPoseStack(), BUFFERS, d.getPackedLightCoords(en, pt));
			extra++;
			any = true;
		}
		if (any) {
			BUFFERS.endBatch();
		}
	}
}
