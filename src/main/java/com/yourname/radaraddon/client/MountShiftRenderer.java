package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.aam.IWrenchTunableMount;
import com.yourname.radaraddon.aam.RackVisualShift;
import com.yourname.radaraddon.block.SensorDisplayWrench;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.opengl.GL11;

/** Small reusable batch. No global tessellator or writes into world depth. */
@Mod.EventBusSubscriber(modid="radaraddon", value=Dist.CLIENT)
public final class MountShiftRenderer {
    private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldGlow("mount_shift", 16384);
    private static final int[] COLORS = {0xFFFF515B, 0xFF64ED81, 0xFF558CFF};
    private static final int HOVER = 0xFFFFDA46;
    private static final Vec3[] UNIT = MountShiftView.UNIT;
    private static BakedModel lastModel;
    private static BlockState lastState;
    private static AABB lastBounds;

    private final MountShiftView view;
    private final BufferBuilder buffer;

    private MountShiftRenderer(MountShiftView view, BufferBuilder buffer) {
        this.view = view;
        this.buffer = buffer;
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || !SensorDisplayWrench.held(mc.player)) return;
        MountShiftScreen edit = mc.screen instanceof MountShiftScreen e ? e : null;
        BlockPos pos;
        if (edit != null) pos = edit.pos;
        else if (mc.screen == null && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK)
            pos = hit.getBlockPos();
        else return;
        int id = edit == null ? 0 : edit.entityId;
        var target = com.yourname.radaraddon.aam.MountedShiftTarget.find(mc.level, pos, id);
        if (id != 0 ? target == null : !mc.level.hasChunkAt(pos)) return;
        BlockState state = target == null ? mc.level.getBlockState(pos) : target.shiftState();
        IWrenchTunableMount mount = RackVisualShift.mount(state);
        if (mount == null || !MESH.tryEnter()) return;
        try {
            var view = MountShiftView.create(event, mc.level, pos, id);
            if (view == null) return;
            AABB model = bounds(mc, state, mount);
            AABB body = mount.embeddedBounds(state);
            Vec3 offset = target == null ? RackVisualShift.offset(mc.level, pos) : RackVisualShift.offset(target.shiftPacked());
            if (edit != null) {
                edit.aim(view, model.move(offset), body == null ? null : body.move(offset));
                offset = target == null ? RackVisualShift.offset(mc.level, pos) : RackVisualShift.offset(target.shiftPacked());
            }
            var shader = RenderSystem.getShader();
            boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
            boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
            boolean write = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
            boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
            try {
                RenderSystem.setShader(GameRenderer::getPositionColorShader);
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                RenderSystem.disableCull();
                RenderSystem.depthMask(false);
                RenderSystem.disableDepthTest();
                var out = new MountShiftRenderer(view,
                        MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR));
                out.draw(model.move(offset), body == null ? null : body.move(offset), mount, state, offset, edit);
                MESH.drawIfBuilding();
            } finally {
                MESH.discardQuiet();
                if (depth) RenderSystem.enableDepthTest();
                RenderSystem.depthMask(write);
                if (cull) RenderSystem.enableCull();
                if (!blend) RenderSystem.disableBlend();
                RenderSystem.setShader(() -> shader);
            }
        } finally {
            MESH.exit();
        }
    }

    /** Many legacy racks deliberately have a small picking shape. Measure the unshifted mesh once. */
    private static AABB bounds(Minecraft mc, BlockState state, IWrenchTunableMount mount) {
        if (mount.syncCollision()) return mount.mountBounds(state);
        BakedModel model = mc.getBlockRenderer().getBlockModel(state);
        if (lastState == state && lastModel == model) return lastBounds;
        AABB box = null;
        if (state.getRenderShape() == net.minecraft.world.level.block.RenderShape.MODEL) {
            var random = RandomSource.create(42);
            var faces = Direction.values();
            for (int i = 0; i <= faces.length; i++) {
                for (var quad : model.getQuads(state, i == faces.length ? null : faces[i], random,
                        net.minecraftforge.client.model.data.ModelData.EMPTY, null)) {
                    int[] data = quad.getVertices();
                    int stride = data.length / 4;
                    if (stride < 3) continue;
                    for (int j = 0; j < 4; j++) {
                        int k = j * stride;
                        Vec3 v = new Vec3(Float.intBitsToFloat(data[k]) - .5, Float.intBitsToFloat(data[k+1]) - .5,
                                Float.intBitsToFloat(data[k+2]) - .5);
                        AABB corner = new AABB(v, v);
                        box = box == null ? corner : box.minmax(corner);
                    }
                }
            }
        }
        lastBounds = box == null ? mount.mountBounds(state) : box.inflate(.003);
        lastModel = model;
        lastState = state;
        return lastBounds;
    }

    static int color(int axis, MountShiftView view, MountShiftScreen edit) {
        return (edit.dragging >= 0 ? edit.dragging : view.hover) == axis ? HOVER : COLORS[axis];
    }

    private void draw(AABB box, AABB body, IWrenchTunableMount mount, BlockState state, Vec3 offset, MountShiftScreen edit) {
        if (edit != null && edit.selected != null) {
            AABB selected = edit.embeddedFace && body != null ? body : box;
            int axis = edit.selected.getAxis().ordinal();
            Vec3 center = selected.getCenter().add(Vec3.atLowerCornerOf(edit.selected.getNormal()).scale(radius(selected,axis)));
            int b = (axis+1)%3, c = (axis+2)%3;
            face(center, UNIT[b].scale(radius(selected,b)), UNIT[c].scale(radius(selected,c)), 0x60FFDF52);
        }
        wire(box, false);
        if (body != null) wire(body, true);
        if (edit == null) return;
        for (int i=0; i<3; i++) {
            Vec3 start = view.starts[i], dir = view.axes[i];
            int col = color(i, view, edit);
            Vec3 end = start.add(dir.scale(MountShiftView.LENGTH));
            Vec3 shoulder = end.subtract(dir.scale(.13));
            line(start, shoulder, .019, col);
            Vec3 a = UNIT[(i+1)%3].scale(.058), b = UNIT[(i+2)%3].scale(.058);
            face(shoulder, a, b, col);
            for (int sign : new int[]{1,-1}) {
                Vec3 x = shoulder.add(a.scale(sign)), y = shoulder.add(b.scale(sign));
                quad(x.add(b), x.subtract(b), end, end, col);
                quad(y.add(a), y.subtract(a), end, end, col);
            }
        }
        Vec3 muzzle = mount.muzzleOffset(state);
        if (mount.syncMuzzle() && muzzle != null) {
            Vec3 center = muzzle.add(offset);
            int f = IWrenchTunableMount.facing(state).getAxis().ordinal();
            for (int i=0; i<3; i++) if (i != f) {
                Vec3 arm = UNIT[i].scale(.16);
                line(center.subtract(arm), center.add(arm), .014, 0xFFFF2038);
            }
        }
    }

    private static double radius(AABB box, int i) {
        return Direction.Axis.values()[i].choose(box.getXsize(), box.getYsize(), box.getZsize()) * .5;
    }

    private void wire(AABB box, boolean dashed) {
        for (int i=0; i<3; i++) {
            int b = (i+1)%3, c = (i+2)%3;
            double length = 2 * radius(box, i);
            for (int mask=0; mask<4; mask++) {
                Vec3 start = box.getCenter().subtract(UNIT[i].scale(length*.5))
                        .add(UNIT[b].scale((mask%2 == 0 ? -1 : 1)*radius(box,b)))
                        .add(UNIT[c].scale((mask < 2 ? -1 : 1)*radius(box,c)));
                if (!dashed) line(start, start.add(UNIT[i].scale(length)), .007, 0xC334F6F5);
                else for (double k=0; k<length; k+=.13)
                    line(start.add(UNIT[i].scale(k)), start.add(UNIT[i].scale(Math.min(length,k+.078))), .007, 0xC0CDD0D7);
            }
        }
    }

    private void line(Vec3 a, Vec3 b, double width, int color) {
        Vec3 side = b.subtract(a).cross(view.camera.subtract(a)).normalize().scale(width);
        quad(a.add(side), a.subtract(side), b.subtract(side), b.add(side), color);
    }
    private void face(Vec3 c, Vec3 a, Vec3 b, int color) {
        quad(c.add(a).add(b), c.subtract(a).add(b), c.subtract(a).subtract(b), c.add(a).subtract(b), color);
    }
    private void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color) {
        vertex(a,color); vertex(b,color); vertex(c,color); vertex(d,color);
    }
    private void vertex(Vec3 p, int color) {
        buffer.vertex(view.view, (float)p.x, (float)p.y, (float)p.z)
                .color(color >> 16 & 255, color >> 8 & 255, color & 255, color >>> 24).endVertex();
    }
}
