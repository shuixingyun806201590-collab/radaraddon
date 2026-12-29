package com.yourname.radaraddon.cannon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.client.ImmediateMeshGuard;
import com.yourname.radaraddon.client.ParticleWaterDepth;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.client.WorldRenderState;
import com.yourname.radaraddon.vs2.ShipAnchor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

import static com.yourname.radaraddon.cannon.client.CannonEffects.*;

/** Reuses the native particle shader, light map and fog. Never borrows the engine's active batch. */
final class CannonFxDraw {
    private static final ImmediateMeshGuard MESH = new ImmediateMeshGuard("cannon-effects", 196608);
    private static final ResourceLocation GLOW = new ResourceLocation("radaraddon", "hit_glow");
    private static final ResourceLocation DUST = new ResourceLocation("radaraddon", "hit_dust");
    private static final ResourceLocation STREAK = new ResourceLocation("radaraddon", "hit_spark");
    private static final CannonFxDraw DRAW = new CannonFxDraw();
    private final CannonPuff[] order = new CannonPuff[CAPACITY];
    private final Vector3f right = new Vector3f(), up = new Vector3f();
    private final Quaternionf spin = new Quaternionf();
    private final Vector3f corner = new Vector3f();
    private Matrix4f matrix;
    private TextureAtlasSprite glow, dust, streak;
    private BufferBuilder buffer;
    private CannonPuff p;
    private float flatU, flatV;
    private double age, t;
    private int light;

