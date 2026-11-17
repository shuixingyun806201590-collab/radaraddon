package com.yourname.radaraddon.cannon.giant.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yourname.radaraddon.cannon.giant.GiantCasingBlockEntity;
import com.yourname.radaraddon.cannon.giant.GiantColumn;
import com.yourname.radaraddon.cannon.giant.GiantLayout;
import com.yourname.radaraddon.cannon.giant.GiantMaster;
import com.yourname.radaraddon.cannon.giant.GiantRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

/**
 * ROT-2b: draws a formed giant rotary cannon from its master casing. Parts are the art script's exports
 * ({@code models/block/rotary_giant/formed_*}) in the gun's axis frame (gun facing north, x right, y up, rotor axis along z,
 * the master cell centred on the origin); this turns them to the gun's facing, the fixed loader to the feeder's side
 * (exported with the feeder on top), the rear plate tiles / power inputs to their corners (exported at corner (1,1)), and
 * the rotor by its angle: cage, per column the chamber + tray (exported at slot (0,-1)) and the bolt moving
 * 0.5 cos(angle - feed angle) along the axis, the CBCMS barrel blocks' own models on the circle r 1.12 turned to their slot,
 * the shell each column carries between the feeder and the firing point (the CBCMS shell's own block model), and the spine.
 * Pinions turn 4x the other way. Top-level class (render).
 */
public class GiantRenderer implements BlockEntityRenderer<GiantCasingBlockEntity> {
    static final ResourceLocation FRAME = rl("formed_frame"), REAR_PORT = rl("formed_rear_port"), REAR_PLAIN = rl("formed_rear_plain"),
            DRIVE_FIXED = rl("formed_drive_fixed"), DRIVE_PINION = rl("formed_drive_pinion"), CAGE = rl("formed_cage"),
            COLUMN = rl("formed_column"), BOLT = rl("formed_bolt"), SPINE_MID = rl("formed_spine_mid"), SPINE_FRONT = rl("formed_spine_front"),
            CLAMP_DISC = rl("formed_clamp_disc");
    public static final List<ResourceLocation> ALL = List.of(FRAME, REAR_PORT, REAR_PLAIN, DRIVE_FIXED, DRIVE_PINION, CAGE, COLUMN, BOLT,
            SPINE_MID, SPINE_FRONT, CLAMP_DISC);
    /** Bolt stroke: head front = BOLT_C + A cos(angle - feed angle); the export is at BOLT_C. */
    static final double A = 0.5;
    static final float[] CORNER_DEG = {45, 135, 225, 315};

    static ResourceLocation rl(String n) {
        return new ResourceLocation("radaraddon", "block/rotary_giant/" + n);
    }

    public GiantRenderer(BlockEntityRendererProvider.Context ctx) {
    }

