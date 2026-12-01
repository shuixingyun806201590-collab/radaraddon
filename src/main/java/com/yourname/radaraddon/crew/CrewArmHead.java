package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.guidance.ArmPilotLock;
import com.yourname.radaraddon.guidance.EmitterWatch;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Bearing-only head using the existing ARM envelope and memory duration. No target is invented by a sight ray. */
public final class CrewArmHead {
    private List<CrewArmContact> visible=List.of();
    private CrewArmContact selected;
    private long seenAt=Long.MIN_VALUE,observedAt=Long.MIN_VALUE;
    private Vec3 origin,axis;
    public void observe(List<CrewArmContact> signals,Vec3 origin,Vec3 axis,long now) {
        if(now<observedAt||!finite(origin)||!finite(axis)||axis.lengthSqr()<1e-10) { clear();visible=List.of();this.origin=null;this.axis=null;observedAt=now;return; }
        this.origin=origin;this.axis=axis.normalize();observedAt=now;
        visible=signals.stream().filter(c->inside(c.point(),ArmPilotLock.FOV_DEG)).sorted(Comparator
            .comparingDouble((CrewArmContact c)->-c.point().subtract(origin).normalize().dot(this.axis))
            .thenComparingLong(c->c.emitter().asLong())).toList();
        if(selected==null)return;
        var current=signals.stream().filter(c->c.emitter().equals(selected.emitter())).findFirst().orElse(null);
        if(current!=null) {
            if(!selected.same(current)||!inside(current.point(),ArmPilotLock.GIMBAL_DEG)) { clear();return; }
            selected=current;seenAt=now;
        } else if(now<seenAt||now-seenAt>EmitterWatch.MEMORY_TICKS||!inside(selected.point(),ArmPilotLock.GIMBAL_DEG))clear();
    }
    public void cycle() {
        if(visible.isEmpty()) { clear();return; }
        int index=-1;for(int i=0;i<visible.size();i++)if(visible.get(i).same(selected)){index=i;break;}
        selected=visible.get((index+1)%visible.size());seenAt=observedAt;
    }
    public void clear() { selected=null;seenAt=Long.MIN_VALUE; }
    public CrewArmContact selected() { return selected; }
    public List<CrewArmContact> visible() { return visible; }
    public long seenAt() { return seenAt; }
    public int state(long now) { return !ready(now)?ArmPilotLock.NONE:seenAt==observedAt?ArmPilotLock.LOCKED:ArmPilotLock.MEMORY; }
    public boolean ready(long now) { return selected!=null&&now>=observedAt&&now-observedAt<=10&&now>=seenAt&&now-seenAt<=EmitterWatch.MEMORY_TICKS; }
    public Vec3 bearing() { return selected==null||origin==null?null:selected.point().subtract(origin).normalize(); }
    private boolean inside(Vec3 point,double angle) {
        if(!finite(point)||origin==null||axis==null)return false;
        Vec3 to=point.subtract(origin);double d=to.lengthSqr();return d>=1&&d<=ArmPilotLock.RANGE*ArmPilotLock.RANGE&&to.normalize().dot(axis)>=Math.cos(Math.toRadians(angle));
    }
    public static boolean finite(Vec3 p) { return p!=null&&Double.isFinite(p.x)&&Double.isFinite(p.y)&&Double.isFinite(p.z); }
}
