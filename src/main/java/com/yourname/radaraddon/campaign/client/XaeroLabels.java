package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.campaign.CampaignSite;
import com.yourname.radaraddon.client.StrikeTargetClient;
import com.yourname.radaraddon.strike.StrikeZoneSnap;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

import java.util.List;

/** Render-thread scratch shared by the campaign, the siege and the GuiMap overlay in this frame. */
public final class XaeroLabels {
    private static final XaeroLabels FRAME=new XaeroLabels();
    private static final int[] DX={0,0,1,-1,1,-1,1,-1}, DY={1,-1,0,0,1,1,-1,-1};
    private final int[] boxes=new int[1024*4];
    private final String[] queued=new String[256];
    private final int[] anchors=new int[queued.length*3];
    private int w,h,used,count;
    private double zoom;
    boolean activeSiege;
    private List<XaeroTownMarker> towns=List.of();
    private XaeroLegend legend;
    private List<StrikeZoneSnap> targets;

    private XaeroLabels() {}

    /** No Xaero-specific marks on /campaign map. Never change a waypoint or an aim point. */
    public static void overlay(XaeroLegend bar,List<StrikeZoneSnap> live) {
        FRAME.legend=bar;
        FRAME.targets=live;
    }

    public static XaeroLabels current() { return FRAME; }

    static void districts(ListTag regions) {
        FRAME.towns=XaeroTownMarker.read(regions);
        if (regions!=null) {
            var cities=OperationView.atlas.getList("cities",10);
            for (var town:FRAME.towns) town.chart(cities);
        }
    }

    static XaeroLabels begin(int w,int h,double zoom) {
        FRAME.w=w;
        FRAME.h=h;
        FRAME.zoom=zoom;
        FRAME.count=FRAME.used=0;
        FRAME.activeSiege=false;
        return FRAME;
    }

    private int occupy(int x,int y,int rx,int ry) {
        if (used>=boxes.length || x+rx<0 || x-rx>w || y+ry<0 || y-ry>h) return -1;
        int pos=used;
        boxes[used++]=x;
        boxes[used++]=y;
        boxes[used++]=rx;
        boxes[used++]=ry;
        return pos;
    }

    int x(int pos) { return boxes[pos]; }
    int y(int pos) { return boxes[pos+1]; }

    private boolean open(int x,int y,int rx,int ry) {
        for (int i=0;i<used;i+=4)
            if (Math.abs(x-boxes[i])<rx+boxes[i+2]+1 && Math.abs(y-boxes[i+1])<ry+boxes[i+3]+1) return false;
        return true;
    }

    int reserve(int x,int y,int radius) {
        return open(x,y,radius,radius) ? occupy(x,y,radius,radius) : -1;
    }

    /** Prefer exact icon positions. When icons crowd an objective, move only the drawn badge. */
    int badge(int x,int y,int radius) {
        if (w==0 || h==0) return -1;
        int pos=reserve(x,y,radius);
        if (pos>=0) return pos;
        for (int d=radius*2+2;d<=radius*2+15;d+=11) {
            for (int i=0;i<DX.length;i++) {
                int nx=x+DX[i]*d,ny=y+DY[i]*d;
                if (nx<radius || nx>w-radius || ny<radius || ny>h-radius) continue;
                pos=reserve(nx,ny,radius);
                if (pos>=0) return pos;
            }
        }
        return -1;
    }

    // Try above/below/right/left, then diagonals. Long strings stay inside the screen at the edges.
    int place(int x,int y,int rx,int ry,int gap) {
        if (rx*2+2>w || ry*2+2>h || x<0 || x>w || y<0 || y>h) return -1;
        if (gap==0 && x>=rx && x<=w-rx && y>=ry && y<=h-ry && open(x,y,rx,ry))
            return occupy(x,y,rx,ry);
        int rings=zoom<.04 ? 1 : 2;
        int dx=rx+Math.max(12,gap-ry),dy=Math.max(ry+12,gap);
        for (int k=0;k<rings;k++) for (int i=0;i<DX.length;i++) {
            int nx=x+DX[i]*(dx+k*12),ny=y+DY[i]*(dy+k*(2*ry+2));
            nx=Math.max(rx+1,Math.min(w-rx-1,nx));
            ny=Math.max(ry+1,Math.min(h-ry-1,ny));
            if (open(nx,ny,rx,ry)) return occupy(nx,ny,rx,ry);
        }
        return -1;
    }

