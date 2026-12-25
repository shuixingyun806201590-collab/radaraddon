package com.yourname.radaraddon.ai.ground.nav;

/** A travel order keeps its destination when a local search can only reach a partial endpoint. */
public final class GroundRoadTrip {
    public final double x,z;
    private double lastX,lastZ;
    private long lastMove=-1,retryAt;
    private int attempts;
    private boolean bypass;
    private int turn, flips;
    private long turnAt=-1;

    // Count actual changes of direction in place, not heading wraparound, traffic
    // waits or ordinary curved travel. A single uninterrupted U-turn is fine.
    private boolean rocking(GroundNavPilot p,GroundNavState state,long now){
        if(Math.abs(state.speed)>.6 || p.mode!=GroundNavPilot.FOLLOWING || p.local.blocked){
            turn=flips=0;return false;
        }
        if(now-turnAt>50)turn=flips=0;
        if(Math.abs(state.yawRate)<.10)return false;
        int sign=state.yawRate>0?1:-1;
        if(sign!=turn){
            if(turn!=0)flips++;
            turn=sign;
        }
        turnAt=now;
        return flips>=3 && now-lastMove>=24;
    }

    public GroundRoadTrip(double x,double z){this.x=x;this.z=z;}

    /** Called before the next navigation tick. A new target is always routed through the regular planner. */
    public boolean update(GroundNavPilot p,GroundNavState state,long now,boolean busy){
        double d=Math.hypot(x-state.x,z-state.z);
        if(lastMove<0 || Math.hypot(state.x-lastX,state.z-lastZ)>2){
            lastX=state.x;lastZ=state.z;lastMove=now;
            turn=flips=0;
            attempts=0;
        }
        if(busy || state.waitingForTraffic || p.mode==GroundNavPilot.SEEKING || p.mode==GroundNavPilot.IDLE){
            lastMove=now;turn=flips=0;return false;
        }
        if(bypass && (Math.hypot(p.goalX-state.x,p.goalZ-state.z)<5 || p.arrived() && !p.partial)){
            bypass=false;lastMove=now;p.goTo(x,z);return true;
        }
        if(d<=4 || now<retryAt || p.mode==GroundNavPilot.PLANNING)return false;
        boolean blocked=p.failed() || p.arrived() && p.partial;
        boolean weaving=!blocked && rocking(p,state,now);
        if(!blocked && !weaving && (now-lastMove<120 || Math.abs(state.speed)>.6))return false;
        // Keep traffic waits intact. A stationary obstacle has its own local replan and clearance rules.
        if(!blocked && p.local.blocked && !p.local.staticBlocked)return false;
        attempts++;
        turn=flips=0;
        lastMove=now;
        retryAt=now+Math.min(100,30L*attempts);
        double dx=(x-state.x)/d,dz=(z-state.z)/d;
        // Only sample known, passable road columns. Never create a shortcut through unloaded terrain.
        // Streets can be paved without being in the intercity cruise graph. Prefer
        // a reachable short leg along the current street before switching sides.
        bypass=false;
        if(attempts%3!=0){
            int side=attempts%3==1?1:-1;
            double fx=Math.sin(state.heading),fz=Math.cos(state.heading);
            double best=Double.NEGATIVE_INFINITY,bx=0,bz=0;
            double ahead=Math.max(12,Math.min(d+10,p.model.car()?36:24));
            for(double along=ahead;along>=8;along-=4)for(int k=-2;k<=2;k++){
                double offset=k*3.0;
                double px=state.x+along*dx-offset*dz,pz=state.z+along*dz+offset*dx;
                if(Math.hypot(px-p.goalX,pz-p.goalZ)<5 || Math.hypot(px-x,pz-z)<5)continue;
                if(p.map.classAt(px,pz)!=GroundCell.ROAD || p.map.clear8At(px,pz)<p.rules.clearNeed8)continue;
                double score=along-Math.abs(offset-3*side)+.1*p.map.clear8At(px,pz);
                if(!p.map.terrain.cruiseRoad(GroundNavMath.floor(px),GroundNavMath.floor(pz)))score-=6;
                if(score>best){best=score;bx=px;bz=pz;}
            }
            if(weaving || blocked || !Double.isFinite(best)){
                // A bend may require travelling across the goal bearing. Stay within
                // known cells and never steer directly: goTo validates the whole route.
                double street=Double.NEGATIVE_INFINITY;
                for(int i=0;i<12;i++){
                    double angle=i*Math.PI/6,ux=Math.sin(angle),uz=Math.cos(angle);
                    double forward=fx*ux+fz*uz,progress=dx*ux+dz*uz;
                    if(forward<-.15 || progress<-.35)continue;
                    for(int len=16;len>=8;len-=4){
                        double px=state.x+len*ux,pz=state.z+len*uz;
                        int clear=p.map.clear8At(px,pz);
                        if(clear<p.rules.clearNeed8 || p.map.classAt(px,pz)!=GroundCell.ROAD
                                || Math.hypot(px-p.goalX,pz-p.goalZ)<5 || Math.hypot(px-x,pz-z)<5)continue;
                        if(!p.map.lineClear(state.x,state.z,px,pz,p.rules.routeNeed8))continue;
                        double score=10*forward+6*progress+.12*clear+.25*len;
                        if(score>street){street=score;bx=px;bz=pz;}
                        break;
                    }
                }
                best=Math.max(best,street);
            }
            if(Double.isFinite(best)){
                bypass=true;
                refresh(p,state,dx,dz);
                p.goTo(bx,bz);return true;
            }
        }
        refresh(p,state,dx,dz);
        p.goTo(x,z);
        return true;
    }
    private void refresh(GroundNavPilot p,GroundNavState state,double dx,double dz){
        p.map.invalidate(GroundNavMath.floor(state.x+dx*6),GroundNavMath.floor(state.z+dz*6));
        p.map.invalidate(GroundNavMath.floor(x),GroundNavMath.floor(z));
    }
}
