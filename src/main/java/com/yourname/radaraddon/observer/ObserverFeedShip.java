package com.yourname.radaraddon.observer;

/**
 * One VS hull in a replay feed (OBS-05): its shipyard bounds (ship-local block coordinates, as the client's VsPhysics.localBounds), the
 * world position of the bounds' centre and the world directions of the ship's local x, y and z axes (the recorder's pose basis). The
 * recorder uses it only for hulls its own client has not loaded. Top-level record (network field type).
 */
public record ObserverFeedShip(long shipId, double minX, double minY, double minZ, double maxX, double maxY, double maxZ,
                               double cx, double cy, double cz,
                               float xx, float xy, float xz, float yx, float yy, float yz, float zx, float zy, float zz,
                               long airframeId) {
    public static final double MAX_COORD = 30_000_000, MAX_SPAN = 4096;

    public boolean valid() {
        return shipId > 0 && airframeId>0 && ObserverTarget.finite(minX, minY, minZ) && ObserverTarget.finite(maxX, maxY, maxZ)
                && ObserverTarget.finite(cx, cy, cz) && maxX > minX && maxY > minY && maxZ > minZ
                && maxX - minX <= MAX_SPAN && maxY - minY <= MAX_SPAN && maxZ - minZ <= MAX_SPAN
                && Math.abs(minX) < 2_000_000_000 && Math.abs(maxX) < 2_000_000_000 && Math.abs(minZ) < 2_000_000_000 && Math.abs(maxZ) < 2_000_000_000
                && Math.abs(minY) < 2_000_000_000 && Math.abs(maxY) < 2_000_000_000
                && Math.abs(cx) < MAX_COORD && Math.abs(cy) < MAX_COORD && Math.abs(cz) < MAX_COORD
                && axis(xx, xy, xz) && axis(yx, yy, yz) && axis(zx, zy, zz);
    }

    private static boolean axis(float x, float y, float z) {
        double l = (double) x * x + (double) y * y + (double) z * z;
        return Double.isFinite(l) && l > 1.0e-6 && l < 10000;
    }
    public ObserverFeedShip(long shipId,double minX,double minY,double minZ,double maxX,double maxY,double maxZ,
                            double cx,double cy,double cz,float xx,float xy,float xz,float yx,float yy,float yz,float zx,float zy,float zz){
        this(shipId,minX,minY,minZ,maxX,maxY,maxZ,cx,cy,cz,xx,xy,xz,yx,yy,yz,zx,zy,zz,shipId);
    }
}
