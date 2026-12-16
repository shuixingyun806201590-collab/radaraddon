package com.yourname.radaraddon.client;

import com.mojang.math.Axis;
import com.yourname.radaraddon.limb.core.*;
import net.minecraft.client.gui.GuiGraphics;

/** Orbit camera in a private, orthographic test space. Never queries a level. */
final class LimbStageView {
    double az=.57, pitch=.48, zoom=1;
    double scale;
    boolean solo,models=true,sketch;
    int point=-1;
    double[] cursor(CoreLeg l,double mx,double my){
        var hip=state.toWorld(l.hip);
        return new double[]{(mx-x(hip))/scale,(y(hip)-my)/scale};
    }
    void thumbnail(GuiGraphics g,CorePose pose,CoreLeg l,int left,int top,int w,int h){
        int px=left+3,py=top+h/4;
        double unit=Math.min(w-5,h*.72)/l.length;
        for(int i=1;i<pose.points.length;i++){
            var b=pose.points[i];
            double outward=(b[0]-l.hip[0])*l.fwd[0]+(b[2]-l.hip[2])*l.fwd[2];
            int bx=left+3+(int)Math.round(unit*outward);
            int by=top+h/4-(int)Math.round(unit*(b[1]-l.hip[1]));
            g.pose().pushPose();
            g.pose().translate(px,py,0);
            g.pose().mulPose(Axis.ZP.rotation((float)Math.atan2(by-py,bx-px)));
            g.fill(0,0,(int)Math.ceil(Math.hypot(bx-px,by-py)),1,0xffb8e8c0);
            g.pose().popPose();
            g.fill(px-1,py-1,px+2,py+2,0xff3cff6a);
            px=bx;py=by;
        }
    }
    LimbStudioModel model;
    private double[] focus;
    void home(CoreLeg leg){
        zoom=1;
        az=solo?Math.atan2(-leg.fwd[2],leg.fwd[0]):.57;
        pitch=solo?.12:.48;
    }
    double outward(CoreLeg leg){
        double[] f=state.dirToWorld(leg.fwd);
        double projected=f[0]*Math.cos(az)-f[2]*Math.sin(az);
        return Math.abs(projected)<.3?1:projected;
    }
    private int cx,cy;
    private double pivotX,pivotY,initialAngle,sign;
    private boolean rotate;
    void startBend(CorePose pose,CoreLeg leg,int j,double mx,double my){
        rotate=false;
        if(pose==null)return;
        var p=state.toWorld(pose.points[j]);
        pivotX=x(p);pivotY=y(p);
        sign=Math.signum(outward(leg));
        initialAngle=Math.atan2(my-pivotY,mx-pivotX);
        rotate=Math.hypot(mx-pivotX,my-pivotY)>6;
    }
    double bendChange(double x,double y,double dx,double dy){
        if(!rotate)return sign*dx-dy;
        double delta=initialAngle-Math.atan2(y-pivotY,x-pivotX);
        return sign*Math.toDegrees(Math.atan2(Math.sin(delta),Math.cos(delta)));
    }
    private CoreState state;
    int hitLeg=-1,hitJoint=-1;
    private int x(double[] v){
        double a=v[0]-focus[0],b=v[2]-focus[2];
        return cx+(int)Math.round(scale*(a*Math.cos(az)-b*Math.sin(az)));
    }
    private int y(double[] v){
        double a=v[0]-focus[0],b=v[2]-focus[2];
        return cy+(int)Math.round(scale*((a*Math.sin(az)+b*Math.cos(az))*Math.sin(pitch)-(v[1]-focus[1])*Math.cos(pitch)));
    }
    private void line(GuiGraphics g,double[] a,double[] b,int color,int w){
        int px=x(a),py=y(a),dx=x(b)-px,dy=y(b)-py;
        g.pose().pushPose();
        g.pose().translate(px,py,0);
        g.pose().mulPose(Axis.ZP.rotation((float)Math.atan2(dy,dx)));
        g.fill(0,-w/2,Math.max(1,(int)Math.ceil(Math.hypot(dx,dy))),w-w/2,color);
        g.pose().popPose();
    }
    void draw(GuiGraphics g,GaitStage sim,int left,int top,int right,int bottom,int selected,int joint,int mx,int my,boolean trails){
        var plan=sim.plan;
        state=sim.body; cx=(left+right)/2; cy=top+(bottom-top)*2/5;
        double r=3;
        for(var leg:plan.legs) r=Math.max(r,leg.length+Math.hypot(leg.hip[0]-state.comB[0],leg.hip[2]-state.comB[2]));
        scale=zoom*Math.min(right-left,bottom-top)/(1.85*r);
        focus=state.p;
        if(solo){
            CoreLeg l=plan.legs[selected];
            double[] mid=l.neutral();
            for(int k=0;k<3;k++)mid[k]=(mid[k]+l.hip[k])*.5;
            if(sketch){
                az=Math.atan2(-l.fwd[2],l.fwd[0]); pitch=0;
                mid=new double[]{l.hip[0]+.34*l.length*l.fwd[0],l.hip[1]-.33*l.length,l.hip[2]+.34*l.length*l.fwd[2]};
            }
            focus=state.toWorld(mid);
            cy=(top+bottom)/2;
            scale=zoom*Math.min(right-left,bottom-top)/(1.4*l.length);
        }
        g.enableScissor(left,top,right,bottom);
        g.fill(left,top,right,bottom,0xff030806);
        int bx=(int)Math.floor(state.p[0]),bz=(int)Math.floor(state.p[2]);
        int n=Math.min(16,(int)Math.ceil(r+3));
        if(!solo)for(int i=-n;i<=n;i++)for(int j=-n;j<=n;j++){
            int x=bx+i,z=bz+j;
            double h=sim.top(x,z);
            if(h==sim.top(x-1,z) && h==sim.top(x,z-1) && i%2!=0 && j%2!=0)continue;
            double[] a={x,h,z};
            if(i%2==0 || h!=sim.top(x-1,z))line(g,a,new double[]{x,h,z+1},h!=sim.top(x-1,z)?0xff356040:0xff102a18,1);
            if(j%2==0 || h!=sim.top(x,z-1))line(g,a,new double[]{x+1,h,z},h!=sim.top(x,z-1)?0xff356040:0xff102a18,1);
        }
        if(solo){
            var leg=plan.legs[selected];
            var at=state.toWorld(leg.hip);
            g.fill(x(at),top,x(at)+1,bottom,0xff14351e);
            int floor=y(state.toWorld(sketch && plan.poses[selected]!=null?plan.poses[selected].foot:plan.home(selected)));
            g.fill(left,floor,right,floor+1,0xff265935);
        }
        if(models && model!=null)model.draw(g,sim,solo?selected:-1,cx,cy,scale,az,pitch,focus);
        g.pose().pushPose();
        g.pose().translate(0,0,460);
        hitLeg=hitJoint=point=-1;
        int best=82;
        for(int i=0;i<plan.n;i++){
            if(solo && i!=selected)continue;
            var pose=plan.poses[i];
            double[] hip=state.toWorld(plan.legs[i].hip);
            if(!solo && (!models || model==null || model.empty()))line(g,state.p,hip,0xff446b52,5);
            if(pose==null)continue;
            if(trails)for(var v:sim.trail[i])if(v!=null)g.fill(x(v)-1,y(v)-1,x(v)+1,y(v)+1,i==selected?0xfff4be65:0xff386f82);
            double[] a=hip;
            for(int j=0;j<pose.pitch.length;j++){
                double[] b=state.toWorld(pose.points[j+1]);
                if(!models || model==null || !model.segment(i,j)){
                    line(g,a,b,0xff061016,6);
                    line(g,a,b,i==selected?0xff3cff6a:0xff749380,3);
                }else if(i==selected)line(g,a,b,0xbb3cff6a,1);
                int px=x(a),py=y(a);
                boolean on=i==selected && j==joint;
                int size=on?4:i==selected?3:2;
                g.fill(px-size,py-size,px+size,py+size,on?0xffffc85c:i==selected?0xffb8e8c0:0xff689178);
                int d=(px-mx)*(px-mx)+(py-my)*(py-my);
                if(sketch && j>0){
                    g.renderOutline(px-5,py-5,11,11,0xff3cff6a);
                    g.drawString(net.minecraft.client.Minecraft.getInstance().font,""+j,px+7,py-4,0xffb8e8c0,false);
                }
                if(d<best && (!sketch || j>0)){best=d;hitLeg=i;hitJoint=j;point=j;}
                int sx=x(b)-px,sy=y(b)-py;
                double t=((mx-px)*sx+(my-py)*sy)/(double)Math.max(1,sx*sx+sy*sy);
                if(t>.15 && t<.85){
                    int distance=(int)(Math.pow(mx-px-sx*t,2)+Math.pow(my-py-sy*t,2))+20;
                    if(distance<best){best=distance;hitLeg=i;hitJoint=j;point=j+1;}
                }
                a=b;
            }
            int c=pose.miss>.25?0xfffa7b61:plan.mode[i]==CoreTargets.FOOT_PLANTED?0xff55d4ff:0xffedc566;
            int fd=(x(a)-mx)*(x(a)-mx)+(y(a)-my)*(y(a)-my);
            if(fd<best+12){best=fd-12;hitLeg=i;hitJoint=-1;point=pose.pitch.length;}
            g.fill(x(a)-5,y(a)-3,x(a)+5,y(a)+3,c);
            if(!solo || i==selected){
                g.renderOutline(x(a)-7,y(a)-5,14,10,0xff3cff6a);
                g.drawString(net.minecraft.client.Minecraft.getInstance().font,sketch?"脚":""+(i+1),x(a)+9,y(a)-4,0xff3cff6a);
            }
        }
        g.pose().popPose();
        g.disableScissor();
    }
}
