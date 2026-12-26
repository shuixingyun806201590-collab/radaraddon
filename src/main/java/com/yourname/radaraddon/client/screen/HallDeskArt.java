package com.yourname.radaraddon.client.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import com.yourname.radaraddon.campaign.client.HallDeskIntel;
import com.yourname.radaraddon.company.tech.TechSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import static com.yourname.radaraddon.client.screen.HallCanvas.*;

/** Static perspective plate, live operator, then the instruments and controls. */
final class HallDeskArt {
    static final int DARK=0xff04100c, MINT=0xff46e6a2, GOLD=0xffd8a84e;
    private static final int HI=0xffbcffe2, EDGE=0xff51c89e, MID=0xff246e57;
    private static final ResourceLocation ROOM=new ResourceLocation("radaraddon","textures/gui/company_hall/room_3d.png");

    static void render(GuiGraphics g,HallCanvas c,HallDeskHotspot hover,long now,TechSnapshot tech,
                       HallDeskIntel intel,HallInbox inbox,SpriteSheetPlayer player,CameraRig rig,String line,int alarm) {
        double guiScale=Minecraft.getInstance().getWindow().getGuiScale();
        var p=new HallPen(g,c,guiScale);
        int alert=alarm==0 ? MINT : alarm==1 ? GOLD : 0xffff685a;
        g.fill(0,0,c.width(),c.height(),DARK);
        var pose=g.pose();
        pose.pushPose();
        try {
            // World layers share a single camera. Scissor boxes always use absolute GUI coordinates.
            pose.translate(c.left(),c.top(),0);
            pose.scale((float)(1/guiScale),(float)(1/guiScale),1);
            g.setColor(1,1,1,1);
            pose.pushPose();
            try {
                pose.scale(p.unit,p.unit,1);
                g.blit(ROOM,0,0,W,H,0f,0f,2720,1530,2720,1530);
            } finally { pose.popPose(); }
            portrait(g,p,c,player,now);
            int l=Math.max(0,Math.round(c.x(CRT_L))),r=Math.min(c.width(),Math.round(c.x(CRT_R)));
            int t=Math.max(0,Math.round(c.y(CRT_T))),b=Math.min(c.height(),Math.round(c.y(CRT_B)));
            if(l<r && t<b) {
                g.enableScissor(l,t,r,b);
                try {
                    g.drawManaged(()->terminal(p,now,tech,hover==HallDeskHotspot.TERMINAL,rig));
                } finally { g.disableScissor(); }
            }
            g.drawManaged(()->{
                if(c.x(.88)>0 && c.x(.79)<c.width() && c.y(.37)>0 && c.y(.16)<c.height())
                    radar(p,now,intel,hover==HallDeskHotspot.RADAR,alert);
                if(c.y(.68)<c.height() && c.x(.26)<c.width() && c.x(.75)>0)
                    map(p,intel,now,rig.target()==HallDeskHotspot.MAP?rig.unfold(now):0);
                if(inbox.special() || inbox.claimable() || inbox.urgent()) badge(p,now);
                if(inbox.unread() && rig.target()!=HallDeskHotspot.NEWS) fax(p,now);
                if(hover!=null && hover!=HallDeskHotspot.MILU) highlight(p,hover,rig.bracket(now));
            });
        } finally { pose.popPose(); }
        if(rig.active()) HallTransition.draw(g,c,rig,now,intel,inbox);
        else status(g,c,tech,line,hover,alert,now);
    }

    private static int alpha(int rgb,int a) { return (a<<24)|(rgb&0xffffff); }
    private static int pulse(long now) { return 140+(int)(105*Math.sin(now*.005)); }

    private static void portrait(GuiGraphics g,HallPen p,HallCanvas c,SpriteSheetPlayer player,long now) {
        int bottom=Math.min(c.height(),Math.round(c.y(DESK_Y)));
        if(bottom<=0 || c.x(.325)>c.width() || c.x(.675)<0) return;
        double h=.820*H*p.unit;
        double x=.500*W*p.unit-.375*h;
        double y=.065*H*p.unit+1.8*Math.sin((now%3500)*2*Math.PI/3500);
        g.enableScissor(0,0,c.width(),bottom);
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        var pose=g.pose();
        pose.pushPose();
        try {
            pose.translate(x,y,0);
            pose.scale((float)(h/1024),(float)(h/1024),1);
            player.draw(g,now);
        } finally {
            pose.popPose();
            RenderSystem.disableBlend();
            g.disableScissor();
        }
    }

