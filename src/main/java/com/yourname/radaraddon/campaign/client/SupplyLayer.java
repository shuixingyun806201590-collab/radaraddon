package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.factory.FactoryNetwork;
import com.yourname.radaraddon.company.tech.HeavyRecipes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.util.Mth;
import java.util.function.Consumer;

/** A read-only map overlay. Factory selection consumes map input before any tactical commands. */
final class SupplyLayer {
    static final int MINT=0xff74ffbf,RED=0xfff68972,GOLD=0xffffce79,BLUE=0xff75baff,PAPER=0xffdfeae5;
    private CompoundTag data=new CompoundTag();
    private final Consumer<String> receiver;
    private int scroll;
    private boolean enabled;
    private final String recipe;
    SupplyLayer(Consumer<String> receiver,String recipe) { this.receiver=receiver;this.recipe=recipe;enabled=picking(); }
    boolean picking() { return receiver!=null; }
    boolean enabled() { return enabled; }
    void update(CompoundTag next) { data=next; }
    void poll(BlockPos hall) {
        if(enabled && hall!=null) FactoryNetwork.request(FactoryNetwork.Kind.MAP,hall,"","",0,false);
    }
    void toggle(BlockPos hall) { if(!picking()) { enabled=!enabled; poll(hall); } }
    static int color(int level) { return level>=70?MINT:level>=35?GOLD:RED; }
    private static void ring(GuiGraphics g,OperationView m,int x,int y,double r,int color) {
        if(x+r<m.x || x-r>m.x+m.w || y+r<m.y || y-r>m.y+m.h) return;
        int n=Mth.clamp((int)(r*.65),16,80);
        double a=x+r,b=y;
        for(int i=1;i<=n;i++) {
            double rad=i*2*Math.PI/n,c=x+r*Math.cos(rad),d=y+r*Math.sin(rad);
            m.line(g,a,b,c,d,color,1.25f); a=c; b=d;
        }
    }
    private static void dashed(GuiGraphics g,OperationView m,int x,int y,int x1,int y1,int color,boolean air) {
        if(Math.max(x,x1)<m.x || Math.min(x,x1)>m.x+m.w || Math.max(y,y1)<m.y || Math.min(y,y1)>m.y+m.h) return;
        double len=Math.hypot(x1-x,y1-y);
        if(len<.5) return;
        double dx=(x1-x)/len,dy=(y1-y)/len;
        // Limit work even for long offscreen routes at street-level zoom.
        double center=(m.x+m.w*.5-x)*dx+(m.y+m.h*.5-y)*dy;
        double r=Math.hypot(m.w,m.h)*.51,step=air?13:8;
        for(double t=Math.max(0,Math.floor((center-r)/step)*step);t<Math.min(len,center+r);t+=step) {
            double to=Math.min(len,t+step*.62);
            m.line(g,x+t*dx,y+t*dy,x+to*dx,y+to*dy,color,air?1.3f:1.8f);
        }
    }
    private ListTag bases() { return data.getList("bases",10); }
    private String reason(CompoundTag base) {
        if(!base.getBoolean("ready"))return base.getString("reason").isBlank()?"基地未就绪":base.getString("reason");
        if(!picking()||!base.getBoolean("sea")||!HeavyRecipes.isUnit(recipe)
                ||HeavyRecipes.carrierEligible(recipe,base.getBoolean("barracks")))return "";
        return HeavyRecipes.carrierEligible(recipe,true)?"需同舰军营在线":"该编制仅限陆基";
    }
    void draw(GuiGraphics g,OperationView m,int mx,int my) {
        if(!enabled) return;
        var font=Minecraft.getInstance().font;
        double scale=m.v.pxPerBlock;
        for(var tag:data.getList("zones",10)) {
            var t=(CompoundTag)tag;
            int n=t.getInt("supply"),x=m.sx(t.getInt("x")),y=m.sy(t.getInt("z"));
            int r=Math.max(3,(int)Math.round(scale*t.getInt("radius")));
            if(x+r<m.x||x-r>m.x+m.w||y+r<m.y||y-r>m.y+m.h) continue;
            g.fill(x-r,y-r,x+r+1,y+r+1,color(n)&0x28ffffff);
            if(r>=22) g.drawCenteredString(font,n+"%",x,y+9,color(n));
        }
        for(var tag:data.getList("routes",10)) {
            var t=(CompoundTag)tag;
            boolean air=t.getBoolean("air");
            int[] p=t.getIntArray("points");
            int color=t.getBoolean("broken")?RED:air?BLUE:MINT;
            for(int i=2;i+1<p.length;i+=2) dashed(g,m,m.sx(p[i-2]),m.sy(p[i-1]),m.sx(p[i]),m.sy(p[i+1]),color,air);
        }
        for(var tag:data.getList("fobs",10)) {
            var t=(CompoundTag)tag;
            int x=m.sx(t.getInt("x")),y=m.sy(t.getInt("z")),ink=color(t.getInt("supply"));
            ring(g,m,x,y,Math.max(4,scale*t.getInt("radius")),ink);
            g.fill(x-2,y-2,x+3,y+3,ink);
            if(Math.hypot(x-mx,y-my)<11) g.drawCenteredString(font,t.getString("name")+" "+t.getInt("supply")+"%",x,y-15,ink);
        }
        for(var tag:bases()) {
            var t=(CompoundTag)tag;
            if(!t.contains("x")||!t.contains("z"))continue;
            int x=m.sx(t.getInt("x")),y=m.sy(t.getInt("z"));
            boolean sea=t.getBoolean("sea"),hot=Math.hypot(x-mx,y-my)<10;
            if(sea) ring(g,m,x,y,Math.max(4,300*scale),MINT);
            if(x<m.x-8||x>m.x+m.w+8||y<m.y-8||y>m.y+m.h+8) continue;
            String why=reason(t);
            int ink=!why.isEmpty()?GOLD:hot?MINT:BLUE;
            g.fill(x-7,y-7,x+7,y+7,ink);
            g.fill(x-6,y-6,x+6,y+6,0xff071b19);
            g.drawString(font,sea?"舰":"陆",x-4,y-4,ink,false);
            if(hot) g.drawCenteredString(font,t.getString("name")+" "+why,x,y-19,ink);
        }
        for(var tag:data.getList("losses",10)) {
            var t=(CompoundTag)tag;
            int x=m.sx(t.getInt("x")),y=m.sy(t.getInt("z"));
            m.line(g,x-4,y-4,x+4,y+4,RED,2); m.line(g,x+4,y-4,x-4,y+4,RED,2);
        }
        if(!picking()) {
            int y=m.y+m.h-39;
            g.fill(m.x+3,y,m.x+Math.min(185,m.w),y+14,0xdf071b19);
            g.drawString(font,"陆运 ≥70",m.x+7,y+3,MINT,false);
            g.drawString(font,"35–69",m.x+56,y+3,GOLD,false);
            g.drawString(font,"空运",m.x+94,y+3,BLUE,false);
            g.drawString(font,"低 / × 战损",m.x+121,y+3,RED,false);
        }
    }
    private int visible(int bar) { return Math.max(1,(bar-59)/37); }
    void scroll(double delta,int bar) {
        scroll=Mth.clamp(scroll-(int)Math.signum(delta),0,Math.max(0,bases().size()-visible(bar)));
    }
    void list(GuiGraphics g,int rail,int width,int bar,int mx,int my) {
        var font=Minecraft.getInstance().font;
        var list=bases();
        scroll(0,bar);
        g.fill(rail,30,width-5,bar,0xff101f22);
        g.drawString(font,"后方基地  /  "+list.size(),rail+5,39,MINT,false);
        if(list.isEmpty()) g.drawString(font,"尚无后方基地",rail+5,63,GOLD,false);
        for(int i=0;i<visible(bar) && i+scroll<list.size();i++) {
            var t=list.getCompound(scroll+i);
            String why=reason(t);
            int y=56+37*i,ink=why.isEmpty()?BLUE:GOLD;
            g.fill(rail+3,y,width-8,y+34,mx>=rail&&my>=y&&my<y+34?0xff27504e:0xff071b19);
            g.drawString(font,font.plainSubstrByWidth((t.getBoolean("sea")?"舰 ":"陆 ")+t.getString("name"),width-rail-17),rail+7,y+5,ink,false);
            String status=why.isEmpty()?"建材 "+t.getInt("materials")+"  燃料 "+t.getInt("fuel"):why;
            g.drawString(font,font.plainSubstrByWidth(status,width-rail-17),rail+7,y+20,PAPER,false);
        }
        g.drawString(font,"选择蓝色基地入账   /   琥珀色尚未达标   /   Esc 返回",10,bar+6,MINT,false);
    }
    boolean choose(OperationView m,int rail,int bar,double x,double y) {
        var list=bases();
        int hit=-1;
        if(x>=rail && y>=56 && y<56+visible(bar)*37) hit=scroll+(int)(y-56)/37;
        else if(x>=m.x && x<m.x+m.w && y>=m.y && y<m.y+m.h) {
            double best=11;
            for(int i=0;i<list.size();i++) {
                var t=list.getCompound(i);
                if(!t.contains("x")||!t.contains("z"))continue;
                double d=Math.hypot(x-m.sx(t.getInt("x")),y-m.sy(t.getInt("z")));
                if(d<best) { best=d; hit=i; }
            }
        }
        if(hit<0 || hit>=list.size()) return false;
        var base=list.getCompound(hit);
        String why=reason(base);
        if(!why.isEmpty()) {
            OperationView.message(why); return false;
        }
        receiver.accept(base.getString("id"));
        return true;
    }
}
