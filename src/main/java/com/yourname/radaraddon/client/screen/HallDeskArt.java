package com.yourname.radaraddon.client.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import com.yourname.radaraddon.campaign.client.HallDeskIntel;
import com.yourname.radaraddon.company.tech.TechSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;

/** Room, instruments, operator and overlays use one desk coordinate system. */
final class HallDeskArt {
    static final int DARK=0xff04100c, MINT=0xff46e6a2, GOLD=0xffd8a84e;
    private static final int HI=0xffa9ffdb, EDGE=0xff279871, MID=0xff1d6e54,
            LOW=0xff123f32, WALL=0xff0c2b22, PLATE=0xff071e17, SHADE=0xff03100c;
    private static final Map<String,ResourceLocation> SPRITES=new HashMap<>();

    static void render(GuiGraphics g,HallCanvas c,HallDeskHotspot hover,long now,TechSnapshot tech,
                       HallDeskIntel intel,HallInbox inbox,String sprite,int shake,String line,int alarm) {
        double scale=Minecraft.getInstance().getWindow().getGuiScale();
        var p=new HallPen(g,c,scale);
        int alert=alarm==0 ? MINT : alarm==1 ? GOLD : 0xffff685a;
        g.fill(0,0,c.width(),c.height(),DARK);
        var pose=g.pose();
        pose.pushPose();
        try {
            pose.translate(c.left(),c.top(),0);
            pose.scale((float)(1/scale),(float)(1/scale),1);
            g.drawManaged(()->room(p,c,now));
            portrait(g,p,c,sprite,shake,now);
            g.drawManaged(()->{
                table(p,c);
                terminal(p,now,tech,hover==HallDeskHotspot.TERMINAL);
                radar(p,now,intel,hover==HallDeskHotspot.RADAR,alert);
                map(p,intel,hover==HallDeskHotspot.MAP);
                folder(p,inbox,hover==HallDeskHotspot.FOLDER,now);
                fax(p,inbox.unread(),hover==HallDeskHotspot.NEWS,now);
                if(hover!=null && hover!=HallDeskHotspot.MILU) {
                    p.box(hover.l,hover.t,hover.r,hover.b,EDGE);
                    p.corners(hover.l,hover.t,hover.r,hover.b,13,HI);
                }
            });
        } finally { pose.popPose(); }
        status(g,c,tech,line,alert,now);
    }

    private static int alpha(int rgb,int a) { return (a<<24)|(rgb&0xffffff); }
    private static int pulse(long now) { return 140+(int)(105*Math.sin(now*.005)); }
    private static void room(HallPen p,HallCanvas c,long now) {
        int left=-(int)(c.left()/c.scale())-1,top=-(int)(c.top()/c.scale())-1;
        for(int x=480;x<=960-left;x+=32) {
            p.line(x,top,x,310,WALL);
            p.line(960-x,top,960-x,310,WALL);
        }
        for(int y=288;y>top;y-=32) p.line(left,y,960-left,y,WALL);
        for(int side=0;side<2;side++) {
            int a=side==0?left:960-left, b=side==0?314:646, sign=side==0?1:-1;
            p.line(a,top,b,46,LOW);
            p.line(a,310,b,252,MID);
            p.line(a,302,b,244,LOW);
            p.line(b,46,b,302,MID);
            p.line(b+sign*8,38,b+sign*8,302,LOW);
            for(int j=0;j<6;j++) p.line(b,64+j*34,b+sign*8,64+j*34,EDGE);
            for(int j=0;j<3;j++) {
                int x=b+sign*(18+j*9);
                p.line(x,51,x,287,LOW);
            }
        }
        p.path(MID,314,46,350,10,610,10,646,46);
        p.path(LOW,324,48,355,17,605,17,636,48);
        p.line(350,30,610,30,LOW);
        p.line(330,259,630,259,MID);
        p.line(330,264,630,264,LOW);
        p.line(0,299,960,299,MID);
        // Recessed shelf and ventilation slots above the terminal.
        p.fill(44,18,281,79,PLATE);
        p.bezel(44,18,237,61,6,MID);
        p.box(52,26,273,70,LOW);
        for(int i=0;i<18;i++) {
            int x=59+i*7;
            p.line(x,33,x+3,63,MID);
        }
        p.box(197,33,264,63,MID);
        p.label("RX   /   07",205,42,11,57,EDGE);
        for(int i=0;i<6;i++) {
            int x=685+i*22;
            p.box(x,243,x+15,254,LOW);
        }
        int scan=top+(int)((now%6400)*(308L-top)/6400);
        p.fill(left,scan-2,960-left,scan+1,0x0946e6a2);
        p.line(left,scan,960-left,scan,0x2246e6a2);
    }

