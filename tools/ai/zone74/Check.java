package com.yourname.radaraddon.destruction;
import com.yourname.radaraddon.campaign.soldier.*;
import com.yourname.radaraddon.campaign.front.FrontPass;
import java.io.*;
import java.util.*;

public final class Check {
    static boolean frameAtRest(double time){return time>=60&&time<80||time>=160&&time<=260;}
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        for(int s:new int[]{-1,1}){
            check(FrontPass.clear(0,46*s,0,4,(k,m)->64+Math.abs(m)/12));
            check(!FrontPass.clear(0,46*s,0,4,(k,m)->Math.abs(m)==28?61:64));
            check(!FrontPass.clear(0,46*s,0,4,(k,m)->k==4?FrontPass.UNKNOWN:64));
            check(!FrontPass.clear(0,46*s,0,4,(k,m)->k==3?68:64));
        }
        check(FrontPass.candidate(0,17,-90,90,4)<-94 && FrontPass.candidate(0,18,-90,90,4)>=94);
        for(double[] axis:new double[][]{{1,0,0},{0,-1,0},{0,1,0},{0,0,1}}){
            double[] sum=new double[3];
            for(int k=0;k<SoldierShot.PELLETS;k++){
                var ray=SoldierShot.pellet(axis,k,.56);
                check(Math.abs(Math.hypot(Math.hypot(ray[0],ray[1]),ray[2])-1)<1e-7);
                for(int j=0;j<3;j++)sum[j]+=ray[j];
            }
            for(int j=0;j<3;j++)if(axis[j]==0)check(Math.abs(sum[j])<1e-7);
        }
        check(Math.abs(SoldierShot.pelletScale(10)*SoldierShot.PELLETS-3.4)<.001);
        check(SoldierShot.pelletScale(50)<SoldierShot.pelletScale(10)*.1 && SoldierShot.pelletScale(76)==0);
        Object hull=new Object();
        AirframeLoss impact=new AirframeLoss(hull,1000);
        check(!impact.lost(hull,1000,300));
        check(!impact.lost(new Object(),300,200));
        check(impact.lost(hull,300,299));
        check(!impact.lost(hull,299,100));
        check(!new AirframeLoss(hull,1000).lost(hull,300,299));
        check(!new AirframeLoss(hull,1000).lost(hull,1000,Double.NaN));
        check(RemoteRules.strength(SoldierKind.RIFLE,0,55)*5==25);
        check(RemoteRules.strength(SoldierKind.RIFLE,1,5)>RemoteRules.strength(SoldierKind.RIFLE,1,65));
        check(RemoteRules.readiness(0)==1 && RemoteRules.readiness(35)==.5 && RemoteRules.readiness(80)==.3);
        check(KitShape.open(20,20)==0 && KitShape.open(20,60)==1 && KitShape.open(-61,101)==0);
        int[] sizes={5,5,5,3,5,5,4,4};
        for(int i=0;i<8;i++){
            var t=SquadTemplate.common(i);
            check(t.roster(0).length==sizes[i] && SquadTemplate.forOrder(t.order)==t);
        }
        try(PrintWriter out=new PrintWriter(args[0])){
            out.print("[");
            for(int frame=0;frame<=320;frame++){
                if(frame>0)out.print(",");
                double open=frame<260?KitShape.open(20,frame):KitShape.open(-260,frame);
                double swap=(frame-80)/80.0;
                List<String> parts=new ArrayList<>(),joints=new ArrayList<>();
                double[] body=new double[4];
                KitShape.bread((id,x,y,z,pitch)->{
                    check(id==parts.size() && Double.isFinite(x+y+z+pitch));
                    if(frameAtRest(swap*80+80))check(x==0 && y==34 && z==-43 && pitch==0);
                    if(id==KitShape.GUN){
                        body[0]=x;body[1]=y;body[2]=z;body[3]=pitch;
                    }else if(id==KitShape.BOX){
                        check(body[0]==x&&body[1]==y&&body[2]==z);
                        if(swap<=0||swap>=1)check(body[3]==pitch);
                        else check(pitch==0 && body[3]>=-20 && body[3]<=0);
                        if(swap==.5)check(body[3]==-20);
                    }else if(id==KitShape.STAND)check(y>=34 && pitch==0);
                    parts.add(String.format(Locale.ROOT,"[%d,%.3f,%.3f,%.3f,%.3f]",id,x,y,z,pitch));
                },open,swap);
                KitShape.pose((node,x,y,z)->{
                    check(node==joints.size() && Double.isFinite(x+y+z));
                    joints.add(String.format(Locale.ROOT,"[%.3f,%.3f,%.3f]",x,y,z));
                },open,swap);
                check(joints.size()==5 && parts.size()==3);
                out.print("[[["+String.join(",",joints)+"],"+String.join(",",parts)+"],");
                parts.clear();joints.clear();
                TowPose.pose((node,x,y,z)->{
                    check(node==joints.size() && Double.isFinite(x+y+z));
                    joints.add(String.format(Locale.ROOT,"[%.3f,%.3f,%.3f]",x,y,z));
                },open,swap/2);
                TowPose.draw((id,x,y,z,yaw,pitch)->{
                    check(Double.isFinite(x+y+z+yaw+pitch) && y>=0);
                    if(id==2 && open==1)check(y<.01);
                    if(id==3)check(y>=4.8-1e-6);
                    parts.add(String.format(Locale.ROOT,"[%d,%.3f,%.3f,%.3f,%.3f,%.3f]",id,x,y,z,yaw,pitch));
                },open,swap/2);
                check(joints.size()==5 && (parts.size()==8||parts.size()==9));
                out.print("[["+String.join(",",joints)+"],"+String.join(",",parts)+"]]");
            }
            out.print("]");
        }
        System.out.println("PASS loss attribution, range, stress, roster, 642 Bread and TOW frames");
    }
}
