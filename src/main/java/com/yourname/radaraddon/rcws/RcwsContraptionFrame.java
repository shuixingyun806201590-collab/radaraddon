package com.yourname.radaraddon.rcws;

import com.yourname.radaraddon.contraption.weapon.WeaponMount;
import net.minecraft.world.phys.Vec3;

/** A captured BE uses structure-local positions. The mount owns the complete TAOV/Create/VS transform. */
public final class RcwsContraptionFrame implements RcwsAimFrame {
    private final WeaponMount mount;
    public RcwsContraptionFrame(WeaponMount mount){this.mount=mount;}
    @Override public RcwsBallistics.Vec3d dirToWorld(RcwsBallistics.Vec3d dir){return dir==null?null:v(mount.direction(mc(dir)));}
    @Override public RcwsBallistics.Vec3d dirToLocal(RcwsBallistics.Vec3d dir){return dir==null?null:v(mount.directionToBuilt(mc(dir)));}
    @Override public RcwsBallistics.Vec3d pointToWorld(RcwsBallistics.Vec3d point){return point==null?null:v(mount.localPoint(mc(point)));}
    private static Vec3 mc(RcwsBallistics.Vec3d v){return new Vec3(v.x(),v.y(),v.z());}
    private static RcwsBallistics.Vec3d v(Vec3 v){return v==null?null:new RcwsBallistics.Vec3d(v.x,v.y,v.z);}
}