    private static void portrait(GuiGraphics g,HallPen p,HallCanvas c,String id,int shake,long now) {
        var mc=Minecraft.getInstance();
        var tex=SPRITES.computeIfAbsent(id,key->new ResourceLocation("radaraddon","textures/gui/company_hall/"+key+".png"));
        var manager=mc.getTextureManager();
        if(manager.getTexture(tex,null)==null) {
            if(mc.getResourceManager().getResource(tex).isEmpty()) {
                if(!"milu_idle".equals(id)) portrait(g,p,c,"milu_idle",0,now);
                else p.label("CH 07  /  信号中断",408,148,14,150,MINT);
                return;
            }
            manager.getTexture(tex).setFilter(true,false);
        }
        int q=Math.max(1,p.px(426)/4), w=q*3, h=q*4;
        int x=p.px(480)-Math.round(.516f*w)+shake;
        double breath=1.8*Math.sin((now%3500)*2*Math.PI/3500);
        g.enableScissor(0,0,c.width(),Math.round(c.y(306)));
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.setColor(1,1,1,1);
        g.pose().pushPose();
        try {
            g.pose().translate(0,breath,0);
            g.blit(tex,x,p.px(-2),w,h,0f,0f,768,1024,768,1024);
        } finally {
            g.pose().popPose();
            RenderSystem.disableBlend();
            g.disableScissor();
        }
    }

    private static void table(HallPen p,HallCanvas c) {
        int left=-(int)(c.left()/c.scale())-2, right=960-left;
        p.fill(left,306,right,481+c.top()/c.scale(),0xff061812);
        p.strong(left,306,right,306,EDGE);
        p.line(left,311,right,311,MID);
        for(int i=-16;i<=16;i++) p.line(480+42*i,312,480+72*i,475,WALL);
        for(int y=323,dy=15;y<473;dy+=4,y+=dy) p.line(left,y,right,y,WALL);
        p.line(left,475,right,475,MID);
        p.line(left,479,right,479,LOW);
    }

    private static void terminal(HallPen p,long now,TechSnapshot tech,boolean hot) {
        int col=hot?HI:EDGE;
        p.fill(65,103,278,266,DARK);
        p.bezel(65,103,213,159,8,col);
        p.bezel(74,112,165,130,10,MID);
        p.fill(81,120,233,234,0xff06261c);
        p.bezel(80,119,153,116,9,col);
        p.line(90,143,223,143,MID);
        p.label("R&D   /   科研终端",92,127,12,132,MINT);
        int count=0;
        for(var n:tech.nodes) if(researching(n)) count++;
        int index=count==0 ? 0 : (int)(now/3200%count);
        TechSnapshot.NodeView node=null;
        for(var n:tech.nodes) if(researching(n) && index--==0) { node=n; break; }
        // Roll each research entry in from below, dwell, then scroll it up.
        long phase=now%3200;
        double slide=count==0 ? 0 : phase<360 ? (phase-360)/45. : Math.max(0,phase-2840)/45.;
        int percent=Math.round(TechBlueprintRenderer.progress(node)*100);
        p.label(node==null?"等待研发指令":node.name,91,155-slide,14,130,HI);
        int active=0;
        for(var job:tech.lines) if(job.busy) active++;
        p.label("工厂 "+active+"/"+tech.lines.size(),91,177-slide,11,87,EDGE);
        p.label(percent+"%",183,177-slide,11,40,MINT);
        p.box(91,196,222,204,MID);
        if(percent>0) p.fill(93,198,93+127*percent/100,203,MINT);
        p.label("> "+(node==null?"STANDBY":"RESEARCH")+(now%900<560?" _":""),92,214,10,125,EDGE);
        double scan=123+(now%2200)*108/2200.;
        p.line(86,scan,228,scan,0x3946e6a2);
        for(int i=0;i<7;i++) p.line(248,124+i*5,267,124+i*5,MID);
        for(int y:new int[]{181,215}) {
            p.circle(257,y,12,col); p.circle(257,y,8,MID);
            p.strong(257,y,262,y-6,col);
        }
        p.fill(249,240,255,244,MINT);
        p.fill(259,240,265,244,LOW);
        p.line(85,252,163,252,MID);
        p.trapezoid(263,273,72,269,69,272,DARK);
        p.path(col,72,263,69,273,272,273,269,263);
        // Separate keyboard, spaced keys and a stepped space bar.
        p.trapezoid(280,312,65,273,44,296,DARK);
        p.fill(44,312,296,318,PLATE);
        p.path(col,65,280,273,280,296,312,44,312,65,280);
        p.path(MID,44,312,44,318,296,318,296,312);
        for(int row=0;row<3;row++) for(int j=0;j<16;j++) {
            int x=69+j*13-row*3, y=284+row*7;
            p.box(x,y,x+9,y+4,j==15?col:MID);
        }
        p.box(109,305,205,309,col);
    }

