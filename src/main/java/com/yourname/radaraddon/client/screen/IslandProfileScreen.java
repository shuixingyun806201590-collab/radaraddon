package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.network.IslandProfilePacket;
import com.yourname.radaraddon.vs2.IslandProfileRow;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

public final class IslandProfileScreen extends Screen {
    private IslandProfilePacket data;
    private long selected;
    private int x,y,w,h,split,offset,age;
    private String tooltip;
    private static final int WHITE=0xffe3eef6, MUTED=0xff9cadbd, CYAN=0xff64dfd5, GOLD=0xffffbf70;
    private IslandProfileScreen(IslandProfilePacket p) {
        super(Component.literal("VS 物理分析"));
        data=p; selected=p.focus();
    }
    public static void accept(IslandProfilePacket p) {
        Minecraft mc=Minecraft.getInstance();
        if (mc.screen instanceof IslandProfileScreen screen) {
            screen.data=p;
            if(p.focus()>0) screen.selected=p.focus();
        } else if (p.open()) mc.setScreen(new IslandProfileScreen(p));
    }
    @Override public boolean isPauseScreen() { return false; }
    private void run(String command) {
        if (minecraft!=null && minecraft.player!=null) minecraft.player.connection.sendCommand("vsphys "+command);
    }
    @Override public void tick() {
        if (++age%60==0) run("profile watch");
    }
    private IslandProfileRow current() {
        for (var r:data.rows()) if(r.id()==selected) return r;
        if(data.rows().isEmpty()) return null;
        var first=data.rows().get(0);
        if(selected!=0) return null;
        selected=first.id();
        return first;
    }
    private void button(int idx,String name,Runnable action) {
        int unit=(w-12)/6;
        addRenderableWidget(Button.builder(Component.literal(name),b->action.run())
            .bounds(x+6+idx*unit,y+h-23,unit-2,17).build());
    }
    @Override protected void init() {
        w=Math.min(584,width-8); h=Math.min(302,height-8);
        x=(width-w)/2; y=(height-h)/2; split=Math.max(98,w*35/100);
        button(0,"定位",()->{ if(current()!=null) {run("locate "+selected); onClose();} });
        button(1,"高亮",()->{ if(current()!=null) {IslandHighlight.show(current(),data.rows()); onClose();} });
        button(2,"导出",()->run("export"));
        button(3,"调度开",()->run("lod on"));
        button(4,"调度关",()->run("lod off"));
        button(5,"退出",this::onClose);
    }
    private int visible() { return Math.max(1,(h-102)/22); }
    private void line(GuiGraphics g,String s,int left,int top,int span,int color,int mx,int my) {
        if(font.width(s)>span) {
            if(mx>=left && mx<left+span && my>=top-1 && my<top+10) tooltip=s;
            s=font.plainSubstrByWidth(s,Math.max(0,span-10))+"…";
        }
        g.drawString(font,s,left,top,color,false);
    }
    private static String fmt(String s,Object... args) { return String.format(Locale.ROOT,s,args); }
    @Override public void render(GuiGraphics g,int mx,int my,float pt) {
        renderBackground(g); tooltip=null;
        g.fill(x,y,x+w,y+h,0xff101c29);
        g.fill(x,y,x+w,y+2,CYAN);
        g.fill(x+split,y+43,x+split+1,y+h-45,0xff304356);
        line(g,"VS  /  结构耗时",x+8,y+9,95,CYAN,mx,my);
        line(g,data.summary(),x+105,y+9,w-111,WHITE,mx,my);
        line(g,data.policy(),x+8,y+25,w-16,MUTED,mx,my);
        line(g,"高耗时结构 · 滚轮翻页",x+8,y+43,split-13,GOLD,mx,my);
        offset=Mth.clamp(offset,0,Math.max(0,data.rows().size()-visible()));
        var selectedRow=current();
        for (int i=0;i<visible() && i+offset<data.rows().size();i++) {
            var r=data.rows().get(i+offset);
            int top=y+56+i*22;
            boolean over=mx>=x+4 && mx<x+split && my>=top && my<top+21;
            if(r.id()==selected || over) g.fill(x+4,top,x+split-3,top+21,r.id()==selected?0xff214355:0xff203345);
            line(g,"#"+r.id()+" "+r.name(),x+8,top+1,split-14,r.id()==selected?CYAN:WHITE,mx,my);
            line(g,r.samples()==0?"未映射":fmt("岛峰 %.3f ms",r.peakMs()),x+8,top+11,split-14,
                    r.peakMs()>=8?0xffff8376:MUTED,mx,my);
        }
        int l=x+split+9,span=w-split-17;
        if(selectedRow==null) {
            line(g,data.rows().isEmpty()?"等待动态结构采样…":"目标未在当前榜单，请选择结构",l,y+58,span,WHITE,mx,my);
        } else {
            var r=selectedRow;
            String group=Arrays.toString(r.group());
            String[] lines={"#"+r.id()+"  "+r.name()+"  ·  "+r.location(),r.structure(),r.membership(),
                fmt("岛均 %.3f ms   峰 %.3f ms   独立 %d/%d",r.meanMs(),r.peakMs(),r.solo(),r.samples()),
                "峰值成员 "+group,r.change(),
                fmt("Java %.3f ms / 5t   回调 %d   力 %d   矩 %d",r.javaMs(),r.calls(),r.forces(),r.torques()),
                "最耗时  "+r.controller(),"最近 12 秒 · 每 5 tick 的岛峰值"};
            for(int i=0;i<lines.length;i++) line(g,lines[i],l,y+43+12*i,span,
                    i==0||i==3?CYAN:i==5?GOLD:WHITE,mx,my);
            int bottom=y+h-48,chartH=bottom-(y+154);
            if(chartH>5) {
                float peak=0.001f;
                for(float v:r.history()) peak=Math.max(peak,v);
                g.fill(l,bottom-chartH,l+span,bottom,0xff0a1420);
                for(int j=0;j<r.history().length;j++) {
                    float v=r.history()[j];
                    if(v<0) continue;
                    int x0=l+j*span/r.history().length,x1=l+(j+1)*span/r.history().length;
                    g.fill(x0,bottom-Math.max(1,Math.round(chartH*v/peak)),Math.max(x0+1,x1-1),bottom,v>=8?GOLD:CYAN);
                    if(mx>=x0 && mx<x1 && my>=bottom-chartH && my<bottom) tooltip=fmt("%.3f ms",v);
                }
            }
        }
        line(g,data.experiment().isBlank()?"共享岛耗时由整组共同产生，不能按船累加。悬停可看完整内容。":data.experiment(),
                x+8,y+h-39,w-16,GOLD,mx,my);
        super.render(g,mx,my,pt);
        if(tooltip!=null) g.renderComponentTooltip(font,List.of(Component.literal(tooltip)),mx,my);
    }
    @Override public boolean mouseScrolled(double mx,double my,double delta) {
        offset=Mth.clamp(offset+(delta<0?1:-1),0,Math.max(0,data.rows().size()-visible()));return true;
    }
    @Override public boolean mouseClicked(double mx,double my,int b) {
        if(b==0 && mx>=x && mx<x+split && my>=y+56 && my<y+56+visible()*22) {
            int i=offset+(int)(my-y-56)/22;
            if(i<data.rows().size()) selected=data.rows().get(i).id();
            return true;
        }
        return super.mouseClicked(mx,my,b);
    }
}
