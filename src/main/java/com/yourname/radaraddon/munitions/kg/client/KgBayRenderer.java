package com.yourname.radaraddon.munitions.kg.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.fleet.client.SamModels;
import com.yourname.radaraddon.munitions.kg.KgBayBlock;
import com.yourname.radaraddon.munitions.kg.KgBayBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;

/**
 * Full-size bay: art mesh sam_models/&lt;id&gt;_bomb_bay.json. Anchor centre, facing yaw (blockstate convention), then +1.5 right and
 * +2.5 back to the 4 x 6 centre, then YP(-90) so art (x, y, z) -> (-z, y, x): art -X (noses) along the facing.
 * Loaded slots show their round; a released slot runs the asset's own launch track (pins out, rail to the wall,
 * arms shortened) from its release time (KgBayBlockEntity.track). Must match KgDrop.baySpawn.
 */
public class KgBayRenderer implements BlockEntityRenderer<KgBayBlockEntity> {
    public KgBayRenderer(BlockEntityRendererProvider.Context c) {}

    @Override
    public void render(KgBayBlockEntity be, float pt, PoseStack p, MultiBufferSource b, int light, int overlay) {
        var state = be.getBlockState();
        if (be.getLevel() == null || !(state.getBlock() instanceof KgBayBlock bay)) return;
        long now = be.getLevel().getGameTime();
        int mask = be.track(state.getValue(KgBayBlock.AMMO), now);
        float[] ages = new float[KgBayBlock.CAPACITY];
        for (int s = 0; s < ages.length; s++) ages[s] = (mask & (1 << s)) != 0 ? -1 : be.age(s, now, pt);
        p.pushPose();
        p.translate(.5, 0, .5);
        p.mulPose(Axis.YP.rotationDegrees(180 - state.getValue(KgBayBlock.FACING).toYRot()));
        p.translate(1.5, 0, 2.5);
        p.mulPose(Axis.YP.rotationDegrees(-90));
        SamModels.raw(state.getValue(KgBayBlock.BOMB_TYPE).id + "_bomb_bay", mask, ages, p, b, light, overlay);
        p.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(KgBayBlockEntity be) { return true; }

    @Override
    public int getViewDistance() { return 128; }
}