    private static boolean researching(TechSnapshot.NodeView n) {
        return !n.complete && n.unlocked && n.cheque+n.rp+n.time+n.mat+n.quest>0;
    }

    private static void radar(HallPen p,long now,HallDeskIntel intel,boolean hot,int ink) {
        int x=768,y=122,r=78,col=hot?HI:EDGE;
        p.fill(673,26,919,220,DARK);
        p.bezel(673,26,246,194,8,col);
        p.bezel(680,33,179,179,6,MID);
        for(int i=0;i<9;i++) {
            int a=690+i*19;
            p.line(a,40,a,204,WALL);
            p.line(687,46+i*19,851,46+i*19,WALL);
        }
        for(int radius:new int[]{19,39,59,78}) p.circle(x,y,radius,radius==78?ink:MID);
        for(int i=0;i<72;i++) {
            double a=i*Math.PI/36,dx=Math.cos(a),dy=Math.sin(a);
            int reach=(i%9==0)?r-10:i%3==0?r-5:r-2;
            p.line(x+reach*dx,y+reach*dy,x+r*dx,y+r*dy,i%9==0?ink:EDGE);
        }
        p.line(x-r,y,x+r,y,EDGE);
        p.line(x,y-r,x,y+r,EDGE);
        double angle=2*Math.PI*(now%4000)/4000;
        // One continuous phosphor wedge, with fading radial strokes.
        for(int i=0;i<64;i++) {
            double a=angle-i*.0098;
            p.strong(x,y,x+Math.cos(a)*r,y+Math.sin(a)*r,alpha(ink,4+(63-i)*2));
        }
        p.strong(x,y,x+Math.cos(angle)*r,y+Math.sin(angle)*r,ink);
        p.fill(x-2,y-2,x+2,y+2,HI);
        if(intel.focusU()>=0 && intel.focusV()>=0) {
            int a=x+Math.round((intel.focusU()-.5f)*102),b=y+Math.round((intel.focusV()-.5f)*102);
            p.circle(a,b,5+(now%1200)*6/1200.,alpha(ink,255-(int)(now%1200)*170/1200));
            p.fill(a-2,b-2,a+3,b+3,ink);
        }
        p.label("PPI",876,45,12,36,ink);
        p.line(867,68,910,68,MID);
        p.label("方位",874,78,11,37,col);
        int bearing=(int)((angle*180/Math.PI+90)%360);
        p.label(bearing+"°",872,97,13,40,ink);
        for(int i=0;i<10;i++) {
            int a=875+i*3;
            p.line(a,140,a,140-(6+5*Math.sin(i*3+angle*4)+4*Math.cos(angle*3+i)),EDGE);
        }
        p.box(870,155,908,176,MID);
        p.label(intel.focusU()>=0?"锁定":"扫描",877,160,11,31,ink);
        for(int i=0;i<3;i++) p.fill(873+12*i,192,880+12*i,198,i==0?alpha(ink,pulse(now)):LOW);
    }

