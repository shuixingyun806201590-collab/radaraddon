package com.yourname.radaraddon.client.screen;

import com.mojang.math.Axis;
import com.yourname.radaraddon.campaign.client.HallDeskIntel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/** A projected operations sheet and two physical paper reveals. Drawn on the same camera clock. */
final class HallTransition {
    private static final int MINT=HallDeskArt.MINT,GOLD=HallDeskArt.GOLD;

    static void chart(HallPen p,double k) {
        int a=(int)(k*215);
        p.fill(620,665,1373,1042,(a<<24)|0x051b15);
        int line=((a/4)<<24)|0x46e6a2;
        for(int x=645;x<1373;x+=44) p.line(x,681,x,1024,line);
        for(int y=687;y<1042;y+=28) p.line(634,y,1360,y,line);
        if(k>.4) {
            p.corners(634,678,1360,1028,24,0xff68bb99);
            p.label("OPS   /   战略计划",655,684,16,235,MINT);
        }
    }

    static void draw(GuiGraphics g,HallCanvas c,CameraRig rig,long now,HallDeskIntel intel,HallInbox inbox) {
        double p=rig.unfold(now);
        if(p<=0) return;
        boolean fax=rig.target()==HallDeskHotspot.NEWS;
        if(!fax && rig.target()!=HallDeskHotspot.FOLDER) return;
        double lift=1-Math.pow(1-p,3);
        double land=Math.max(0,(p-.22)/.78);
        land=land*land*(3-2*land);
        double sx=c.x(fax?.911:.183),sy=c.y(fax?.639:.826);
        double x=sx+(c.width()*.5-sx)*land;
        double y=sy+(c.height()*.5-sy)*land-c.scale()*102*lift*(1-land);
        double start=c.scale()*(fax?163:192)/320;
        double end=fax?Math.max(c.width()/319.,c.height()/199.):Math.min(c.width()/340.,c.height()/219.);
        double scale=start+(end-start)*land;
        if(!fax) g.fill(0,0,c.width(),c.height(),((int)(land*145)<<24)|0x04100c);
        var pose=g.pose();
        pose.pushPose();
        try {
            pose.translate(x,y,0);
            pose.mulPose(Axis.ZP.rotation((float)((fax?.12:-.23)*(1-land))));
            pose.scale((float)scale,(float)scale,1);
            int feed=(int)Math.max(1,Math.round(200*lift));
            g.drawManaged(()->paper(g,fax,feed,p,intel,inbox));
        } finally { pose.popPose(); }
    }

    private static void paper(GuiGraphics g,boolean fax,int feed,double time,HallDeskIntel intel,HallInbox inbox) {
        int ink=fax?0xff15362b:0xffc6f6da;
        int base=fax?0xffd8d5c7:0xff09281f;
        int top=100-feed;
        g.fill(-155,top+6,166,106,0x80020a06);
        g.fill(-160,top,160,100,base);
        if(feed<36) return;
        var font=Minecraft.getInstance().font;
        g.fill(-145,top+8,145,top+10,ink);
        g.drawString(font,fax?"战 地 简 报":"特 殊 行 动",-143,top+16,ink,false);
        String code=fax?"FIELD DISPATCH    /    07":"OPS    /    07";
        g.drawString(font,code,142-font.width(code),top+16,ink,false);
        g.fill(-145,top+29,145,top+30,ink);
        int rule=fax?0x5615362b:0x8846e6a2;
        g.fill(-145,top+32,145,top+33,ink);
        // The press sheet is a local situational summary, never a fabricated newspaper entry.
        int y=top+46;
        if(feed>=80) {
            g.drawString(font,fax?"战区速览":"行动简报",-142,y,ink,false);
            g.drawString(font,fax?"电台快讯":"签收栏",31,y,ink,false);
            g.fill(19,y-2,20,Math.min(86,y+121),rule);
            g.fill(-142,y+14,7,Math.min(87,y+102),fax?0xffb4ccba:0xff051a14);
            int maxY=Math.min(86,y+101);
            for(int i=-133;i<7;i+=12) g.fill(i,y+14,i+1,maxY,rule);
            for(int i=y+18;i<maxY;i+=12) g.fill(-142,i,7,i+1,rule);
            for(var flag:intel.flags()) {
                int u=-139+Math.round(flag.u()*140),v=y+18+Math.round(flag.v()*80);
                if(v+2>maxY) continue;
                g.fill(u-2,v-2,u+2,v+2,flag.held()?(fax?0xff137391:MINT):0xffb35337);
            }
            String situation=inbox.claimable()?"行动奖金待领":inbox.urgent()?"行动即将到期":inbox.special()?"新行动待确认":"七号电台在线";
            g.drawString(font,situation,31,y+18,ink,false);
            for(int i=0;i<7;i++) {
                int row=y+35+i*6;
                if(row>84) break;
                g.fill(31,row,141-i%3*8,row+1,rule);
            }
            if(feed>=163) {
                int stamp=fax?0xff965431:GOLD;
                g.fill(31,y+85,142,y+101,stamp);
                g.drawString(font,fax?"正在接收本期简报":"行动档案  /  07",36,y+89,base,false);
            }
            if(feed>=179) {
                String caption=intel.total()>0?"已占领 "+intel.held()+" / "+intel.total():"战略计划";
                g.drawString(font,caption,-141,y+109,ink,false);
                g.fill(-142,y+123,142,y+124,ink);
            }
        }
        if(!fax) {
            // Foreshorten the front cover around its lower binding as the document slides out.
            double turn=Math.min(1,time*1.48);
            int edge=Math.max(top,100-(int)Math.round(179*Math.cos(turn*Math.PI*.5)));
            g.fill(-160,edge,160,100,0xff104332);
            g.fill(-160,edge,160,edge+2,GOLD);
            if(edge<60) g.drawString(font,"CHANNEL 07   /   行动档案",-136,edge+15,MINT,false);
        }
    }
}
