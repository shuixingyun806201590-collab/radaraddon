package com.yourname.radaraddon.campaign;

import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/** 巡逻航线（用户 10-19）：有时沿控制区边界，有时在本区节点之间来回；舰艇仍绕家盘旋。 */
public final class CampaignPatrol {
    public static final int ORBIT=0,BORDER=1,NODES=2;
    /** 到航点多近（水平）算到达。 */
    public static final double ARRIVE=400;
    /** 边界航点向区中心收 15%，免得贴线飞出控制区。 */
    public static final double BORDER_INSET=.85;
    private CampaignPatrol(){}

    public static int pickRoute(CampaignSavedData d,CampaignNode n,CampaignKind kind,Random r){
        if(kind==CampaignKind.SHIP)return ORBIT;
        return liveNodes(d,n.zone).size()>=2&&r.nextBoolean()?NODES:BORDER;
    }
    static List<CampaignNode> liveNodes(CampaignSavedData d,int zone){
        List<CampaignNode> out=new ArrayList<>();for(CampaignNode n:d.nodes.values())if(n.zone==zone&&!n.disabled)out.add(n);
        out.sort(Comparator.comparingInt(n->n.id));return out;
    }
    /** 当前航点（高度取单位出发高度）；没有可用航线时返回 null（调用方退回盘旋）。 */
    public static Vec3 point(CampaignSavedData d,CampaignUnit u){
        int zone=CampaignRuntime.zoneOf(d,u.node);if(zone<0||zone>=d.regions.size()||u.route==ORBIT)return null;
        int step=(u.group&1)==0?1:-1;
        if(u.route==NODES){List<CampaignNode> nodes=liveNodes(d,zone);
            if(nodes.size()>=2){CampaignNode n=nodes.get(Math.floorMod(u.leg*step,nodes.size()));return new Vec3(n.pos.x,u.home.y,n.pos.z);}}
        CampaignRegion r=d.regions.get(zone);double cx=0,cz=0;for(int i=0;i<12;i++){cx+=r.x[i];cz+=r.z[i];}cx/=12;cz/=12;
        int i=Math.floorMod(u.leg*step,12);return borderPoint(cx,cz,r.x[i],r.z[i],u.home.y);
    }
    public static Vec3 borderPoint(double cx,double cz,double vx,double vz,double y){return new Vec3(cx+(vx-cx)*BORDER_INSET,y,cz+(vz-cz)*BORDER_INSET);}
    public static boolean arrived(Vec3 pos,Vec3 waypoint){return Math.hypot(pos.x-waypoint.x,pos.z-waypoint.z)<ARRIVE;}
}