    private static double chartX(double u,double v) { return 480+(u-.5)*(315+51*v); }
    private static double chartY(double v) { return 345+103*v; }
    private static void map(HallPen p,HallDeskIntel intel,boolean hot) {
        int col=hot?HI:EDGE;
        p.trapezoid(332,458,302,658,271,689,PLATE);
        p.path(col,302,332,658,332,689,458,271,458,302,332);
        p.path(MID,308,338,652,338,679,453,281,453,308,338);
        for(int i=0;i<=12;i++) {
            double u=i/12.;
            p.line(chartX(u,0),345,chartX(u,1),448,LOW);
            p.line(chartX(u,0),338,chartX(u,0),342,col);
        }
        for(int i=0;i<=6;i++) {
            double v=i/6.;
            p.line(chartX(0,v),chartY(v),chartX(1,v),chartY(v),LOW);
        }
        for(var s:intel.contours())
            p.line(chartX(s.u1(),s.v1()),chartY(s.v1()),chartX(s.u2(),s.v2()),chartY(s.v2()),s.coast()?col:MID);
        for(var flag:intel.flags()) {
            int x=(int)chartX(flag.u(),flag.v()),y=(int)chartY(flag.v());
            int f=flag.held()?0xff66ceff:0xffff736a;
            p.strong(x,y,x,y-10,HI);
            p.fill(x,y-11,x+8,y-6,f);
            p.strong(x-2,y,x+2,y,f);
            if(flag.capital()) p.circle(x,y,5,GOLD);
        }
        if(intel.total()>0) {
            p.fill(421,449,538,465,DARK);
            p.label("已占领   "+intel.held()+" / "+intel.total(),435,451,12,104,MINT);
        } else {
            p.label("战略计划",447,393,15,120,col);
        }
        p.path(col,302,435,309,418,314,435,308,431,302,435);
        p.label("N",305,406,9,15,col);
        p.path(MID,562,444,639,444,640,440);
        for(int i=0;i<7;i++) p.line(564+i*12,441,564+i*12,444,MID);
    }

    private static void folder(HallPen p,HallInbox mail,boolean hot,long now) {
        int col=hot?HI:EDGE;
        p.trapezoid(346,357,203,236,191,234,PLATE);
        p.trapezoid(357,446,65,234,41,218,PLATE);
        p.trapezoid(446,455,41,218,41,216,PLATE);
        p.fill(66,352,144,358,PLATE);
        p.path(MID,41,446,65,357,191,357,203,346,236,346,216,455,41,455,41,446);
        p.path(col,42,446,66,352,144,352,151,362,233,362,211,446,42,446);
        p.path(EDGE,45,450,214,450,234,365);
        p.path(MID,58,446,81,354);
        p.line(78,382,222,382,MID);
        p.label("行动档案",97,391,16,108,col);
        p.label("OPS   /   07",96,416,11,105,MID);
        p.box(183,391,208,425,MID);
        for(int j=0;j<4;j++) p.line(188,398+j*6,202-(j%2)*5,398+j*6,col);
        p.path(col,83,373,85,346,96,346,93,371,89,371,91,352);
        if(mail.special() || mail.urgent()) {
            int ink=alpha(GOLD,150+2*pulse(now)/5);
            p.fill(201,339,235,365,DARK);
            p.box(201,339,235,365,ink);
            p.label("[!]",205,345,15,29,ink);
        }
    }

