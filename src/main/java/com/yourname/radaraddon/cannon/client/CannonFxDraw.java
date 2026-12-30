package com.yourname.radaraddon.cannon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.client.FarEffectView;
import com.yourname.radaraddon.dhground.client.FarFxDepth;
import com.yourname.radaraddon.dhground.client.DhGroundDhCoverage;
import com.yourname.radaraddon.client.ImmediateMeshGuard;
import com.yourname.radaraddon.cannon.CannonHitPacket;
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
    private final CannonPuff[] order = new CannonPuff[CannonPuffs.CAPACITY];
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

    private static final Matrix4f IDENTITY = new Matrix4f();

    static boolean stage(RenderLevelStageEvent event) {
        var stage=event.getStage();
        if (stage!=RenderLevelStageEvent.Stage.AFTER_PARTICLES && stage!=RenderLevelStageEvent.Stage.AFTER_LEVEL)
            return false;
        if (ParticleWaterDepth.skipFrame() || ShaderPipelineCompat.shadowPass()) return false;
        if (FarFxDepth.enabled()) {
            FarFxDepth.request();
            return stage==RenderLevelStageEvent.Stage.AFTER_LEVEL;
        }
        // With only external terrain active, use its current pass, never a stale texture.
        if (DhGroundDhCoverage.hasFrame()) {
            if (stage==RenderLevelStageEvent.Stage.AFTER_PARTICLES && !FarFxDepth.available())
                FarFxDepth.captureCloudFallback(event.getPartialTick());
            if (FarFxDepth.available()) return stage==RenderLevelStageEvent.Stage.AFTER_LEVEL;
        }
        return stage==RenderLevelStageEvent.Stage.AFTER_PARTICLES;
    }

    static Matrix4f pose(RenderLevelStageEvent event) {
        // FarEffectView installs the captured particle view on the model-view stack.
        return event.getStage()==RenderLevelStageEvent.Stage.AFTER_LEVEL ? IDENTITY : event.getPoseStack().last().pose();
    }

    static void draw(RenderLevelStageEvent event, ClientLevel level, CannonPuffs pool, CannonCasings cases) {
        if (ParticleWaterDepth.skipFrame() || ShaderPipelineCompat.shadowPass()) return;
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES) instanceof TextureAtlas atlas)
                || !MESH.tryEnter()) return;
        boolean late=event.getStage()==RenderLevelStageEvent.Stage.AFTER_LEVEL;
        if (late && !FarEffectView.begin(event)) { MESH.exit(); return; }
        try (WorldRenderState saved = new WorldRenderState(false)) {
            DRAW.batch(event, level, pool, atlas, cases);
        } finally {
            MESH.discardQuiet();
            MESH.exit();
            DRAW.glow = DRAW.dust = DRAW.streak = null;
            DRAW.buffer = null;
            DRAW.matrix = null;
            DRAW.p = null;
            if (late) FarEffectView.end();
        }
    }

    private void batch(RenderLevelStageEvent event, ClientLevel level, CannonPuffs pool, TextureAtlas atlas, CannonCasings cases) {
        Vec3 eye = event.getCamera().getPosition();
        float partial = event.getPartialTick();
        matrix = pose(event);
        right.set(1, 0, 0).rotate(event.getCamera().rotation());
        up.set(0, 1, 0).rotate(event.getCamera().rotation());
        glow = atlas.getSprite(GLOW);
        dust = atlas.getSprite(DUST);
        streak = atlas.getSprite(STREAK);
        flatU = (glow.getU0()+glow.getU1())*.5f;
        flatV = (glow.getV0()+glow.getV1())*.5f;
        int size = 0;
        for (int i = 0; i < pool.size(); ++i) {
            CannonPuff q = pool.get(i);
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
            if (q.distance < .0225 || q.distance > CannonHitPacket.FX_RANGE*CannonHitPacket.FX_RANGE) continue;
            int j = size++;
            while (j > 0 && order[j-1].distance < q.distance) {
                order[j] = order[j-1];
                j--;
            }
            order[j] = q;
        }
        if (size == 0 && cases.size() == 0) return;
        Minecraft.getInstance().gameRenderer.lightTexture().turnOnLightLayer();
        boolean masked = FarFxDepth.available();
        if (masked) FarFxDepth.particleShader(false);
        else RenderSystem.setShader(GameRenderer::getParticleShader);
        RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_PARTICLES);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        if (cases.size() > 0) {
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            buffer = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
            // Opaque brass needs depth, but no translucent sorting.
            for (int i = 0; i < cases.size(); ++i) {
                CannonPuff shell = cases.get(i);
                shell.rx = shell.ox+(shell.x-shell.ox)*partial-eye.x;
                shell.ry = shell.oy+(shell.y-shell.oy)*partial-eye.y;
                shell.rz = shell.oz+(shell.z-shell.oz)*partial-eye.z;
                shell.distance = shell.rx*shell.rx + shell.ry*shell.ry + shell.rz*shell.rz;
                if (shell.distance < .0225 || shell.distance > 96*96) continue;
                prepare(shell, partial);
                caseMesh();
            }
            MESH.drawIfBuilding();
        }
        if (size == 0) return;
        if (masked) FarFxDepth.particleShader(true);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        buffer = MESH.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
        for (int i = 0; i < size; ++i) {
            prepare(order[i], partial);
            switch (p.kind) {
                case FLAME -> flame();
                case SMOKE, SOOT, WISP -> cloud();
                case FLASH, CORE -> { } // Render hot cores through their own soot below.
                case SHOCK -> shock();
                case SPARK -> spark();
                case EMBER -> {
                    double r = p.size*(1-.5*t);
                    card(glow,0,0,0,r*.69,r,p.angle*.17,mix(0xffcb75,0xc0491e,t),p.alpha*(1-t*t));
                    card(streak,0,0,0,r,r*.24,p.angle,mix(0xfff9db,0xff8c30,t),p.alpha*(1-t));
                    card(glow,0,0,0,r*.54,r*.45,p.angle,0xfffbe6,p.alpha*(1-t));
                }
                case SPRAY, DUST_COLUMN -> {
                    boolean water=p.kind==SPRAY;
                    double width=p.size*(.55+.54*t);
                    double height=p.size*(water ? 2.65 : 1.7)*(.48+.52*Math.sqrt(t));
                    double a=p.alpha*(1-t*t);
                    int color=water ? 0xd3e9f3 : 0xb69978;
                    streak(dust,0,height,0,.35,.72,width,color,a);
                    card(dust,0,-.28*height,0,width*1.32,width*.76,p.angle,color,.78*a);
                }
                case PALE, SOIL -> {
                    double r = p.size*(1-.72*Math.pow(1-t,4));
                    boolean dirt = p.kind==SOIL;
                    if (p.kind==PALE && p.windX*p.windX+p.windY*p.windY+p.windZ*p.windZ>.5)
                        streak(dust,p.windX,p.windY,p.windZ,r*t,r*(1+1.5*t),r*.69,
                                0xe6e5de,p.alpha*(1-t*t));
                    else card(dust,0,0,0,r,r*(dirt ? .54 : .91),p.angle+age*p.roll,
                            dirt ? 0xb7a08a : 0xb8b9b9,p.alpha*(1-t*t));
                }
            }
        }
        // The warm centre shines through the fresh plume, with terrain depth still enabled.
        for (int i = 0; i < size; ++i) {
            if (order[i].kind == FLASH || order[i].kind == CORE) {
                prepare(order[i], partial);
                flash();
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
        double pulse = p.size*(1 - .61*t*t);
        double strength = (1-t*t)*p.alpha;
        double wobble = p.angle + p.roll*age;
        double width = pulse*(.24+.11*t);
        double dx = p.vx*pulse, dy = p.vy*pulse, dz = p.vz*pulse;
        int heat = t < .41 ? mix(0xfff3c7, 0xffb456, t/.41) : mix(0xffb456, 0x852b1a, (t-.41)/.59);
        int shell = mix(0xd97437, 0x522f27, t);
        streak(dust, dx, dy, dz, .48, .63, width*1.19, shell, strength*.85);
        streak(glow, dx, dy, dz, .42, .72, width, mix(0xffbc5e, 0x8e301c, t), strength);
        // Twisted lobes offset from the bore enclose a hotter, narrowing jet.
        basis();
        for (int i = 0; i < 4; ++i) {
            double a = wobble + 1.57*i + .23*Math.cos(i+p.angle);
            double reach = pulse*(.94+.19*Math.cos(2.3*i-wobble));
            petal(a, reach, width*(.8+.22*Math.cos(wobble+3*i)), heat, shell, strength*.88);
        }
        streak(glow, dx, dy, dz, .30, .58, width*.72, heat, strength);
        streak(glow, dx, dy, dz, .16, .32, width*.52, heat, strength*(1-t));
        int tip = mix(0xfffce0, 0xf99842, t);
        streak(glow, dx, dy, dz, .51, .20, width*.37, tip, strength*(1-t));
        streak(glow, dx, dy, dz, .77, .14, width*.24, heat, strength*(1-t)*.89);
    }

    private void petal(double angle, double length, double width, int heat, int edge, double alpha) {
        rim.set(tangent).mul((float)Math.cos(angle)).fma((float)Math.sin(angle), bitangent);
        normal.cross(rim, last);
        float left = dust.getU0(), mid = (left+dust.getU1())*.5f, right = dust.getU1();
        float low = dust.getV0(), high = dust.getV1();
        double bend = Math.sin(p.angle+angle)*width*.36;
        tongue(.02*length, .05*width, -.14*width, left, low, heat, alpha);
        tongue(.43*length, .35*width, -.79*width, mid, low, heat, alpha);
        tongue(.43*length, .35*width, .79*width, mid, high, heat, alpha);
        tongue(.02*length, .05*width, .14*width, left, high, heat, alpha);
        tongue(.43*length, .35*width, -.79*width, mid, low, heat, alpha);
        tongue(length, width, bend-.16*width, right, low, edge, alpha*.6);
        tongue(length, width, bend+.16*width, right, high, edge, alpha*.6);
        tongue(.43*length, .35*width, .79*width, mid, high, heat, alpha);
    }

    private void tongue(double axial, double radial, double lateral, float u, float v, int color, double alpha) {
        vertex(normal.x*axial + rim.x*radial + last.x*lateral,
                normal.y*axial + rim.y*radial + last.y*lateral,
                normal.z*axial + rim.z*radial + last.z*lateral, u, v, color, alpha);
    }

    // A shallow, translucent pressure front around the bore. Fade on both sides
    // of the crest, with a slight axial slope so the wave also reads edge-on.
    private static final int SECTORS = 36;
    private final Vector3f normal = new Vector3f(), tangent = new Vector3f(), bitangent = new Vector3f();
    private final Vector3f last = new Vector3f(), rim = new Vector3f();

    private void basis() {
        normal.set((float)p.vx, (float)p.vy, (float)p.vz);
        if (Math.abs(p.vy) < .92) tangent.set(0, 1, 0);
        else tangent.set(1, 0, 0);
        tangent.cross(normal).normalize();
        normal.cross(tangent, bitangent);
    }

    private void shock() {
        basis();
        double radius = p.size*(1 - .82*Math.pow(1-t, 4));
        double alpha = p.alpha*(1-t*t)*(1-t*t);
        for (int i = 0; i <= SECTORS; ++i) {
            double a = p.angle + i*(2*Math.PI/SECTORS);
            double r = radius * (.985+.009*Math.sin(5*a+p.angle)+.006*Math.cos(8*a));
            rim.set(tangent).mul((float)(r*Math.cos(a))).fma((float)(r*Math.sin(a)), bitangent);
            if (i > 0) {
                double local = alpha*(.84+.16*Math.cos(3*a+p.angle));
                waveVertex(last, .75, -.10*radius, 0);
                waveVertex(rim, .75, -.10*radius, 0);
                waveVertex(rim, .96, .065*radius, local);
                waveVertex(last, .96, .065*radius, local);
                waveVertex(last, .96, .065*radius, local);
                waveVertex(rim, .96, .065*radius, local);
                waveVertex(rim, 1, .14*radius, 0);
                waveVertex(last, 1, .14*radius, 0);
            }
            last.set(rim);
        }
    }

    private void waveVertex(Vector3f point, double radius, double axial, double alpha) {
        vertex(point.x*radius + normal.x*axial, point.y*radius + normal.y*axial,
                point.z*radius + normal.z*axial, flatU, flatV, 0xd8dbde, alpha);
    }

    private void flash() {
        double width = p.size*(p.kind==CORE ? 1-.2*Math.pow(1-t,4) : 1.03+.46*Math.sqrt(t)), a = (1-t*t)*p.alpha;
        card(dust, 0, 0, 0, width, width*.89, p.angle, mix(0xf3843b, 0x7d351e, t), a);
        card(glow, width*.19*p.vx, width*.19*p.vy, width*.19*p.vz, width*.88, width*.72,
                p.angle+.37, mix(0xffce79, 0xac4021, t), a);
        card(glow, 0, 0, 0, width*.69, width*.5, p.angle,
                mix(0xfffce6, 0xff9342, t), a*(1-t*t));
    }

    private void cloud() {
        boolean black = p.kind == SOOT;
        double f = Math.sqrt(t);
        double formation = p.kind == SMOKE ? .05 + age*.24 : .21 + age*.47;
        double alpha = p.alpha*(1-t)*(1-t*t)*Math.min(1, formation);
        if (p.kind == WISP) {
            // Trail along the blast direction, then break up as momentum decays.
            double speed = Math.max(.00001, Math.sqrt(p.vx*p.vx+p.vy*p.vy+p.vz*p.vz));
            double extent = p.size*(2.4+4*Math.sin(t*Math.PI));
            streak(dust, p.vx*extent/speed, p.vy*extent/speed, p.vz*extent/speed,
                    -.52, .78, p.size*(.43+f), 0x898582, alpha);
            return;
        }
        double radius = p.size * (black ? 1 - .58*Math.pow(1-t, 7) : .47 + 1.12*f);
        double roll = p.angle+p.roll*age;
        if (!black) {
            int gas = mix(0x1e2024, 0x3c4048, Math.min(1, t*.93+.04*p.tint));
            double wind = Math.sqrt(p.windX*p.windX + p.windY*p.windY + p.windZ*p.windZ);
            if (wind > .05) {
                double stretch = Math.min(2.4*wind, 12*p.size)*Math.min(1, age*.52)/wind;
                streak(dust, p.windX*stretch, p.windY*stretch, p.windZ*stretch,
                        .38, .72, radius*.69, gas, alpha*.81);
            }
            double thrust=Math.min(1,Math.sqrt(p.vx*p.vx+p.vy*p.vy+p.vz*p.vz)/(radius+.01));
            streak(dust,p.vx,p.vy,p.vz,0,.48,radius*(.88-.26*thrust),gas,alpha);
            card(dust, 0, 0, 0, radius, radius*.84, roll, gas, alpha*.48);
            // Curl a second edge off the dark core as the exhaust turns over.
            double curl = radius*.39;
            card(dust, curl*Math.cos(roll), radius*.26, curl*Math.sin(roll),
                    radius*.81,radius*.74,-roll*.74,mix(gas,0x3c4048,.56),alpha*.65);
            return;
        }
        int color = mix(0x211e1a, 0x585653, t);
        card(dust, 0, 0, 0, radius, radius*.83, roll, color, alpha);
        card(dust, p.vx*.25, p.vy*.25, p.vz*.25,
                radius*.79, radius*.92, -roll*.67, 0x323130, alpha*.78);
    }

    private void spark() {
        double width = Math.max(p.size*(1-.61*t), Math.sqrt(p.distance)*.00038);
        streak(streak, p.vx, p.vy, p.vz, -.27, .38, width*1.36, mix(0xfff5d1, 0xbf5723, t),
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
        if (p.bounces >= 2) spin.rotationY((float)(motion*.32+p.angle)).rotateZ((float)p.angle);
        else spin.rotationXYZ((float)(p.angle+motion*p.roll*3.7), (float)(motion*.32+p.angle),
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
        // Normalise against the mesh's rim diameter and end-to-end length.
        double r = radius * p.diameter / .386;
        corner.set((float)(COS[i]*r), (float)(SIN[i]*r), (float)(z*p.size/1.01)).rotate(spin);
        vertex(corner.x, corner.y, corner.z, flatU, flatV, rgb, 1);
    }
}
