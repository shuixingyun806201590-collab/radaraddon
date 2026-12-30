package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.ParticleWaterDepth;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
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
 * All entry points run on the render thread. The external Mixin calls capture through
 * a method handle so neither side requires a hard DH/mod implementation link.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class DhGroundDhCoverage {
    private static final int MAX_SECTIONS = 16384;
    private static int[] published = new int[3072];
    private static int publishedLength;
    private static final int SAMPLES = 16;
    private static boolean reuseCandidate, skipped;
    private static int lastLength;
    private static long lastDigest, lastRevision, skippedScans;
    private static double lastX, lastY, lastZ;
    private static float lastYaw, lastPitch, lastNear, lastFar, lastScaleX, lastScaleY;
    private static int count;
    private static ClientLevel frameLevel;
    private static boolean captured, observedPass, failed;
    private static float near, far;
    private static String state = "no opaque DH pass captured";
    private static long captures, observations, failures, rejectedViews, overflows;

    private static Class<?> handlerType, paramsType, containerType, vboType, wrapperType, cameraType;
    private static MethodHandle getBuffers, listSize, listGet;
    private static MethodHandle getVertexCount, getBufferId, getQuadIbo, getIboId, getWrappedLevel;
    private static MethodHandle bufferPos, buffersUploaded, opaqueBuffers, footprintField, levelWrapper, camera;
    private static MethodHandle projectionField, farField, cameraX, cameraY, cameraZ;
    private static MethodHandle scaleX, scaleY, matrix22, matrix23, matrix32, matrix33, matrix20, matrix21;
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
        ClientLevel level = Minecraft.getInstance().level;
        reuseCandidate = captured && !skipped && frameLevel == level;
        skipped = false;
        count = 0;
        captured = false;
        observedPass = false;
        near = far = 0f;
        if (frameLevel != level) publishedLength = 0;
        frameLevel = level;
    }

    public static void reset() {
        beginFrame();
        frameLevel = null;
        reuseCandidate = false;
        publishedLength = 0;
    }

    /** Called only after the opaque DH terrain pass returned normally. */
    public static void capture(Object handler, Object params) {
        if (handler == null || params == null || ParticleWaterDepth.skipFrame()
                || ShaderPipelineCompat.shadowPass()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || frameLevel != mc.level) return;
        try {
            bindParams(params);
            Object wrapper = levelWrapper.invokeExact(params);
            if (wrapper == null) return;
            if (wrapperType != wrapper.getClass()) {
                getWrappedLevel = method(wrapper.getClass(), "getWrappedMcObject", Object.class);
                wrapperType = wrapper.getClass();
            }
            var view = mc.gameRenderer.getMainCamera();
            Vec3 eye = view.getPosition();
            if ((Object) getWrappedLevel.invokeExact(wrapper) != mc.level || !sameCamera(params, eye)) {
                rejectedViews++;
                return;
            }
            boolean mayReuse = reuseCandidate;
            reuseCandidate = false;
            count = 0;
            captured = observedPass = false;
            near = far = 0f;
            Object projection = projectionField.invokeExact(params);
            float n = actualProjectionNear(projection);
            float f = (float) farField.invokeExact(params);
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
                getBuffers = method(handler.getClass(), "getColumnRenderBuffers", Object.class);
                handlerType = handler.getClass();
            }
            Object buffers = getBuffers.invokeExact(handler);
            if (buffers == null) return;
            if (listType != buffers.getClass()) {
                listSize = method(buffers.getClass(), "size", int.class);
                listGet = MethodHandles.lookup().unreflect(buffers.getClass().getMethod("get", int.class))
                        .asType(MethodType.methodType(Object.class, Object.class, int.class));
                listType = buffers.getClass();
            }
            int length = (int) listSize.invokeExact(buffers);
            if (length < 0 || length > MAX_SECTIONS) {
                overflows++;
                throw new IllegalStateException("DH section ownership capacity exceeded: " + length);
            }
            // Depth is always from this pass. Only the immediately following frame may reuse
            // a complete scan, and only when neither the camera nor DH's upload stream changed.
            if (length > SAMPLES) {
                float yaw = view.getYRot(), pitch = view.getXRot();
                float sx = (float) scaleX.invokeExact(projection), sy = (float) scaleY.invokeExact(projection);
                long revision = DhGroundDhFootprint.revision();
                long digest = sample(buffers, length);
                double dx = eye.x - lastX, dy = eye.y - lastY, dz = eye.z - lastZ;
                if (mayReuse && length == lastLength && revision == lastRevision && digest == lastDigest
                        && dx*dx + dy*dy + dz*dz < 0.0001 && Math.abs(yaw - lastYaw) < 0.01f
                        && Math.abs(pitch - lastPitch) < 0.01f && sx == lastScaleX && sy == lastScaleY
                        && n == lastNear && f == lastFar && revision == DhGroundDhFootprint.revision()) {
                    count = publishedLength / 3;
                    captured = skipped = true;
                    skippedScans++;
                    return;
                }
                lastX = eye.x; lastY = eye.y; lastZ = eye.z;
                lastYaw = yaw; lastPitch = pitch;
                lastNear = n; lastFar = f; lastScaleX = sx; lastScaleY = sy;
                lastRevision = revision; lastDigest = digest;
            }
            lastLength = length;
            int written = 0;
            for (int i = 0; i < length; i++) {
                Object buffer = listGet.invokeExact(buffers, i);
                if (buffer == null) continue;
                bindContainer(buffer);
                if (!(boolean) buffersUploaded.invokeExact(buffer)) continue;
                Object[] opaque = (Object[]) opaqueBuffers.invokeExact(buffer);
                if (opaque == null) continue;
                Object uploadedFootprint = footprintField.invokeExact(buffer);
                int[] expected = uploadedFootprint instanceof DhGroundDhFootprint fpt ? fpt.vertexCounts : null;
                int status = validateOpaque(opaque, expected);
                if (status == 0) continue;
                long pos = (long) bufferPos.invokeExact(buffer);
                if (!(uploadedFootprint instanceof DhGroundDhFootprint footprint)
                        || footprint.sectionPos != pos || footprint.error != null) {
                    count = 0;
                    captured = false;
                    state = uploadedFootprint instanceof DhGroundDhFootprint footprint
                            ? "DH opaque footprint invalid: " + footprint.error
                            : "DH uploaded buffer has no matching opaque footprint";
                    return;
                }
                if (status < 0) {
                    state = "DH opaque GPU buffers do not match their uploaded footprint";
                    return;
                }
                int required = written + footprint.rectangles.length;
                if (required > MAX_SECTIONS * 3) {
                    overflows++;
                    throw new IllegalStateException("DH chunk ownership capacity exceeded: " + required / 3);
                }
                // Render thread only. No partial results are exposed while captured is false.
                if (published.length < required)
                    published = Arrays.copyOf(published, Math.min(MAX_SECTIONS * 3, Math.max(required, published.length * 2)));
                System.arraycopy(footprint.rectangles, 0, published, written, footprint.rectangles.length);
                written = required;
            }
            publishedLength = written;
            count = written / 3;
            captured = true;
            captures++;
            state = "current uploaded DH opaque chunks";
        } catch (Throwable ex) {
            if (ex instanceof Error error && !(error instanceof LinkageError)) throw error;
            count = 0;
            captured = false;
            failed = ex instanceof ReflectiveOperationException || ex instanceof LinkageError;
            failures++;
            state = "DH section ownership unavailable: " + ex.getClass().getSimpleName();
            if (failures == 1) RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: cannot capture DH chunk ownership; no guessed radius is used", ex);
        }
    }

    // DH repopulates the same sorted list in place. Sample both ends and evenly spaced
    // interiors without retaining references to the world, buffers or upload snapshots.
    private static long sample(Object buffers, int length) throws Throwable {
        long digest = System.identityHashCode(buffers);
        for (int i = 0; i < SAMPLES; i++) {
            Object buffer = listGet.invokeExact(buffers, i * (length - 1) / (SAMPLES - 1));
            digest = 31 * digest + System.identityHashCode(buffer);
            if (buffer == null) continue;
            bindContainer(buffer);
            if (!(boolean) buffersUploaded.invokeExact(buffer)) continue;
            Object token = footprintField.invokeExact(buffer);
            Object[] opaque = (Object[]) opaqueBuffers.invokeExact(buffer);
            digest = 31 * digest + System.identityHashCode(token);
            digest = 31 * digest + System.identityHashCode(opaque);
            if (opaque != null && token instanceof DhGroundDhFootprint footprint)
                digest = 31 * digest + validateOpaque(opaque, footprint.vertexCounts);
        }
        return digest;
    }

    // Adapt once per DH class. The steady-state signatures use Object receivers and
    // primitive return values, without varargs arrays, boxed indices or boxed IDs.
    private static MethodHandle field(Class<?> type, String name, Class<?> result) throws ReflectiveOperationException {
        return MethodHandles.lookup().unreflectGetter(type.getField(name))
                .asType(MethodType.methodType(result, Object.class));
    }

    private static MethodHandle method(Class<?> type, String name, Class<?> result) throws ReflectiveOperationException {
        return MethodHandles.lookup().unreflect(type.getMethod(name))
                .asType(MethodType.methodType(result, Object.class));
    }

    private static void bindParams(Object params) throws ReflectiveOperationException {
        if (paramsType == params.getClass()) return;
        Class<?> type = params.getClass();
        levelWrapper = field(type, "clientLevelWrapper", Object.class);
        camera = field(type, "exactCameraPosition", Object.class);
        projectionField = field(type, "dhProjectionMatrix", Object.class);
        farField = field(type, "farClipPlane", float.class);
        paramsType = type;
    }

    /** DH 3.2's public nearClipPlane can precede its projection's 7.5-block clamp. */
    private static float actualProjectionNear(Object matrix) throws Throwable {
        if (matrix == null) throw new IllegalStateException("Missing actual DH projection");
        if (projectionType != matrix.getClass()) {
            Class<?> type = matrix.getClass();
            scaleX = field(type, "m00", float.class); scaleY = field(type, "m11", float.class);
            matrix22 = field(type, "m22", float.class); matrix23 = field(type, "m23", float.class);
            matrix32 = field(type, "m32", float.class); matrix33 = field(type, "m33", float.class);
            matrix20 = field(type, "m20", float.class); matrix21 = field(type, "m21", float.class);
            projectionType = type;
        }
        double a = (float) matrix22.invokeExact(matrix), b = (float) matrix23.invokeExact(matrix);
        double c = (float) matrix32.invokeExact(matrix), d = (float) matrix33.invokeExact(matrix);
        double x = (float) matrix20.invokeExact(matrix), y = (float) matrix21.invokeExact(matrix);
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

    private static boolean sameCamera(Object params, Vec3 expected) throws Throwable {
        Object position = camera.invokeExact(params);
        if (position == null) return false;
        if (cameraType != position.getClass()) {
            Class<?> type = position.getClass();
            cameraX = field(type, "x", double.class); cameraY = field(type, "y", double.class); cameraZ = field(type, "z", double.class);
            cameraType = type;
        }
        double dx = (double) cameraX.invokeExact(position) - expected.x;
        double dy = (double) cameraY.invokeExact(position) - expected.y;
        double dz = (double) cameraZ.invokeExact(position) - expected.z;
        return Double.isFinite(dx) && Double.isFinite(dy) && Double.isFinite(dz) && dx * dx + dy * dy + dz * dz < 0.0001;
    }

    private static void bindContainer(Object buffer) throws ReflectiveOperationException {
        if (containerType == buffer.getClass()) return;
        Class<?> type = buffer.getClass();
        bufferPos = field(type, "pos", long.class);
        buffersUploaded = field(type, "buffersUploaded", boolean.class);
        footprintField = field(type, DhGroundDhFootprint.FIELD, Object.class);
        try { opaqueBuffers = field(type, "vboOpaqueWrappers", Object[].class); } // DH 3.2
        catch (NoSuchFieldException oldVersion) { opaqueBuffers = field(type, "vbos", Object[].class); } // DH 2.4.5
        containerType = type;
    }

    private static void bindVbo(Object vbo) throws ReflectiveOperationException {
        getVertexCount = method(vbo.getClass(), "getVertexCount", int.class);
        getBufferId = method(vbo.getClass(), "getId", int.class);
        try { getQuadIbo = method(vbo.getClass(), "getQuadIBO", Object.class); }
        catch (NoSuchMethodException legacy) { getQuadIbo = null; }
        vboType = vbo.getClass();
    }

    /** 0 means no opaque geometry, 1 validated, -1 inconsistent. Never read the same VBO twice. */
    private static int validateOpaque(Object[] array, int[] expected) throws Throwable {
        boolean matches = expected != null && array.length == expected.length;
        boolean present = false;
        for (int i = 0; i < array.length; i++) {
            Object vbo = array[i];
            int vertices = 0;
            if (vbo != null) {
                if (vboType != vbo.getClass()) bindVbo(vbo);
                vertices = (int) getVertexCount.invokeExact(vbo);
            }
            if (vertices > 0) present = true;
            if (!matches || vertices != expected[i]) {
                if (present) return -1;
                matches = false;
                continue;
            }
            if (vertices == 0) continue;
            if ((int) getBufferId.invokeExact(vbo) == 0) return -1;
            if (getQuadIbo != null) {
                Object ibo = getQuadIbo.invokeExact(vbo);
                if (ibo == null) return -1;
                if (iboType != ibo.getClass()) {
                    getIboId = method(ibo.getClass(), "getId", int.class);
                    iboType = ibo.getClass();
                }
                if ((int) getIboId.invokeExact(ibo) == 0) return -1;
            }
        }
        return present ? 1 : 0;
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
        return state + " (" + count() + " rectangles; captures " + captures + ", skipped scans " + skippedScans + ", failures " + failures
                + ", rejected views " + rejectedViews + ", capacity failures " + overflows + "; " + DhGroundDhFootprint.status() + ")";
    }
}