    static void draw(RenderLevelStageEvent event, ClientLevel level, CannonPuff[] pool, int count) {
        if (ParticleWaterDepth.skipFrame() || ShaderPipelineCompat.shadowPass()) return;
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES) instanceof TextureAtlas atlas)
                || !MESH.tryEnter()) return;
        try (WorldRenderState saved = new WorldRenderState(false)) {
            DRAW.batch(event, level, pool, count, atlas);
        } finally {
            MESH.discardQuiet();
            MESH.exit();
            DRAW.glow = DRAW.dust = DRAW.streak = null;
            DRAW.buffer = null;
            DRAW.matrix = null;
            DRAW.p = null;
        }
    }

    private void batch(RenderLevelStageEvent event, ClientLevel level, CannonPuff[] pool, int count, TextureAtlas atlas) {
        Vec3 eye = event.getCamera().getPosition();
        float partial = event.getPartialTick();
        matrix = event.getPoseStack().last().pose();
        right.set(1, 0, 0).rotate(event.getCamera().rotation());
        up.set(0, 1, 0).rotate(event.getCamera().rotation());
        glow = atlas.getSprite(GLOW);
        dust = atlas.getSprite(DUST);
        streak = atlas.getSprite(STREAK);
        flatU = (glow.getU0()+glow.getU1())*.5f;
        flatV = (glow.getV0()+glow.getV1())*.5f;
        int size = 0;
        boolean brass = false;
        for (int i = 0; i < count; ++i) {
            CannonPuff q = pool[i];
            if (q.age-1+partial >= q.life) continue;
            if (q.anchor != null) {
                Vec3 anchor = ShipAnchor.resolve(level, q.anchor);
                q.rx = anchor.x+q.x-eye.x;
                q.ry = anchor.y+q.y-eye.y;
                q.rz = anchor.z+q.z-eye.z;
            } else {
                q.rx = q.ox+(q.x-q.ox)*partial-eye.x;
                q.ry = q.oy+(q.y-q.oy)*partial-eye.y;
                q.rz = q.oz+(q.z-q.oz)*partial-eye.z;
            }
            q.distance = q.rx*q.rx+q.ry*q.ry+q.rz*q.rz;
            if (q.distance < .0225 || q.distance > 405*405) continue;
            brass |= q.kind == CASE;
            int j = size++;
            while (j > 0 && order[j-1].distance < q.distance) {
                order[j] = order[j-1];
                j--;
            }
            order[j] = q;
        }
        if (size == 0) return;
        Minecraft.getInstance().gameRenderer.lightTexture().turnOnLightLayer();
        RenderSystem.setShader(GameRenderer::getParticleShader);
        RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_PARTICLES);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        if (brass) {
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            buffer = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
            for (int i = 0; i < size; ++i) if (order[i].kind == CASE) {
                prepare(order[i], partial);
                caseMesh();
            }
            MESH.drawIfBuilding();
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        buffer = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
        for (int i = 0; i < size; ++i) {
            prepare(order[i], partial);
            switch (p.kind) {
                case FLAME -> flame();
                case SMOKE, SOOT, WISP -> cloud();
                case FLASH -> flash();
                case SPARK -> spark();
            }
        }
        MESH.drawIfBuilding();
    }

    private void prepare(CannonPuff puff, float partial) {
        p = puff;
        age = p.age == 0 ? 0 : p.age-1+partial;
        t = age/p.life;
        light = p.light;
    }

    private void flame() {
        // Layered off-axis exhaust. Travel is in world space so the length foreshortens down the bore.
        double pulse = p.size*(.81 + .36*Math.sin(t*Math.PI) - .43*t*t);
        double strength = (1-t*t)*p.alpha;
        double wobble = p.angle + p.roll*age;
        double width = pulse*(.23+.055*t);
        double dx = p.vx*pulse, dy = p.vy*pulse, dz = p.vz*pulse;
        streak(dust, dx, dy, dz, .48, .63, width*1.13, 0x8d4024, strength*.70);
        streak(glow, dx, dy, dz, .40, .59, width, mix(0xffbf58, 0xae4925, t), strength);
        double u = .095*pulse*Math.cos(wobble), v = .095*pulse*Math.sin(wobble);
        streak(dust, dx+u*right.x+v*up.x, dy+u*right.y+v*up.y, dz+u*right.z+v*up.z,
                .78, .38, width*.46, 0xf1a149, strength*.76);
        double core = Math.max(0, 1-Math.pow(t*1.17, 4));
        if (core > 0) {
            streak(glow, dx, dy, dz, .255, .415, width*.65, 0xfff3c6, core);
            streak(glow, dx, dy, dz, .155, .24, width*.45, 0xfff6d9, core*.93);
        }
    }

    private void flash() {
        double width = p.size*(.56+.39*t), a = (1-t*t)*p.alpha;
        card(dust, 0, 0, 0, width, width*.8, p.angle, 0xad532e, a*.87);
        card(glow, .11*p.vx, .11*p.vy, .11*p.vz, width*.78, width*.49,
                p.angle+.37, 0xffc66e, a);
        card(glow, 0, 0, 0, width*.52, width*.37, p.angle, 0xfff5cc, a);
    }

    private void cloud() {
        boolean black = p.kind == SOOT;
        double f = Math.sqrt(t);
        double alpha = p.alpha*(1-t)*(1-t*t)*Math.min(1, .21 + age*.47);
        if (p.kind == WISP) {
            // Trail along the blast direction, then break up as momentum decays.
            double speed = Math.max(.00001, Math.sqrt(p.vx*p.vx+p.vy*p.vy+p.vz*p.vz));
            double extent = p.size*(2.4+4*Math.sin(t*Math.PI));
            streak(dust, p.vx*extent/speed, p.vy*extent/speed, p.vz*extent/speed,
                    -.52, .78, p.size*(.43+f), 0x898582, alpha);
            return;
        }
        double radius = p.size*((black ? .55 : .30) + 1.08*f);
        double roll = p.angle+p.roll*age;
        int cool = p.tint == 0 ? 0x82796e : p.tint == 1 ? 0x9a9b99 : 0x7a8086;
        int color = black ? mix(0x211e1a, 0x585653, t) : mix(0x514a46, cool, Math.min(1, t*2));
        card(dust, 0, 0, 0, radius, radius*.83, roll, color, alpha);
        if (black) card(dust, p.vx*.25, p.vy*.25, p.vz*.25,
                radius*.79, radius*.92, -roll*.67, 0x323130, alpha*.78);
    }

    private void spark() {
        double width = Math.max(p.size*(1-.61*t), Math.sqrt(p.distance)*.00038);
        streak(streak, p.vx, p.vy, p.vz, -.23, .27, width, mix(0xffedb8, 0x9d4423, t),
                p.alpha*(1-t*t));
    }

    private static int mix(int a, int b, double t) {
        int r = (int)((a >> 16)*(1-t) + (b >> 16)*t);
        int g = (int)((a >> 8 & 255)*(1-t) + (b >> 8 & 255)*t);
        int blue = (int)((a & 255)*(1-t) + (b & 255)*t);
        return r << 16 | g << 8 | blue;
    }

    private void streak(TextureAtlasSprite sprite, double x, double y, double z, double center,
                        double span, double width, int color, double alpha) {
        double u = x*right.x+y*right.y+z*right.z;
        double v = x*up.x+y*up.y+z*up.z;
        double half = Math.max(width, span*Math.sqrt(u*u+v*v));
        card(sprite, x*center, y*center, z*center, half, width, Math.atan2(v, u), color, alpha);
    }

    private void card(TextureAtlasSprite sprite, double dx, double dy, double dz, double w, double h,
                      double rotation, int color, double alpha) {
        if (alpha <= .018) return;
        double cos = Math.cos(rotation), sin = Math.sin(rotation);
        for (int i = 0; i < 4; i++) {
            int a = i == 0 || i == 3 ? -1 : 1, b = i < 2 ? -1 : 1;
            double u = a*w*cos-b*h*sin, v = a*w*sin+b*h*cos;
            vertex(dx + u*right.x + v*up.x, dy + u*right.y + v*up.y, dz + u*right.z + v*up.z,
                    (a < 0) != (sprite == streak) ? sprite.getU0() : sprite.getU1(), b < 0 ? sprite.getV1() : sprite.getV0(),
                    color, alpha);
        }
    }

    private void vertex(double x, double y, double z, float u, float v, int color, double alpha) {
        buffer.vertex(matrix, (float)(p.rx+x), (float)(p.ry+y), (float)(p.rz+z)).uv(u, v)
                .color(color >> 16, color >> 8 & 255, color & 255, (int)(alpha*255)).uv2(light).endVertex();
    }

    // Hexagonal, tapered spent casing. Rim, hollow mouth and base share the same light as the ground.
    private static final double[] COS = {1,.5,-.5,-1,-.5,.5,1};
    private static final double[] SIN = {0,.866,.866,0,-.866,-.866,0};
    private static final int[] BRASS = {0xc89b52, 0xf0c87d, 0xac7841, 0x75532d, 0x99703f, 0xd6ac69};

    private void caseMesh() {
        double motion = p.bounces < 2 ? age : Math.min(age, p.rest);
        spin.rotationXYZ((float)(p.angle+motion*p.roll*3.7), (float)(motion*.32+p.angle),
                (float)(motion*p.roll*5.17));
        for (int i = 0; i < 6; ++i) {
            band(i, -.41, .17, .50, .14, BRASS[i]);
            band(i, -.51, .193, -.41, .193, 0xe0b769);
            band(i, .50, .14, .50, .108, 0xe8bf76);
            band(i, .50, .108, .32, .100, 0x61452c);
        }
        cap(-.51, .193, 0xb98848);
        cap(.32, .100, 0x342619);
    }

    private void cap(double z, double radius, int rgb) {
        for (int start = 0; start <= 3; start += 3)
            for (int i = 0; i < 4; ++i) brass(start+i, z, radius, rgb);
    }

    private void band(int i, double z1, double r1, double z2, double r2, int rgb) {
        brass(i, z1, r1, rgb);
        brass(i+1, z1, r1, rgb);
        brass(i+1, z2, r2, rgb);
        brass(i, z2, r2, rgb);
    }

    private void brass(int i, double z, double radius, int rgb) {
        corner.set((float)(COS[i]*radius), (float)(SIN[i]*radius), (float)z).rotate(spin).mul((float)p.size);
        vertex(corner.x, corner.y, corner.z, flatU, flatV, rgb, 1);
    }
}
