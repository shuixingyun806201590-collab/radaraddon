package com.yourname.radaraddon.sensor;

/** Dynamic scatterer. Pose is world meters at {@link #gameTime}; query extrapolates ≤250ms. */
public final class SensorBody {
    public final long id;
    public final double x, y, z;
    public final double vx, vy, vz;
    public final double dx, dy, dz;
    public final long gameTime;
    public final SensorFace[] faces;
    public final boolean friend;
    public final boolean decoy;
    public final boolean ghost;
    public final double volume;
    public final String type;
    /** 0 = unset. Kernel treats matching {@link RadarQuery#ownIff} as friend when iff-in-snapshot is on. */
    public final int iffCode;
    /** 船头水平前向。都接近 0 时没有回波圈朝向。 */
    public final float bowX, bowZ;
    /** 甲板法向。回波圈跟着船体转。 */
    public final float upX, upY, upZ;

    public SensorBody(long id, double x, double y, double z, double vx, double vy, double vz,
                      double dx, double dy, double dz, long gameTime, SensorFace[] faces,
                      boolean friend, boolean decoy, boolean ghost, String type) {
        this(id, x, y, z, vx, vy, vz, dx, dy, dz, gameTime, faces, friend, decoy, ghost, type, 0);
    }

    public SensorBody(long id, double x, double y, double z, double vx, double vy, double vz,
                      double dx, double dy, double dz, long gameTime, SensorFace[] faces,
                      boolean friend, boolean decoy, boolean ghost, String type, int iffCode) {
        this(id, x, y, z, vx, vy, vz, dx, dy, dz, gameTime, faces, friend, decoy, ghost, type, iffCode,
                0f, 0f, 0f, 1f, 0f);
    }

    public SensorBody(long id, double x, double y, double z, double vx, double vy, double vz,
                      double dx, double dy, double dz, long gameTime, SensorFace[] faces,
                      boolean friend, boolean decoy, boolean ghost, String type, int iffCode,
                      float bowX, float bowZ, float upX, float upY, float upZ) {
        this.id = id;
        this.x = x;
        this.y = y;
        this.z = z;
        this.vx = vx;
        this.vy = vy;
        this.vz = vz;
        this.dx = Math.max(1.0, dx);
        this.dy = Math.max(1.0, dy);
        this.dz = Math.max(1.0, dz);
        this.gameTime = gameTime;
        this.faces = faces != null && faces.length > 0 ? faces : SensorAabbFaces.box(this.dx, this.dy, this.dz);
        this.friend = friend;
        this.decoy = decoy;
        this.ghost = ghost;
        this.volume = this.dx * this.dy * this.dz;
        this.type = type != null ? type : SensorAabbFaces.classify(Math.max(this.dx, Math.max(this.dy, this.dz)));
        this.iffCode = iffCode;
        this.bowX = bowX;
        this.bowZ = bowZ;
        this.upX = upX;
        this.upY = upY;
        this.upZ = upZ;
    }

    public double maxDim() {
        return Math.max(dx, Math.max(dy, dz));
    }
}
