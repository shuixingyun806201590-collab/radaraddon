package com.yourname.radaraddon.client.perf;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.debug.CombatPerfProbe;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.GameShuttingDownEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import static org.lwjgl.opengl.GL45.*;

/** Large unsorted vanilla quad batches only. Keep vanilla shader setup and draw order. */
@Mod.EventBusSubscriber(modid="radaraddon", value=Dist.CLIENT)
public final class LargeQuadDraw extends VertexBuffer {
    private static final boolean OFF = Boolean.getBoolean("radaraddon.disableQuadStream")
            || Boolean.getBoolean("radaraddon.disableDynamicUpload");
    // Four 8 MiB pages. Keep smaller batches on the driver path and never wait for a busy page.
    private static final int PAGE = Boolean.getBoolean("radaraddon.smallQuadPages") ? 4 << 20 : 8 << 20;
    private static GLCapabilities context;
    private static boolean supported, drawing;
    private static QuadStream stream;
    private static LargeQuadDraw entity, block;
    private static int elements;
    private final VertexFormat layout;
    private int first, vertices;

    private LargeQuadDraw(VertexFormat layout) {
        super(Usage.DYNAMIC);
        this.layout = layout;
        bind();
        glBindBuffer(GL_ARRAY_BUFFER, stream.buffer());
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, elements);
        layout.setupBufferState();
    }

    @Override public VertexFormat getFormat() { return layout; }
    @Override public void draw() {
        QuadStream.draw(first,vertices);
    }

    private static boolean ready() {
        GLCapabilities caps = GL.getCapabilities();
        if (context != caps) {
            // Names and mappings from another context must never be reused.
            context = caps;
            stream = null;
            entity = block = null;
            elements = 0;
            String gpu = glGetString(GL_RENDERER);
            supported = caps.OpenGL45 && gpu != null && gpu.contains("NVIDIA GeForce RTX 5060 Laptop");
        }
        if (!supported) return false;
        if (stream == null) {
            stream = new QuadStream(PAGE);
            short[] index = new short[6*16384];
            for (int i=0,k=0;i<65536;i+=4) {
                index[k++]=(short)i; index[k++]=(short)(i+1); index[k++]=(short)(i+2);
                index[k++]=(short)(i+2); index[k++]=(short)(i+3); index[k++]=(short)i;
            }
            elements = glCreateBuffers();
            glNamedBufferData(elements,index,GL_STATIC_DRAW);
        }
        return true;
    }

    public static boolean tryDraw(BufferBuilder.RenderedBuffer batch) {
        if (OFF || drawing || !RenderSystem.isOnRenderThread()) return false;
        var state = batch.drawState();
        int vertices = state.vertexCount();
        if (vertices < 29000 || vertices > PAGE/32 || (vertices & 3)!=0 || !state.sequentialIndex()
                || state.indexOnly() || state.mode()!=VertexFormat.Mode.QUADS || state.indexCount()!=vertices/4*6)
            return false;
        VertexFormat layout = state.format();
        boolean isEntity = layout == DefaultVertexFormat.NEW_ENTITY && layout.getVertexSize()==36;
        if (!isEntity && !(layout == DefaultVertexFormat.BLOCK && layout.getVertexSize()==32)) return false;
        int bytes = vertices * layout.getVertexSize();
        if (bytes < (1<<20) || bytes > PAGE - 4 * layout.getVertexSize() + 1) return false;
        long start = CombatPerfProbe.start();
        var shader = RenderSystem.getShader();
        if (shader == null || shader.getClass()!=ShaderInstance.class || ShaderPipelineCompat.packInUse()
                || ShaderPipelineCompat.shadowPass() || !ready()) return false;
        var data = batch.vertexBuffer();
        if (data.remaining()!=bytes) return false;
        long frameStart = FrameCostLog.start();
        int base = stream.append(data,layout.getVertexSize());
        FrameCostLog.page(stream,base>=0);
        if (base < 0) {
            FrameCostLog.busy();
            if (start!=0) CombatPerfProbe.count(CombatPerfProbe.STREAM_BUSY);
            return false;
        }
        FrameCostLog.uploaded(frameStart,bytes,true);
        if (vertices > 65532) FrameCostLog.largeStream();
        drawing = true;
        int oldArray = glGetInteger(GL_ARRAY_BUFFER_BINDING);
        int oldVao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        try {
            if (isEntity && entity==null) entity = new LargeQuadDraw(layout);
            if (!isEntity && block==null) block = new LargeQuadDraw(layout);
            LargeQuadDraw buffer = isEntity ? entity : block;
            buffer.bind();
            buffer.first = base;
            buffer.vertices = vertices;
            if (start!=0) {
                CombatPerfProbe.count(CombatPerfProbe.STREAM_CALLS);
                CombatPerfProbe.add(CombatPerfProbe.STREAM_BYTES,bytes);
                CombatPerfProbe.end(CombatPerfProbe.STREAM_NS,start);
            }
            buffer.drawWithShader(RenderSystem.getModelViewMatrix(),RenderSystem.getProjectionMatrix(),shader);
            return true;
        } finally {
            glBindVertexArray(oldVao);
            glBindBuffer(GL_ARRAY_BUFFER,oldArray);
            drawing = false;
            batch.release();
        }
    }

    @SubscribeEvent public static void shutdown(GameShuttingDownEvent event) {
        if (stream == null || !RenderSystem.isOnRenderThread() || context!=GL.getCapabilities()) return;
        if (entity!=null) entity.close();
        if (block!=null) block.close();
        glDeleteBuffers(elements);
        stream.close();
        stream=null;
        entity=block=null;
    }
}
