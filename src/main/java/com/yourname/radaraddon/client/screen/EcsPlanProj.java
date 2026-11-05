package com.yourname.radaraddon.client.screen;

/**
 * ECS-UI deployment plan projection: console-relative world (x, z) to screen. The view may be rotated: (ux, uz) is the world
 * direction drawn to the right, (vx, vz) = (-uz, ux) the one drawn down; north-up is u = (1, 0). Top-level class.
 */
final class EcsPlanProj {
    final int x, y, w, h;
    final double cx, cz, scale, ux, uz, vx, vz;

    EcsPlanProj(int x, int y, int w, int h, double cx, double cz, double scale, double ux, double uz) {
        double l = Math.hypot(ux, uz);
        if (!(l > 1e-9)) { ux = 1; uz = 0; l = 1; }
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.cx = cx;
        this.cz = cz;
        this.scale = scale;
        this.ux = ux / l;
        this.uz = uz / l;
        this.vx = -this.uz;
        this.vz = this.ux;
    }

    /** View-frame coordinates (right, down) of a world point relative to the view centre, in blocks. */
    double right(double wx, double wz) {
        return (wx - cx) * ux + (wz - cz) * uz;
    }

    double down(double wx, double wz) {
        return (wx - cx) * vx + (wz - cz) * vz;
    }

    int sx(double wx, double wz) {
        return x + w / 2 + (int) Math.round(right(wx, wz) * scale);
    }

    int sy(double wx, double wz) {
        return y + h / 2 + (int) Math.round(down(wx, wz) * scale);
    }

    /** Screen direction of a world direction (unnormalised): right and down components. */
    double dirRight(double dx, double dz) {
        return dx * ux + dz * uz;
    }

    double dirDown(double dx, double dz) {
        return dx * vx + dz * vz;
    }

    double wx(double px, double py) {
        double r = (px - x - w / 2.0) / scale, d = (py - y - h / 2.0) / scale;
        return cx + r * ux + d * vx;
    }

    double wz(double px, double py) {
        double r = (px - x - w / 2.0) / scale, d = (py - y - h / 2.0) / scale;
        return cz + r * uz + d * vz;
    }
}