    private static void fax(HallPen p,boolean unread,boolean hot,long now) {
        int col=hot?HI:EDGE;
        p.fill(752,254,907,360,DARK);
        p.bezel(749,253,159,89,7,col);
        p.bezel(756,263,144,35,3,MID);
        p.label("FAX   /   战地日报",771,274,13,124,col);
        p.trapezoid(301,351,750,908,732,921,PLATE);
        p.fill(732,351,921,382,PLATE);
        p.path(col,750,301,732,351,732,382,921,382,921,351,908,301);
        p.line(749,303,909,303,col);
        p.path(col,733,352,920,352);
        p.box(755,314,828,337,MID);
        p.label(unread?"NEW":"READY",764,320,12,56,unread?MINT:col);
        p.fill(817,322,823,328,unread?alpha(MINT,pulse(now)):EDGE);
        for(int row=0;row<3;row++) for(int j=0;j<4;j++) {
            int x=845+j*14+row*2,y=314+row*10;
            p.box(x,y,x+9,y+6,MID);
        }
        p.fill(748,361,906,373,DARK);
        p.box(748,361,906,373,col);
        int length=unread?30+(int)Math.min(50,now%5200/75):12;
        int end=368+length;
        p.fill(772,368,877,end,0xff0b3024);
        p.path(col,772,368,772,end,877,end,877,368);
        if(unread) {
            // Printing is clipped at the feed slot, only the leading edge travels.
            for(int i=0;i<6;i++) {
                int y=end-9-i*8;
                if(y>370) p.line(781,y,867-(i%3)*12,y,i==0?col:MID);
            }
            if(length>64) p.strong(780,end-60,868,end-60,MINT);
        }
    }

    private static void status(GuiGraphics g,HallCanvas c,TechSnapshot tech,String line,int col,long now) {
        var font=Minecraft.getInstance().font;
        int w=c.width(),h=c.height();
        g.fill(0,0,w,20,DARK);
        g.fill(0,h-23,w,h,DARK);
        g.fill(7,19,w-7,20,col==MINT?MID:alpha(col,pulse(now)));
        g.fill(7,h-23,w-7,h-22,MID);
        g.fill(9,8,13,12,col);
        String funds="券  "+tech.walletCheque+"    研发点  "+tech.walletRp;
        int x=w-10-font.width(funds);
        g.drawString(font,font.plainSubstrByWidth("CHANNEL 07  /  米露指挥室",Math.max(0,x-23)),18,6,col,false);
        g.drawString(font,funds,x,6,MINT,false);
        g.drawString(font,"米露",10,h-15,MINT,false);
        g.fill(36,h-17,37,h-6,MID);
        String text=font.width(line)>w-115 ? font.plainSubstrByWidth(line,w-124)+"…" : line;
        g.drawString(font,text,44,h-15,HI,false);
    }

    private static void brackets(GuiGraphics g,int x,int y,int right,int bottom,int d,int color) {
        for(int k=0;k<4;k++) {
            int sx=(k&1)==0?x:right, sy=k<2?y:bottom;
            g.fill(sx,sy,sx+((k&1)==0?d:-d),sy+1,color);
            g.fill(sx,sy,sx+1,sy+(k<2?d:-d),color);
        }
    }
    private static void line(GuiGraphics g,float x,float y,float x2,float y2,int color) {
        var pose=g.pose();
        pose.pushPose();
        pose.translate(x,y,0);
        pose.mulPose(Axis.ZP.rotation((float)Math.atan2(y2-y,x2-x)));
        g.fill(0,0,(int)Math.round(Math.hypot(x2-x,y2-y)),1,color);
        pose.popPose();
    }

    static void cursor(GuiGraphics g,int x,int y,int ink,boolean hover,long sinceClick) {
        g.pose().pushPose();
        g.pose().translate(x,y,500);
        try {
            if(sinceClick>=0 && sinceClick<230) {
                int r=4+(int)sinceClick/25;
                line(g,-r,0,0,-r,ink); line(g,0,-r,r,0,ink);
                line(g,r,0,0,r,ink); line(g,0,r,-r,0,ink);
                g.fill(-1,-1,2,2,ink);
            } else {
                if(hover) brackets(g,-3,-3,14,15,4,ink);
                line(g,0,0,11,5,ink); line(g,11,5,6,6,ink);
                line(g,6,6,11,11,ink); line(g,11,11,9,13,ink);
                line(g,9,13,4,8,ink); line(g,4,8,3,12,ink);
                line(g,3,12,0,0,ink);
            }
        } finally { g.pose().popPose(); }
    }
}
