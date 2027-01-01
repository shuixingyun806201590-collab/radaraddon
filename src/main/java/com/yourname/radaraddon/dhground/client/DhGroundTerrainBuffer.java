package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexBuffer;
import java.nio.ByteBuffer;
import static org.lwjgl.opengl.GL33C.*;

/** One VAO for a retired/reused part. Index and vertex ranges share the same fenced allocation. */
final class DhGroundTerrainBuffer implements AutoCloseable {
    private int vao, vbo;
    private DhGroundIndexed mesh;
    private VertexBuffer ordinary;

    void upload(BufferBuilder.RenderedBuffer done, DhGroundIndexed packed) {
        if (packed==null) {
            if (ordinary==null) ordinary=new VertexBuffer(VertexBuffer.Usage.STATIC);
            ordinary.bind();
            ordinary.upload(done);
            mesh=null;
            return;
        }
        ByteBuffer bytes=done.vertexBuffer();
        bytes.limit(bytes.position()+packed.bytes());
        uploadIndexed(bytes,packed);
        done.release();
    }

    void uploadIndexed(ByteBuffer bytes, DhGroundIndexed packed) {
        if (vao==0) {
            vao=glGenVertexArrays();
            vbo=glGenBuffers();
            if (vao==0 || vbo==0) throw new IllegalStateException("FarMesh GL allocation");
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER,vbo);
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,vbo);
            // Match the regular path exactly, including the padding slot before UV2.
            DhGroundMeshShader.FORMAT.setupBufferState();
        } else {
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER,vbo);
        }
        glBufferData(GL_ARRAY_BUFFER,bytes,GL_STATIC_DRAW);
        mesh=packed;
    }

    void bind() {
        if (mesh==null) ordinary.bind();
        else glBindVertexArray(vao);
    }

    void draw() {
        if (mesh==null) ordinary.draw();
        else glDrawElements(GL_TRIANGLES,mesh.indices(),GL_UNSIGNED_SHORT,(long)mesh.offset());
    }

    @Override public void close() {
        if (ordinary!=null) ordinary.close();
        if (vbo!=0) glDeleteBuffers(vbo);
        if (vao!=0) glDeleteVertexArrays(vao);
        vao=vbo=0;
    }
}
