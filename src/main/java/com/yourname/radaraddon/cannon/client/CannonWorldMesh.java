package com.yourname.radaraddon.cannon.client;

import com.google.gson.Gson;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.cannon.AircraftCannonProfile;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.EnumMap;

/** Local coordinates of each rigid part are baked once. Only its transform changes per frame. */
final class CannonWorldMesh extends SimplePreparableReloadListener<EnumMap<AircraftCannonProfile,float[][]>> {
    private static final String ROOT = "textures/cannon_world/";
    private static final EnumMap<AircraftCannonProfile,CannonWorldMesh> CACHE = new EnumMap<>(AircraftCannonProfile.class);
    private final Matrix4f transform = new Matrix4f();
    private final VertexBuffer[][] buffers = new VertexBuffer[4][25];
    private RenderType layer;
    private float[][] parts;

    @Override protected EnumMap<AircraftCannonProfile,float[][]> prepare(ResourceManager resources, ProfilerFiller profiler) {
        var data = new EnumMap<AircraftCannonProfile,float[][]>(AircraftCannonProfile.class);
        Gson gson = new Gson();
        for (var gun : AircraftCannonProfile.values()) {
            var file = new ResourceLocation("radaraddon",ROOT+gun.id+".json");
            try (var input = resources.openAsReader(file)) {
                float[][] parts = gson.fromJson(input,float[][].class);
                int count = 4*(BeltPath.of(gun).open+1);
                if (parts.length!=4) throw new IOException(file.toString());
                for (float[] part : parts) {
                    if (part.length%20!=0) throw new IOException(file.toString());
                    count += part.length/20;
                }
                if (count>400) throw new IOException("Over budget: "+file);
                data.put(gun,parts);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return data;
    }

    @Override protected void apply(EnumMap<AircraftCannonProfile,float[][]> data, ResourceManager resources, ProfilerFiller profiler) {
        for (var model : CACHE.values())
            for (var group : model.buffers)
                for (var vbo : group) if (vbo!=null) vbo.close();
        CACHE.clear();
        data.forEach((gun,sections) -> {
            var model = new CannonWorldMesh();
            model.parts = sections;
            model.layer = RenderType.entityCutoutNoCull(new ResourceLocation("radaraddon",ROOT+gun.id+".png"));
            CACHE.put(gun,model);
        });
    }

    static CannonWorldMesh get(AircraftCannonProfile gun) { return CACHE.get(gun); }

    // Five independent levels of block and sky light. No per-block or per-frame buffer ownership.
    private static final int[] LEVEL = {0,4,8,12,15};
    private static final BufferBuilder STAGING = new BufferBuilder(65536);

    private static VertexBuffer upload(float[] part,int light) {
        var a=new Vector3f();
        var b=new Vector3f();
        STAGING.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);
        for (int i=0;i<part.length;i+=20) {
            a.set(part[i+5]-part[i],part[i+6]-part[i+1],part[i+7]-part[i+2]);
            b.set(part[i+10]-part[i],part[i+11]-part[i+1],part[i+12]-part[i+2]);
            a.cross(b);
            if (a.lengthSquared()<1e-12f) a.set(0,1,0); else a.normalize();
            for (int v=i;v<i+20;v+=5) {
                STAGING.vertex(part[v]/16,part[v+1]/16,part[v+2]/16).color(255,255,255,255)
                        .uv(part[v+3],part[v+4]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                        .normal(a.x,a.y,a.z).endVertex();
            }
        }
        VertexBuffer buffer=new VertexBuffer(VertexBuffer.Usage.STATIC);
        buffer.bind();
        buffer.upload(STAGING.end());
        return buffer;
    }

    void begin() { layer.setupRenderState(); }

    void draw(int index,PoseStack pose,int light) {
        if (parts[index].length==0) return;
        int block=(((light>>>4)&15)+2)/4, sky=(((light>>>20)&15)+2)/4;
        int key=sky*5+block;
        VertexBuffer buffer=buffers[index][key];
        if (buffer==null) buffers[index][key]=buffer=upload(parts[index],LEVEL[block]<<4 | LEVEL[sky]<<20);
        transform.set(RenderSystem.getModelViewMatrix()).mul(pose.last().pose());
        buffer.bind();
        buffer.drawWithShader(transform,RenderSystem.getProjectionMatrix(),RenderSystem.getShader());
    }

    void end() {
        VertexBuffer.unbind();
        layer.clearRenderState();
    }
}
