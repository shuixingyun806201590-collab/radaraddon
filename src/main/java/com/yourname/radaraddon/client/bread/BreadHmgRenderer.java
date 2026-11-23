package com.yourname.radaraddon.client.bread;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.bread.block.BreadHmgBlock;
import com.yourname.radaraddon.bread.block.BreadHmgRules;
import com.yourname.radaraddon.bread.block.entity.HeavymachinegunBlockEntity;
import com.yourname.radaraddon.bread.entity.BreadHmgSeatEntity;
import com.yourname.radaraddon.turret.TurretFrames;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.model.data.ModelData;

/** Draws the gun body and ammo box. The block state itself is empty. */
public class BreadHmgRenderer implements BlockEntityRenderer<HeavymachinegunBlockEntity> {
	/** Same pivots as the muzzle / spent-case maths (BreadHmgRules.PIVOT). */
	private static final Vec3[] PIVOT = {
			new Vec3(BreadHmgRules.PIVOT[0][0], BreadHmgRules.PIVOT[0][1], BreadHmgRules.PIVOT[0][2]),
			new Vec3(BreadHmgRules.PIVOT[1][0], BreadHmgRules.PIVOT[1][1], BreadHmgRules.PIVOT[1][2]),
			new Vec3(BreadHmgRules.PIVOT[2][0], BreadHmgRules.PIVOT[2][1], BreadHmgRules.PIVOT[2][2])
	};

	public BreadHmgRenderer(BlockEntityRendererProvider.Context ctx) {}

	@Override public int getViewDistance() { return 256; }

	@Override public boolean shouldRenderOffScreen(HeavymachinegunBlockEntity be) {
		return be.getLevel() != null && TurretFrames.live(be.getLevel(), be.getBlockPos());
	}

	private static int kind(HeavymachinegunBlockEntity be) {
		String path = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(be.getBlockState().getBlock()).getPath();
		if (path.endsWith("_3")) return 2;
		if (path.endsWith("_2")) return 1;
		return 0;
	}

	@Override public void render(HeavymachinegunBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffer, int light, int overlay) {
		int k = kind(be);
		String name = k == 0 ? "heavymachinegun" : k == 1 ? "heavymachinegun_2" : "heavymachinegun_3";
		BakedModel gun = model(name + "_gun");
		BakedModel box = model(name + "_box");
		if (gun == null || box == null) return;
		double yaw = be.aimYaw();
		double pitch = be.aimPitch();
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null && mc.player.getVehicle() instanceof BreadHmgSeatEntity seat && be.getBlockPos().equals(seat.gun())) {
			Vec3 look = mc.player.getLookAngle();
			Vec3 built = com.yourname.radaraddon.bread.block.BreadHmgAim.toBuilt(be.getLevel(), be.getBlockPos(), look);
			double[] rel = BreadHmgRules.relAim(built.x, built.y, built.z, be.getBlockState().getValue(BreadHmgBlock.FACING).toYRot());
			double[] clamped = BreadHmgRules.clampAim(rel[0], rel[1]);
			yaw = clamped[0];
			pitch = clamped[1];
		} else {
			yaw = be.prevYaw() + (be.aimYaw() - be.prevYaw()) * partial;
			pitch = be.prevPitch() + (be.aimPitch() - be.prevPitch()) * partial;
		}
		double since = mc.level == null ? 99 : mc.level.getGameTime() - be.lastShotTick() + partial;
		double into = be.reloadUntil() == Long.MIN_VALUE ? -1 : (be.reloadUntil() - (mc.level == null ? 0 : mc.level.getGameTime())) ;
		double dip = BreadHmgAnim.reloadDip(BreadHmgRules.RELOAD_TICKS - into, BreadHmgRules.RELOAD_TICKS);
		Vec3 pivot = PIVOT[k];
		BlockPos pos = be.getBlockPos();
		int lit = LevelRenderer.getLightColor(be.getLevel(), BlockPos.containing(TurretFrames.point(be.getLevel(), pos, Vec3.atCenterOf(pos), partial)));
		pose.pushPose();
		double[] turn = TurretFrames.renderTurn(be.getLevel(), pos, partial);
		if (turn != null) {
			pose.translate(turn[0], turn[1], turn[2]);
			pose.mulPose(Axis.YP.rotationDegrees((float) -turn[3]));
			pose.translate(-turn[0], -turn[1], -turn[2]);
		}
		// BREAD-HMG-2: yaw sign fixed (was "+ yaw": the drawn barrel swung opposite to the shot); same turn as BreadHmgRules.gunPoint
		float face = (float) BreadHmgRules.renderFace(be.getBlockState().getValue(BreadHmgBlock.FACING).toYRot(), yaw);
		pose.translate(pivot.x, pivot.y, pivot.z);
		pose.mulPose(Axis.YP.rotationDegrees(face));
		pose.pushPose();
		pose.translate(-pivot.x, -pivot.y, -pivot.z);
		mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffer.getBuffer(Sheets.cutoutBlockSheet()), be.getBlockState(), box, 1, 1, 1, lit, overlay, ModelData.EMPTY, null);
		pose.popPose();
		pose.mulPose(Axis.XP.rotationDegrees((float) (pitch - dip)));
		pose.translate(0, 0, BreadHmgAnim.recoil(since) / 16.0);
		pose.translate(-pivot.x, -pivot.y, -pivot.z);
		mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffer.getBuffer(Sheets.cutoutBlockSheet()), be.getBlockState(), gun, 1, 1, 1, lit, overlay, ModelData.EMPTY, null);
		pose.popPose();
	}

	private static BakedModel model(String path) {
		ResourceLocation id = new ResourceLocation("radaraddon", "block/" + path);
		BakedModel m = Minecraft.getInstance().getModelManager().getModel(id);
		return m == Minecraft.getInstance().getModelManager().getMissingModel() ? null : m;
	}
}