    // Fit the useful text inside the sloping glass, keeping the outer scissor on the full CRT.
    private static void terminal(HallPen p,long now,TechSnapshot tech,boolean hot,CameraRig rig) {
        int count=0;
        for(var n:tech.nodes) if(researching(n)) count++;
        int index=count==0 ? 0 : (int)(now/3200%count);
        TechSnapshot.NodeView node=null;
        for(var n:tech.nodes) if(researching(n) && index--==0) { node=n; break; }
        float value=rig.research(node==null?"":node.id,TechBlueprintRenderer.progress(node),now);
        int percent=Math.round(value*100);
        double focus=rig.target()==HallDeskHotspot.TERMINAL ? rig.progress(now) : 0;
        if(focus>0) {
            p.fill(202,494,406,640,alpha(0xff072d1c,(int)(focus*135)));
            for(int y=495;y<640;y+=3) p.line(202,y,406,y,alpha(MINT,(int)(24*focus)));
        }
        int active=0;
        for(var job:tech.lines) if(job.busy) active++;
        if(hot) p.fill(202,494,406,640,0x1846e6a2);
        int ink=hot?HI:MINT;
        p.label("R&D  /  07"+(now%920<520?"  _":""),208,497,18,192,ink);
        p.line(206,521,402,521,MID);
        long phase=now%3200;
        double slide=count==0 ? 0 : phase<360 ? (phase-360)/60. : Math.max(0,phase-2840)/60.;
        p.label(node==null?"等待研发指令":node.name,208,535-slide,23,192,HI);
        p.label("工厂 "+active+"/"+tech.lines.size(),208,574,20,117,EDGE);
        p.label(percent+"%",335,574,20,66,ink);
        p.box(207,607,399,625,hot?MINT:MID);
        if(value>0) p.fill(210,610,210+186*value,623,ink);
        double scan=495+(now%2250)*144/2250.;
        for(int i=0;i<6;i++) p.fill(202,scan-i*1.5,406,scan+1-i*1.5,alpha(MINT,(int)((6-i)*(7+focus*6))));
    }
    private static boolean researching(TechSnapshot.NodeView n) {
        return !n.complete && n.unlocked && n.cheque+n.rp+n.time+n.mat+n.quest>0;
    }

    // The supplied 1920 x 1080 plate has its black glass 13 px right and 29 px below
    // the annotated ellipse. Inset the measured glass by 3 px to protect the bezel.
    private static final double CX=1602.4,CY=284.9,RX=64,RY=95;
    private static void radar(HallPen p,long now,HallDeskIntel intel,boolean hot,int ink) {
        if(ink!=MINT) ink=alpha(ink,180+pulse(now)/4);
        for(int i=1;i<=3;i++) p.ellipse(CX,CY,RX*i/3,RY*i/3,i==3?ink:MID);
        for(int i=0;i<36;i++) {
            double a=i*Math.PI/18,dx=RX*Math.cos(a),dy=RY*Math.sin(a),reach=i%3==0?.87:.94;
            p.line(CX+dx*reach,CY+dy*reach,CX+dx,CY+dy,i%3==0?ink:EDGE);
        }
        p.line(CX-RX,CY,CX+RX,CY,MID);
        p.line(CX,CY-RY,CX,CY+RY,MID);
        double angle=2*Math.PI*(now%4000)/4000;
        // Twenty exponentially fading sectors. Short sub-strokes prevent gaps at high DPI.
        for(int i=0;i<20;i++) {
            int phosphor=alpha(ink,(int)(126*Math.exp(-i*.16)));
            for(int j=0;j<4;j++) {
                double a=angle-(i+j*.25)*.034;
                p.strong(CX,CY,CX+RX*Math.cos(a),CY+RY*Math.sin(a),phosphor);
            }
        }
        p.strong(CX,CY,CX+RX*Math.cos(angle),CY+RY*Math.sin(angle),ink);
        // Only show transponders for known city positions, plus the current front.
        for(var flag:intel.flags()) {
            double x=CX+(flag.u()-.5)*RX*1.35, y=CY+(flag.v()-.5)*RY*1.35;
            p.fill(x-2,y-2,x+2,y+2,alpha(flag.held()?0xff8be7ff:GOLD,120+pulse(now)/2));
        }
        double pulse=(now%1450)/1450.;
        if(hot) p.ellipse(CX,CY,RX*pulse,RY*pulse,alpha(HI,220-(int)(195*pulse)));
        if(intel.focusU()>=0 && intel.focusV()>=0) {
            double x=CX+(intel.focusU()-.5)*RX*1.08,y=CY+(intel.focusV()-.5)*RY*1.08;
            double r=4+9*pulse;
            p.ellipse(x,y,r,r*1.4,alpha(ink,245-(int)(195*pulse)));
            p.fill(x-3,y-3,x+3,y+3,HI);
        }
    }