    @Override
    public void render(GiantCasingBlockEntity be, float pt, PoseStack ps, MultiBufferSource buf, int light, int overlay) {
        GiantLayout lay = be.layout();
        if (lay == null || !be.isMaster()) return;
        Minecraft mc = Minecraft.getInstance();
        float angle = be.prevAngle() + Mth.wrapDegrees(be.angle() - be.prevAngle()) * pt;
        int feed = lay.feedDeg();
        float yaw = lay.frame(be.getBlockPos()).modelYaw();
        ps.pushPose();
        ps.translate(.5, .5, .5);
        ps.mulPose(Axis.YP.rotationDegrees(yaw));
        ps.pushPose();
        ps.mulPose(Axis.ZP.rotationDegrees(feed - 90));
        draw(mc, ps, buf, FRAME, light);
        ps.popPose();
        for (int i = 0; i < 4; i++) {
            ps.pushPose();
            ps.mulPose(Axis.ZP.rotationDegrees(CORNER_DEG[i] - 45));
            draw(mc, ps, buf, lay.hasDrive(i) ? REAR_PORT : REAR_PLAIN, light);
            if (lay.hasDrive(i)) {
                draw(mc, ps, buf, DRIVE_FIXED, light);
                ps.translate(1, 1, 0);
                ps.mulPose(Axis.ZP.rotationDegrees(-GiantRules.GEAR_RATIO * angle));
                ps.translate(-1, -1, 0);
                draw(mc, ps, buf, DRIVE_PINION, light);
            }
            ps.popPose();
        }
        ps.pushPose();
        ps.mulPose(Axis.ZP.rotationDegrees(angle));
        draw(mc, ps, buf, CAGE, light);
        for (GiantColumn c : lay.columns) {
            int slotDeg = GiantRules.SLOT_DEG[c.slot()];
            double dz = A * Math.cos(Math.toRadians(slotDeg + angle - feed));
            ps.pushPose();
            ps.mulPose(Axis.ZP.rotationDegrees(slotDeg - 270));
            draw(mc, ps, buf, COLUMN, light);
            ps.pushPose();
            ps.translate(0, 0, dz);
            draw(mc, ps, buf, BOLT, light);
            ItemStack shell = be.loaded(c.slot());
            if (!shell.isEmpty() && shell.getItem() instanceof BlockItem bi) {    // the shell in front of the bolt head (z 0.5..1.5 at feed)
                ps.translate(-.5, -GiantMaster.RB - .5, 0);
                block(mc, ps, buf, facing(bi.getBlock().defaultBlockState()), light);
            }
            ps.popPose();
            ps.popPose();
            BlockState barrel = barrel(c);
            if (barrel != null)
                for (int i = 1; i <= c.length(); i++) {
                    ps.pushPose();
                    ps.mulPose(Axis.ZP.rotationDegrees(slotDeg));
                    ps.translate(GiantMaster.RB - .5, -.5, -i - .5);
                    block(mc, ps, buf, barrel, light);
                    ps.popPose();
                }
        }
        for (int i = 1; i <= lay.spine; i++) {
            ps.pushPose();
            ps.translate(0, 0, -i);
            draw(mc, ps, buf, i == lay.spine ? SPINE_FRONT : SPINE_MID, light);
            if (lay.clampAt(i)) draw(mc, ps, buf, CLAMP_DISC, light);
            ps.popPose();
        }
        ps.popPose();
        GiantFlash.draw(be, lay, ps, buf, pt, yaw);
        ps.popPose();
    }

    static BlockState barrel(GiantColumn c) {
        Block b = ForgeRegistries.BLOCKS.getValue(c.barrel());
        return b == null ? null : facing(b.defaultBlockState());
    }

    /** Lying along the gun axis (the model's north-facing variant). */
    static BlockState facing(BlockState s) {
        if (s.hasProperty(BlockStateProperties.FACING)) return s.setValue(BlockStateProperties.FACING, Direction.NORTH);
        if (s.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) return s.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        if (s.hasProperty(BlockStateProperties.AXIS)) return s.setValue(BlockStateProperties.AXIS, Direction.Axis.Z);
        return s;
    }

    /** Into the fixed entity-cutout block-sheet buffer, fetched per draw: a non-fixed type (e.g. RenderType.cutout()) shares the
     * buffer source's builder, and drawing a CBCMS block in between ends its batch; a consumer kept from before then writes
     * into a stale builder (seen in the container recording as huge black polygons). */
    static void draw(Minecraft mc, PoseStack ps, MultiBufferSource buf, ResourceLocation id, int light) {
        BakedModel m = mc.getModelManager().getModel(id);
        if (m == null || m == mc.getModelManager().getMissingModel()) return;
        VertexConsumer vc = buf.getBuffer(Sheets.cutoutBlockSheet());
        mc.getBlockRenderer().getModelRenderer().renderModel(ps.last(), vc, null, m, 1f, 1f, 1f, light, OverlayTexture.NO_OVERLAY,
                ModelData.EMPTY, null);
    }

    static void block(Minecraft mc, PoseStack ps, MultiBufferSource buf, BlockState s, int light) {
        // null = every render type the model has (a solid CBCMS model would draw nothing if we asked for cutout only)
        mc.getBlockRenderer().renderSingleBlock(s, ps, buf, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
    }

    @Override
    public boolean shouldRenderOffScreen(GiantCasingBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 160;
    }
}
