package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.fleet.FleetAimCommand;

/** HA-2: observed moving-target course translated to the existing lift/gravity kernel's body incidence. */
public final class HeliAgmAim {
    private HeliAgmAim() {}

    public static TacV direction(TacV pos, TacV velocityBpt, TacV target, TacV targetMps, double availableG) {
        if(pos==null||velocityBpt==null||target==null||targetMps==null
                ||!pos.finite()||!velocityBpt.finite()||!target.finite()||!targetMps.finite()
                ||!Double.isFinite(availableG)||availableG<=0)return null;
        TacV aim=TacPlanner.intercept(pos,Math.max(1,velocityBpt.len()*20),target,targetMps);
        TacV course=aim.sub(pos);
        double[] d=FleetAimCommand.direction(course.x,course.y,course.z,availableG);
        return d==null?null:new TacV(d[0],d[1],d[2]);
    }
}
