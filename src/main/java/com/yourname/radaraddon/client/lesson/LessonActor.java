package com.yourname.radaraddon.client.lesson;

import java.util.ArrayList;
import java.util.List;

/** 思索里可移动的船/机。必须顶层类。 */
public final class LessonActor {
    public final String id;
    public final String kind;
    public final String label;
    public final List<LessonCell> voxels;
    public final float cx;
    public final float cy;
    public final float cz;
    public final float scale;
    public final float homeX;
    public final float homeY;
    public final float homeZ;
    public final float homeYaw;
    public final String motion;
    public final float endX;
    public final float endY;
    public final float endZ;
    public final float flySpeed;
    public final float orbitR;
    public final float orbitSpeed;
    public final float orbitY;
    public float x;
    public float y;
    public float z;
    public float yaw;
    public boolean shown;
    public float orbitPhase;

    public LessonActor(String id, String kind, String label, List<LessonCell> voxels,
                       float scale, float homeX, float homeY, float homeZ, float homeYaw,
                       float orbitR, float orbitSpeed, float orbitY, float orbitPhase) {
        this(id, kind, label, voxels, scale, homeX, homeY, homeZ, homeYaw,
                orbitR > 0.4f ? "orbit" : "still",
                homeX, homeY, homeZ, 0f,
                orbitR, orbitSpeed, orbitY, orbitPhase);
    }

    public LessonActor(String id, String kind, String label, List<LessonCell> voxels,
                       float scale, float homeX, float homeY, float homeZ, float homeYaw,
                       String motion, float endX, float endY, float endZ, float flySpeed,
                       float orbitR, float orbitSpeed, float orbitY, float orbitPhase) {
        this.id = id == null ? "" : id;
        this.kind = kind == null ? "surf" : kind;
        this.label = label == null ? this.id : label;
        this.voxels = voxels == null ? List.of() : new ArrayList<>(voxels);
        float sx = 0, sy = 0, sz = 0;
        int n = this.voxels.size();
        for (LessonCell c : this.voxels) {
            sx += c.x + 0.5f;
            sy += c.y + 0.5f;
            sz += c.z + 0.5f;
        }
        this.cx = n == 0 ? 0.5f : sx / n;
        this.cy = n == 0 ? 0.5f : sy / n;
        this.cz = n == 0 ? 0.5f : sz / n;
        this.scale = scale <= 0.05f ? 1f : scale;
        this.homeX = homeX;
        this.homeY = homeY;
        this.homeZ = homeZ;
        this.homeYaw = homeYaw;
        this.motion = motion == null ? "still" : motion;
        this.endX = endX;
        this.endY = endY;
        this.endZ = endZ;
        this.flySpeed = flySpeed;
        this.orbitR = orbitR;
        this.orbitSpeed = orbitSpeed;
        this.orbitY = orbitY;
        this.orbitPhase = orbitPhase;
        reset();
    }

    public static LessonActor parked(String id, String kind, String label, List<LessonCell> voxels,
                                     float scale, float x, float y, float z, float yaw) {
        return new LessonActor(id, kind, label, voxels, scale, x, y, z, yaw,
                "still", x, y, z, 0f, 0f, 0f, 0f, 0f);
    }

    public static LessonActor flyby(String id, String kind, String label, List<LessonCell> voxels,
                                    float scale, float x0, float y0, float z0, float yaw,
                                    float x1, float y1, float z1, float speed) {
        return new LessonActor(id, kind, label, voxels, scale, x0, y0, z0, yaw,
                "flyby", x1, y1, z1, speed, 0f, 0f, y0, 0f);
    }

    public static LessonActor vls(String id, String kind, String label, List<LessonCell> voxels,
                                 float scale, float x0, float y0, float z0, float yaw,
                                 float x1, float y1, float z1, float speed) {
        return new LessonActor(id, kind, label, voxels, scale, x0, y0, z0, yaw,
                "vls", x1, y1, z1, speed, 0f, 0f, y0, 0f);
    }

    public void reset() {
        x = homeX;
        y = homeY;
        z = homeZ;
        yaw = homeYaw;
        shown = false;
        orbitPhase = 0f;
    }

    public boolean air() {
        return "air".equals(kind);
    }

    public boolean own() {
        return "own".equals(kind);
    }

    public boolean friendKind() {
        return "friend".equals(kind);
    }
}
