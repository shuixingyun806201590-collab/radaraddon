package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.deadlystrike.v2.DsActionKind;
import com.yourname.radaraddon.deadlystrike.v2.DsSituationSnapshot;
import net.minecraft.world.phys.Vec3;

/** Own telemetry, not a world-truth enemy picture. Removed on world unload. */
public final class DsJointUnit {
    public long id, team, tick;
    public boolean air, heli, damaged;
    public double damageRatio;
    public int attackAmmo, airAmmo, gunAmmo;
    public DsActionKind attack;
    public DsActionKind airAction;
    public Vec3 own;
    public DsSituationSnapshot picture;
    public boolean fresh(long now) { return now >= tick && now - tick <= 40; }
    public boolean strikeReady() { return !damaged && attack != null && attackAmmo > (air ? 0 : 1); }
    public boolean escortReady() { return air && !heli && !damaged && (airAmmo > 0 || gunAmmo > 0); }
}
