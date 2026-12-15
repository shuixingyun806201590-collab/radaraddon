package com.yourname.radaraddon.ai.coordination;

import java.util.*;

/** The drag is the front edge from left to right. A step is measured in hundredths of a block. */
public final class RadioMoves {
    private RadioMoves(){}
    public static List<RegionGoal> line(int x,int z,int dx,int dz,List<Integer> sizes){
        double length=Math.hypot(dx,dz);
        if(length<1 || length>192 || sizes.isEmpty() || sizes.size()>RegionTask.MAX_GROUPS)return List.of();
        int n=0;
        for(int size:sizes){if(size<1 || size>5)return List.of();n+=size;}
        double stride=Math.max(2,Math.min(6,length/Math.max(1,n-1)));
        int sx=(int)Math.round(100*stride*dx/length),sz=(int)Math.round(100*stride*dz/length);
        List<RegionGoal> result=new ArrayList<>();
        double first=0;
        for(int size:sizes){
            double mid=(first+(size-1)*.5)/100;
            result.add(new RegionGoal(x+(int)Math.round(mid*sx),z+(int)Math.round(mid*sz),-1,-1,sx,sz));
            first+=size;
        }
        return result;
    }
    public static boolean pending(RegionGoal goal,int slot,int count,double x,double z){
        if(!goal.line())return goal.distance(x,z)>18;
        return Math.hypot(x-goal.slotX(slot,count),z-goal.slotZ(slot,count))>1.6;
    }
    public static boolean matches(RegionTask t,String id,long version){
        return t!=null && t.individual && t.id.toString().equals(id) && t.version==version;
    }
    public static boolean edit(RegionTask t,String op,int index,int x,int z){
        if(!t.individual || index<0 || index>t.queue.size() || t.queue.size()!=t.modes.size())return false;
        if(index==0){
            if(op.equals("place"))t.move(t.goal.shift(x,z),t.order);
            else if(op.equals("omit") && !t.queue.isEmpty())t.complete(true,false,()->null);
            else return false;
            return true;
        }
        List<RegionGoal> points=new ArrayList<>(t.queue);
        List<Integer> modes=new ArrayList<>(t.modes);
        int at=index-1;
        if(op.equals("place"))points.set(at,points.get(at).shift(x,z));
        else if(op.equals("omit")){points.remove(at);modes.remove(at);}
        else if(op.equals("earlier") && at>0){Collections.swap(points,at,at-1);Collections.swap(modes,at,at-1);}
        else return false;
        t.queue.clear();t.queue.addAll(points);t.modes.clear();t.modes.addAll(modes);
        t.version++;
        return true;
    }
}
