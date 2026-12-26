package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.campaign.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.*;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class CampaignClient {
    public static CompoundTag state=new CompoundTag();
    public static long received;
    private CampaignClient(){}
    private static final List<XaeroTerritory> territories=new ArrayList<>();
    private static void updateDistricts(ListTag regions){
        territories.clear();
        for(Tag tag:regions) territories.add(new XaeroTerritory((CompoundTag)tag));
    }
    public static void accept(CampaignSnapshotPacket p){
        var mc=Minecraft.getInstance();if(mc.level==null)return;CompoundTag n=p.data().copy();
        if(n.getBoolean("cleared")){HallDeskIntel.reset();territories.clear();state=new CompoundTag();received=0;CampaignVisuals.clear();ContestHud.clear();SiegeClient.clear();return;} // the contest HUD goes with the campaignif(n.getList("contacts",10).size()>256||n.getList("visible",10).size()>48||n.getList("regions",10).size()>4||n.getList("shots",10).size()>64||n.getList("nodes",10).size()>16||n.getList("sites",10).size()>64||n.getList("ruins",10).size()>32||n.getList("admin",10).size()>256)return;
        if(!n.getString("dimension").equals(mc.level.dimension().location().toString())){ContestHud.clear();return;} // another dimension: no contest clock or cut-ins here
        if(state.getString("dimension").equals(n.getString("dimension"))&&n.getLong("clock")<state.getLong("clock"))return;
        // A delta only applies on top of the full snapshot it was diffed against; after a dropped packet wait for the next full one (server resets on dimension change/respawn).
        if(n.getBoolean("delta")&&(!state.getString("dimension").equals(n.getString("dimension"))||!state.contains("regions")))return;
        if(n.getBoolean("delta")){
            Map<Long,CompoundTag> merged=new LinkedHashMap<>();for(Tag a:state.getList("contacts",10)){CompoundTag c=(CompoundTag)a;merged.put(c.getLong("id"),c);}
            for(long id:n.getLongArray("removed"))merged.remove(id);
            for(Tag a:n.getList("contacts",10)){CompoundTag c=(CompoundTag)a;merged.put(c.getLong("id"),c);}
            ListTag contacts=new ListTag();merged.values().stream().limit(256).forEach(c->contacts.add(c.copy()));n.put("contacts",contacts);
        }
        if(n.contains("regions")&&!Objects.equals(n.get("regions"),state.get("regions")))updateDistricts(n.getList("regions",10));
        if(!n.contains("regions"))n.put("regions",state.getList("regions",10).copy());
        HallDeskIntel.snapshot(mc.level,state,n);
        CampaignFrontHud.onSnapshot(state,n);SiegeClient.onSnapshot(n);state=n;received=mc.level.getGameTime();if(p.open())mc.setScreen(n.getBoolean("openAir")?new AirScreen():new CampaignMapScreen());
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e){OperationView.reset();territories.clear();state=new CompoundTag();received=0;CampaignVisuals.clear();ContestHud.clear();SiegeClient.clear();}
    public static boolean available(){return !state.getList("regions",10).isEmpty();}
    public static boolean onCurrentMap(Minecraft mc) {
        return available() && mc.level!=null && state.getString("dimension").equals(mc.level.dimension().location().toString());
    }

    /** /campaign map has no Xaero controls and does not inherit that screen's filters. */
    public static void paint(GuiGraphics g,int w,int h,double camX,double camZ,double scale,double div){
        paint(g,w,h,camX,camZ,scale,div,Double.NaN,Double.NaN,true,true);
    }
    public static void paint(GuiGraphics g,int w,int h,double camX,double camZ,double scale,double div,
                             double mouseX,double mouseY,boolean sam,boolean asm) {
        var mc=Minecraft.getInstance();
        if(mc.level==null || !state.getString("dimension").equals(mc.level.dimension().location().toString()))return;
        if(!(scale>0 && div>0 && Double.isFinite(scale) && Double.isFinite(div)))return;
        var view=new XaeroViewport(w,h,camX,camZ,scale,div);
        long now=clockNow(mc);
        float minPx=(float)(1.0/mc.getWindow().getGuiScale());
        ThreatCanvas c=new ThreatCanvas(g.pose().last().pose(),minPx);
        c.begin();
        try {
            for(var territory:territories) {
                var region=territory.region;
                region.holes.clear();
                for(Tag tag:state.getList("sites",10)) {
                    CompoundTag site=(CompoundTag)tag;
                    if(site.getInt("zone")!=region.id)continue;
                    double radius=siteRadius(site,now);
                    if(radius>1)region.holes.add(new net.minecraft.world.phys.Vec3(site.getDouble("x"),radius,site.getDouble("z")));
                }
                territory.draw(c,view);
            }
        } finally { c.end(); }
        for(Tag item:state.getList("signals92",10)){
            var mark=(CompoundTag)item;
            int px=(int)(w*.5+(mark.getInt("x")/div-camX)*scale),pz=(int)(h*.5+(mark.getInt("z")/div-camZ)*scale);
            if(px>=0 && px<w && pz>=0 && pz<h){
                g.fill(px-3,pz-3,px+4,pz+4,0xffff8d26);
                g.drawString(mc.font,"橙烟 "+mark.getInt("left")+"s",px+6,pz-4,0xffffa44d,true);
            }
        }
        for(Tag item:state.getList("convoys",10)){CompoundTag convoy=(CompoundTag)item;int px=(int)(w*.5+(convoy.getDouble("x")/div-camX)*scale),pz=(int)(h*.5+(convoy.getDouble("z")/div-camZ)*scale);if(px>=0&&px<w&&pz>=0&&pz<h){int color=convoy.getInt("alive")>0?0xffffad45:0xff888888;g.fill(px-3,pz-3,px+4,pz+4,color);g.drawString(mc.font,"车队 "+convoy.getInt("alive")+"/3",px+6,pz-4,color,false);}}
        var player=mc.player==null?null:com.yourname.radaraddon.vs2.VsPhysics.viewerPosition(mc.player);
        var nodes=new XaeroNodes(state,territories,view,player,mouseX,mouseY,sam,asm);
        List<double[]> queued=new ArrayList<>(),fallout=new ArrayList<>(),invulnerable=new ArrayList<>();
        boolean admin=state.contains("admin");
        c.begin();
        try {
            nodes.draw(c,invulnerable);
        for(Tag tag:state.getList("sites",10)){
            CompoundTag s=(CompoundTag)tag;double wx=s.getDouble("x"),wz=s.getDouble("z"),x=w*.5+(wx/div-camX)*scale,y=h*.5+(wz/div-camZ)*scale;
            double rad=siteRadius(s,now);int st=s.getInt("state");int col=st==0?0xFFC94A:st==1?0x58B7FF:st==3?0x5A6068:0x8A8F96;
            if(rad>1)c.bigRing(x,y,rad/div*scale,1.2,col,st==2?.4f:.8f);
            // 波次防守的支线轰炸战区（W7）：红圈，道尔战区加十字；已摧毁的变灰。
            for(Tag zt:s.getList("side",10)){CompoundTag z=(CompoundTag)zt;double zx=w*.5+(z.getDouble("x")/div-camX)*scale,zy=h*.5+(z.getDouble("z")/div-camZ)*scale;int zc=z.getBoolean("alive")?0xFF4A3A:0x8A8F96;
                c.bigRing(zx,zy,Math.max(6,64/div*scale),1.4,zc,.9f);if(z.getBoolean("tor")){c.stroke(new double[]{zx-4,zy,zx+4,zy},false,1.4,zc,1f);c.stroke(new double[]{zx,zy-4,zx,zy+4},false,1.4,zc,1f);}}
            if(st==3)queued.add(new double[]{x,y,s.getInt("queue")});
            if(x<-10||x>w+10||y<-10||y>h+10)continue;
            // Flag on a pole; a contested site carries its hold progress as an arc, an incoming engineer blinks red.
            c.stroke(new double[]{x-3,y+6,x-3,y-7},false,1.4,col,1f);double[] flag={x-3,y-7,x+5,y-4.5,x-3,y-2};c.fill(flag,col,.85f);
            if(st==0){double f=Math.min(1,Math.max(0,s.getInt("wave")-1)/(double)Math.max(1,s.getInt("waves")));int segs=Math.max(2,(int)(f*24));double[] arc=new double[(segs+1)*2];
                for(int i=0;i<=segs;i++){double a=-Math.PI/2+f*2*Math.PI*i/segs;arc[2*i]=x+9*Math.cos(a);arc[2*i+1]=y+9*Math.sin(a);}c.ring(x,y,9,.8,.35f);c.stroke(arc,false,2,col,1f);}
            if(st==0&&s.getBoolean("transport")&&(mc.level.getGameTime()/8)%2==0)c.bigRing(x,y,11,1.6,0xFFD23A,1f); // a transport is inbound
        }
        // 核污染区：灰色虚线圈，敌方不在其中重建、据点不能再占领。
        for(Tag tag:state.getList("ruins",10)){
            CompoundTag f=(CompoundTag)tag;double x=w*.5+(f.getDouble("x")/div-camX)*scale,y=h*.5+(f.getDouble("z")/div-camZ)*scale,rad=f.getDouble("r")/div*scale;
            if(x+rad<0||x-rad>w||y+rad<0||y-rad>h)continue;int segs=Math.max(16,Math.min(96,(int)(rad/3)))&~1;
            for(int i=0;i<segs;i+=2){double a0=2*Math.PI*i/segs,a1=2*Math.PI*(i+1)/segs;c.stroke(new double[]{x+rad*Math.cos(a0),y+rad*Math.sin(a0),x+rad*Math.cos(a1),y+rad*Math.sin(a1)},false,1.2,0x9AA39A,.85f);}
            c.stroke(new double[]{x-4,y-4,x+4,y+4},false,1.4,0x9AA39A,1f);c.stroke(new double[]{x+4,y-4,x-4,y+4},false,1.4,0x9AA39A,1f);fallout.add(new double[]{x,y});
        }
        long clock=now;
        for(Tag tag:state.getList("contacts",10)){ // own radar picture for everyone; operators get the admin layer on top
            CompoundTag k=(CompoundTag)tag;if(!k.contains("size")||k.getBoolean("destroyed"))continue;long age=Math.max(0,clock-k.getLong("seen"));if(age>BLIP_FADE)continue;
            var p=CampaignUnit.vector(k,"p");double x=w*.5+(p.x/div-camX)*scale,y=h*.5+(p.z/div-camZ)*scale;if(x<-8||x>w+8||y<-8||y>h+8)continue;
            double r=new double[]{2.5,4,6}[Math.max(0,Math.min(2,k.getByte("size")))];float a=age<=60?1f:(float)(1-(age-60)/(double)(BLIP_FADE-60));
            double[] blip={x,y-r,x+r,y,x,y+r,x-r,y};c.fill(blip,0xFF7864,(age<=60?.45f:.12f)*a);c.stroke(blip,true,1,0xFF7864,a);
        }
        } finally { c.end(); }
        nodes.labels(g,mc.font);
        AirOverlay.paint(g,v->(int)(w*.5+(v/div-camX)*scale),v->(int)(h*.5+(v/div-camZ)*scale));
        for(double[] f:fallout)g.drawCenteredString(mc.font,"核污染",(int)f[0],(int)f[1]+7,0xff9aa39a);
        for(double[] q:queued)g.drawCenteredString(mc.font,"排队 #"+(int)q[2],(int)q[0],(int)q[1]+9,0xff8a8f96);
        for(double[] v:invulnerable){long left=(long)v[2]-(clockNow(mc)-state.getLong("clock"));g.drawCenteredString(mc.font,"无敌 "+CampaignFrontHud.time(Math.max(0,left)),(int)v[0],(int)v[1]+11,0xff6fe3ff);}
        if(admin){
            g.drawString(mc.font,"管理员视图：显示全部敌方虚拟单位（已刷成 VS 载具的不再标）",6,6,0xffff9ad5,true);
            for(Tag tag:state.getList("admin",10)){
                CompoundTag u=(CompoundTag)tag;var p=CampaignUnit.vector(u,"p");int x=(int)(w*.5+(p.x/div-camX)*scale),y=(int)(h*.5+(p.z/div-camZ)*scale);if(x<0||x>=w||y<0||y>=h)continue;
                int color=u.getBoolean("live")?0xffff7864:0xffff9ad5;g.fill(x-2,y-2,x+3,y+3,color);g.drawString(mc.font,name(u.getString("kind")),x+5,y-4,color,false);
            }
        }
    }
    private static long clockNow(Minecraft mc){return state.getLong("clock")+(mc.level.getGameTime()-received);}
    private static final long BLIP_FADE=1200;
    private static String name(String s){return switch(s){case "FIGHTER"->"战斗机";case "HELI"->"直升机";case "BOMBER"->"轰炸机";case "SHIP"->"导弹舰";case "RADAR"->"雷达";case "PAC2","PAC3"->s;case "COMMAND"->"指挥节点";case "ASM"->"岸舰导弹";case "SUPPLY"->"补给";case "ENGINEER"->"工兵";case "TOR"->"道尔防空车";case "GEPARD"->"猎豹防空车";case "T72"->"T-72 坦克";default->"未知目标";};}
    /** 据点洞的当前半径（客户端插值，和 CampaignSite.radiusAt 同一条缓动）。 */
    public static double siteRadius(CompoundTag s,long clock){double t=Math.max(0,Math.min(1,(clock-s.getLong("changed"))/(double)CampaignSite.ANIM_TICKS));t=t*t*(3-2*t);return s.getDouble("r0")+(s.getDouble("r")-s.getDouble("r0"))*t;}
}
