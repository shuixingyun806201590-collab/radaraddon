package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Shared atlas pass for camera-facing effects. Keep names across reloads, never stale UVs. */
final class MissileFxAtlas {
    static final ResourceLocation[] RING = frames("explosionblast", 1, 2);
    static final ResourceLocation[] LARGE = frames("explosionlarge", 1, 8);
    static final ResourceLocation[] SMALL = frames("explosionsmall", 1, 8);
    static final ResourceLocation[] YELLOW = frames("shellrackexplodepraticleyellow", 1, 6);
    static final ResourceLocation[] ORANGE = frames("shellrackexplodepraticleorange", 1, 6);
    static final ResourceLocation[] RED = frames("shellrackexplodepraticlered", 1, 6);
    static final ResourceLocation[] DUST = frames("dust_particle", 1, 12);
    static final ResourceLocation[] COLUMN = frames("newsmoke_4", 6, 45);
    static final ResourceLocation[] CROWN = frames("newtrailsmokewhite", 7, 24);
    static final ResourceLocation[] VAPOR = frames("whitetrailsmoke_2", 7, 25);
    static final ResourceLocation[] WATER = frames("waterexplosionblast", 1, 4);
    static final ResourceLocation[] FRAG = frames("shrapnel_trailsmoke_1", 6, 23);
    static final ResourceLocation SPARK = new ResourceLocation("radaraddon", "hit_spark");
    private static final ResourceLocation[] TRAIL = frames("newtrailsmokelightgray", 10, 16);
    private static final ResourceLocation FRESH = new ResourceLocation("radaraddon", "rocket_trailsmoke_1_3");
    // fleet_jet_flame.json uses retro_flame's second frame.
    private static final ResourceLocation JET = new ResourceLocation("radaraddon", "rocketmissiletrail_3_2");
    private static final ResourceLocation HOT = new ResourceLocation("radaraddon", "sparkwhite_2");

    private static ResourceLocation[] frames(String name, int first, int last) {
        var frames = new ResourceLocation[last - first + 1];
        for (int i = 0; i < frames.length; i++) frames[i] = new ResourceLocation("radaraddon", name + "_" + (first + i));
        return frames;
    }

    private TextureAtlas atlas;
    private Matrix4f mat;
    private BufferBuilder out;
    private Vec3 right, up;
    private boolean indexed;

    void begin(TextureAtlas atlas, BufferBuilder out, Matrix4f mat, Vec3 right, Vec3 up, boolean indexed) {
        this.atlas = atlas;
        this.out = out;
        this.mat = mat;
        this.right = right;
        this.up = up;
        this.indexed = indexed;
    }
    void end() {
        atlas = null;
        out = null;
        mat = null;
        right = up = null;
    }

    void ribbon(MissileTrailSegment s, int count) {
        double age = s.ageA();
        ResourceLocation name = age < 3 ? FRESH : age < 10 ? VAPOR[2]
                : age < 26 ? CROWN[3] : TRAIL[(int)Math.min(TRAIL.length - 1, (age - 26) / 10)];
        var sprite = atlas.getSprite(name);
        MissileTrailMesh.texture(out, mat, s, count, indexed, sprite.getU0(), sprite.getU1(), sprite.getV0(), sprite.getV1());
    }

    void jet(Vec3 head, Vec3 delta, double distance, double length, float opacity) {
        double dx = -delta.dot(right), dy = -delta.dot(up);
        double scale = length * .36 / delta.length();
        double w = Math.max(.19, distance * .00175);
        double h = Math.max(w, Math.sqrt(dx * dx + dy * dy) * scale);
        double x = head.x - delta.x * scale, y = head.y - delta.y * scale, z = head.z - delta.z * scale;
        sprite(JET, x, y, z, w * 1.4, h, Math.atan2(-dx, dy), 1, .82, .58, opacity * .87);
        sprite(HOT, head.x, head.y, head.z, w * 3.2, w * 3.2, 0, 1, 1, .9, opacity);
    }

    // Project radial streaks in the camera plane so side-on views retain the burst.
    void streak(ResourceLocation smoke, double x, double y, double z, double angle,
                double radius, double reach, double opacity) {
        double dx = Math.cos(angle) * reach, dy = Math.sin(angle) * reach;
        x += right.x * dx + up.x * dy;
        y += right.y * dx + up.y * dy;
        z += right.z * dx + up.z * dy;
        if (smoke != null) sprite(smoke, x,y,z, .56*radius,.14*radius,angle, 1,.9,.7,.61*opacity);
        sprite(SPARK, x,y,z, .45*radius,.073*radius,angle, 1,.77,.41,opacity);
    }

    void sprite(ResourceLocation name, double x, double y, double z, double width, double height,
                double angle, double red, double green, double blue, double opacity) {
        if (opacity < .004) return;
        var sprite = atlas.getSprite(name);
        double c = Math.cos(angle), s = Math.sin(angle);
        double xx = (right.x * c + up.x * s) * width, xy = (right.y * c + up.y * s) * width;
        double xz = (right.z * c + up.z * s) * width;
        double yx = (up.x * c - right.x * s) * height, yy = (up.y * c - right.y * s) * height;
        double yz = (up.z * c - right.z * s) * height;
        for (int i = 0; i < (indexed ? 4 : 6); i++) {
            int corner = indexed || i < 3 ? i : i == 3 ? 0 : i == 4 ? 2 : 3;
            int a = (corner == 0 || corner == 3) ? -1 : 1, b = corner < 2 ? -1 : 1;
            double px = x + a * xx + b * yx, py = y + a * xy + b * yy, pz = z + a * xz + b * yz;
            double k = MissileTrailMesh.rayScale(px, py, pz);
            out.vertex(mat, (float)(px * k), (float)(py * k), (float)(pz * k))
                    .uv(a < 0 ? sprite.getU0() : sprite.getU1(), b < 0 ? sprite.getV1() : sprite.getV0())
                    .color((float)red, (float)green, (float)blue, (float)opacity).endVertex();
        }
    }
}
