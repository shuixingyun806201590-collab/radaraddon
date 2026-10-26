package com.yourname.radaraddon.campaign.client;

/**
 * Per-frame articulation of a vehicle mesh by node name (art node names: Tor combat_module / search_radar /
 * tracking_radar / missile_1..8, Gepard turret / search_radar / gun_left / gun_right / tracking_radar,
 * T-72 turret / gun). Yaw is relative to the hull, pitch is above the horizon. Top-level class (render path).
 */
public final class VehiclePose {
    public static final VehiclePose REST = new VehiclePose(0, 0, 0, -1);

    final float turretYaw, gunPitch, radarSpin;
    final int mask;
    /** Barrel run-back along the bore while firing (Gepard gun_left / gun_right), blocks. */
    final float recoilLeft, recoilRight;
    /** Rigged moves (null for the campaign vehicles): node names and {dx, dy, dz, rotZ deg} per name. */
    final String[] moveNames;
    final float[] moves;

    public VehiclePose(float turretYaw, float gunPitch, float radarSpin, int mask) {
        this(turretYaw, gunPitch, radarSpin, mask, 0f, 0f);
    }

    public VehiclePose(float turretYaw, float gunPitch, float radarSpin, int mask, float recoilLeft, float recoilRight) {
        this(turretYaw, gunPitch, radarSpin, mask, recoilLeft, recoilRight, null, null);
    }

    /**
     * Rigged art (BL-1 boarding ladder): node names[i] moves by moves[4i..4i+2] (model space, inside its parent's move) and
     * turns moves[4i+3] degrees about the model Z axis through its pivot.
     */
    public VehiclePose(String[] names, float[] moves) {
        this(0, 0, 0, -1, 0, 0, names, moves);
    }

    private VehiclePose(float turretYaw, float gunPitch, float radarSpin, int mask, float recoilLeft, float recoilRight, String[] names, float[] moves) {
        this.turretYaw = turretYaw;
        this.gunPitch = gunPitch;
        this.radarSpin = radarSpin;
        this.mask = mask;
        this.recoilLeft = recoilLeft;
        this.recoilRight = recoilRight;
        this.moveNames = names;
        this.moves = moves;
    }

    /** Index of the node's rigged move, -1 when it has none. */
    int move(String name) {
        if (moveNames == null) return -1;
        for (int i = 0; i < moveNames.length; i++) if (moveNames[i].equals(name)) return i;
        return -1;
    }

    float recoil(String name) {
        return name.equals("gun_left") ? recoilLeft : name.equals("gun_right") ? recoilRight : 0f;
    }

    float yaw(String name) {
        if (name.equals("turret") || name.equals("combat_module")) return turretYaw;
        if (name.equals("search_radar")) return radarSpin;
        return 0;
    }

    float pitch(String name) {
        if (name.equals("gun") || name.equals("gun_left") || name.equals("gun_right") || name.equals("tracking_radar")) return gunPitch;
        return 0;
    }

    /** Fired Tor rounds leave their cell empty. */
    boolean hidden(String name) {
        if (mask == -1 || !name.startsWith("missile_")) return false;
        try {
            int cell = Integer.parseInt(name.substring(8)) - 1;
            return cell >= 0 && cell < 31 && (mask & (1 << cell)) == 0;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
