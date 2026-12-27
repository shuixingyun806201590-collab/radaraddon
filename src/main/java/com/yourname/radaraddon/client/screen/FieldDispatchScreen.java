package com.yourname.radaraddon.client.screen;

import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.Map;

/** Fax reader. Only a server receipt changes the stamp; the displayed issue number is the click target. */
public final class FieldDispatchScreen extends Screen {
    private static final int PAPER=0xffd8d5c7, INK=0xff1c2321, GREEN=0xff274239;
    private static final int NIGHT=0xff04100c;
    private final Screen parent;
    private DispatchPress press;
    private final Map<Long,Long> waiting=new HashMap<>();
    private float scale, left, top;
    private int wing, page, count, timer;
    private long selected, receivedAt;
    private boolean signed;
    private long lastCover;

    public FieldDispatchScreen(Screen parent) {
        super(Component.literal("第七频道后方日报"));
        this.parent=parent;
    }

    @Override protected void init() {
        if(press==null) press=new DispatchPress(font);
        scale=Math.min(width/1000f,height/744f);
        left=(width-808*scale)/2;
        top=(height-652*scale)/2;
        wing=Math.min(198,Math.round(left/scale)-52);
        retry();
    }

    private void retry() {
        receivedAt=Util.getMillis();
        timer=0;
        FieldDispatchClient.refresh();
    }

    @Override public void tick() {
        if (timer==90 && archive().isEmpty() && parent instanceof CompanyHallScreen hall) hall.dispatchTimeout();
        if (++timer>=100) {
            timer=0;
            FieldDispatchClient.refresh();
        }
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public void removed() { if(press!=null) press.close(); super.removed(); }

    private static ListTag archive() {
        return FieldDispatchClient.latest().getList("issues",Tag.TAG_COMPOUND);
    }

    private int index(ListTag list) {
        for (int i=0;i<list.size();i++) if (list.getCompound(i).getLong("no")==selected) return i;
        return Math.min(page,Math.max(0,list.size()-1));
    }

    private void turn(int step) {
        var list=archive();
        int next=index(list)+step;
        if(next>=0 && next<list.size()) {
            selected=list.getCompound(next).getLong("no");
            signed=list.getCompound(next).getBoolean("claimed");
            HallAudio.FOLDER.play();
        }
    }

    @Override public boolean mouseScrolled(double x,double y,double amount) {
        if(amount!=0) turn(amount<0?1:-1);
        return true;
    }

    @Override public boolean keyPressed(int key,int scan,int modifiers) {
        if (key==GLFW.GLFW_KEY_LEFT || key==GLFW.GLFW_KEY_PAGE_UP) { turn(1); return true; }
        if (key==GLFW.GLFW_KEY_RIGHT || key==GLFW.GLFW_KEY_PAGE_DOWN) { turn(-1); return true; }
        if (key==GLFW.GLFW_KEY_HOME) { turn(-index(archive())); return true; }
        if (key==GLFW.GLFW_KEY_END) { turn(count-1-index(archive())); return true; }
        if (key==GLFW.GLFW_KEY_R && Util.getMillis()-receivedAt>=1000) { retry(); return true; }
        return super.keyPressed(key,scan,modifiers);
    }

    private boolean arrow(double x,double y,boolean older) {
        return Math.abs(x-(older?-wing:808+wing))<=42 && y>=588 && y<=681;
    }

    private static boolean receipt(double x,double y) {
        return x>=541 && x<=760 && y>=584 && y<=632;
    }

    @Override public boolean mouseClicked(double mx,double my,int button) {
        if (button!=0) return super.mouseClicked(mx,my,button);
        double x=(mx-left)/scale,y=(my-top)/scale;
        if (arrow(x,y,true)) { turn(1); return true; }
        if (arrow(x,y,false)) { turn(-1); return true; }
        if (!receipt(x,y) || count==0 || signed) return false;
        long now=Util.getMillis();
        waiting.values().removeIf(until->until<=now);
        if(waiting.putIfAbsent(selected,now+1800)==null) FieldDispatchClient.claim(selected);
        return true;
    }

    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        var list=archive();
        // Readers following the front page see a new extra immediately. Browsing past issues pins the issue number.
        if(!list.isEmpty()) {
            long cover=list.getCompound(0).getLong("no");
            if(selected==lastCover) selected=cover;
            lastCover=cover;
        }
        count=list.size();
        page=index(list);
        var issue=list.getCompound(page);
        if (count>0) selected=issue.getLong("no");
        signed=issue.getBoolean("claimed");
        double x=(mx-left)/scale,y=(my-top)/scale;
        g.fill(0,0,width,height,NIGHT);
        var p=g.pose();
        p.pushPose();
        try {
            p.translate(left,top,0);
            p.scale(scale,scale,1f);
            g.drawManaged(()->{
                backdrop(g);
                pageButton(g,true,arrow(x,y,true),page+1<count);
                pageButton(g,false,arrow(x,y,false),page>0);
                paper(g);

            });
            if (count==0) {
                boolean slow=Util.getMillis()-receivedAt>4500;
                center(g,slow?"未收到日报，请按 R 重试":"正在接收第七频道后方日报…",404,329,22,600,INK);
                center(g,"ESC  /  返回指挥室",404,380,15,300,GREEN);
                return;
            }
            boolean space=!signed && selected==FieldDispatchClient.latest().getLong("needsSpace");
            boolean pending=!space && !signed && Util.getMillis()<waiting.getOrDefault(selected,0L);
            press.print(g,issue,page==0,signed,pending,space,receipt(x,y));
        } finally { p.popPose(); }
    }

