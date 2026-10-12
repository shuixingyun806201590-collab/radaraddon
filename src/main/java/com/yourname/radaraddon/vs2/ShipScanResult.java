package com.yourname.radaraddon.vs2;

import net.minecraft.world.phys.Vec3;

public class ShipScanResult {
    public final long shipId;
    public final Vec3 center;
    public final Vec3 velocity;
    public final double dx, dy, dz;
    public final double volume;
    public final double maxDim;
    public final double distance;
    public final String targetType;
    /** 与本舰 IFF 码相同 → 友军着色 */
    public final boolean iffFriend;

    public ShipScanResult(long shipId, Vec3 center, Vec3 velocity, double dx, double dy, double dz, double distance) {
        this(shipId, center, velocity, dx, dy, dz, dx * dy * dz, Math.max(dx, Math.max(dy, dz)), distance, null, false);
    }

    public ShipScanResult(long shipId, Vec3 center, Vec3 velocity, double dx, double dy, double dz,
                          double volume, double maxDim, double distance, String targetType) {
        this(shipId, center, velocity, dx, dy, dz, volume, maxDim, distance, targetType, false);
    }

    public ShipScanResult(long shipId, Vec3 center, Vec3 velocity, double dx, double dy, double dz,
                          double volume, double maxDim, double distance, String targetType, boolean iffFriend) {
        this.shipId = shipId;
        this.center = center;
        this.velocity = velocity != null ? velocity : Vec3.ZERO;
        this.dx = dx;
        this.dy = dy;
        this.dz = dz;
        this.volume = volume;
        this.maxDim = maxDim;
        this.distance = distance;
        this.targetType = targetType != null ? targetType : classify(maxDim);
        this.iffFriend = iffFriend;
    }

    public ShipScanResult withIff(boolean friend) {
        if (this.iffFriend == friend) return this;
        return new ShipScanResult(shipId, center, velocity, dx, dy, dz, volume, maxDim, distance, targetType, friend);
    }

    private static String classify(double size) {
        if (size < 30) return "小型目标";
        if (size < 80) return "中型目标";
        return "大型目标";
    }

    public int getColor() {
        if (iffFriend) return 0xFF44AAFF;
        return switch (targetType) {
            case "小型目标" -> 0xFF00FF00;
            case "中型目标" -> 0xFFFFFF00;
            case "大型目标" -> 0xFFFF0000;
            default -> 0xFFFFFFFF;
        };
    }

    public String typeCode() {
        if (iffFriend) return "FND";
        return switch (targetType) {
            case "小型目标" -> "SML";
            case "中型目标" -> "MED";
            case "大型目标" -> "LRG";
            default -> "UNK";
        };
    }

    /** 战术列表行：T01 025° 197m MED  CRS/SPD */
    public String getTacListText(Vec3 radarPos, boolean useNm, int trackIndex1Based) {
        double brg = radarPos != null ? bearingFrom(radarPos) : 0;
        String rng = useNm ? String.format("%.1fNM", distance / 1850.0) : String.format("%.0fm", distance);
        double spd = Math.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);
        return String.format("T%02d %03.0f° %s %s %03.0f° %.1f",
                trackIndex1Based, brg, rng, typeCode(), courseDeg(), spd);
    }

    /** 右侧详情第二行 */
    public String getTacDetailLine(Vec3 radarPos) {
        return String.format("#%d  ALT%.0f  VOL%.0f  %s",
                shipId, center.y, volume, iffFriend ? "FRIEND" : "HOSTILE");
    }

    public String getSimpleText() {
        return String.format("%s  %.0fm", typeCode(), distance);
    }

    public String getDetailedText() {
        return String.format("#%d %s %.0fm ALT%.0f", shipId, typeCode(), distance, center.y);
    }

    public String getSpeedText() {
        double speed = Math.sqrt(velocity.x * velocity.x + velocity.y * velocity.y + velocity.z * velocity.z);
        return String.format("%.1fm/s", speed);
    }

    public double courseDeg() {
        if (velocity.lengthSqr() < 1e-6) return 0;
        double a = Math.toDegrees(Math.atan2(velocity.z, velocity.x));
        if (a < 0) a += 360;
        return a;
    }

    public double bearingFrom(Vec3 origin) {
        double a = Math.toDegrees(Math.atan2(center.z - origin.z, center.x - origin.x));
        if (a < 0) a += 360;
        return a;
    }
}