    public void priority(GuiGraphics g,Font font,String text,int x,int y,int gap) {
        if (text.indexOf('§')>=0) text=ChatFormatting.stripFormatting(text);
        if (text.isEmpty()) return;
        int width=font.width(text),rx=(width+1)/2+4,ry=(font.lineHeight+1)/2+2;
        int pos=place(x,y,rx,ry,gap);
        if (pos<0) return;
        x=x(pos); y=y(pos);
        g.fill(x-rx+1,y-ry,x+rx-1,y+ry,0xc90d141b);
        g.fill(x-rx,y-ry+1,x-rx+1,y+ry-1,0xc90d141b);
        g.fill(x+rx-1,y-ry+1,x+rx,y+ry-1,0xc90d141b);
        g.drawString(font,text,x-width/2,y-font.lineHeight/2,0xfff0f3f6,false);
    }

    void enqueue(String text,int x,int y,int gap) {
        if (count==queued.length) return;
        int pos=count*3;
        anchors[pos]=x;
        anchors[pos+1]=y;
        anchors[pos+2]=gap;
        queued[count++]=text;
    }

    void places(GuiGraphics g,Font font) {
        for (int i=0;i<count;i++) {
            int pos=i*3;
            priority(g,font,queued[i],anchors[pos],anchors[pos+1],anchors[pos+2]);
            queued[i]=null;
        }
        count=0;
    }

    void world(ThreatCanvas c,XaeroViewport view,CompoundTag state) {
        // Fixed targets and flags win over adjacent text, but do not consume mouse clicks.
        if (targets!=null) {
            if (legend!=null) occupy(legend.x()+legend.width()/2,legend.y()+11,legend.width()/2+1,12);
            for (var target:targets) if (target.active)
                fixed(view,target.x,target.z,11);
            for (var target:StrikeTargetClient.targets()) {
                fixed(view,target.cx,target.cz,8);
                double top=Double.POSITIVE_INFINITY;
                for (int i=0;i<target.verts();i++) top=Math.min(top,view.y(target.pz[i]));
                if (view.near(view.x(target.cx),top-15,13))
                    occupy((int)Math.round(view.x(target.cx)),(int)Math.round(top-15),8,12);
            }
        }
        var sites=state.getList("sites",10);
        for (int i=0;i<sites.size();i++) {
            var site=sites.getCompound(i);
            fixed(view,site.getDouble("x"),site.getDouble("z"),site.getInt("state")==CampaignSite.CONTESTED?11:7);
            if (!site.contains("side")) continue;
            var side=site.getList("side",10);
            for (int j=0;j<side.size();j++) {
                var aim=side.getCompound(j);
                fixed(view,aim.getDouble("x"),aim.getDouble("z"),8);
            }
        }
        markers(c,view,state.getList("convoys",10),true);
        markers(c,view,state.getList("signals92",10),false);
        for (int i=0;i<sites.size();i++) {
            var site=sites.getCompound(i);
            double x=view.x(site.getDouble("x")),y=view.y(site.getDouble("z"));
            if (!view.near(x,y,0)) continue;
            int status=site.getInt("state");
            if (zoom<.025 && status!=CampaignSite.CONTESTED && status!=CampaignSite.QUEUED) continue;
            String title="据点 "+site.getInt("id");
            if (status==CampaignSite.QUEUED) title+=" · 排队 #"+site.getInt("queue");
            enqueue(title,(int)Math.round(x),(int)Math.round(y),20);
        }
        for (int i=0;i<towns.size();i++) towns.get(i).draw(c,view,this,SiegeClient.siege);
    }

    private void fixed(XaeroViewport view,double wx,double wz,int r) {
        double x=view.x(wx),y=view.y(wz);
        if (view.near(x,y,r)) occupy((int)Math.round(x),(int)Math.round(y),r,r);
    }

    private void markers(ThreatCanvas c,XaeroViewport view,ListTag rows,boolean convoy) {
        for (int i=0;i<rows.size();i++) {
            var mark=rows.getCompound(i);
            double x=view.x(mark.getDouble("x")),y=view.y(mark.getDouble("z"));
            if (!view.near(x,y,0)) continue;
            int px=(int)Math.round(x),py=(int)Math.round(y);
            int color=convoy ? mark.getInt("alive")>0?0xffad45:0x929598 : 0xff8d26;
            int pos=badge(px,py,4);
            if (pos>=0) {
                if (x(pos)!=px || y(pos)!=py) c.mapLine(px,py,x(pos),y(pos),.8,color,.9f);
                px=x(pos); py=y(pos);
                c.mapLine(px-3,py,px+4,py,7,color,1);
            }
            enqueue(convoy ? "车队 "+mark.getInt("alive")+"/3" : "橙烟 "+mark.getInt("left")+"s",px,py,13);
        }
    }
}
