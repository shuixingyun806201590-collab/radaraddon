package com.yourname.radaraddon.client.fx;

import com.yourname.radaraddon.destruction.BackfaceFxPayload;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * One playing backface effect, kept in its domain's own frame (ship-local for a ship). Each client tick the frame is
 * re-read so the glow, ring and chips ride the ship; {@link #shift()} is how far the back point moved this tick.
 * Top-level: tick, render and particle code all hold it.
 */
@OnlyIn(Dist.CLIENT)
public final class BackfaceBurst {
    final BackfaceFxPayload payload;
    /** null = terrain (identity frame). */
    final Object ship;
    final Vec3 local, localDir, normal;
    int age;
    int flamesLeft;
    boolean lost;
    // Tick frame: world image of the back point and of the local unit axes.
    Vec3 world, previous, ex = new Vec3(1, 0, 0), ey = new Vec3(0, 1, 0), ez = new Vec3(0, 0, 1);
    // Render frame (this frame's interpolated ship transform).
    Vec3 rWorld, rx = ex, ry = ey, rz = ez;

    BackfaceBurst(BackfaceFxPayload payload, Object ship, int flames) {
        this.payload = payload;
        this.ship = ship;
        this.local = new Vec3(payload.bx(), payload.by(), payload.bz());
        Vec3 d = new Vec3(payload.dx(), payload.dy(), payload.dz());
        this.localDir = d.lengthSqr() < 1e-12 ? new Vec3(0, -1, 0) : d.normalize();
        this.normal = dominant(localDir);
        this.flamesLeft = flames;
        this.world = this.previous = this.rWorld = local;
    }

    /** The face the effect comes out of: the dominant axis of the incident direction. */
    static Vec3 dominant(Vec3 d) {
        double ax = Math.abs(d.x), ay = Math.abs(d.y), az = Math.abs(d.z);
        if (ax >= ay && ax >= az) return new Vec3(Math.signum(d.x), 0, 0);
        if (ay >= az) return new Vec3(0, Math.signum(d.y), 0);
        return new Vec3(0, 0, Math.signum(d.z));
    }

    /** Re-read the tick frame. False when the ship is gone (the effect then stops where it is). */
    boolean refresh() {
        previous = world;
        if (ship == null) return true;
        Vec3 o = VsPhysics.pointToWorld(ship, local, true);
        Vec3 x = VsPhysics.pointToWorld(ship, local.add(1, 0, 0), true);
        Vec3 y = VsPhysics.pointToWorld(ship, local.add(0, 1, 0), true);
        Vec3 z = VsPhysics.pointToWorld(ship, local.add(0, 0, 1), true);
        if (o == null || x == null || y == null || z == null) { lost = true; return false; }
        world = o; ex = x.subtract(o); ey = y.subtract(o); ez = z.subtract(o);
        if (age == 0) previous = world;
        return true;
    }

    /** Called once per rendered frame before drawing. */
    void refreshRender() {
        if (ship == null || lost) { rWorld = world; rx = ex; ry = ey; rz = ez; return; }
        Vec3 o = VsPhysics.pointToWorld(ship, local, true);
        Vec3 x = VsPhysics.pointToWorld(ship, local.add(1, 0, 0), true);
        Vec3 y = VsPhysics.pointToWorld(ship, local.add(0, 1, 0), true);
        Vec3 z = VsPhysics.pointToWorld(ship, local.add(0, 0, 1), true);
        if (o == null || x == null || y == null || z == null) { rWorld = world; rx = ex; ry = ey; rz = ez; return; }
        rWorld = o; rx = x.subtract(o); ry = y.subtract(o); rz = z.subtract(o);
    }

    public Vec3 shift() { return world.subtract(previous); }

    /** Local offset from the back point to world, tick frame. */
    public Vec3 toWorld(Vec3 offset) {
        return world.add(ex.scale(offset.x)).add(ey.scale(offset.y)).add(ez.scale(offset.z));
    }
    public Vec3 vectorToWorld(Vec3 v) {
        return ex.scale(v.x).add(ey.scale(v.y)).add(ez.scale(v.z));
    }
    /** Render-frame variant of {@link #toWorld}. */
    Vec3 toRender(double ox, double oy, double oz) {
        return rWorld.add(rx.scale(ox)).add(ry.scale(oy)).add(rz.scale(oz));
    }

    /** World point to the domain's own coordinates (shipyard for a ship). */
    public Vec3 toLocal(Vec3 w) {
        if (ship == null) return w;
        Vec3 p = w.subtract(world);
        double det = ex.dot(ey.cross(ez));
        if (Math.abs(det) < 1e-12) return w;
        return local.add(p.dot(ey.cross(ez)) / det, p.dot(ez.cross(ex)) / det, p.dot(ex.cross(ey)) / det);
    }

    public boolean onShip() { return ship != null && !lost; }
    public boolean takeFlame() { if (flamesLeft <= 0) return false; flamesLeft--; return true; }
}
