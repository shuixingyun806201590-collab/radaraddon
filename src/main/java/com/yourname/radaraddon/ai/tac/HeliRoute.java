package com.yourname.radaraddon.ai.tac;

import java.util.*;

/** Rolling coarse corridor and local 3D lattice. A new search never expands more than its budget. */
public final class HeliRoute {
    private TacV waypoint, end;
    private long refresh;
    public int expanded;
    public boolean tight, unknown, blocked;
    public void reset(){waypoint=end=null;refresh=0;tight=unknown=blocked=false;}

    public TacV next(HeliTerrain world,TacV from,TacV goal,double beam,long now,boolean retry){
        if(!retry && waypoint!=null && now<refresh && end.sub(goal).len()<12 && waypoint.sub(from).len()>5)return waypoint;
        end=goal;
        expanded=0;unknown=blocked=false;
        TacV delta=goal.sub(from),dir=delta.flat().unit();
        double dist=delta.flat().len();
        TacV side=new TacV(-dir.z,0,dir.x);
        tight=false;
        for(int i=16;i<=Math.min(dist,96);i+=16){
            TacV a=from.add(dir.scale(i));
            double left=world.height(a.x+side.x*32,a.z+side.z*32);
            double right=world.height(a.x-side.x*32,a.z-side.z*32);
            if(Math.max(left,right)>from.y-18){tight=true;break;}
        }
        TacV stop=from.add(dir.scale(Math.min(128,dist)));
        stop=new TacV(stop.x,Math.max(from.y,goal.y),stop.z);
        refresh=now+12;
        if(!retry && clear(world,from,stop,beam))return waypoint=stop;
        if(dist<1)return waypoint=stop;
        // A continuous ridge has no lateral opening. Hold the climb through replans
        // instead of progressively choosing the nearest cell along its base.
        double ridge=0;
        for(int i=2;i<=Math.min(128,dist);i+=2){
            TacV a=from.add(dir.scale(i));
            double mid=world.height(a.x,a.z);
            if(!(mid+20>from.y))continue;
            double left=world.height(a.x+side.x*27,a.z+side.z*27);
            double right=world.height(a.x-side.x*27,a.z-side.z*27);
            if(Math.min(left,right)+18>from.y)ridge=Math.max(ridge,mid+24);
        }
        if(ridge>from.y)return waypoint=new TacV(stop.x,ridge,stop.z);
        // Coarse search chooses a corridor. Refine its first leg near an obstruction.
        TacV coarse=search(world,from,stop,beam,24,44);
        TacV aim=coarse==null?stop:coarse;
        TacV fine=search(world,from,aim,beam,8,64);
        waypoint=fine!=null?fine:coarse;
        if(waypoint==null){
            blocked=true;
            waypoint=from.add(new TacV(0,unknown?0:16,0));
        }
        return waypoint;
    }

    private static TacV at(TacV origin,HeliNode n,int cell){
        return origin.add(new TacV(n.x()*cell,n.y()*12,n.z()*cell));
    }
    private TacV search(HeliTerrain w,TacV origin,TacV goal,double beam,int cell,int limit){
        PriorityQueue<HeliNode> open=new PriorityQueue<>(Comparator.comparingDouble(HeliNode::score));
        Map<Integer,Double> best=new HashMap<>();
        HeliNode first=new HeliNode(0,0,0,0,origin.sub(goal).len(),null),win=first;
        open.add(first);
        best.put(0,0.);
        while(!open.isEmpty() && limit-->0){
            HeliNode n=open.poll(); expanded++;
            TacV p=at(origin,n,cell);
            if(p.sub(goal).len()<at(origin,win,cell).sub(goal).len())win=n;
            if(n!=first && (p.sub(goal).len()<cell || clear(w,p,goal,beam))){win=n;break;}
            for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
                boolean up=dx==0 && dz==0;
                int x=n.x()+dx,y=n.y()+(up?1:0),z=n.z()+dz;
                if(Math.abs(x)>8 || Math.abs(z)>8 || y>5)continue;
                int key=x+32*z+1024*y;
                double cost=n.cost()+(up?24:Math.hypot(dx,dz)*cell);
                if(cost>=best.getOrDefault(key,Double.MAX_VALUE))continue;
                TacV q=origin.add(new TacV(x*cell,y*12,z*cell));
                if(!clear(w,p,q,beam))continue;
                best.put(key,cost);
                open.add(new HeliNode(x,y,z,cost,cost+1.16*q.sub(goal).len(),n));
            }
        }
        while(win!=first && !clear(w,origin,at(origin,win,cell),beam))win=win.parent();
        return win==first?null:at(origin,win,cell);
    }
    private boolean clear(HeliTerrain w,TacV a,TacV b,double beam){
        TacV delta=b.sub(a),f=delta.flat().unit(),side=new TacV(-f.z*beam,0,f.x*beam);
        int steps=Math.max(1,(int)Math.ceil(delta.flat().len()/3));
        for(int i=1;i<=steps;i++){
            TacV p=a.add(delta.scale(i/(double)steps));
            double h=w.strip(p,side);
            if(!Double.isFinite(h)){unknown=true;return false;}
            if(p.y-h<16)return false;
        }
        return true;
    }
}