    private static void map(HallPen p,HallDeskIntel intel,long now,double unfolding) {
        double flat=unfolding*unfolding*(3-2*unfolding);
        if(flat>0) HallTransition.chart(p,flat);
        boolean south=false;
        for(var flag:intel.flags()) {
            double x=chartX(flag.u(),flag.v(),flat),y=chartY(flag.v(),flat);
            if(y>=930 && x>=826 && x<=1086) south=true;
            double size=(.8+.4*flag.v())*(1-flat)+flat;
            int color=flag.held()?0xff6ad8ff:0xffff746b;
            // Keep each flag on the paper even at the far edge.
            double top=Math.max(.690*H,y-21*size);
            p.fill(x-2,top-1,x+2,y+2,DARK);
            p.strong(x,y,x,top,HI);
            p.fill(x+1,top,x+15*size,top+10*size,color);
            p.strong(x-4,y,x+4,y,color);
            if(flag.capital()) p.ellipse(x,y,10*size,6*size,GOLD);
        }
        if(intel.focusU()>=0 && intel.focusV()>=0) {
            double u=intel.focusU(),v=intel.focusV(),beat=(now%1450)/1450.;
            double x=chartX(u,v,flat),y=chartY(v,flat),r=6+22*beat;
            p.ellipse(x,y,r,r*(.54+.46*flat),alpha(GOLD,(int)(238-208*beat)));
            p.fill(x-2,y-2,x+2,y+2,GOLD);
        }
        String caption=intel.total()==0 ? "战略计划" : "已占领  "+intel.held()+" / "+intel.total();
        // Keep an occupied southern city visible even when its flag sits under the counter.
        double center=960+36*flat;
        double top=(south?968:937)*(1-flat)+982*flat;
        p.fill(center-114,top,center+114,top+(south?23:35),0xe004100c);
        p.center(caption,center,top+(south?2:7),south?18:21,210,HI);
    }

    private static double chartX(double u,double v,double flat) {
        return W*(mapX(u,v)*(1-flat)+(.339+.36*u)*flat);
    }
    private static double chartY(double v,double flat) {
        return H*(mapY(v)*(1-flat)+(.66+.27*v)*flat);
    }

    private static void badge(HallPen p,long now) {
        int ink=alpha(GOLD,135+pulse(now)*2/5);
        p.fill(463,823,521,864,0xf204100c);
        p.box(463,823,521,864,ink);
        p.center("[!]",492,829,26,53,ink);
    }

    private static void fax(HallPen p,long now) {
        // Draw on the angled feed visible in the plate. Anchor the lower edge in the slot.
        double phase=(now%5300)/5300.;
        double u=Math.min(1,Math.min(phase/.65,(1-phase)/.15));
        double y=665-38*(1-Math.pow(1-u,3));
        int paper=0xffc1ffdd;
        p.path(paper,1674,698,1704,(int)y,1828,(int)y+16,1804,711);
        for(int i=0;i<4;i++) {
            if(y+14+i*10>691) break;
            int x=1711-4*i;
            double row=y+14+i*10;
            p.line(x,row,x+(i==3?51:92),row+(i==3?6:12),i==0?paper:EDGE);
        }
        p.fill(1666,679,1675,687,alpha(MINT,pulse(now)));
    }

    private static void highlight(HallPen p,HallDeskHotspot h,double opening) {
        int l=(int)Math.round(h.l*W),r=(int)Math.round(h.r*W);
        int t=(int)Math.round(h.t*H),b=(int)Math.round(h.b*H);
        p.fill(l,t,r,b,alpha(GOLD,9));
        int d=(int)Math.round(13*opening);
        p.corners(l-d,t-d,r+d,b+d,34,GOLD);
    }

    private static void status(GuiGraphics g,HallCanvas c,TechSnapshot tech,String line,HallDeskHotspot hover,
                               int col,long now) {
        var font=Minecraft.getInstance().font;
        int w=c.width(),h=c.height(),bottom=h-bottomBar(h);
        g.fill(0,0,w,20,0xd804100c);
        g.fill(0,bottom,w,h,0xe004100c);
        g.fill(7,19,w-7,20,col==MINT?MID:alpha(col,pulse(now)));
        g.fill(7,bottom,w-7,bottom+1,MID);
        g.fill(9,8,13,12,col);
        String funds="券  "+tech.walletCheque+"    研发点  "+tech.walletRp;
        int x=w-10-font.width(funds);
        g.drawString(font,font.plainSubstrByWidth("CHANNEL 07  /  米露指挥室",Math.max(0,x-23)),18,6,col,false);
        g.drawString(font,funds,x,6,MINT,false);
        int y=(bottom+h-8)/2;
        boolean device=hover!=null && hover!=HallDeskHotspot.MILU;
        String title=device ? hover.title : "米露";
        g.drawString(font,title,10,y,device?GOLD:MINT,false);
        int left=10+font.width(title)+14;
        g.fill(left-7,y-2,left-6,y+10,MID);
        int max=w-72-left;
        String text=font.width(line)>max ? font.plainSubstrByWidth(line,Math.max(0,max-font.width("…")))+"…" : line;
        g.drawString(font,text,left,y,HI,false);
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