    private void backdrop(GuiGraphics g) {
        int far=(int)Math.ceil(left/scale), rise=(int)Math.ceil(top/scale);
        for(int x=404-((404+far)/84)*84;x<808+far;x+=84) g.fill(x,-rise,x+1,653+rise,0xff10251d);
        for(int y=326-((326+rise)/84)*84;y<652+rise;y+=84) g.fill(-far,y,808+far,y+1,0xff10251d);
        g.fill(-far,325,808+far,327,0xff203c31);
        var p=g.pose();
        p.pushPose();
        p.translate(404,326,0);
        for(int i=0;i<180;i++) {
            int length=i%5==0?11:4;
            g.fill(496-length,0,496,1,0xff315245);
            g.fill(504,-9,506,10,0xff203a31);
            g.fill(456,-9,457,10,0xff1a3229);
            p.mulPose(Axis.ZP.rotationDegrees(2));
        }
        p.popPose();
        for(int sign:new int[]{-1,1}) {
            int x=404+sign*(404+far-23);
            g.fill(x,180,x+2,472,0xff315245);
            for(int i=-10;i<=10;i++)
                g.fill(x,326+i*13,x-sign*(i%5==0?14:5),327+i*13,0xff476357);
        }
        if(count>0) center(g,"馆藏  "+(count-page)+" / "+count+"     ·     滚轮翻期    HOME 最新    END 最早",404,661,14,508,0xffc2cabc);
    }

    private void pageButton(GuiGraphics g,boolean older,boolean hot,boolean enabled) {
        int x=older?-wing:808+wing;
        int c=enabled?hot?0xfffaf4d9:PAPER:0xff526259;
        g.fill(x-28,600,x+28,654,enabled && hot?0xff375548:0xff142820);
        g.renderOutline(x-28,600,56,54,enabled?0xff779184:0xff32443c);
        for(int i=-13;i<=13;i++) {
            int l=2*Math.abs(i)-14;
            g.fill(older?x+l:x-10,627+i,older?x+10:x-l,628+i,c);
        }
        center(g,older?"往期 / 上一期":"下期 / 较新",x,662,12,88,c);
    }

    private static void paper(GuiGraphics g) {
        g.fill(-6,7,814,661,0x76000000);
        g.fillGradient(0,0,808,652,0xffe1ded0,PAPER);
        for(int x:new int[]{16,792}) {
            for(int y=17;y<652;y+=31) {
                for(int k=-5;k<=5;k++) {
                    int r=(int)Math.sqrt(30-k*k);
                    g.fill(x-r,y+k,x+r+1,y+k+1,NIGHT);
                }
            }
            int perforation=x==16?31:777;
            for(int y=0;y<652;y+=6) g.fill(perforation,y,perforation+1,y+4,0x50706b5d);
        }
        for(int i=1;i<=150;i++) {
            int x=32+i*701%741,y=(i*613*i+37)%652;
            g.fill(x,y,x+1+i%3,y+1,0x21665544);
        }
    }

    private void center(GuiGraphics g,String s,int x,int y,int size,int max,int color) {
        draw(g,s,x,y,size,max,color,.5f);
    }
    private void draw(GuiGraphics g,String s,int x,int y,int size,int max,int color,float align) {
        int length=font.width(s);
        if(length==0) return;
        float factor=Math.min(size/9f,max/(float)length);
        var p=g.pose();
        p.pushPose();
        p.translate(x-align*factor*length,y+(size-factor*9)/2,0);
        p.scale(factor,factor,1);
        g.drawString(font,s,0,0,color,false);
        p.popPose();
    }
}
