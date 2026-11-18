package com.yourname.radaraddon.para.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.client.T5PackHumanoidLayer;
import com.yourname.radaraddon.crew.CrewSeatEntity;
import com.yourname.radaraddon.para.ParaCarrierEntity;
import com.yourname.radaraddon.para.ParatrooperEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;

/**
 * PA-1: the paratrooper with his own model / art ({@link ParatrooperModel}), the villager face ({@link ParaVillagerHeadLayer})
 * and the T-5 pack (PC-7 {@link T5PackHumanoidLayer}, worn in the chest slot). Seated on a troop seat he is lowered onto the
 * sling like the crewman on his seat; on the cabin carrier he stands (walks / climbs) with his feet at the carrier. Client only.
 * Top-level.
 */
public final class ParatrooperRenderer extends HumanoidMobRenderer<ParatrooperEntity, ParatrooperModel> {
    static final ResourceLocation TEXTURE = new ResourceLocation("radaraddon", "textures/entity/paratrooper.png");
    /** Same geometry as the crew seat (feet 0.5 above the block, sling top 6/16, riding pose hips 0.75 above the feet). */
    static final float SEATED_DROP = 0.85f;

    public ParatrooperRenderer(EntityRendererProvider.Context context) {
        super(context, new ParatrooperModel(context.bakeLayer(ParatrooperModel.LAYER)), 0.5f);
        addLayer(new ParaVillagerHeadLayer(this, context.bakeLayer(ParatrooperModel.VILLAGER_HEAD)));
        addLayer(new T5PackHumanoidLayer<>(this, context.getModelSet()));
    }

    @Override
    public ResourceLocation getTextureLocation(ParatrooperEntity t) {
        return TEXTURE;
    }

    /**
     * Not drawn while his client position matches neither his carrier's shipyard point nor its world point (VS keeps a rider of a
     * shipyard entity at the world point on the client) by 16 blocks: for 2-3 ticks after getting on, the client can hold a
     * position that is neither (container probe 11-17: x 1.7e6 / 5.7e6 with the carrier at -2.87e7, about 1 frame in 600; root
     * cause not found - noted in the PA-1 card). Drawn there it would be millions of blocks off anyway.
     */
    public static boolean inconsistent(ParatrooperEntity t) {
        if (!(t.getVehicle() instanceof ParaCarrierEntity c)) return false;
        net.minecraft.world.phys.Vec3 p = t.position(), cp = c.position();
        if (p.distanceToSqr(cp) <= 16 * 16) return false;
        Object ship = com.yourname.radaraddon.vs2.VsPhysics.shipAt(t.level(), c.blockPosition());
        net.minecraft.world.phys.Vec3 w = ship == null ? null : com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(ship, cp, true);
        return w != null && p.distanceToSqr(w) > 16 * 16;
    }

    @Override
    public boolean shouldRender(ParatrooperEntity t, net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z) {
        return !inconsistent(t) && super.shouldRender(t, frustum, x, y, z);
    }

    @Override
    public void render(ParatrooperEntity t, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        if (t.getVehicle() instanceof CrewSeatEntity) {
            pose.pushPose();
            pose.translate(0, -SEATED_DROP, 0);
            super.render(t, yaw, partial, pose, buffers, light);
            pose.popPose();
            return;
        }
        if (t.getVehicle() instanceof ParaCarrierEntity c && c.action() == ParaCarrierEntity.ACT_CLIMB) {
            // facing the ladder: the body leans in a little
            pose.pushPose();
            super.render(t, yaw, partial, pose, buffers, light);
            pose.popPose();
            return;
        }
        super.render(t, yaw, partial, pose, buffers, light);
    }
}
