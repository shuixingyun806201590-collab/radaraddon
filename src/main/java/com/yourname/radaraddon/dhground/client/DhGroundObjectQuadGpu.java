package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL;
import static org.lwjgl.opengl.GL33C.*;

/** One VAO per page. Uses the existing shader's integer light attribute and no extra texture units. */
final class DhGroundObjectQuadGpu implements AutoCloseable {
    private static int slot = -1;
    private static ShaderInstance checked;
    private static boolean disabled;
    private final int vao, vbo, count;
    private final boolean expanded;
    final boolean water, solid;

    static boolean available() {
        if (disabled || Boolean.getBoolean("radar.farmesh.noPacked") || !RenderSystem.isOnRenderThread()) return false;
        var shader = DhGroundMeshShader.get();
        if (shader == null) return false;
        if (checked != shader) {
            checked = shader;
            slot = findSlot(shader);
        }
        return slot >= 0;
    }

    private static int findSlot(ShaderInstance shader) {
        if (!GL.getCapabilities().OpenGL33 || shader.getUniform("FarPreviewMask") == null) return -1;
        int program = shader.getId();
        var type = org.lwjgl.BufferUtils.createIntBuffer(1);
        var size = org.lwjgl.BufferUtils.createIntBuffer(1);
        for (int i = 0, n = glGetProgrami(program, GL_ACTIVE_ATTRIBUTES); i < n; i++)
            if ("UV2".equals(glGetActiveAttrib(program, i, 64, size, type)) && type.get(0) == GL_INT_VEC4)
                return glGetAttribLocation(program, "UV2");
        return -1;
    }

    static void disable(RuntimeException ex) {
        if (!disabled) RadarAddonMod.LOGGER.warn("[DhGround] Packed upload failed, rebuilding through standard VBO path", ex);
        disabled = true;
    }

    static void reset() { checked = null; disabled = false; slot = -1; }

    static DhGroundObjectQuadGpu upload(DhGroundObjectQuads.Data data) {
        if (!available()) throw new IllegalStateException("Packed vertex format unavailable");
        return new DhGroundObjectQuadGpu(data, slot);
    }

    DhGroundObjectQuadGpu(DhGroundObjectQuads.Data data, int index) {
        this(data,index,false);
    }

    DhGroundObjectQuadGpu(DhGroundObjectQuads.Data data, int index, boolean flatStays) {
        int previous = glGetInteger(GL_VERTEX_ARRAY_BINDING), array = glGetInteger(GL_ARRAY_BUFFER_BINDING);
        expanded = flatStays;
        vao = glGenVertexArrays();
        vbo = glGenBuffers();
        count = data.words().length / 4;
        water = data.water();
        solid = data.solid();
        try {
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER, vbo);
            glBufferData(GL_ARRAY_BUFFER, expanded ? DhGroundStayBatch.triangles(data.words()) : data.words(), GL_STATIC_DRAW);
            glEnableVertexAttribArray(index);
            glVertexAttribIPointer(index, 4, GL_INT, 16, 0L);
            if (!expanded) glVertexAttribDivisor(index, 1);
            int error = glGetError();
            if (vao == 0 || vbo == 0 || error != GL_NO_ERROR) throw new IllegalStateException("quad upload GL " + error);
        } catch (RuntimeException failure) {
            close();
            throw failure;
        } finally {
            glBindVertexArray(previous);
            glBindBuffer(GL_ARRAY_BUFFER, array);
        }
    }

    void draw() {
        strip(4);
    }

    private void strip(int vertices) {
        glBindVertexArray(vao);
        if (expanded) glDrawArrays(GL_TRIANGLES, 0, count * 6);
        else glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, vertices, count);
    }

    private static final String[] SAMPLERS = {"Sampler0", "Sampler1", "Sampler2"};
    private static final Integer[] TEXTURES = new Integer[SAMPLERS.length];

    // Hundreds of pages can share one binding. Still read every live texture
    // and update the shader's own sampler map even across reloads and passes.
    static void samplers(ShaderInstance shader) {
        for (int i = 0; i < SAMPLERS.length; i++) {
            int current = RenderSystem.getShaderTexture(i);
            Integer id = TEXTURES[i];
            if (id == null || id.intValue() != current) TEXTURES[i] = id = current;
            shader.setSampler(SAMPLERS[i], id);
        }
    }

    void draw(Matrix4f mv, Matrix4f projection, ShaderInstance shader, boolean afterPack) {
        draw(mv, projection, shader, afterPack, 4);
    }

    void draw(Matrix4f mv, Matrix4f projection, ShaderInstance shader, boolean afterPack, int vertices) {
        try {
            if (afterPack) DhGroundMeshAfterPack.beginTier(mv, projection, shader);
            else {
                samplers(shader);
                if (shader.MODEL_VIEW_MATRIX != null) shader.MODEL_VIEW_MATRIX.set(mv);
                if (shader.PROJECTION_MATRIX != null) shader.PROJECTION_MATRIX.set(projection);
                shader.apply();
            }
            strip(vertices);
        } finally { shader.clear(); }
    }

    @Override public void close() { glDeleteVertexArrays(vao); glDeleteBuffers(vbo); }
}
