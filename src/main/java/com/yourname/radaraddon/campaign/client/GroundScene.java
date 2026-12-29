package com.yourname.radaraddon.campaign.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.client.eo.EoCameraMath;
import com.yourname.radaraddon.farshell.GroundImage;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Quaternionfc;

/** The BER owns a root only if it submits this frame, not merely because its chunk exists.
 * Static sites and moving v6 hulls never enter each other's contact or damage registries. */
public final class GroundScene {
    private static final Long2IntOpenHashMap index = new Long2IntOpenHashMap(GroundImage.LIMIT);
    private static final boolean[] drawn = new boolean[GroundImage.LIMIT];
    private static final Matrix4f transform = new Matrix4f();
    private static int[] previous = new int[GroundImage.LIMIT], next = new int[GroundImage.LIMIT];
    private static GroundImage snapshot;
    private static long expiry;
    private static double ratio = 1, vanillaFar = 128;
    private static boolean pass;
    private GroundScene() {}

    public static void accept(GroundImage image, long now) {
        for (int i = 0; i < image.roots().length; ++i) {
            int old = index.getOrDefault(image.roots()[i], -1);
            next[i] = old >= 0 && snapshot.appearance()[old] == image.appearance()[i] ? previous[old] : -1;
        }
        index.clear();
        int[] swap = previous;
        previous = next;
        next = swap;
        for (int i = 0; i < image.roots().length; ++i) index.put(image.roots()[i], i);
        snapshot = image;
        expiry = now + 4 * GroundImage.PERIOD;
    }

    public static void clear() {
        snapshot = null;
        index.clear();
        pass = false;
        if (RenderSystem.isOnRenderThread()) GroundGeometry.clear();
        else RenderSystem.recordRenderCall(GroundGeometry::clear);
    }

    public static void begin(Matrix4f projection, long now, boolean allowed) {
        var mc = Minecraft.getInstance();
        // The pod's 1x lens is 40 degrees, regardless of the vanilla FOV slider.
        double base = LaserPodClientController.isActive() ? EoCameraMath.POD_FOV[0] : mc.options.fov().get();
        begin(projection, now, allowed, base);
        GroundGeometry.frame();
    }

    static void begin(Matrix4f projection, long now, boolean allowed, double base) {
        if (snapshot != null && now > expiry) { snapshot = null; index.clear(); }
        pass = allowed && projection.m23() < 0;
        Arrays.fill(drawn, false);
        ratio = GroundLod.ratio(projection.m11(), base);
        vanillaFar = projection.m32() / (projection.m22() + 1.0);
    }

    public static boolean inPass() { return pass; }
    public static boolean active() { return !index.isEmpty(); }

    /** Returns the native level, or -1 to hand the entire draw to the depth-aware pass. */
    public static int nativeLevel(BlockPos root, int type, double distance, int prior) {
        int slot = pass ? index.getOrDefault(root.asLong(), -1) : -1;
        if (slot < 0) return GroundLod.choose(distance * ratio, prior);
        if ((snapshot.appearance()[slot] & 7) != type) {
            drawn[slot] = true; // the root was replaced between snapshots
            return GroundLod.choose(distance * ratio, prior);
        }
        int lod = previous[slot] = GroundLod.choose(distance * ratio, previous[slot]);
        if (distance + 12 >= vanillaFar) return -1;
        if (type <= GroundImage.PAC3 && (lod >= 2 || (lod == 1
                && !com.yourname.radaraddon.fleet.client.SamModels.ready(type == GroundImage.PAC2 ?
                "patriot_launcher_pac2" : "patriot_launcher_pac3_mse")))) return -1;
        drawn[slot] = true;
        return lod;
    }

    static int proxyLevel(int slot, double distance) {
        if (!pass || drawn[slot] || distance > GroundImage.RANGE) return -1;
        int skin = snapshot.appearance()[slot];
        if (skin < 0) return 2;
        int level = previous[slot] = GroundLod.choose(distance * ratio, previous[slot]);
        return (skin & 7) >= GroundImage.TOR ? vehicleLevel(distance, level) : level;
    }

    static int vehicleLevel(double distance, int level) {
        // Keep higher detail under optical zoom; no silhouette downgrade within the vehicle range.
        return distance <= 1500 ? Math.min(level, 2) : level;
    }

    public static void draw(Vec3 eye, double time, ShaderInstance shader, Matrix4f view,
                            Matrix4f projection, FrustumIntersection frustum) {
        if (!pass || snapshot == null) return;
        for (int i = 0; i < snapshot.roots().length; ++i) {
            long key = snapshot.roots()[i];
            int skin = snapshot.appearance()[i];
            float x = (float)(BlockPos.getX(key) + .5 - eye.x);
            float y = (float)(BlockPos.getY(key) - eye.y);
            float z = (float)(BlockPos.getZ(key) + .5 - eye.z);
            if (!frustum.testSphere(x, y + 3, z, 10)) continue;
            double distance = Math.sqrt(x*x + (y+1)*(y+1) + z*z);
            int lod = proxyLevel(i, distance);
            if (lod < 0) continue;
            transform.set(view).translate(x,y,z).rotateY(-(skin >> 3 & 3) * (float)Math.PI * .5f);
            GroundGeometry.draw(GroundGeometry.model(skin), skin >> 5 & 3, lod, transform, projection, shader, time);
        }
    }

    /** A healthy, original T-72 is rendered instead of, never on top of, its v6 voxel
     * representation. A damaged hull or any other blueprint keeps its exact v6 mesh. */
    public static int tank(float x, float y, float z, float halfHeight, Quaternionfc rotation,
                           int faction, int old, double distance, double time, ShaderInstance shader,
                           Matrix4f view, Matrix4f projection) {
        int lod = GroundLod.choose(distance * ratio, old);
        transform.set(view).translate(x, y - halfHeight, z).rotate(rotation);
        GroundGeometry.draw(GroundImage.T72, faction & 3, vehicleLevel(distance, lod), transform, projection, shader, time);
        return lod;
    }

    public static void end() { pass = false; }
}
