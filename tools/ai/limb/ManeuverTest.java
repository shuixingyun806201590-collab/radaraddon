import com.yourname.radaraddon.limb.LimbManeuver;
import com.yourname.radaraddon.limb.core.CoreCommand;
import static com.yourname.radaraddon.limb.LimbTentacleWheel.*;
public class ManeuverTest {
	public static void main(String[] args) {
		for (int aim=AIM_NONE;aim<=AIM_SHIP;aim++) {
			for (int hold=HOLD_NONE;hold<=HOLD_SHIP;hold++) {
				int action=quick(aim,hold);
				assert offered(action,aim,hold) && !offered(GUIDE,aim,hold);
				if (hold!=HOLD_NONE) assert action==RELEASE;
				else if (aim==AIM_MOB) assert action==GRAB;
				else if (aim==AIM_SHIP) assert action==LIFT_SHIP;
				else assert action==RETRACT;
			}
		}
		LimbManeuver m=new LimbManeuver();
		CoreCommand c=new CoreCommand();
		m.update(c,1,0,0); assert c.speed==5;
		m.update(c,9,1,5); assert c.speed>0 && c.side>0 && Math.hypot(c.speed,c.side)<=5;
		m.update(c,1,2,5);
		m.update(c,9,3,5); assert c.dash && c.side>5;
		m.update(c,2,4,5); assert c.brake && !c.dash && c.speed==0;
		m.update(c,2,20,0); assert c.brake;
		m.update(c,0,21,0);
		m.update(c,2,22,0); assert !c.brake && c.speed<0;
		m.update(c,3,23,0); assert c.low && c.speed==0;
		m.update(c,0,24,0);
		m.update(c,36,25,0); assert c.side==-7 && !c.dash;
		m.update(c,0,26,0);
		m.update(c,4,27,0); assert c.side==-9 && c.dash;
		m.update(c,0,41,0); assert !c.dash && c.side==0;
		System.out.println("maneuver keys passed");
	}
}
