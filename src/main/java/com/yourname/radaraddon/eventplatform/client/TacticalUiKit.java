package com.yourname.radaraddon.eventplatform.client;

import com.yourname.radaraddon.client.GuiShaderSafeMesh;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import java.util.regex.Pattern;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.alpha;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.center;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.text;
import static com.yourname.radaraddon.eventplatform.client.EventClient.rows;
import static com.yourname.radaraddon.eventplatform.client.EventClient.state;

final class TacticalUiKit {
    static final int MASK=0xc0080a0d, CARD=0xd816191d, TILE=0xe61d2126, WELL=0xee101215, EDGE=0x22ffffff,
            GOLD=0xffd98a2b, HOT=0xffeca03e, RED=0xffc44348, BLUE=0xff3f78b8, GREEN=0xff4da86a,
            WARN=0xffd94a4a, TEXT=0xffeceae4, MUTED=0xff7e8690, DIM=0xff666d76, INK=0xff101215;
    private static final Pattern UUID=Pattern.compile("(?i)[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}");
    private static final String[] TEAMS={"red","blue"};
    private static final float[] COS=new float[65], SIN=new float[65];
    static {
        for (int i=0;i<=64;i++) { COS[i]=(float)Math.cos(i*Math.PI/32); SIN[i]=(float)Math.sin(i*Math.PI/32); }
    }
    private TacticalUiKit() {}
    static String readable(String s) { return s.length()<36 ? s : UUID.matcher(s).replaceAll("阵地"); }
    static int tint(String team) { return "red".equals(team)?RED:"blue".equals(team)?BLUE:MUTED; }

