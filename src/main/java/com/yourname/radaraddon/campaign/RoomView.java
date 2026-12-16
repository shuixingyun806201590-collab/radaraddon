package com.yourname.radaraddon.campaign;

import java.util.*;

/** Pure geometry and reservation ranking. Live block checks happen in RadioWindowWatch. */
record RoomView(RoomWindow window,boolean edge,UUID member,double fraction,double cost,double eye) {
    static RoomView offer(RoomView best,RoomQueue q,RoomWindow w,boolean edge,UUID id,
                          double x,double y,double z,double eye,double range,double tx,double ty,double tz){
        double f=w.fraction(edge,eye,tx,ty,tz);
        if(f<0)return best;
        double dx=x-w.x()-.5,dy=y-w.y(),dz=z-w.z()-.5;
        double cost=dx*dx+dy*dy+dz*dz+9*Math.abs(dy)+(edge?6:0);
        if(best!=null && cost>=best.cost)return best;
        dx=tx-w.x()-.5-(edge?w.dx():0);
        dy=ty-w.y()-eye-(edge?w.sill():0);
        dz=tz-w.z()-.5-(edge?w.dz():0);
        if(dx*dx+dy*dy+dz*dz>range*range || !q.free(id,w))return best;
        return new RoomView(w,edge,id,f,cost,eye);
    }

    // Return the first confirmed opening. A paused scan resumes past the rejected panes.
    static RoomView choose(List<RoomView> views,Map<UUID,Integer> offsets,UUID focus,
                           java.util.function.Predicate<RoomView> visible,java.util.function.BooleanSupplier budget){
        if(views.isEmpty()){offsets.remove(focus);return null;}
        views.sort(Comparator.comparingDouble(RoomView::cost));
        int index=offsets.getOrDefault(focus,0)%views.size();
        for(int i=0;i<views.size();i++){
            if(!budget.getAsBoolean()){offsets.put(focus,index);return null;}
            RoomView v=views.get(index);
            if(visible.test(v)){offsets.remove(focus);return v;}
            index=(index+1)%views.size();
        }
        offsets.remove(focus);
        return null;
    }
}
