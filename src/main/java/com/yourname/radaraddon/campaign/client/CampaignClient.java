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
    private static final XaeroRegions districts=new XaeroRegions();
    private static final XaeroRegions venue=new XaeroRegions();
    private static final XaeroFallout fallout=new XaeroFallout();
    private static long nextChart;
    private static int chartReads;
    private static long chartVersion=Long.MIN_VALUE;

    private static void clearMap() {
        districts.clear();
        venue.clear();
        fallout.clear();
        XaeroLabels.districts(null);
        chartVersion=Long.MIN_VALUE;
        chartReads=0;
        nextChart=0;
    }

    private static void updateDistricts(ListTag regions) {
        var mc=Minecraft.getInstance();
        chartVersion=OperationView.version;
        XaeroLabels.districts(regions);
        districts.update(regions,XaeroTerrain.current(mc,districts.terrain()),net.minecraft.Util.backgroundExecutor(),mc);
    }

    @SubscribeEvent public static void opening(net.minecraftforge.client.event.ScreenEvent.Opening event) {
        var screen=event.getNewScreen();
        if (isMap(screen)) {
            chartReads=0;
            requestChart(Minecraft.getInstance());
        }
    }
    private static boolean isMap(net.minecraft.client.gui.screens.Screen screen) {
        return screen instanceof CampaignMapScreen || screen!=null && "xaero.map.gui.GuiMap".equals(screen.getClass().getName());
    }
    // A fresh client may lack the chart names, and remote clients also need the relief.
    // Allow two delayed replies for the server's asynchronous relief, never poll from paint().
    private static void requestChart(Minecraft mc) {
        boolean needsRelief=mc.getSingleplayerServer()==null && districts.terrain()==XaeroTerrain.NONE;
        if (!onCurrentMap(mc) || net.minecraft.Util.getMillis()<nextChart || chartReads>=3) return;
        if (!needsRelief && (chartReads>0 || OperationView.atlas.contains("cities"))) return;
        chartReads++;
        nextChart=net.minecraft.Util.getMillis()+3500;
        OperationView.poll();
    }
    public static void accept(CampaignSnapshotPacket p){
        var mc=Minecraft.getInstance();if(mc.level==null)return;CompoundTag n=p.data().copy();
        if(n.contains("venueRelief")){
            var source=XaeroTerrain.chart(n.getCompound("venueRelief"),venue.terrain());
            var regions=n.getList("regions",10);
            if(regions.size()==1 && source!=XaeroTerrain.NONE)
                venue.update(regions,source,net.minecraft.Util.backgroundExecutor(),mc);
            return;
        }
        if(n.getBoolean("cleared")){HallDeskIntel.reset();clearMap();state=new CompoundTag();received=0;CampaignVisuals.clear();ContestHud.clear();SiegeClient.clear();return;}
        if(n.getList("ruins",10).size()>256)return;
        if(!n.getString("dimension").equals(mc.level.dimension().location().toString())){ContestHud.clear();return;} // another dimension: no contest clock or cut-ins here
        if(state.getString("dimension").equals(n.getString("dimension"))&&n.getLong("clock")<state.getLong("clock"))return;
        // A delta only applies on top of the full snapshot it was diffed against; after a dropped packet wait for the next full one (server resets on dimension change/respawn).
        if(n.getBoolean("delta")&&(!state.getString("dimension").equals(n.getString("dimension"))||!state.contains("regions")))return;
        if(n.getBoolean("delta")){
            if(!n.contains("ruins"))n.put("ruins",state.getList("ruins",10).copy());
            Map<Long,CompoundTag> merged=new LinkedHashMap<>();for(Tag a:state.getList("contacts",10)){CompoundTag c=(CompoundTag)a;merged.put(c.getLong("id"),c);}
            for(long id:n.getLongArray("removed"))merged.remove(id);
            for(Tag a:n.getList("contacts",10)){CompoundTag c=(CompoundTag)a;merged.put(c.getLong("id"),c);}
            ListTag contacts=new ListTag();merged.values().stream().limit(256).forEach(c->contacts.add(c.copy()));n.put("contacts",contacts);
        }
        if(!n.contains("regions"))n.put("regions",state.getList("regions",10).copy());
        if(!state.getString("dimension").equals(n.getString("dimension")))clearMap();
        if(!Objects.equals(n.get("regions"),state.get("regions")) || chartVersion!=OperationView.version)
            updateDistricts(n.getList("regions",10));
        fallout.update(n.getList("ruins",10));
        if(isMap(mc.screen))requestChart(mc);
        HallDeskIntel.snapshot(mc.level,state,n);
        CampaignFrontHud.onSnapshot(state,n);SiegeClient.onSnapshot(n);state=n;received=mc.level.getGameTime();if(p.open())mc.setScreen(n.getBoolean("openAir")?new AirScreen():new CampaignMapScreen());
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e){OperationView.reset();clearMap();state=new CompoundTag();received=0;CampaignVisuals.clear();ContestHud.clear();SiegeClient.clear();}
    public static boolean available(){return !state.getList("regions",10).isEmpty();}
    public static boolean hasVenue(){
        var level=Minecraft.getInstance().level;
        return level!=null && level.dimension()==net.minecraft.world.level.Level.OVERWORLD && venue.terrain()!=XaeroTerrain.NONE;
    }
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
        if(hasVenue()){
            var view=new XaeroViewport(w,h,camX,camZ,scale,div);
            var canvas=new ThreatCanvas(g.pose().last().pose(),(float)(1.0/mc.getWindow().getGuiScale()));
            canvas.terrainOnly=true;
            canvas.begin();
            try { for(var t:venue.visible())t.mesh.draw(canvas,view,false); }
            finally { canvas.end(); }
            return;
        }
        if(mc.level==null || !state.getString("dimension").equals(mc.level.dimension().location().toString()))return;
        if(!(scale>0 && div>0 && Double.isFinite(scale) && Double.isFinite(div)))return;
        var view=new XaeroViewport(w,h,camX,camZ,scale,div);
        var labels=XaeroLabels.begin(w,h,scale/div);
        var territories=districts.visible();
        long now=clockNow(mc);
        float minPx=(float)(1.0/mc.getWindow().getGuiScale());
        ThreatCanvas c=new ThreatCanvas(g.pose().last().pose(),minPx);
        c.begin();
        try {
            for (var territory:territories) territory.draw(c,view);
            fallout.draw(c,view);
            labels.world(c,view,state);
        } finally { c.end(); }
        var player=mc.player==null?null:com.yourname.radaraddon.vs2.VsPhysics.viewerPosition(mc.player);
        var nodes=new XaeroNodes(state,territories,view,player,mouseX,mouseY,sam,asm,labels,now);
        List<double[]> invulnerable=new ArrayList<>();
        boolean admin=state.contains("admin");
        c.begin();
        try {
            nodes.draw(c,invulnerable);
            for (Tag tag:state.getList("sites",10)) {
                var site=(CompoundTag)tag;
                double x=view.x(site.getDouble("x")),y=view.y(site.getDouble("z"));
                double rad=siteRadius(site,now);
                int st=site.getInt("state");
                int col=st==0 ? 0xd4943a : st==1 ? 0x70a2ca : st==3 ? 0x5a6068 : 0x8a8f96;
                if (rad>1 && view.near(x,y,view.pixels(rad)+3))
                    c.bigRing(x,y,view.pixels(rad),.85,col,st==0 ? .75f : .35f);
                if (site.contains("side")) for (Tag zt:site.getList("side",10)) {
                    var z=(CompoundTag)zt;
                    double zx=view.x(z.getDouble("x")),zy=view.y(z.getDouble("z"));
                    double radius=Math.max(6,view.pixels(64));
                    if (!view.near(zx,zy,radius+3)) continue;
                    int zc=z.getBoolean("alive") ? 0xd4943a : 0x8a8f96;
                    c.bigRing(zx,zy,radius,1.4,zc,.9f);
                    if (z.getBoolean("tor")) {
                        c.mapLine(zx-4,zy,zx+4,zy,1.4,zc,1);
                        c.mapLine(zx,zy-4,zx,zy+4,1.4,zc,1);
                    }
                }
                if (!view.near(x,y,12)) continue;
                c.mapLine(x-3,y+6,x-3,y-7,1.4,col,1f);
                c.mapTriangle(x-3,y-7,x+5,y-4.5,x-3,y-2,col,.85f);
                if (st==CampaignSite.CONTESTED) {
                    double f=Math.min(1,Math.max(0,site.getInt("wave")-1)/(double)Math.max(1,site.getInt("waves")));
                    int segs=Math.max(2,(int)(f*24));
                    double ax=x,ay=y-9;
                    c.ring(x,y,9,.8,.35f);
                    for (int i=1;i<=segs;i++) {
                        double a=-Math.PI/2+f*2*Math.PI*i/segs;
                        double bx=x+9*Math.cos(a),by=y+9*Math.sin(a);
                        c.mapLine(ax,ay,bx,by,2,col,1);
                        ax=bx; ay=by;
                    }
                    if (site.getBoolean("transport") && (mc.level.getGameTime()/8)%2==0)
                        c.bigRing(x,y,11,1.6,0xffd23a,1f);
                }
            }
            for (Tag tag:state.getList("contacts",10)) {
                var k=(CompoundTag)tag;
                if (!k.contains("size") || k.getBoolean("destroyed")) continue;
                long age=Math.max(0,now-k.getLong("seen"));
                if (age>BLIP_FADE) continue;
                double x=view.x(k.getDouble("px")),y=view.y(k.getDouble("pz"));
                if (!view.near(x,y,8)) continue;
                double r=k.getByte("size")<=0 ? 2.5 : k.getByte("size")==1 ? 4 : 6;
                float a=age<=60 ? 1f : (float)(1-(age-60)/(double)(BLIP_FADE-60));
                float fill=(age<=60 ? .45f : .12f)*a;
                c.mapTriangle(x,y-r,x+r,y,x,y+r,0xff7864,fill);
                c.mapTriangle(x,y-r,x,y+r,x-r,y,0xff7864,fill);
                c.mapLine(x,y-r,x+r,y,1,0xff7864,a);
                c.mapLine(x+r,y,x,y+r,1,0xff7864,a);
                c.mapLine(x,y+r,x-r,y,1,0xff7864,a);
                c.mapLine(x-r,y,x,y-r,1,0xff7864,a);
            }
        } finally { c.end(); }
        AirOverlay.paint(g,v->(int)(w*.5+(v/div-camX)*scale),v->(int)(h*.5+(v/div-camZ)*scale));
        fallout.labels(g,mc.font,view);
        for(double[] v:invulnerable) {
            long left=(long)v[2]-(now-state.getLong("clock"));
            labels.priority(g,mc.font,"无敌 "+CampaignFrontHud.time(Math.max(0,left)),(int)v[0],(int)v[1],16);
        }
        labels.places(g,mc.font);
        nodes.labels(g,mc.font,labels);
        if(admin){
            g.drawString(mc.font,"管理员视图：显示全部敌方虚拟单位（已刷成 VS 载具的不再标）",6,6,0xffff9ad5,true);
            for(Tag tag:state.getList("admin",10)){
                CompoundTag u=(CompoundTag)tag;
                int x=(int)(w*.5+(u.getDouble("px")/div-camX)*scale);
                int y=(int)(h*.5+(u.getDouble("pz")/div-camZ)*scale);
                if(x<0||x>=w||y<0||y>=h)continue;
                int color=u.getBoolean("live")?0xffff7864:0xffff9ad5;g.fill(x-2,y-2,x+3,y+3,color);g.drawString(mc.font,name(u.getString("kind")),x+5,y-4,color,false);
            }
        }
    }
    private static long clockNow(Minecraft mc){return state.getLong("clock")+(mc.level.getGameTime()-received);}
    private static final long BLIP_FADE=1200;
    private static String name(String s){return switch(s){case "FIGHTER"->"战斗机";case "HELI"->"直升机";case "BOMBER"->"轰炸机";case "SHIP"->"导弹舰";case "RADAR"->"雷达";case "PAC2","PAC3"->s;case "COMMAND"->"指挥节点";case "ASM"->"岸舰导弹";case "SUPPLY"->"补给";case "ENGINEER"->"工兵";case "TOR"->"近程防空车";case "GEPARD"->"自行高炮";case "ARMOR","T72"->"装甲车辆";default->"未知目标";};}
    /** 据点洞的当前半径（客户端插值，和 CampaignSite.radiusAt 同一条缓动）。 */
    public static double siteRadius(CompoundTag s,long clock){double t=Math.max(0,Math.min(1,(clock-s.getLong("changed"))/(double)CampaignSite.ANIM_TICKS));t=t*t*(3-2*t);return s.getDouble("r0")+(s.getDouble("r")-s.getDouble("r0"))*t;}
}
