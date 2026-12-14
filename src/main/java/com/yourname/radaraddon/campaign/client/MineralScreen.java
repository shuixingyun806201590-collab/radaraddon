package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.client.worldmap.*;
import com.yourname.radaraddon.campaign.*;
import com.yourname.radaraddon.industry.Deposit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import java.util.*;

public final class MineralScreen extends Screen {
    private final Screen parent;
    private final WorldMapView camera=new WorldMapView();
    private final Map<Long,Deposit> known=new HashMap<>();
    private OperationView view;
    private int ticks;
    private boolean received;
    private static final int GOLD=0xffffcf76,MINT=0xff71ffbe;

    public MineralScreen(Screen parent) {
        super(Component.literal("资源勘探"));
        this.parent=parent;
    }
    public static void open() { Minecraft.getInstance().setScreen(new MineralScreen(null)); }

    static void receive(int[] a) {
        if(!(Minecraft.getInstance().screen instanceof MineralScreen m)) return;
        m.known.clear();
        for(int i=0;i+3<a.length;i+=4) {
            if(a[i+2]<0 || a[i+2]>=4 || a[i+3]<0 || a[i+3]>2) continue;
            Deposit d=new Deposit(a[i],a[i+1],a[i+2],a[i+3]);
            m.known.put(d.key(),d);
        }
        m.received=true;
    }
    private void home() {
        if(minecraft.player==null) return;
        camera.center(minecraft.player.getX(),minecraft.player.getZ());
        camera.pxPerBlock=Math.max(.17,Math.min(width,height)/950.);
    }
    @Override protected void init() {
        view=new OperationView(camera,8,28,width-16,height-67);
        home();
        WorldMapEngine.INSTANCE.mapOpen=true;
        addRenderableWidget(Button.builder(Component.literal("定位"),b->home()).bounds(width-102,5,44,17).build());
        addRenderableWidget(Button.builder(Component.literal("返回"),b->onClose()).bounds(width-53,5,44,17).build());
        poll();
    }
    private void poll() {
        CampaignNetwork.operations(new OperationRequest(BlockPos.ZERO,OperationRequest.READ,0,0,-9,new int[0],""));
    }
    @Override public void tick() { if(++ticks%(received?100:12)==0) poll(); }
    @Override public void removed() { WorldMapEngine.INSTANCE.mapOpen=false; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public boolean mouseDragged(double x,double y,int b,double dx,double dy) {
        if(y<28||y>height-39) return false;
        camera.panPixels(dx,dy);
        return true;
    }
    @Override public boolean mouseScrolled(double x,double y,double d) {
        camera.zoomAt(x,y,view.x,view.y,view.w,view.h,Math.pow(1.25,d));
        return true;
    }

    private void circle(GuiGraphics g,int x,int y,int radius,int ink) {
        for(int i=0;i<32;i++) {
            double a=i*Math.PI/16,b=a+Math.PI/24;
            view.line(g,x+radius*Math.cos(a),y+radius*Math.sin(a),x+radius*Math.cos(b),y+radius*Math.sin(b),ink,1);
        }
    }

    @Override public void render(GuiGraphics g,int mx,int my,float pt) {
        g.fill(0,0,width,height,0xff041311);
        g.drawString(font,"资源勘探   /   "+(received?"已标记 "+known.size():"同步中"),10,10,MINT,false);
        String note="黄色为搜索范围，绿色为勘探记录";
        g.enableScissor(view.x,view.y,view.x+view.w,view.y+view.h);
        try {
            WorldMapPainter.draw(g,view.x,view.y,view.w,view.h,camera);
            g.fill(view.x,view.y,view.x+view.w,view.y+view.h,0x55001412);
            if(camera.pxPerBlock*Deposit.CELL>=58) {
                int x0=Deposit.cell(view.wx(view.x)),z0=Deposit.cell(view.wz(view.y));
                int x1=Deposit.cell(view.wx(view.x+view.w)),z1=Deposit.cell(view.wz(view.y+view.h));
                for(int a=x0;a<=x1;a++) for(int b=z0;b<=z1;b++) {
                    int x=Deposit.center(a),z=Deposit.center(b);
                    if(known.containsKey(Deposit.key(x,z))) continue;
                    int sx=view.sx(x),sy=view.sy(z),r=(int)(116*camera.pxPerBlock);
                    circle(g,sx,sy,r,GOLD);
                    g.drawCenteredString(font,"?",sx,sy-4,GOLD);
                    if(Math.hypot(mx-sx,my-sy)<r) note="待勘探  /  靠近 X "+x+"  Z "+z+" 后使用勘探仪";
                }
            } else note="放大查看待勘探区域";
            for(Deposit d:known.values()) {
                int x=view.sx(d.x()),y=view.sy(d.z());
                if(x<0||x>width||y<0||y>height) continue;
                int r=(int)(Deposit.RADIUS*camera.pxPerBlock);
                if(r>9) circle(g,x,y,r,MINT);
                g.fill(x-3,y-3,x+4,y+4,MINT);
                if(camera.pxPerBlock>.20) g.drawCenteredString(font,Deposit.GRADES[d.grade()]+Deposit.NAMES[d.kind()],x,y+7,MINT);
                if(Math.hypot(mx-x,my-y)<Math.max(14,r)) note=d.label()+"  /  开采半径 24 格";
            }
            if(minecraft.player!=null) {
                int x=view.sx(minecraft.player.getX()),y=view.sy(minecraft.player.getZ());
                g.fill(x-5,y-1,x+6,y+2,0xffffffff);
                g.fill(x-1,y-5,x+2,y+6,0xffffffff);
            }
        } finally { g.disableScissor(); }
        g.drawString(font,font.plainSubstrByWidth(note,width-16),8,height-31,GOLD,false);
        g.drawString(font,font.plainSubstrByWidth("拖动平移  ·  滚轮缩放  ·  /mineral 查看采集与分享说明",width-16),8,height-16,MINT,false);
        super.render(g,mx,my,pt);
    }
}
