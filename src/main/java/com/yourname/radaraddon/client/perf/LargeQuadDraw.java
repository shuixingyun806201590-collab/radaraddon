package com.yourname.radaraddon.client.perf;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.debug.CombatPerfProbe;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.GameShuttingDownEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import static org.lwjgl.opengl.GL45.*;

/** Vanilla shader setup and draw order. Original index order for sorted quads. */
@Mod.EventBusSubscriber(modid="radaraddon", value=Dist.CLIENT)
public final class LargeQuadDraw extends VertexBuffer {
    private static final boolean OFF = Boolean.getBoolean("radaraddon.disableQuadStream")
            || Boolean.getBoolean("radaraddon.disableDynamicUpload");
    static final int PAGE = Boolean.getBoolean("radaraddon.smallQuadPages")
            ? Math.min(4 << 20, ClientCapacity.PAGE) : ClientCapacity.PAGE;
    // Only try smaller batches on measured local wins. Keep a separate history for each stride.
    private static final int MEDIUM = QuadStream.SMALL_LIMIT;
    private static final boolean SMALL = !Boolean.getBoolean("radaraddon.disableSmallQuadStream");
    private static final boolean MIXED = !Boolean.getBoolean("radaraddon.disableMixedStream");
    // Separate training and VAOs for regular quads, sorted quads and the triangle HUD.
    private static final int SORTED = 6, TRIANGLE = 12, PARTICLE = 13;
    private static final boolean PARTICLES = !Boolean.getBoolean("radaraddon.disableParticleStream");
    private static final UploadTuner[] tuners = new UploadTuner[PARTICLE + 1];
    private static final LargeQuadDraw[] buffers = new LargeQuadDraw[tuners.length];

    private static int slot(VertexFormat layout) {
        if (layout==DefaultVertexFormat.NEW_ENTITY && layout.getVertexSize()==36) return 0;
        if (layout==DefaultVertexFormat.BLOCK && layout.getVertexSize()==32) return 1;
        if (!SMALL) return -1;
        if (layout==DefaultVertexFormat.POSITION_COLOR && layout.getVertexSize()==16) return 2;
        if (layout==DefaultVertexFormat.POSITION_TEX && layout.getVertexSize()==20) return 3;
        if (layout==DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP && layout.getVertexSize()==28) return 4;
        if (layout==DefaultVertexFormat.POSITION_COLOR_TEX && layout.getVertexSize()==24) return 5;
        // Same stride as slot 4, different attribute order. Never share its VAO.
        if (PARTICLES && layout==DefaultVertexFormat.PARTICLE && layout.getVertexSize()==28) return PARTICLE;
        return -1;
    }

    // The base vertex is nonzero, so keep unknown shaders that may read gl_VertexID on vanilla.
    private static boolean knownShader(String name) {
        return switch (name) {
            case "position_color", "position_tex", "position_color_tex", "rendertype_gui",
                    "rendertype_text", "rendertype_text_intensity", "rendertype_text_see_through",
                    "rendertype_text_intensity_see_through", "rendertype_text_background",
                    "rendertype_entity_cutout", "rendertype_entity_cutout_no_cull",
                    "rendertype_entity_solid", "rendertype_entity_translucent",
                    "rendertype_item_entity_translucent_cull", "rendertype_solid", "rendertype_cutout",
                    "rendertype_cutout_mipped" -> true;
            default -> false;
        };
    }
    private static UploadTuner.Lane pending;
    private static int identity, pendingBytes;
    private static long pendingStart;

    static int selectedMask() {
        int mask = 0;
        for (var tuner : tuners) if (tuner!=null) mask |= tuner.selectedMask();
        return mask;
    }

