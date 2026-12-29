package com.yourname.radaraddon.campaign.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.farshell.GroundImage;
import com.yourname.radaraddon.fleet.client.SamModels;
import java.io.IOException;
import java.io.UncheckedIOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;

/** Cache by model (including wrecks), four paint schemes and four detail levels. No per-contact GL
 * objects. Releasing on resource reload also drops the baked palette. */
final class GroundGeometry {
    private static final String[] IDS = {"patriot_launcher_pac2", "patriot_launcher_pac3_mse",
            "tor", "gepard", "smerch", "t72", "tor_wreck", "gepard_wreck", "smerch_wreck", "t72_wreck"};
    private static final String[] SUFFIX = {"", "_lod1", "_lod2"};
    static final int[] PAINT = {0x707948, 0xc29d61, 0x657f84, 0x936b51};
    static final int[] BAND = {0xcd6035, 0x4aa4db, 0xe5c357, 0xc9cbc5};
    private static final GroundGeometry[] cache = new GroundGeometry[IDS.length * 4 * 4];
    private static final BufferBuilder body = new BufferBuilder(65536), antenna = new BufferBuilder(4096);
    private static int budget;
    private final VertexBuffer hull, radar;
    private final float pivotX, pivotZ;

    static void frame() { budget = 1; }
    static void clear() {
        for (int i = 0; i < cache.length; ++i) {
            GroundGeometry item = cache[i];
            if (item == null) continue;
            item.hull.close();
            if (item.radar != null) item.radar.close();
            cache[i] = null;
        }
    }

    private static VertexBuffer upload(BufferBuilder data) {
        if (data.isCurrentBatchEmpty()) { data.endOrDiscardIfEmpty(); return null; }
        VertexBuffer vbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
        vbo.bind();
        vbo.upload(data.end());
        return vbo;
    }

    static int model(int skin) {
        return (skin & 7) + ((skin & 128) == 0 ? 0 : 4);
    }

    static String vehicleModel(int type, int lod) {
        return IDS[type] + SUFFIX[lod];
    }

    private GroundGeometry(int type, int faction, int lod) {
        body.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        antenna.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        GroundPaint paint = new GroundPaint(body, antenna, PAINT[faction], BAND[faction]);
        if (lod == 3 || (type <= GroundImage.PAC3 && lod == 2)) {
            GroundSilhouette.build(paint, type, lod == 2);
        } else {
            String name = IDS[type];
            boolean pac = type <= GroundImage.PAC3;
            var texture = pac ? SamModels.texture(name) : VehicleModels.texture(name);
            try (var in = Minecraft.getInstance().getResourceManager().open(texture);
                 var skin = NativeImage.read(in)) {
                paint.skin = skin;
                if (pac) SamModels.patriotView(name, paint, lod != 0);
                else VehicleModels.draw(vehicleModel(type, lod), VehiclePose.REST, new PoseStack(), ignored -> paint, 0, 0);
            } catch (IOException ex) {
                body.endOrDiscardIfEmpty(); antenna.endOrDiscardIfEmpty();
                throw new UncheckedIOException("Ground proxy palette " + texture, ex);
            }
        }
        hull = upload(body);
        radar = upload(antenna);
        pivotX = paint.pivotX;
        pivotZ = paint.pivotZ;
    }

    static void draw(int type, int faction, int lod, Matrix4f model, Matrix4f projection,
                     ShaderInstance shader, double time) {
        int key = (type * 4 + faction) * 4 + lod;
        if (cache[key] == null && lod < 3) {
            if (budget < 1 && type > GroundImage.T72) return; // never substitute a living hull for a wreck
            if (budget < 1 || type <= GroundImage.PAC3 && lod < 2 && !SamModels.ready(IDS[type]))
                key = key - lod + 3;
            else --budget;
        }
        GroundGeometry mesh = cache[key];
        if (mesh == null) mesh = cache[key] = new GroundGeometry(type, faction, key & 3);
        RenderSystem.disableCull(); // the authored meshes use entityCutoutNoCull
        if (mesh.hull != null) {
            mesh.hull.bind();
            mesh.hull.drawWithShader(model, projection, shader);
        }
        if (mesh.radar != null && type <= GroundImage.T72) {
            model.translate(mesh.pivotX, 0, mesh.pivotZ)
                    .rotateY((float)((time % 40) * Math.PI / 20)).translate(-mesh.pivotX, 0, -mesh.pivotZ);
            mesh.radar.bind();
            mesh.radar.drawWithShader(model, projection, shader);
        }
        RenderSystem.enableCull();
    }
}
