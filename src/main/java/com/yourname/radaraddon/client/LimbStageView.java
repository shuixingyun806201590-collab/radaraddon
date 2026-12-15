package com.yourname.radaraddon.client;

import com.mojang.math.Axis;
import com.yourname.radaraddon.limb.core.*;
import net.minecraft.client.gui.GuiGraphics;

/** Orbit camera in a private, orthographic test space. Never queries a level. */
final class LimbStageView {
    double az=.57, pitch=.48, zoom=1;
    private double scale;
    private int cx,cy;
    private CoreState state;
    int hitLeg=-1,hitJoint=-1;
    private int x(double[] v){
        double a=v[0]-state.p[0],b=v[2]-state.p[2];
        return cx+(int)Math.round(scale*(a*Math.cos(az)-b*Math.sin(az)));
    }
    private int y(double[] v){
        double a=v[0]-state.p[0],b=v[2]-state.p[2];
        return cy+(int)Math.round(scale*((a*Math.sin(az)+b*Math.cos(az))*Math.sin(pitch)-(v[1]-state.p[1])*Math.cos(pitch)));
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
        g.enableScissor(left,top,right,bottom);
        g.fill(left,top,right,bottom,0xff0a161e);
        int bx=(int)Math.floor(state.p[0]),bz=(int)Math.floor(state.p[2]);
        int n=Math.min(16,(int)Math.ceil(r+3));
        for(int i=-n;i<=n;i++)for(int j=-n;j<=n;j++){
            int x=bx+i,z=bz+j;
            double h=sim.top(x,z);
            if(h==sim.top(x-1,z) && h==sim.top(x,z-1) && i%2!=0 && j%2!=0)continue;
            double[] a={x,h,z};
            if(i%2==0 || h!=sim.top(x-1,z))line(g,a,new double[]{x,h,z+1},h!=sim.top(x-1,z)?0xff56909b:0xff1d343e,1);
            if(j%2==0 || h!=sim.top(x,z-1))line(g,a,new double[]{x+1,h,z},h!=sim.top(x,z-1)?0xff56909b:0xff1d343e,1);
        }
        hitLeg=hitJoint=-1;
        int best=65;
        for(int i=0;i<plan.n;i++){
            var pose=plan.poses[i];
            double[] hip=state.toWorld(plan.legs[i].hip);
            line(g,state.p,hip,0xff446275,5);
            if(pose==null)continue;
            if(trails)for(var v:sim.trail[i])if(v!=null)g.fill(x(v)-1,y(v)-1,x(v)+1,y(v)+1,i==selected?0xfff4be65:0xff386f82);
            double[] a=hip;
            for(int j=0;j<pose.pitch.length;j++){
                double[] b=state.toWorld(pose.points[j+1]);
                line(g,a,b,0xff061016,6);
                line(g,a,b,i==selected?0xff74ecc7:0xff829da9,3);
                int px=x(a),py=y(a);
                boolean on=i==selected && j==joint;
                int size=on?4:3;
                g.fill(px-size,py-size,px+size,py+size,on?0xffffc85c:0xffdaedf0);
                int d=(px-mx)*(px-mx)+(py-my)*(py-my);
                if(d<best){best=d;hitLeg=i;hitJoint=j;}
                a=b;
            }
            int c=pose.miss>.25?0xfffa7b61:plan.mode[i]==CoreTargets.FOOT_PLANTED?0xff55d4ff:0xffedc566;
            g.fill(x(a)-4,y(a)-2,x(a)+4,y(a)+2,c);
        }
        g.disableScissor();
    }
}
