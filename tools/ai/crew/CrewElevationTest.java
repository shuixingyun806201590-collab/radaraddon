import com.yourname.radaraddon.turret.TurretElevationAim;
import com.yourname.radaraddon.turret.TurretBearing;
import com.simibubi.create.foundation.utility.VecHelper;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** Exercises the production solver against Create's actual rotation implementation (both mirrored bearings, all yaw quadrants). */
public final class CrewElevationTest {
    public static void main(String[] args) {
        int checks=0;
        for(Direction forward:new Direction[]{Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST}) {
            Vec3 f=Vec3.atLowerCornerOf(forward.getNormal());
            for(Direction face:new Direction[]{Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST}) {
                if(face.getAxis()==forward.getAxis()) continue;
                for(int yaw=-180;yaw<=180;yaw+=15) for(int pitch=-80;pitch<=80;pitch+=10) {
                    double a=Math.toRadians(pitch);
                    Vec3 wanted=VecHelper.rotate(new Vec3(f.x*Math.cos(a),Math.sin(a),f.z*Math.cos(a)),-yaw,Direction.Axis.Y);
                    double solvedYaw=TurretBearing.wrap(TurretBearing.yawDeg(wanted.x,wanted.z)-TurretBearing.yawDeg(f.x,f.z));
                    Vec3 built=VecHelper.rotate(wanted,solvedYaw,Direction.Axis.Y);
                    double angle=TurretElevationAim.angle(f.x,f.y,f.z,built.x,built.y,built.z,face.getAxis()==Direction.Axis.X);
                    Vec3 actual=VecHelper.rotate(VecHelper.rotate(f,angle,face.getAxis()),-solvedYaw,Direction.Axis.Y);
                    if(actual.distanceTo(wanted)>.0003) throw new AssertionError(face+" / "+forward+" yaw "+yaw+" pitch "+pitch+": "+actual+" != "+wanted);
                    checks++;
                }
            }
        }
        if(TurretElevationAim.angle(0,0,-1,0,1,0,true)!=85) throw new AssertionError("up stop");
        if(TurretElevationAim.angle(0,0,-1,0,-1,0,true)!=-85) throw new AssertionError("down stop");
        System.out.println("PASS "+(checks+2)+" elevation and real Create rotation checks");
    }
}
