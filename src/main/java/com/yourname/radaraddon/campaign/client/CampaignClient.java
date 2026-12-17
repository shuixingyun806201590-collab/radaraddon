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
    private static final Map<Integer,List<int[]>> districts=new HashMap<>();
    private static final List<int[]> red=new ArrayList<>(),blue=new ArrayList<>();
    private static void updateDistricts(ListTag regions){
        districts.clear();red.clear();blue.clear();
        for(Tag tag:regions){
            CompoundTag row=(CompoundTag)tag;
            CampaignRegion region=CampaignRegion.load(row);
            int[] sites=row.getIntArray("districtSites"),border=new int[24];
            for(int j=0;j<12;j++){
                border[j*2]=(int)Math.round(region.x[j]);border[j*2+1]=(int)Math.round(region.z[j]);
            }
            List<int[]> towns=new ArrayList<>();
            for(int j=0;j+2<sites.length;j+=3)towns.add(new int[]{sites[j],sites[j+1],sites[j+2]});
            List<int[]> cells=new ArrayList<>();
            for(int[] t:towns){
                int[] poly=OperationGeometry.district(border,t[0],t[1],towns);
                if(poly.length>=6)(t[2]!=0?cells:red).add(poly);
            }
            blue.addAll(cells);
            if(!cells.isEmpty())districts.put(region.id,cells);
        }
    }
    public static void accept(CampaignSnapshotPacket p){
        var mc=Minecraft.getInstance();if(mc.level==null)return;CompoundTag n=p.data().copy();
        if(n.getBoolean("cleared")){districts.clear();red.clear();blue.clear();state=new CompoundTag();received=0;CampaignVisuals.clear();ContestHud.clear();SiegeClient.clear();return;} // the contest HUD goes with the campaignif(n.getList("contacts",10).size()>256||n.getList("visible",10).size()>48||n.getList("regions",10).size()>4||n.getList("shots",10).size()>64||n.getList("nodes",10).size()>16||n.getList("sites",10).size()>64||n.getList("ruins",10).size()>32||n.getList("admin",10).size()>256)return;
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
        if(!n.contains("regions"))n.put("regions",state.getList("regions",10).copy());CampaignFrontHud.onSnapshot(state,n);SiegeClient.onSnapshot(n);state=n;received=mc.level.getGameTime();if(p.open())mc.setScreen(n.getBoolean("openAir")?new AirScreen():new CampaignMapScreen());
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e){OperationView.reset();districts.clear();red.clear();blue.clear();state=new CompoundTag();received=0;CampaignVisuals.clear();ContestHud.clear();SiegeClient.clear();}
    public static boolean available(){return !state.getList("regions",10).isEmpty();}
    /**
     * World map overlay (Xaero GuiMap and /campaign map). Draws only enemy control zones (outside them is neutral),
     * a plain icon per node, a node's PAC ring once the player is inside that zone and near the ring, and units:
     * operators see every enemy unit; everyone else sees only their own radar contacts as small/medium/large blips.
     */
    public static void paint(GuiGraphics g,int w,int h,double camX,double camZ,double scale,double div){
        var mc=Minecraft.getInstance();if(mc.level==null||!state.getString("dimension").equals(mc.level.dimension().location().toString()))return;
        List<CampaignRegion> zones=new ArrayList<>();
        long now=state.getLong("clock")+(mc.level.getGameTime()-received);
        for(Tag tag:state.getList("regions",10)){
            CampaignRegion r=CampaignRegion.load((CompoundTag)tag);zones.add(r);
            // 据点挖出的洞按半径动画（收缩 / 恢复），和服务器的 CampaignRegion.holes 同一份数据。
            for(Tag st:state.getList("sites",10)){CompoundTag s=(CompoundTag)st;if(s.getInt("zone")==r.id){double rad=siteRadius(s,now);if(rad>1)r.exclusions.add(new net.minecraft.world.phys.Vec3(s.getDouble("x"),rad,s.getDouble("z")));}}double[] xs=new double[12],ys=new double[12];
            for(int i=0;i<12;i++){xs[i]=w*.5+(r.x[i]/div-camX)*scale;ys[i]=h*.5+(r.z[i]/div-camZ)*scale;}
            g.drawManaged(()->{
            double[] intersections=new double[12];
            int size=0;
            for(int[] poly:districts.getOrDefault(r.id,List.of()))size=Math.max(size,poly.length/2);
            int[] cuts=new int[size];
            for(int y=0;y<h;y+=2){int count=0;for(int i=0,j=11;i<12;j=i++)if((ys[i]>y)!=(ys[j]>y))intersections[count++]=xs[i]+(y-ys[i])*(xs[j]-xs[i])/(ys[j]-ys[i]);java.util.Arrays.sort(intersections,0,count);
                for(int i=0;i+1<count;i+=2){int left=Math.max(0,(int)Math.floor(intersections[i])),right=Math.min(w,(int)Math.ceil(intersections[i+1]));if(right>left)fillRegion(g,r,left,right,y,h,w,camX,camZ,scale,div,cuts);}}
            });
        }
        for(Tag item:state.getList("convoys",10)){CompoundTag convoy=(CompoundTag)item;int px=(int)(w*.5+(convoy.getDouble("x")/div-camX)*scale),pz=(int)(h*.5+(convoy.getDouble("z")/div-camZ)*scale);if(px>=0&&px<w&&pz>=0&&pz<h){int color=convoy.getInt("alive")>0?0xffffad45:0xff888888;g.fill(px-3,pz-3,px+4,pz+4,color);g.drawString(mc.font,"车队 "+convoy.getInt("alive")+"/3",px+6,pz-4,color,false);}}
        float minPx=(float)(1.0/mc.getWindow().getGuiScale());
        ThreatCanvas c=new ThreatCanvas(g.pose().last().pose(),minPx);c.begin();
        for(int pass=0;pass<2;pass++)for(int[] poly:pass==0?red:blue){
            double[] pts=new double[poly.length];
            for(int j=0;j<poly.length;j+=2){
                pts[j]=w*.5+(poly[j]/div-camX)*scale;
                pts[j+1]=h*.5+(poly[j+1]/div-camZ)*scale;
            }
            c.stroke(pts,true,1.65,pass==0?0xDE7164:0x70BCFF,pass==0?.65f:.98f);
        }
        for(CampaignRegion r:zones){double[] edge=new double[24];for(int i=0;i<12;i++){edge[2*i]=w*.5+(r.x[i]/div-camX)*scale;edge[2*i+1]=h*.5+(r.z[i]/div-camZ)*scale;}c.stroke(edge,true,1.2,0xDE7164,.85f);}
        double pacRange=state.getDouble("pacRange");var me=mc.player;List<double[]> invulnerable=new ArrayList<>();
        for(Tag tag:state.getList("nodes",10)){
            CompoundTag n=(CompoundTag)tag;double wx=n.getDouble("x"),wz=n.getDouble("z"),x=w*.5+(wx/div-camX)*scale,y=h*.5+(wz/div-camZ)*scale;
            int zone=n.contains("zone")?n.getInt("zone"):n.getInt("id")/3;
            if(me!=null&&n.getBoolean("pac")&&pacRange>0&&zone<zones.size()&&zones.get(zone).contains(me.getX(),me.getZ())
                    &&Math.hypot(me.getX()-wx,me.getZ()-wz)<=pacRange+PAC_RING_NEAR)c.bigRing(x,y,pacRange/div*scale,1,0xFF8A1F,.9f);
            double asmRange=state.getDouble("asmRange");
            if(me!=null&&n.getBoolean("asm")&&asmRange>0&&zone<zones.size()&&zones.get(zone).contains(me.getX(),me.getZ())
                    &&Math.hypot(me.getX()-wx,me.getZ()-wz)<=asmRange+PAC_RING_NEAR)c.bigRing(x,y,asmRange/div*scale,1,0x4FB6FF,.85f);
            if(x<-8||x>w+8||y<-8||y>h+8)continue;
            boolean off=n.getBoolean("off");int col=off?0x8A8F96:n.getBoolean("reload")?0xFFC94A:0xFF5A4A;
            if(n.getLong("inv")>0){c.bigRing(x,y,9,1.6,0x6FE3FF,.9f);invulnerable.add(new double[]{x,y,n.getLong("inv")});} // W5: repaired after a lost stronghold
            String type=n.getString("type");
            if(type.equals("COASTAL")){double[] hex=new double[12];for(int k=0;k<6;k++){double a=Math.PI/3*k;hex[2*k]=x+5*Math.cos(a);hex[2*k+1]=y+5*Math.sin(a);}c.fill(hex,col,.3f);c.stroke(hex,true,1.2,col,1f);c.stroke(new double[]{x-3,y+1.5,x+3,y-1.5},false,1.2,col,1f);}
            else if(type.equals("RADAR")){double[] tri={x,y-5.5,x+5,y+4,x-5,y+4};c.fill(tri,col,.3f);c.stroke(tri,true,1.2,col,1f);c.fill(new double[]{x-1,y,x+1,y,x+1,y+2,x-1,y+2},col,1f);}
            else if(type.equals("DEPOT")){double[] oct=new double[16];for(int k=0;k<8;k++){double a=Math.PI/4*k+Math.PI/8;oct[2*k]=x+5.2*Math.cos(a);oct[2*k+1]=y+5.2*Math.sin(a);}c.fill(oct,col,.3f);c.stroke(oct,true,1.2,col,1f);
                c.stroke(new double[]{x-3,y,x+3,y},false,1.4,col,1f);c.stroke(new double[]{x,y-3,x,y+3},false,1.4,col,1f);} // engineer depot: octagon with a plus
            else if(type.equals("STRIKE")){double[] sq={x-4.5,y-4.5,x+4.5,y-4.5,x+4.5,y+4.5,x-4.5,y+4.5};c.fill(sq,col,.25f);c.stroke(sq,true,1.2,col,1f);c.stroke(new double[]{x-3,y-3,x+3,y+3},false,1.2,col,1f);c.stroke(new double[]{x+3,y-3,x-3,y+3},false,1.2,col,1f);}
            else{double[] dia={x,y-5,x+5,y,x,y+5,x-5,y};c.fill(dia,col,.3f);c.stroke(dia,true,1.2,col,1f);c.fill(new double[]{x-1,y-1,x+1,y-1,x+1,y+1,x-1,y+1},col,1f);}
        }
        List<double[]> queued=new ArrayList<>();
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
        List<double[]> fallout=new ArrayList<>();
        for(Tag tag:state.getList("ruins",10)){
            CompoundTag f=(CompoundTag)tag;double x=w*.5+(f.getDouble("x")/div-camX)*scale,y=h*.5+(f.getDouble("z")/div-camZ)*scale,rad=f.getDouble("r")/div*scale;
            if(x+rad<0||x-rad>w||y+rad<0||y-rad>h)continue;int segs=Math.max(16,Math.min(96,(int)(rad/3)))&~1;
            for(int i=0;i<segs;i+=2){double a0=2*Math.PI*i/segs,a1=2*Math.PI*(i+1)/segs;c.stroke(new double[]{x+rad*Math.cos(a0),y+rad*Math.sin(a0),x+rad*Math.cos(a1),y+rad*Math.sin(a1)},false,1.2,0x9AA39A,.85f);}
            c.stroke(new double[]{x-4,y-4,x+4,y+4},false,1.4,0x9AA39A,1f);c.stroke(new double[]{x+4,y-4,x-4,y+4},false,1.4,0x9AA39A,1f);fallout.add(new double[]{x,y});
        }
        long clock=state.getLong("clock")+(mc.level.getGameTime()-received);
        boolean admin=state.contains("admin");
        for(Tag tag:state.getList("contacts",10)){ // own radar picture for everyone; operators get the admin layer on top
            CompoundTag k=(CompoundTag)tag;if(!k.contains("size")||k.getBoolean("destroyed"))continue;long age=Math.max(0,clock-k.getLong("seen"));if(age>BLIP_FADE)continue;
            var p=CampaignUnit.vector(k,"p");double x=w*.5+(p.x/div-camX)*scale,y=h*.5+(p.z/div-camZ)*scale;if(x<-8||x>w+8||y<-8||y>h+8)continue;
            double r=new double[]{2.5,4,6}[Math.max(0,Math.min(2,k.getByte("size")))];float a=age<=60?1f:(float)(1-(age-60)/(double)(BLIP_FADE-60));
            double[] blip={x,y-r,x+r,y,x,y+r,x-r,y};c.fill(blip,0xFF7864,(age<=60?.45f:.12f)*a);c.stroke(blip,true,1,0xFF7864,a);
        }
        c.end();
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
    private static final double PAC_RING_NEAR=1500;
    private static final long BLIP_FADE=1200;
    private static void fillRegion(GuiGraphics g,CampaignRegion r,int left,int right,int y,int h,int w,double camX,double camZ,double scale,double div,int[] cuts){
        java.util.List<double[]> gaps=new ArrayList<>();double worldZ=((y-h*.5)/scale+camZ)*div;
        for(var hole:r.exclusions){double dz=worldZ-hole.z;if(Math.abs(dz)>=hole.y)continue;double dx=Math.sqrt(hole.y*hole.y-dz*dz);gaps.add(new double[]{w*.5+((hole.x-dx)/div-camX)*scale,w*.5+((hole.x+dx)/div-camX)*scale});}
        // Clip blue districts against the same scanline as the red control area. No red tint underneath.
        for(int[] poly:districts.getOrDefault(r.id,List.of())){
            int count=0;
            for(int i=0,j=poly.length-2;i<poly.length;j=i,i+=2){
                if((poly[i+1]>worldZ)==(poly[j+1]>worldZ))continue;
                double wx=poly[i]+(worldZ-poly[i+1])*(poly[j]-poly[i])/(poly[j+1]-poly[i+1]);
                int x=Math.max(left,Math.min(right,(int)Math.round(w*.5+(wx/div-camX)*scale)));
                cuts[count++]=x;
            }
            Arrays.sort(cuts,0,count);
            for(int i=0;i+1<count;i+=2){
                int lo=cuts[i],hi=cuts[i+1];
                if(hi>lo){
                    gaps.add(new double[]{lo,hi});
                    g.fill(lo,y,hi,Math.min(h,y+2),0x564999ed);
                }
            }
        }
        gaps.sort(java.util.Comparator.comparingDouble(a->a[0]));int cursor=left;
        for(var gap:gaps){int a=Math.max(left,(int)Math.floor(gap[0])),b=Math.min(right,(int)Math.ceil(gap[1]));if(b<=cursor||a>=right)continue;if(a>cursor)g.fill(cursor,y,a,Math.min(h,y+2),0x30000000|r.color);cursor=Math.max(cursor,b);}
        if(cursor<right)g.fill(cursor,y,right,Math.min(h,y+2),0x30000000|r.color);
    }
    private static String name(String s){return switch(s){case "FIGHTER"->"战斗机";case "HELI"->"直升机";case "BOMBER"->"轰炸机";case "SHIP"->"导弹舰";case "RADAR"->"雷达";case "PAC2","PAC3"->s;case "COMMAND"->"指挥节点";case "ASM"->"岸舰导弹";case "SUPPLY"->"补给";case "ENGINEER"->"工兵";case "TOR"->"道尔防空车";case "GEPARD"->"猎豹防空车";case "T72"->"T-72 坦克";default->"未知目标";};}
    /** 据点洞的当前半径（客户端插值，和 CampaignSite.radiusAt 同一条缓动）。 */
    public static double siteRadius(CompoundTag s,long clock){double t=Math.max(0,Math.min(1,(clock-s.getLong("changed"))/(double)CampaignSite.ANIM_TICKS));t=t*t*(3-2*t);return s.getDouble("r0")+(s.getDouble("r")-s.getDouble("r0"))*t;}
}
