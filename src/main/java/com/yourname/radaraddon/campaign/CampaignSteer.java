package com.yourname.radaraddon.campaign;

import net.minecraft.world.phys.Vec3;

/**
 * 战役接管实体飞机时的航向（CampaignBodies.holdsPilot）。10-23 实机：原来直接对准一个点飞（三维单位向量），飞到目标上空时几乎全是竖直分量，
 * 战斗机/轰炸机在战区上空反复拉起、俯冲；编队各自对准同一点，散成一团。现在：
 * - 远处水平对准、近处（固定翼 600 格、直升机 250 格内）绕目标做水平盘旋；高度差只给有限的爬升/下降率，平飞为主。
 * - 空袭/编队轰炸机在目标附近保持航向穿越（投弹），飞出 900 格再掉头，形成往返投弹航线。
 * - 编队僚机跟长机：长机侧后方的槽位，按前后误差加减速。
 * 返回 {dx, dy, dz, speed}；顶层类，tick 路径用。
 */
public final class CampaignSteer {
    private CampaignSteer(){}
    static final double ORBIT_FIXED=600,ORBIT_HELI=250,RAID_PASS=900,CLIMB=.35,SLOT_SIDE=60,SLOT_BACK=40;

    static double[] steer(CampaignSavedData d,CampaignUnit u,Vec3 goal){
        Vec3 h=new Vec3(u.vel.x,0,u.vel.z);h=h.lengthSqr()<1e-4?new Vec3(0,0,1):h.normalize();
        // Formation wingman: hold the slot beside and behind the lead.
        Vec3[] fs=slot(d,u);
        if(fs!=null){Vec3 slot=fs[0],lh=fs[1];
            Vec3 to=slot.subtract(u.pos);double ahead=to.x*lh.x+to.z*lh.z;
            Vec3 dir=lh.scale(250).add(to.x,0,to.z);dir=dir.lengthSqr()<1e-4?lh:dir.normalize();
            double speed=AirRoute.speed(u,1+Math.max(-.35,Math.min(.35,ahead/250)));
            return pack(dir,climb(slot.y-u.pos.y),speed);
        }
        double dx=goal.x-u.pos.x,dz=goal.z-u.pos.z,hd=Math.hypot(dx,dz);
        Vec3 toward=hd<1?h:new Vec3(dx/hd,0,dz/hd),dir;
        if(u.task.equals("EGRESS")||u.air!=null&&u.task.equals("RETURN"))dir=toward;
        else if(u.task.equals("RAID")){
            // Bombing pass: through the target on the current heading, turn back once 900 blocks past it.
            boolean passing=hd<RAID_PASS&&(h.x*toward.x+h.z*toward.z>-.2||hd<200);
            dir=passing?h:toward;
        }else{
            double orbit=u.kind==CampaignKind.HELI?ORBIT_HELI:ORBIT_FIXED;
            if(hd<orbit){Vec3 radial=hd<1?new Vec3(-h.z,0,h.x):new Vec3(-dx/hd,0,-dz/hd);Vec3 tangent=new Vec3(-radial.z,0,radial.x);
                dir=tangent.add(radial.scale((orbit-hd)/orbit*.8)).normalize();}
            else dir=toward;
        }
        return pack(dir,u.task.equals("EGRESS")?0:climb(goal.y-u.pos.y),AirRoute.speed(u,1));
    }
    /**
     * A stronghold-formation wingman's slot: {slot position, the lead's heading}; null for the lead or anyone not in a formation.
     * Used live (above) and by the virtual mover (CampaignRuntime.move), so the formation flies as one before it becomes real too
     * (10-24: virtual bombers each flew straight at the target on their own and came in strung out, "not a formation").
     */
    static Vec3[] slot(CampaignSavedData d,CampaignUnit u){
        if(u.air!=null)return AirRoute.slot(d,u);
        if(!u.task.equals("RAID")||CampaignFront.formationSite(d,u)==null)return null;
        CampaignUnit lead=null;int rank=0;
        for(CampaignUnit o:d.units.values())if(o.group==u.group&&o.alive()&&(o.task.equals("RAID")||o.task.equals("EGRESS"))&&(lead==null||o.contact<lead.contact))lead=o;
        if(lead==null||lead==u)return null;
        for(CampaignUnit o:d.units.values())if(o.group==u.group&&o.alive()&&o.contact<u.contact)rank++;
        Vec3 h=new Vec3(u.vel.x,0,u.vel.z);h=h.lengthSqr()<1e-4?new Vec3(0,0,1):h.normalize();
        Vec3 lh=new Vec3(lead.vel.x,0,lead.vel.z);lh=lh.lengthSqr()<1e-4?h:lh.normalize();Vec3 side=new Vec3(-lh.z,0,lh.x);
        int row=(rank+1)/2;double sign=rank%2==1?1:-1;
        return new Vec3[]{lead.pos.add(side.scale(sign*SLOT_SIDE*row)).subtract(lh.scale(SLOT_BACK*row)),lh};
    }
    static double climb(double dy){return Math.max(-CLIMB,Math.min(CLIMB,dy/150));}
    private static double[] pack(Vec3 flat,double dy,double speed){Vec3 v=new Vec3(flat.x,dy,flat.z).normalize();return new double[]{v.x,v.y,v.z,speed};}
}
