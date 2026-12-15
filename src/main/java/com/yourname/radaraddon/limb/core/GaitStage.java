package com.yourname.radaraddon.limb.core;

import com.yourname.radaraddon.crane.rig.CraneRigMath;

/** Isolated rehearsal. Same planner and foot forces, approximated inertia and belly contact. */
public final class GaitStage implements CoreGround {
    public final CorePlanner plan;
    public final CoreState body=new CoreState();
    private final CoreHull hull;
    private final CoreCommand input=new CoreCommand();
    private final double[][] forces;
    private final int scene,broken;
    private final double inertia;
    public int tick;
    public final double[][][] trail;
    public boolean stopped;
    public GaitStage(CoreLeg[] legs,double[] com,double[] direction,double mass,int scene,int broken,GaitProfile design){
        this.scene=scene; this.broken=broken;
        plan=new CorePlanner(legs,com,new double[0][]);
        plan.setDirection(com,direction);
        plan.profile=design;
        hull=new CoreHull(legs.length);
        forces=new double[legs.length][3];
        trail=new double[legs.length][32][];
        System.arraycopy(com,0,body.comB,0,3);
        body.p[1]=plan.h0;
        body.mass=mass>0?mass:4000;
        double r=1;
        for(CoreLeg leg:legs) r=Math.max(r,Math.hypot(leg.hip[0]-com[0],leg.hip[2]-com[2]));
        inertia=body.mass*(r*r+1)*.45;
        body.setInertia(inertia,inertia*1.6,inertia);
        input.manual=true; input.dir=direction.clone();
        plan.plantAll(body,this);
        plan.tick(0,body,input,this,hull);
    }
    public double top(int x,int z){
        double d=(x+.5)*input.dir[0]+(z+.5)*input.dir[2];
        double side=(z+.5)*input.dir[0]-(x+.5)*input.dir[2];
        return switch(scene){
            case 1 -> Math.min(5,Math.max(0,Math.floor((d-4)/3)));
            case 2 -> Math.max(-3,Math.min(3,Math.floor((side+1)/4)));
            case 3 -> switch(Math.floorMod((int)Math.floor(d),18)){
                case 5,9 -> .5; case 6,7,8 -> 1; case 12 -> 1.5; case 15 -> -1; default -> 0;};
            case 4 -> d>7 && d<13?2:0;
            default -> 0;
        };
    }
    public void advance(){
        if(stopped)return;
        double now=tick*.05;
        input.speed=scene==7?.7:scene==5?(tick<70?9:0):4;
        input.turn=scene==5 && tick>=25 && tick<65?30:0;
        input.brake=scene==5 && tick>=70;
        input.jump=scene==6 && tick==30;
        if(scene==7 && tick==18)plan.lose(broken,body);
        CoreTargets t=plan.tick(now,body,input,this,hull);
        for(int j=0;j<plan.n;j++) trail[j][tick%32]=plan.poses[j]==null?null:body.toWorld(plan.poses[j].foot);
        for(int k=0;k<3;k++){
            hull.step(now+k/60.,body,t,forces);
            double[] total={0,hull.launchForce-body.mass*CoreHull.G,0}, torque=hull.airTau.clone();
            for(int i=0;i<plan.n;i++){
                double[] at=hull.lastAt[i],f=forces[i];
                if(at==null)continue;
                for(int a=0;a<3;a++){
                    int b=(a+1)%3,c=(a+2)%3;
                    total[a]+=f[a];
                    torque[a]+=(at[b]-body.p[b])*f[c]-(at[c]-body.p[c])*f[b];
                }
            }
            double[] dw=CoreState.mul(body.invInertia,torque);
            for(int a=0;a<3;a++){
                body.w[a]+=dw[a]/60;
                body.v[a]+=total[a]/(body.mass*60);
                body.p[a]+=body.v[a]/60;
            }
            double floor=top((int)Math.floor(body.p[0]),(int)Math.floor(body.p[2]))+.5;
            if(body.p[1]<floor){body.p[1]=floor;body.v[1]=Math.max(0,body.v[1]);}
            var qd=CraneRigMath.mul(new double[]{0,body.w[0]/120,body.w[1]/120,body.w[2]/120},body.q);
            for(int a=0;a<4;a++)body.q[a]+=qd[a];
            body.q=CraneRigMath.normalize(body.q);
            body.setInertia(inertia,inertia*1.6,inertia);
            if(!Double.isFinite(body.p[0]+body.p[1]+body.p[2]+body.tilt()) || body.tilt()>80){stopped=true;break;}
        }
        tick++;
    }
}