    static void drawBackdrop(GuiGraphics g,int w,int h,boolean op,boolean split) {
        g.fillGradient(0,0,w,h,op?MASK:0x45080a0d,op?MASK:0x88080a0d);
        if (!split) return;
        var p=g.pose();
        p.pushPose();
        p.translate(w,0,0);
        p.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(90));
        g.fillGradient(32,0,h,w/2,alpha(BLUE,144),alpha(BLUE,0));
        g.fillGradient(32,w/2,h,w,alpha(RED,0),alpha(RED,144));
        p.popPose();
    }
    static void drawMatteCard(GuiGraphics g,int x,int y,int w,int h,int color) {
        g.fill(x,y,x+w,y+h,color);
        g.fill(x,y,x+w,y+1,EDGE);
    }
    static void drawTopNavBar(GuiGraphics g,int w) {
        g.fill(0,0,w,32,CARD);
        g.fill(0,31,w,32,EDGE);
    }
    static void drawInputSlot(GuiGraphics g,int x,int y,int w,boolean focus) {
        g.fill(x,y,x+w,y+16,WELL);
        g.fill(x,y+15,x+w,y+16,focus?GOLD:EDGE);
    }
    static void drawPrimaryBtn(GuiGraphics g,int x,int y,int w,int h,int ink,boolean hover) {
        g.fill(x,y,x+w,y+h,hover && ink==GOLD?HOT:ink);
        if (hover && ink!=GOLD) g.fill(x,y,x+w,y+h,EDGE);
    }
    static void drawGhostBtn(GuiGraphics g,int x,int y,int w,int h,boolean hover,boolean selected) {
        g.fill(x,y,x+w,y+h,hover?0x30ffffff:selected?0x28d98a2b:0x0effffff);
        if (selected) g.fill(x,y,x+2,y+h,GOLD);
    }
    static void pill(GuiGraphics g,int x,int y,int w,int h,int rgb) {
        int r=h/2;
        for (int i=0;i<h;i++) {
            int dx=(int)Math.round(r-Math.sqrt(r*r-Math.pow(i+.5-r,2)));
            g.fill(x+dx,y+i,x+w-dx,y+i+1,rgb);
        }
    }
    static void drawToggleSwitch(GuiGraphics g,int x,int y,boolean on,boolean active) {
        pill(g,x,y,23,12,!active?DIM:on?GREEN:0xff454b51);
        pill(g,x+(on?12:1),y+1,10,10,active?TEXT:MUTED);
    }
    static void heading(GuiGraphics g,Font f,String label,int x,int y,float scale,int ink) {
        g.pose().pushPose();
        g.pose().translate(x,y,0);
        g.pose().scale(scale,scale,1);
        text(g,f,label,0,0,ink);
        g.pose().popPose();
    }
    static void drawSquadPips(GuiGraphics g,int x,int y,int w,int n,int limit,int color) {
        int filled=(int)Math.ceil(n*16.0/Math.max(1,limit));
        for (int i=0;i<16;i++) g.fill(x+w*i/16,y,x+w*(i+1)/16-2,y+5,i<filled?color:0x52ffffff);
    }
    static void drawSegmentedBar(GuiGraphics g,int x,int y,int w,double fraction) {
        for (int i=0;i<10;i++) g.fill(x+w*i/10,y,x+w*(i+1)/10-1,y+4,i<Math.ceil(10*fraction)?GOLD:EDGE);
    }
    static void ring(GuiGraphics g,float x,float y,float rx,float ry,int color,boolean fill,boolean ticks) {
        var out=GuiShaderSafeMesh.quads(g);
        var m=g.pose().last().pose();
        float r=(color>>16&255)/255f,b=(color&255)/255f,c=(color>>8&255)/255f,a=(color>>>24)/255f;
        float inset=1-Math.min(1,1/Math.max(1,rx));
        for (int i=0;i<64;i++) {
            float u=COS[i]*rx,v=SIN[i]*ry,j=COS[i+1]*rx,k=SIN[i+1]*ry;
            if (fill) GuiShaderSafeMesh.quad(out,m,x,y,x+j,y+k,x+u,y+v,x,y,r,c,b,a*.14f);
            GuiShaderSafeMesh.quad(out,m,x+u,y+v,x+u*inset,y+v*inset,x+j*inset,y+k*inset,x+j,y+k,r,c,b,a);
            if (ticks) {
                float t=i%8==0?1.09f:1.04f,dx=-SIN[i]*.85f,dy=COS[i]*.85f;
                GuiShaderSafeMesh.quad(out,m,x+u,y+v,x+u+dx,y+v+dy,x+u*t+dx,y+v*t+dy,x+u*t,y+v*t,r,c,b,a);
            }
        }
    }
    static int status(CompoundTag n) {
        if ("DESTROYED".equals(n.getString("state"))) return MUTED;
        if (n.getInt("ammo")==0) return WARN;
        return "SILENT".equals(n.getString("state")) || !n.getBoolean("ready") ? GOLD:GREEN;
    }
    private static BlockPos runway(CompoundTag base) {
        return base.getBoolean("hasCenter")?BlockPos.of(base.getLong("center")):
                base.getBoolean("hasSpawn")?BlockPos.of(base.getLong("spawn")):null;
    }
    static void drawMiniAirspaceMap(GuiGraphics g,Font f,int x,int y,int w,int h) {
        drawMatteCard(g,x,y,w,h,CARD);
        boolean compact=h<65;
        if (!compact) {
            text(g,f,"空域态势",x+7,y+6,TEXT);
            EventStyle.right(g,f,"N ↑",x+w-6,y+6,MUTED);
            y+=20; h-=20;
        } else {
            int cx=x+w/2,cy=y+h/2;
            ring(g,cx,cy,22,22,0x52ffffff,false,false);
            ring(g,cx,cy,11,11,0x35ffffff,false,false);
            g.fill(cx,y+1,cx+1,y+h,EDGE);
            g.fill(x,cy,x+w,cy+1,EDGE);
        }
        for (int i=0;i<w;i+=14) g.fill(x+i,y,x+i+1,y+h,0x0effffff);
        for (int i=0;i<h;i+=14) g.fill(x,y+i,x+w,y+i+1,0x0effffff);
        var stations=rows("nodes");
        double x0=Double.POSITIVE_INFINITY,x1=-x0,z0=x0,z1=-x0;
        for (String team:TEAMS) {
            var p=runway(state().getCompound(team+"base"));
            if (p==null) continue;
            x0=Math.min(x0,p.getX()); x1=Math.max(x1,p.getX());
            z0=Math.min(z0,p.getZ()); z1=Math.max(z1,p.getZ());
        }
        for (int i=0;i<stations.size();i++) {
            var n=stations.getCompound(i);
            double px=n.getInt("x"),pz=n.getInt("z"),r=Math.max(0,n.getInt("range"));
            x0=Math.min(x0,px-r); x1=Math.max(x1,px+r);
            z0=Math.min(z0,pz-r); z1=Math.max(z1,pz+r);
        }
        if (!Double.isFinite(x0)) { center(g,f,"暂无阵地数据",x+w/2,y+h/2-4,MUTED); return; }
        double k=Math.min((w-22)/Math.max(1,x1-x0),(h-22)/Math.max(1,z1-z0));
        double ox=x+w*.5-(x0+x1)*.5*k,oz=y+h*.5-(z0+z1)*.5*k;
        for (int i=0;i<stations.size();i++) {
            var n=stations.getCompound(i);
            int u=(int)Math.round(ox+k*n.getInt("x")),v=(int)Math.round(oz+k*n.getInt("z"));
            float r=(float)Math.max(2,k*n.getInt("range"));
            ring(g,u,v,r,r,alpha(status(n)==MUTED?MUTED:tint(n.getString("team")),196),true,false);
            g.fill(u-2,v-2,u+2,v+2,status(n));
        }
        for (String team:TEAMS) {
            var p=runway(state().getCompound(team+"base"));
            if (p==null) continue;
            int u=(int)Math.round(ox+k*p.getX()),v=(int)Math.round(oz+k*p.getZ());
            g.fill(u-8,v+3,u+8,v+8,tint(team));
            for (int i=-6;i<7;i+=5) g.fill(u+i,v+5,u+i+3,v+6,TEXT);
        }
    }
}
