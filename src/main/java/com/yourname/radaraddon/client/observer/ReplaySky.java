package com.yourname.radaraddon.client.observer;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.client.observer.replay.ReplaySkyMesh;
import com.yourname.radaraddon.client.observer.replay.ReplaySkyStyle;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;

/** Private replay backdrop. Called inside ReplayMeshesState, before terrain and hulls. */
final class ReplaySky implements AutoCloseable {
    // BufferBuilder's native allocation cannot be closed in 1.20.1; reuse across Screens.
    private static final BufferBuilder BUILDER=new BufferBuilder(65536);
    private VertexBuffer mesh;
    private ReplaySkyStyle baked;

    void draw(ReplaySkyStyle style,Matrix4f view,double fov,float aspect) {
        if(style==ReplaySkyStyle.OFF){close();return;}
        if(mesh==null||style!=baked)bake(style);
        // Keep yaw, pitch and roll; discard translation. Independent clipping also works
        // when a zoomed-out tactical view has a near plane beyond this unit sphere.
        Matrix4f rotation=new Matrix4f(view).setTranslation(0,0,0);
        Matrix4f projection=new Matrix4f().perspective((float)Math.toRadians(fov),aspect,.01f,4);
        RenderSystem.disableDepthTest();RenderSystem.depthMask(false);
        RenderSystem.disableCull();RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
        try {mesh.bind();mesh.drawWithShader(rotation,projection,GameRenderer.getPositionColorShader());}
        finally {VertexBuffer.unbind();RenderSystem.depthMask(true);RenderSystem.enableDepthTest();}
        // drawWithShader uses explicit matrices; RenderSystem's scene projection is untouched.
    }
    private void bake(ReplaySkyStyle style) {
        float[] vertices=ReplaySkyMesh.build(style);
        VertexBuffer replacement=null;
        BufferBuilder.RenderedBuffer data=null;
        try {
            BUILDER.begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_COLOR);
            for(int i=0;i<vertices.length;i+=ReplaySkyMesh.STRIDE)
                BUILDER.vertex(vertices[i],vertices[i+1],vertices[i+2])
                        .color(vertices[i+3],vertices[i+4],vertices[i+5],vertices[i+6]).endVertex();
            data=BUILDER.end();replacement=new VertexBuffer(VertexBuffer.Usage.STATIC);replacement.bind();
            BufferBuilder.RenderedBuffer submitted=data;data=null;replacement.upload(submitted);
            close();mesh=replacement;replacement=null;baked=style;
        } finally {
            if(BUILDER.building())BUILDER.end().release();
            if(data!=null)data.release();if(replacement!=null)replacement.close();VertexBuffer.unbind();
        }
    }
    @Override public void close() {if(mesh!=null){mesh.close();mesh=null;}baked=null;}
}
