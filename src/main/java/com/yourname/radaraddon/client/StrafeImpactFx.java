package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import rbasamoyai.createbigcannons.block_hit_effects.BlockHitEffect;
import rbasamoyai.createbigcannons.block_hit_effects.ProjectileHitEffect;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/** CBC机炮：按命中材质画短促扬尘/碎屑/金属火星。仅客户端；不生成MC粒子，不改炮弹。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class StrafeImpactFx {
    private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldColor("strafe_impact", 262144);
    private static final List<StrafeFxBurst> BURSTS = new ArrayList<>();
    private static final StrafeFxBudget BUDGET = new StrafeFxBudget();
    private static final TagKey<Block> METAL = TagKey.create(Registries.BLOCK,
            new ResourceLocation("createbigcannons", "spark_effect_on_impact"));
    private static ClientLevel world;
    private static long serial;
    private static final double[] CIRCLE_X = {1, .707106781, 0, -.707106781, -1, -.707106781, 0, .707106781, 1};
    private static final double[] CIRCLE_Y = {0, .707106781, 1, .707106781, 0, -.707106781, -1, -.707106781, 0};

    private StrafeImpactFx() {}

    /** Called reflectively from a foreign mixin; sound is kept exactly once. */
    public static boolean block(Object effect, Level level, boolean deflect, double x, double y, double z,
                                double dx, double dy, double dz, EntityType<?> type, BlockState state, Object properties) {
        ResourceLocation id = type == null ? null : ForgeRegistries.ENTITY_TYPES.getKey(type);
        if (id == null || !id.getNamespace().equals("createbigcannons")
                || !(id.getPath().equals("ap_autocannon") || id.getPath().equals("flak_autocannon"))) return false;
        if (!(level instanceof ClientLevel client) || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return false;
        if (!(effect instanceof BlockHitEffect hit) || !(properties instanceof ProjectileHitEffect projectile) || state == null) return false;
        Vec3 at = new Vec3(x, y, z), direction = new Vec3(dx, dy, dz);
        if (!finite(at) || !finite(direction)) return true;
        int color = state.getMapColor(client, BlockPos.containing(at)).col;
        if (color == 0) color = 0x827865;
        add(client, at, direction.scale(-1).normalize(), color, state.is(METAL), false);
        // SFX-HIT-1 M1: this replays CBC's own hit sound after cancelling playEffect, so it asks the same mute as the CBC mixins
        if (!HitSfxClient.muteFor(id.getNamespace())) (deflect ? hit.deflectSound() : hit.impactSound()).playSound(level, x, y, z, dx, dy, dz, projectile);
        return true;
    }

    /** CBC flak explosion rendering only; its server detonation and sound continue untouched. */
    public static boolean flak(Level source, Object value) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || level != source || !VS2ReflectionHelper.isLiveMinecraftLevel(level) || !(value instanceof Explosion explosion)) return false;
        Vec3 at = explosion.getPosition();
        if (!finite(at)) return true;
        add(level, at, new Vec3(0, 1, 0), 0x57524B, false, true);
        return true;
    }

    private static boolean finite(Vec3 v) {
        return Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }

    private static void add(ClientLevel level, Vec3 at, Vec3 back, int color, boolean metal, boolean air) {
        reset(level);
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        if (at.distanceToSqr(camera) > 256 * 256) return;
        long now = level.getGameTime();
        // 同一拍同一弹坑合并显示；只减少重叠画面，不减少实际命中。
        for (StrafeFxBurst b : BURSTS)
            if (b.born() == now && b.air() == air && b.at().distanceToSqr(at) < 0.64) return;
        if (BUDGET.admit(now, BURSTS.size()))
            BURSTS.add(new StrafeFxBurst(at, back, now, color, metal, air, ++serial));
    }

    private static void reset(ClientLevel level) {
        if (world != level) { BURSTS.clear(); BUDGET.clear(); world = level; }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        reset(Minecraft.getInstance().level);
        if (world == null) return;
        long now = world.getGameTime();
        BURSTS.removeIf(b -> now < b.born() || now - b.born() >= StrafeFxBudget.LIFE);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || BURSTS.isEmpty()) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || world != level || !MESH.tryEnter()) return;
        Vec3 camera = event.getCamera().getPosition();
        Vector3f right = new Vector3f(1, 0, 0).rotate(event.getCamera().rotation());
        Vector3f up = new Vector3f(0, 1, 0).rotate(event.getCamera().rotation());
        Vec3 r = new Vec3(right.x, right.y, right.z), u = new Vec3(up.x, up.y, up.z);
        Matrix4f mat = event.getPoseStack().last().pose();
        BURSTS.sort(Comparator.comparingDouble((StrafeFxBurst b) -> b.at().distanceToSqr(camera)).reversed());
        try {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            BufferBuilder buf = MESH.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
            for (StrafeFxBurst b : BURSTS) {
                double age = level.getGameTime() - b.born() + event.getPartialTick();
                float fade = StrafeFxBudget.fade(age, b.at().distanceTo(camera));
                if (fade <= 0) continue;
                double t = age / 20;
                Random random = new Random(b.seed());
                Vec3 origin = b.at().subtract(camera);
                int count = b.air() ? 3 : b.metal() ? 2 : 4;
                for (int i = 0; i < count; i++) {
                    Vec3 drift = new Vec3(random.nextDouble() - .5, .3 + random.nextDouble(), random.nextDouble() - .5);
                    Vec3 p = origin.add(drift.scale(t * 1.4)).add(b.back().scale(t * .4));
                    double radius = (b.air() ? .22 : .10) + t * (b.air() ? .7 : .45);
                    disc(buf, mat, p, r, u, radius, b.color(), fade * (b.air() ? .18f : .24f));
                }
                if (b.air()) continue;
                for (int i = 0; i < 5; i++) {
                    Vec3 velocity = b.back().scale(.5).add(random.nextDouble() * 2 - 1, 1.5 + random.nextDouble(), random.nextDouble() * 2 - 1);
                    Vec3 p = origin.add(velocity.scale(t)).add(0, -3 * t * t, 0);
                    boolean spark = b.metal() && i < 3 && age < 7;
                    double size = spark ? .012 : .025;
                    if (spark) {
                        Vec3 tail = p.subtract(velocity.normalize().scale(.12));
                        vertex(buf, mat, p.add(r.scale(size)), 0xFFBE68, fade);
                        vertex(buf, mat, p.subtract(r.scale(size)), 0xFFBE68, fade);
                        vertex(buf, mat, tail, 0xCE6D21, 0);
                    } else {
                        vertex(buf, mat, p.add(r.scale(size)), b.color(), fade * .6f);
                        vertex(buf, mat, p.subtract(r.scale(size)), b.color(), fade * .6f);
                        vertex(buf, mat, p.add(u.scale(size * 1.7)), b.color(), fade * .6f);
                    }
                }
            }
            MESH.drawIfBuilding();
        } finally {
            MESH.discardQuiet();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            MESH.exit();
        }
    }

    private static void disc(BufferBuilder buf, Matrix4f mat, Vec3 p, Vec3 r, Vec3 u, double radius, int color, float alpha) {
        for (int i = 0; i < 8; i++) {
            vertex(buf, mat, p, color, alpha);
            for (int k = i; k <= i + 1; k++) {
                double a = CIRCLE_X[k] * radius, b = CIRCLE_Y[k] * radius;
                vertex(buf, mat, p.x + r.x * a + u.x * b, p.y + r.y * a + u.y * b, p.z + r.z * a + u.z * b, color, 0);
            }
        }
    }

    private static void vertex(BufferBuilder buf, Matrix4f mat, Vec3 v, int color, float alpha) {
        vertex(buf, mat, v.x, v.y, v.z, color, alpha);
    }

    private static void vertex(BufferBuilder buf, Matrix4f mat, double x, double y, double z, int color, float alpha) {
        buf.vertex(mat, (float) x, (float) y, (float) z)
                .color((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, alpha).endVertex();
    }
}
