package com.yourname.radaraddon.ai.ground.nav;

/** A travel order keeps its destination when a local search can only reach a partial endpoint. */
public final class GroundRoadTrip {
    public final double x,z;
    private double lastX,lastZ;
    private long lastMove=-1,retryAt;
    private int attempts;
    private boolean bypass;

    public GroundRoadTrip(double x,double z){this.x=x;this.z=z;}

    /** Called before the next navigation tick. A new target is always routed through the regular planner. */
    public boolean update(GroundNavPilot p,GroundNavState state,long now,boolean busy){
        double d=Math.hypot(x-state.x,z-state.z);
        if(lastMove<0 || Math.hypot(state.x-lastX,state.z-lastZ)>2){
            lastX=state.x;lastZ=state.z;lastMove=now;
        }
        if(busy || p.mode==GroundNavPilot.SEEKING || p.mode==GroundNavPilot.IDLE){
            lastMove=now;return false;
        }
        if(bypass && (Math.hypot(p.goalX-state.x,p.goalZ-state.z)<5 || p.arrived() && !p.partial)){
            bypass=false;lastMove=now;p.goTo(x,z);return true;
        }
        if(d<=4 || now<retryAt || p.mode==GroundNavPilot.PLANNING)return false;
        boolean blocked=p.failed() || p.arrived() && p.partial;
        if(!blocked && (now-lastMove<120 || Math.abs(state.speed)>.6))return false;
        // Keep traffic waits intact. A stationary obstacle has its own local replan and clearance rules.
        if(!blocked && p.local.blocked && !p.local.staticBlocked)return false;
        attempts++;
        lastMove=now;
        retryAt=now+Math.min(80,10L*attempts);
        double dx=(x-state.x)/d,dz=(z-state.z)/d;
        // Only sample known, passable road columns. Never create a shortcut through unloaded terrain.
        // Alternate sides and try the original destination again after two attempts.
        bypass=false;
        if(attempts%3!=0){
            int side=attempts%3==1?1:-1;
            double best=Double.NEGATIVE_INFINITY,bx=0,bz=0;
            double ahead=Math.max(12,Math.min(d+10,p.model.car()?36:24));
            for(double along=ahead;along>=8;along-=4)for(int k=-2;k<=2;k++){
                double offset=k*3.0;
                double px=state.x+along*dx-offset*dz,pz=state.z+along*dz+offset*dx;
                if(Math.hypot(px-p.goalX,pz-p.goalZ)<5 || Math.hypot(px-x,pz-z)<5)continue;
                if(p.map.classAt(px,pz)!=GroundCell.ROAD || p.map.clear8At(px,pz)<p.rules.clearNeed8)continue;
                if(!p.map.terrain.cruiseRoad(GroundNavMath.floor(px),GroundNavMath.floor(pz)))continue;
                double score=along-Math.abs(offset-3*side)+.1*p.map.clear8At(px,pz);
                if(score>best){best=score;bx=px;bz=pz;}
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
