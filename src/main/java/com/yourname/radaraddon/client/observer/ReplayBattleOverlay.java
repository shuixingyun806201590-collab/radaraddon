package com.yourname.radaraddon.client.observer;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.yourname.radaraddon.client.observer.replay.ReplayBattleTimeline;
import com.yourname.radaraddon.observer.ReplayCombatEvent;
import java.util.Map;
import org.joml.Matrix4f;
import org.joml.Vector3d;

/** Replay-only draw calls. Uses the scene's line batch, projection and floating world origin. */
final class ReplayBattleOverlay {
    private ReplayBattleOverlay() {}
    static void draw(BufferBuilder buffer,Matrix4f view,Vector3d origin,Map<Long,ReplayScreenPose> poses,
                     ReplayBattleTimeline timeline,long time,double cameraRange) {
        int lines=0;
        for(var lock:timeline.locks()){
            if(lines>=128)break;
            var source=poses.get(lock.sourceShip());
            var target=poses.get(lock.targetShip());
            if(target==null||source==null&&lock.sourceShip()>0)continue;
            var from=source==null?new Vector3d(lock.sourceX(),lock.sourceY(),lock.sourceZ()):source.position();
            dashed(buffer,view,origin,from,target.position(),time);
            lines++;
        }
        for(var e:timeline.effects()){
            boolean destroyed=e.kind()==ReplayCombatEvent.DESTROYED;
            double t=(time-e.timeMillis())/(double)(destroyed?ReplayBattleTimeline.LOSS_MS:ReplayBattleTimeline.HIT_MS);
            double x=e.x()-origin.x,y=e.y()-origin.y,z=e.z()-origin.z;
            // A readable angular size at tactical zoom, still anchored to the recorded hit point.
            double scale=Math.max(3,Math.min(300,cameraRange*.012));
            float alpha=(float)Math.max(0,1-t*t);
            double r=scale*(destroyed?2.8:1.15)*(.18+Math.sqrt(t));
            ring(buffer,view,x,y,z,r,alpha,destroyed);
            int seed=Long.hashCode(e.targetShip())^java.util.Objects.hashCode(e.munition());
            double phase=(seed&0xffff)*(2*Math.PI/65536);
            int n=destroyed?14:7;
            for(int i=0;i<n;i++){
                double a=phase+i*2.3999632297;
                double dy=1-2*(i+.5)/n,h=Math.sqrt(1-dy*dy);
                double dx=Math.cos(a)*h*r,dz=Math.sin(a)*h*r;
                segment(buffer,view,x+.72*dx,y+.72*dy*r,z+.72*dz,x+1.38*dx,y+1.38*dy*r,z+1.38*dz,1,.87f,.45f,alpha);
            }
        }
    }
    private static void dashed(BufferBuilder buffer,Matrix4f view,Vector3d origin,Vector3d from,Vector3d to,long time){
        double dx=to.x-from.x,dy=to.y-from.y,dz=to.z-from.z;
        double length=Math.sqrt(dx*dx+dy*dy+dz*dz);
        if(length<.1)return;
        double step=1.0/Math.max(5,Math.min(40,(int)(length/30)));
        double x=from.x-origin.x,y=from.y-origin.y,z=from.z-origin.z;
        double phase=(time%900)/900.0;
        for(double p=(phase-1)*step;p<1;p+=step){
            double a=Math.max(0,p),b=Math.min(1,p+.59*step);
            if(b>a)segment(buffer,view,x+dx*a,y+dy*a,z+dz*a,x+dx*b,y+dy*b,z+dz*b,.25f,1,.44f,.96f);
        }
    }
    private static void ring(BufferBuilder b,Matrix4f v,double x,double y,double z,double r,float alpha,boolean loss){
        for(int i=0;i<24;i++){
            double a=Math.PI*i/12,c=Math.PI*(i+1)/12;
            double ax=r*Math.cos(a),ay=r*Math.sin(a),cx=r*Math.cos(c),cy=r*Math.sin(c);
            segment(b,v,x+ax,y,z+ay,x+cx,y,z+cy,1,.8f,.35f,alpha);
            segment(b,v,x+ax,y+ay,z,x+cx,y+cy,z,1,.94f,.72f,alpha*.9f);
            if(loss)segment(b,v,x,y+ax,z+ay,x,y+cx,z+cy,1,.68f,.26f,alpha);
        }
    }
    private static void segment(BufferBuilder b,Matrix4f v,double x,double y,double z,double x2,double y2,double z2,
                                float red,float green,float blue,float alpha){
        b.vertex(v,(float)x,(float)y,(float)z).color(red,green,blue,alpha).endVertex();
        b.vertex(v,(float)x2,(float)y2,(float)z2).color(red,green,blue,alpha).endVertex();
    }
}