    public static void finishBaseline(BufferBuilder.RenderedBuffer batch) {
        if (pending == null || identity != System.identityHashCode(batch)) return;
        pending.record(false, pendingBytes, System.nanoTime() - pendingStart);
        pending = null;
    }
    private static GLCapabilities context;
    private static boolean supported, drawing;
    private static QuadStream stream;
    static int drainFences() { return stream == null ? 0 : stream.drainFences(); }
    private static int elements;
    private final VertexFormat layout;
    private int first, vertices, indexType;
    private final boolean triangles, sorted;

    private LargeQuadDraw(VertexFormat layout, int slot) {
        super(Usage.DYNAMIC);
        this.layout = layout;
        triangles = slot == TRIANGLE;
        sorted = slot >= SORTED && slot < TRIANGLE;
        bind();
        GlStateManager._glBindBuffer(GL_ARRAY_BUFFER, stream.buffer());
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, sorted ? stream.buffer() : elements);
        layout.setupBufferState();
    }

    @Override public VertexFormat getFormat() { return layout; }
    @Override public void draw() {
        if (triangles) glDrawArrays(GL_TRIANGLES,first,vertices);
        else if (sorted) QuadStream.drawSorted(first,vertices,layout.getVertexSize(),indexType);
        else QuadStream.draw(first,vertices);
    }

    private static boolean capable() {
        GLCapabilities caps = GL.getCapabilities();
        if (context != caps) {
            // Names and mappings from another context must never be reused.
            context = caps;
            stream = null;
            java.util.Arrays.fill(buffers,null);
            elements = 0;
            java.util.Arrays.fill(tuners,null);
            pending = null;
            supported = caps.OpenGL45 && caps.glNamedBufferStorage != 0
                    && caps.glMapNamedBufferRange != 0 && caps.glDrawElementsBaseVertex != 0
                    && caps.glFenceSync != 0 && caps.glClientWaitSync != 0;
        }
        return supported;
    }

    private static boolean ready() {
        if (stream == null) {
            if (ClientCapacity.tight()) return false;
            stream = new QuadStream(PAGE);
            if (!stream.mapped()) {
                stream.close();
                stream = null;
                supported = false;
                return false;
            }
            short[] index = new short[6*16384];
            for (int i=0,k=0;i<65536;i+=4) {
                index[k++]=(short)i; index[k++]=(short)(i+1); index[k++]=(short)(i+2);
                index[k++]=(short)(i+2); index[k++]=(short)(i+3); index[k++]=(short)i;
            }
            elements = glCreateBuffers();
            glNamedBufferData(elements,index,GL_STATIC_DRAW);
            if (glGetNamedBufferParameteri(elements, GL_BUFFER_SIZE) != index.length * Short.BYTES) {
                glDeleteBuffers(elements);
                elements = 0;
                stream.close();
                stream = null;
                supported = false;
                return false;
            }
        }
        return true;
    }

    public static boolean tryDraw(BufferBuilder.RenderedBuffer batch) {
        if (OFF || drawing || !RenderSystem.isOnRenderThread()) return false;
        var state = batch.drawState();
        int vertices = state.vertexCount();
        if (vertices < 3 || vertices > PAGE/16 || state.indexOnly()) return false;
        VertexFormat layout = state.format();
        int slot = slot(layout);
        if (slot<0) return false;
        boolean triangles = state.mode()==VertexFormat.Mode.TRIANGLES;
        boolean sorted = !state.sequentialIndex();
        if (triangles) {
            if (!MIXED || slot!=2 || sorted || vertices%3!=0 || state.indexCount()!=vertices) return false;
            slot = TRIANGLE;
        } else {
            if (state.mode()!=VertexFormat.Mode.QUADS || (vertices&3)!=0 || state.indexCount()!=vertices/4*6)
                return false;
            if (sorted) {
                if (!MIXED || slot==PARTICLE) return false;
                slot += SORTED;
            }
        }
        int vertexBytes = vertices * layout.getVertexSize();
        int indexBytes = sorted ? state.indexCount() * state.indexType().bytes : 0;
        int bytes = vertexBytes + indexBytes;
        if (slot==PARTICLE && bytes>=MEDIUM) return false;
        if ((!SMALL && bytes<MEDIUM) || bytes > PAGE - 4 * layout.getVertexSize() + 1) return false;
        long start = CombatPerfProbe.start();
        var shader = RenderSystem.getShader();
        if (shader == null || shader.getClass()!=ShaderInstance.class
                || (slot==PARTICLE
                    ? shader!=GameRenderer.getParticleShader() || !"particle".equals(shader.getName())
                    : (slot>=2 || bytes<MEDIUM) && !knownShader(shader.getName()))
                || ShaderPipelineCompat.packInUse()
                || ShaderPipelineCompat.shadowPass() || !capable()) {
            FrameCostLog.streamExcluded(bytes);
            return false;
        }
        var data = batch.vertexBuffer();
        if (data.remaining()!=vertexBytes) return false;
        var indices = sorted ? batch.indexBuffer() : null;
        if (sorted && indices.remaining()!=indexBytes) return false;
        FrameCostLog.streamCandidate(bytes);
        if (stream == null && ClientCapacity.tight()) {
            FrameCostLog.streamDeferred(bytes);
            return false;
        }
        if (tuners[slot]==null) tuners[slot]=new UploadTuner();
        var lane = tuners[slot].lane(bytes);
        boolean retryMapped = stream != null && UploadBackoff.preferMapped(bytes);
        if (!lane.choose(retryMapped)) {
            pending = lane;
            identity = System.identityHashCode(batch);
            pendingBytes = bytes;
            pendingStart = System.nanoTime();
            return false;
        }
        if (!ready()) return false;
        long trialStart = System.nanoTime();
        long frameStart = FrameCostLog.start();
        int base = stream.append(data,layout.getVertexSize(),indices,triangles);
        if (retryMapped) {
            long done=System.nanoTime();
            UploadBackoff.mappedResult(bytes,base>=0,done-trialStart,done);
        }
        FrameCostLog.page(stream,base>=0);
        if (base < 0) {
            if (stream.failed()) lane.unavailable();
            FrameCostLog.busy();
            if (start!=0) CombatPerfProbe.count(CombatPerfProbe.STREAM_BUSY);
            return false;
        }
        FrameCostLog.uploaded(frameStart,bytes,true);
        if (triangles || sorted) FrameCostLog.mixedStream(triangles, bytes);
        if (vertices > 65532) FrameCostLog.largeStream();
        drawing = true;
        try {
            LargeQuadDraw buffer = buffers[slot];
            if (buffer==null) buffers[slot]=buffer=new LargeQuadDraw(layout,slot);
            else buffer.bind();
            buffer.first = base;
            buffer.vertices = vertices;
            if (sorted) buffer.indexType = state.indexType().asGLType;
            if (start!=0) {
                CombatPerfProbe.count(CombatPerfProbe.STREAM_CALLS);
                CombatPerfProbe.add(CombatPerfProbe.STREAM_BYTES,bytes);
                CombatPerfProbe.end(CombatPerfProbe.STREAM_NS,start);
            }
            buffer.drawWithShader(RenderSystem.getModelViewMatrix(),RenderSystem.getProjectionMatrix(),shader);
            return true;
        } finally {
            // This replaces an immediate draw. Invalidate its VAO cache as well as
            // the actual binding, so even a repeat of the previous layout rebinds.
            VertexBuffer.unbind();
            GlStateManager._glBindBuffer(GL_ARRAY_BUFFER, 0);
            drawing = false;
            batch.release();
            lane.record(true,bytes,System.nanoTime()-trialStart);
        }
    }

    @SubscribeEvent public static void shutdown(GameShuttingDownEvent event) {
        if (stream == null || !RenderSystem.isOnRenderThread() || context!=GL.getCapabilities()) return;
        for (var buffer : buffers) if (buffer!=null) buffer.close();
        glDeleteBuffers(elements);
        stream.close();
        stream=null;
        java.util.Arrays.fill(buffers,null);
    }
}
