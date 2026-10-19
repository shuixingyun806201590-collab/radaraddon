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
    public static void accept(CampaignSnapshotPacket p){
        var mc=Minecraft.getInstance();if(mc.level==null)return;CompoundTag n=p.data().copy();if(n.getList("contacts",10).size()>256||n.getList("visible",10).size()>48||n.getList("regions",10).size()>4||n.getList("shots",10).size()>64)return;
        if(!n.getString("dimension").equals(mc.level.dimension().location().toString()))return;
        if(state.getString("dimension").equals(n.getString("dimension"))&&n.getLong("clock")<state.getLong("clock"))return;
        if(n.getBoolean("delta")){
            Map<Long,CompoundTag> merged=new LinkedHashMap<>();for(Tag a:state.getList("contacts",10)){CompoundTag c=(CompoundTag)a;merged.put(c.getLong("id"),c);}
            for(long id:n.getLongArray("removed"))merged.remove(id);
            for(Tag a:n.getList("contacts",10)){CompoundTag c=(CompoundTag)a;merged.put(c.getLong("id"),c);}
            ListTag contacts=new ListTag();merged.values().stream().limit(256).forEach(c->contacts.add(c.copy()));n.put("contacts",contacts);
        }
        if(!n.contains("regions"))n.put("regions",state.getList("regions",10).copy());state=n;received=mc.level.getGameTime();if(p.open())mc.setScreen(new CampaignMapScreen());
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e){state=new CompoundTag();received=0;CampaignVisuals.clear();}
    public static boolean available(){return !state.getList("regions",10).isEmpty();}
    public static void paint(GuiGraphics g,int w,int h,double camX,double camZ,double scale,double div){
        var mc=Minecraft.getInstance();if(mc.level==null||!state.getString("dimension").equals(mc.level.dimension().location().toString()))return;
        for(Tag tag:state.getList("regions",10)){
            CampaignRegion r=CampaignRegion.load((CompoundTag)tag);double[] xs=new double[12],ys=new double[12];
            for(int i=0;i<12;i++){xs[i]=w*.5+(r.x[i]/div-camX)*scale;ys[i]=h*.5+(r.z[i]/div-camZ)*scale;}
            for(int y=0;y<h;y+=2){List<Double> intersections=new ArrayList<>();for(int i=0,j=11;i<12;j=i++)if((ys[i]>y)!=(ys[j]>y))intersections.add(xs[i]+(y-ys[i])*(xs[j]-xs[i])/(ys[j]-ys[i]));Collections.sort(intersections);
                for(int i=0;i+1<intersections.size();i+=2){int left=Math.max(0,(int)Math.floor(intersections.get(i))),right=Math.min(w,(int)Math.ceil(intersections.get(i+1)));if(right>left)fillRegion(g,r,left,right,y,h,w,camX,camZ,scale,div);}}

            double cx=Arrays.stream(xs).average().orElse(-100),cy=Arrays.stream(ys).average().orElse(-100);if(cx>=0&&cx<w&&cy>=0&&cy<h)g.drawCenteredString(mc.font,"战区 "+(r.id+1),(int)cx,(int)cy,0xff000000|r.color);
        }
        long clock=state.getLong("clock")+(mc.level.getGameTime()-received);
        for(Tag tag:state.getList("contacts",10)){
            CompoundTag c=(CompoundTag)tag;var p=CampaignUnit.vector(c,"p");long age=Math.max(0,clock-c.getLong("seen"));int x=(int)(w*.5+(p.x/div-camX)*scale),y=(int)(h*.5+(p.z/div-camZ)*scale);if(x<0||x>=w||y<0||y>=h)continue;
            boolean stale=age>60;int color=c.getBoolean("destroyed")?0xff666666:stale?0xffb5a88d:0xffff7864;g.fill(x-3,y-3,x+4,y+4,color);
            g.drawString(mc.font,(stale?"? ":"")+name(c.getString("kind"))+(stale?" "+age/20+"秒前":""),x+6,y-4,color,false);
        }
    }
    private static void fillRegion(GuiGraphics g,CampaignRegion r,int left,int right,int y,int h,int w,double camX,double camZ,double scale,double div){
        java.util.List<double[]> gaps=new ArrayList<>();double worldZ=((y-h*.5)/scale+camZ)*div;
        for(var hole:r.exclusions){double dz=worldZ-hole.z;if(Math.abs(dz)>=hole.y)continue;double dx=Math.sqrt(hole.y*hole.y-dz*dz);gaps.add(new double[]{w*.5+((hole.x-dx)/div-camX)*scale,w*.5+((hole.x+dx)/div-camX)*scale});}
        gaps.sort(java.util.Comparator.comparingDouble(a->a[0]));int cursor=left;
        for(var gap:gaps){int a=Math.max(left,(int)Math.floor(gap[0])),b=Math.min(right,(int)Math.ceil(gap[1]));if(b<=cursor||a>=right)continue;if(a>cursor)g.fill(cursor,y,a,Math.min(h,y+2),0x30000000|r.color);cursor=Math.max(cursor,b);}
        if(cursor<right)g.fill(cursor,y,right,Math.min(h,y+2),0x30000000|r.color);
    }
    private static String name(String s){return switch(s){case "FIGHTER"->"战斗机";case "BOMBER"->"轰炸机";case "SHIP"->"导弹舰";case "RADAR"->"雷达";case "PAC2","PAC3"->s;case "COMMAND"->"指挥节点";case "SUPPLY"->"补给";default->"未知目标";};}
}
