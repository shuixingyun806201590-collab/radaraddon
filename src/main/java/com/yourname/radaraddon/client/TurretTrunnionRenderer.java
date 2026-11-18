package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.turret.TurretFrames;
import com.yourname.radaraddon.turret.TurretTrunnionBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.model.data.ModelData;

/**
 * PL-023 P2b: the trunnion's cradle - the part that elevates with the gun (side plates, elevating arc, recoil
 * cylinders, front collar, breech guard). The fixed carriage is the block's own model; this draws the cradle model about
 * the gun's axis (the centre of the cell above the block) at the trunnion's elevation, facing as the trunnion (a gun is
 * only assembled with its muzzle that way), and on an active turret turned with it ({@link TurretFrames#renderTurn}; the
 * turning part's stand-in has no block entity, so nothing draws a second cradle). Drawn on the entity cutout sheet: the
 * entity shader shades the faces by their normals, as vanilla draws a block model outside a chunk. Light is the gun
 * cell's, where the turret carries it. Reads the elevation and the turret's turn only. Top-level class.
 */
public class TurretTrunnionRenderer implements BlockEntityRenderer<TurretTrunnionBlockEntity> {
	private static boolean missingWarned;

	public TurretTrunnionRenderer(BlockEntityRendererProvider.Context context) {
	}

	/** The rotation about +Y (deg) that turns the north-facing model to {@code facing}, as the block state's "y" does. */
	static float modelYaw(net.minecraft.core.Direction facing) {
		return 180.0F - facing.toYRot();
	}

	@Override
	public void render(TurretTrunnionBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffer, int light, int overlay) {
		Level level = be.getLevel();
		if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		BakedModel model = mc.getModelManager().getModel(TurretTrunnionClient.CRADLE);
		if (model == mc.getModelManager().getMissingModel()) {
			if (!missingWarned) {
				missingWarned = true;
				org.slf4j.LoggerFactory.getLogger("radaraddon").warn("[turret] trunnion cradle model {} is missing - the cradle is not drawn", TurretTrunnionClient.CRADLE);
			}
			return;
		}
		BlockPos pos = be.getBlockPos();
		// light where the gun is: the gun's cell, carried round by the turret when one carries this block
		Vec3 gun = TurretFrames.point(level, pos, Vec3.atCenterOf(be.gunCell()), partial);
		int lit = LevelRenderer.getLightColor(level, BlockPos.containing(gun));
		pose.pushPose();
		double[] turn = TurretFrames.renderTurn(level, pos, partial);
		if (turn != null) {
			pose.translate(turn[0], turn[1], turn[2]);
			pose.mulPose(Axis.YP.rotationDegrees((float) -turn[3]));
			pose.translate(-turn[0], -turn[1], -turn[2]);
		}
		pose.translate(0.5, 0.0, 0.5);
		pose.mulPose(Axis.YP.rotationDegrees(modelYaw(be.facing())));
		pose.translate(-0.5, 0.0, -0.5);
		// about the gun's axis; the model faces north (−Z), so a positive turn about +X lifts the muzzle
		pose.translate(0.5, 1.5, 0.5);
		pose.mulPose(Axis.XP.rotationDegrees((float) be.pitch(partial)));
		pose.translate(-0.5, -1.5, -0.5);
		mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffer.getBuffer(Sheets.cutoutBlockSheet()), null, model, 1.0F, 1.0F, 1.0F, lit,
				OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
		pose.popPose();
	}

	@Override
	public boolean shouldRenderOffScreen(TurretTrunnionBlockEntity be) {
		// only while a turret carries it (then its own cell no longer says where it is drawn)
		return be.getLevel() != null && TurretFrames.live(be.getLevel(), be.getBlockPos());
	}
}
