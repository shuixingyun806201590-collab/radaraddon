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

	public BreadHmgRenderer(BlockEntityRendererProvider.Context ctx) {}

	@Override public int getViewDistance() { return 256; }

	@Override public boolean shouldRenderOffScreen(HeavymachinegunBlockEntity be) {
		return be.getLevel() != null && TurretFrames.live(be.getLevel(), be.getBlockPos());
	}

	private static int kind(HeavymachinegunBlockEntity be) {
		String path = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(be.getBlockState().getBlock()).getPath();
		return BreadHmgRules.kind(path);
	}

	@Override public void render(HeavymachinegunBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffer, int light, int overlay) {
		int k = kind(be);
		if(k>=3 && !be.getBlockState().getValue(com.yourname.radaraddon.bread.block.BreadHmgStandBlock.ANIMATED))return;
        String name = BreadHmgRules.MODELS[k];
		BakedModel gun = model(name + "_gun");
		BakedModel box = model(name + "_box");
		if (gun == null || box == null) return;
		double yaw = be.aimYaw();
		double pitch = be.aimPitch();
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null && mc.player.getVehicle() instanceof BreadHmgSeatEntity seat && seat.weapon() == be) {
			Vec3 look = mc.player.getLookAngle();
			Vec3 built = com.yourname.radaraddon.bread.block.BreadHmgAccess.with(be, () -> com.yourname.radaraddon.bread.block.BreadHmgAim.toBuilt(
                com.yourname.radaraddon.bread.block.BreadHmgAccess.level(be), com.yourname.radaraddon.bread.block.BreadHmgAccess.position(be), look));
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
		double[] c=BreadHmgRules.PIVOT[k];
        Vec3 pivot = new Vec3(c[0],c[1],c[2]);
		BlockPos pos = be.getBlockPos();
		var mounted = com.yourname.radaraddon.contraption.weapon.ContraptionWeapons.byBE(be);
		int lit = mounted != null ? light : LevelRenderer.getLightColor(be.getLevel(), BlockPos.containing(TurretFrames.point(be.getLevel(), pos, Vec3.atCenterOf(pos), partial)));
		pose.pushPose();
		double[] turn = mounted != null ? null : TurretFrames.renderTurn(be.getLevel(), pos, partial);
		if (turn != null) {
			pose.translate(turn[0], turn[1] + turn[4], turn[2]);
			pose.mulPose(Axis.YP.rotationDegrees((float) -turn[3]));
			pose.translate(-turn[0], -turn[1], -turn[2]);
            com.yourname.radaraddon.tank.client.GroupPose.apply(pose, be);
		}
		// BREAD-HMG-2: yaw sign fixed (was "+ yaw": the drawn barrel swung opposite to the shot); same turn as BreadHmgRules.gunPoint
		float face = (float) BreadHmgRules.renderFace(be.getBlockState().getValue(BreadHmgBlock.FACING).toYRot(), yaw);
		if(k>=3) {
            pose.translate(.5,0,.5);
            pose.mulPose(Axis.YP.rotationDegrees((float)BreadHmgRules.renderFace(be.getBlockState().getValue(BreadHmgBlock.FACING).toYRot(),0)));
            pose.translate(-.5,0,-.5);
            BakedModel stand=model(name+"_stand");
            if(stand!=null)mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(),buffer.getBuffer(Sheets.cutoutBlockSheet()),be.getBlockState(),stand,1,1,1,lit,overlay,ModelData.EMPTY,null);
            face=(float)-yaw;
        }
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

