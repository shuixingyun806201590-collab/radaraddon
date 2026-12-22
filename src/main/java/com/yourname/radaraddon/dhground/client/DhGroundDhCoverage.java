package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.ParticleWaterDepth;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * World-space ownership of filled chunks submitted in this camera's opaque pass.
 * A DH terrain pixel cannot describe the air above a flattened hill: the section
 * footprint owns that air as well. Only the renderer's already selected/uploaded
 * buffers are inspected here; no terrain repository, quadtree traversal or lock.
 *
 * All entry points run on the render thread. The external Mixin calls capture by
 * reflection so neither side requires a hard DH/mod implementation link.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class DhGroundDhCoverage {
    private static final int MAX_SECTIONS = 16384;
    private static int[] published = new int[3072], scratch = new int[3072];
    private static int count;
    private static ClientLevel frameLevel;
    private static boolean captured, observedPass, failed;
    private static float near, far;
    private static String state = "no opaque DH pass captured";
    private static long captures, observations, failures, rejectedViews, overflows;

    private static Class<?> handlerType, paramsType, containerType, vboType, wrapperType, cameraType;
    private static Method getBuffers, listSize, listGet;
    private static Method getVertexCount, getBufferId, getQuadIbo, getIboId, getWrappedLevel;
    private static Field bufferPos, buffersUploaded, opaqueBuffers, footprintField, levelWrapper, camera;
    private static Field projectionField, farField, cameraX, cameraY, cameraZ;
    private static Field matrix22, matrix23, matrix32, matrix33, matrix20, matrix21;
    private static Class<?> listType, iboType, projectionType;

    private DhGroundDhCoverage() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void renderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) beginFrame();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { reset(); }

    /** Call at the outer frame's start, before DH can draw; never from a shadow pass. */
    public static void beginFrame() {
        count = 0;
        captured = false;
        observedPass = false;
        near = far = 0f;
        frameLevel = Minecraft.getInstance().level;
    }

    public static void reset() {
        beginFrame();
        frameLevel = null;
    }

    /** Called only after the opaque DH terrain pass returned normally. */
    public static void capture(Object handler, Object params) {
        if (handler == null || params == null || ParticleWaterDepth.skipFrame()
                || ShaderPipelineCompat.shadowPass()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || frameLevel != mc.level) return;
        try {
            bindParams(params);
            Object wrapper = levelWrapper.get(params);
            if (wrapper == null) return;
            if (wrapperType != wrapper.getClass()) {
                getWrappedLevel = wrapper.getClass().getMethod("getWrappedMcObject");
                wrapperType = wrapper.getClass();
            }
            if (getWrappedLevel.invoke(wrapper) != mc.level || !sameCamera(params, mc.gameRenderer.getMainCamera().getPosition())) {
                rejectedViews++;
                return;
            }
            count = 0;
            captured = observedPass = false;
            near = far = 0f;
            float n = actualProjectionNear(params);
            float f = ((Number) farField.get(params)).floatValue();
            if (!(Float.isFinite(n) && Float.isFinite(f) && n > 0f && f > n))
                throw new IllegalStateException("Invalid projection planes on DH opaque pass");
            near = n;
            far = f;
            observedPass = true;
            observations++;
            // Independent volumetric clouds only need this camera's depth planes. Native mode does
            // not scan DH's section/buffer ownership or build an atlas for the retired mesh.
            if (!com.yourname.radaraddon.dhground.DhGroundConfig.legacyTerrain()) {
                state = "current DH depth; FarMesh ownership disabled";
                return;
            }
            if (failed) return; // Ownership reflection failure must not discard valid DH depth planes.
            if (handlerType != handler.getClass()) {
                getBuffers = handler.getClass().getMethod("getColumnRenderBuffers");
                handlerType = handler.getClass();
            }
            Object buffers = getBuffers.invoke(handler);
            if (buffers == null) return;
            if (listType != buffers.getClass()) {
                listSize = buffers.getClass().getMethod("size");
                listGet = buffers.getClass().getMethod("get", int.class);
                listType = buffers.getClass();
            }
            int length = ((Number) listSize.invoke(buffers)).intValue();
            if (length < 0 || length > MAX_SECTIONS) {
                overflows++;
                throw new IllegalStateException("DH section ownership capacity exceeded: " + length);
            }
            int written = 0;
            for (int i = 0; i < length; i++) {
                Object buffer = listGet.invoke(buffers, i);
                if (buffer == null) continue;
                bindContainer(buffer);
                if (!buffersUploaded.getBoolean(buffer) || !hasOpaqueVertices(opaqueBuffers.get(buffer))) continue;
                long pos = bufferPos.getLong(buffer);
                Object uploadedFootprint = footprintField.get(buffer);
                if (!(uploadedFootprint instanceof DhGroundDhFootprint footprint)
                        || footprint.sectionPos != pos || footprint.error != null) {
                    count = 0;
                    captured = false;
                    state = uploadedFootprint instanceof DhGroundDhFootprint footprint
                            ? "DH opaque footprint invalid: " + footprint.error
                            : "DH uploaded buffer has no matching opaque footprint";
                    return;
                }
                if (!matchesUploadedBuffers(opaqueBuffers.get(buffer), footprint.vertexCounts)) {
                    state = "DH opaque GPU buffers do not match their uploaded footprint";
                    return;
                }
                int required = written + footprint.rectangles.length;
                if (required > MAX_SECTIONS * 3) {
                    overflows++;
                    throw new IllegalStateException("DH chunk ownership capacity exceeded: " + required / 3);
                }
                if (scratch.length < required)
                    scratch = Arrays.copyOf(scratch, Math.min(MAX_SECTIONS * 3, Math.max(required, scratch.length * 2)));
                System.arraycopy(footprint.rectangles, 0, scratch, written, footprint.rectangles.length);
                written = required;
            }
            int[] old = published;
            published = scratch;
            scratch = old;
            count = written / 3;
            captured = true;
            captures++;
            state = "current uploaded DH opaque chunks";
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            count = 0;
            captured = false;
            failed = ex instanceof ReflectiveOperationException || ex instanceof LinkageError;
            failures++;
            state = "DH section ownership unavailable: " + ex.getClass().getSimpleName();
            if (failures == 1) RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: cannot capture DH chunk ownership; no guessed radius is used", ex);
        }
    }

    private static void bindParams(Object params) throws ReflectiveOperationException {
        if (paramsType == params.getClass()) return;
        Class<?> type = params.getClass();
        levelWrapper = type.getField("clientLevelWrapper");
        camera = type.getField("exactCameraPosition");
        projectionField = type.getField("dhProjectionMatrix");
        farField = type.getField("farClipPlane");
        paramsType = type;
    }

    /** DH 3.2's public nearClipPlane can precede its projection's 7.5-block clamp. */
    private static float actualProjectionNear(Object params) throws ReflectiveOperationException {
        Object matrix = projectionField.get(params);
        if (matrix == null) throw new IllegalStateException("Missing actual DH projection");
        if (projectionType != matrix.getClass()) {
            Class<?> type = matrix.getClass();
            matrix22 = type.getField("m22"); matrix23 = type.getField("m23");
            matrix32 = type.getField("m32"); matrix33 = type.getField("m33");
            matrix20 = type.getField("m20"); matrix21 = type.getField("m21");
            projectionType = type;
        }
        double a = matrix22.getFloat(matrix), b = matrix23.getFloat(matrix);
        double c = matrix32.getFloat(matrix), d = matrix33.getFloat(matrix);
        double x = matrix20.getFloat(matrix), y = matrix21.getFloat(matrix);
        // Both supported jars use this forward-Z perspective convention. Do not
        // treat an unknown/reversed/oblique projection as the same depth domain.
        if (!(Double.isFinite(a) && Double.isFinite(b) && a <= -1.0 && b < 0.0
                && Math.abs(c + 1.0) < 0.00001 && Math.abs(d) < 0.00001
                && Math.abs(x) < 0.00001 && Math.abs(y) < 0.00001))
            throw new IllegalStateException("Unsupported DH projection convention");
        // Near remains stable even when distant far causes m22 to round to -1.
        // Keep the verified pass farClipPlane rather than cancelling a+1 here.
        return (float) (b / (a - 1.0));
    }

    private static boolean sameCamera(Object params, Vec3 expected) throws ReflectiveOperationException {
        Object position = camera.get(params);
        if (position == null) return false;
        if (cameraType != position.getClass()) {
            Class<?> type = position.getClass();
            cameraX = type.getField("x"); cameraY = type.getField("y"); cameraZ = type.getField("z");
            cameraType = type;
        }
        double dx = cameraX.getDouble(position) - expected.x;
        double dy = cameraY.getDouble(position) - expected.y;
        double dz = cameraZ.getDouble(position) - expected.z;
        return Double.isFinite(dx) && Double.isFinite(dy) && Double.isFinite(dz) && dx * dx + dy * dy + dz * dz < 0.0001;
    }

    private static void bindContainer(Object buffer) throws ReflectiveOperationException {
        if (containerType == buffer.getClass()) return;
        Class<?> type = buffer.getClass();
        bufferPos = type.getField("pos");
        buffersUploaded = type.getField("buffersUploaded");
        footprintField = type.getField(DhGroundDhFootprint.FIELD);
        try { opaqueBuffers = type.getField("vboOpaqueWrappers"); } // DH 3.2
        catch (NoSuchFieldException oldVersion) { opaqueBuffers = type.getField("vbos"); } // DH 2.4.5
        containerType = type;
    }

    private static boolean hasOpaqueVertices(Object array) throws ReflectiveOperationException {
        if (array == null) return false;
        for (int i = 0, length = Array.getLength(array); i < length; i++) {
            Object vbo = Array.get(array, i);
            if (vbo == null) continue;
            if (vboType != vbo.getClass()) {
                bindVbo(vbo);
            }
            if (((Number) getVertexCount.invoke(vbo)).intValue() > 0) return true;
        }
        return false;
    }

    private static void bindVbo(Object vbo) throws ReflectiveOperationException {
        getVertexCount = vbo.getClass().getMethod("getVertexCount");
        getBufferId = vbo.getClass().getMethod("getId");
        try { getQuadIbo = vbo.getClass().getMethod("getQuadIBO"); }
        catch (NoSuchMethodException legacy) { getQuadIbo = null; }
        vboType = vbo.getClass();
    }

    /** Mirror DH's nonempty/id checks, without acquiring its render/upload locks. */
    private static boolean matchesUploadedBuffers(Object array, int[] expected) throws ReflectiveOperationException {
        if (array == null || Array.getLength(array) != expected.length) return false;
        for (int i = 0; i < expected.length; i++) {
            Object vbo = Array.get(array, i);
            if (expected[i] == 0) continue;
            if (vbo == null) return false;
            if (vboType != vbo.getClass()) bindVbo(vbo);
            if (((Number) getVertexCount.invoke(vbo)).intValue() != expected[i]
                    || ((Number) getBufferId.invoke(vbo)).intValue() == 0) return false;
            if (getQuadIbo != null) {
                Object ibo = getQuadIbo.invoke(vbo);
                if (ibo == null) return false;
                if (iboType != ibo.getClass()) {
                    getIboId = ibo.getClass().getMethod("getId");
                    iboType = ibo.getClass();
                }
                if (((Number) getIboId.invoke(ibo)).intValue() == 0) return false;
            }
        }
        return true;
    }

    /** Actual main-camera opaque pass, independent of whether its footprint is available. */
    static long observationRevision() { return observations; }
    public static boolean hasFrame() { return observedPass && frameLevel != null && frameLevel == Minecraft.getInstance().level; }
    /** Complete current-frame ownership; zero rectangles is a valid empty observation. */
    public static boolean ready() { return hasFrame() && captured; }
    /** Whether the optional bridge has observed a valid main-camera pass at least once. */
    public static boolean observed() { return observations != 0; }
    public static int count() { return ready() ? count : 0; }
    public static int minX(int index) { return published[index * 3]; }
    public static int minZ(int index) { return published[index * 3 + 1]; }
    public static int width(int index) { return published[index * 3 + 2]; }
    public static float nearPlane() { return hasFrame() ? near : 0f; }
    public static float farPlane() { return hasFrame() ? far : 0f; }
    public static String status() {
        return state + " (" + count() + " rectangles; captures " + captures + ", failures " + failures
                + ", rejected views " + rejectedViews + ", capacity failures " + overflows + "; " + DhGroundDhFootprint.status() + ")";
    }
}
