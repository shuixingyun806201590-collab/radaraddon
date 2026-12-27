package com.yourname.radaraddon.client.screen;

import com.mojang.math.Axis;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import java.util.ArrayList;
import java.util.List;

/** The press keeps just the four text blocks on the visible sheet. */
final class DispatchPress {
    private static final int INK=0xff1e2522, SEAL=0xff92372d, PAPER=0xfff6f0da, RULE=0xff858676;
    private static final String[] CAPTIONS={"","炼油厂上空的轰炸机","比基尼环礁核试验","远程雷达阵列",
            "S50 低机位实拍","N1000 履带近景","凡尔登战壕","关塔那摩湾锚地","中弹的富兰克林号","预警机雷达值班",
            "直布罗陀探照灯","B-17G 投弹","西线沙袋工事","报社收报室","指挥部推演","铁路补煤场",
            "东京上空航拍","阴云下的长崎废墟","虎王坦克残骸","硫黄岛通信兵","行军装甲纵队"};
    private static final String[] NOTES={
            "本报短评   地图上的每一格，都有人在走。","印刷所启事   遇到黑雨，请先收报，再收衣服。",
            "读者来信   船已出港，请把家书转交下一班。","街谈巷议   修表铺说，战争心跳不归他们修。",
            "编辑手记   捷报可以加印，回家的车票也该加印。","后方消息   车站新添了长凳，专供等消息的人。",
            "本报短评   机密文件能不能先别往茶杯底下垫？","编者按   这张报纸的背面，留给写家信的人。"};
    private boolean hunter;
    private final FieldDispatchPlate plate=new FieldDispatchPlate();
    private final Font font;
    private CompoundTag sheet;
    private DispatchLayout layout;
    private int style,art;
    private String heartbeat="",date,folio,caption,headline;
    private DispatchTypeset lead,wires,board,gossip;

    DispatchPress(Font font) { this.font=font; }
    void close() { sheet=null; }

    private DispatchTypeset typeset(DispatchBox area,List<String> text,int header,int size) {
        return DispatchTypeset.fit(text,area.w()-16,area.h()-header-10,size,font::plainSubstrByWidth);
    }

    private static List<String> lines(CompoundTag sheet,String key,String prefix) {
        var data=sheet.getList(key,Tag.TAG_STRING);
        var out=new ArrayList<String>();
        for(int i=0;i<data.size();i++) out.add(prefix+data.getString(i));
        return out;
    }

    private void compose(CompoundTag page,boolean current) {
        var stats=page.getCompound("board");
        String pulse=current?FieldDispatchClient.pulse(stats):stats.getString("pulse");
        if(sheet==page && heartbeat.equals(pulse)) return;
        long n=page.getLong("no");
        if(sheet!=page) {
            sheet=page;
            style=page.getInt("layout");
            art=Math.max(1,Math.min(20,page.getInt("plate")));
            hunter=com.yourname.radaraddon.campaign.client.BionicBadge.article(page);
            layout=DispatchLayout.get(style);
            date="第 "+n+" 期   ·   第 "+page.getLong("day")+" 日     "+page.getString("time")+" 发行";
            folio="后方气象   "+(page.contains("weather")?page.getString("weather"):"未载")+"     /     "+(style==10 && !page.getBoolean("urgent")?"每日专电":layout.name());
            headline="§l"+page.getString("headline");
            caption=(art==4 || art==5?"战地实拍":"历史资料")+"  "+(art<10?"0":"")+art+"  /  "+CAPTIONS[art];
            lead=typeset(layout.lead(),List.of(page.getString("body")),0,style==7?20:17);
            wires=typeset(layout.wires(),lines(page,"bulletins","◆ "),24,17);
            gossip=typeset(layout.gossip(),lines(page,"briefs","· "),18,14);
        }
        heartbeat=pulse;
        board=typeset(layout.board(),List.of(DispatchColumn.prose(n,stats,pulse)),24,18);
    }

    void print(GuiGraphics g,CompoundTag page,boolean current,boolean signed,boolean pending,boolean space,boolean hot) {
        compose(page,current);
        boolean flash=page.getBoolean("urgent");
        int ink=style==9?SEAL:INK;
        var image=layout.photo();
        var w=layout.wires();
        var b=layout.board();
        var d=layout.gossip();
        int ticket=signed?0xff586b60:pending?0xff545849:hot?0xff416553:0xff244539;
        g.drawManaged(()->{
            g.fill(48,36,760,38,INK);
            g.fill(48,113,760,117,INK);
            g.fill(48,120,760,121,INK);
            g.fill(48,166,760,168,ink);
            g.fill(48,170,760,171,ink);
            band(g,w,INK);
            band(g,b,ink);
            g.fill(d.x(),d.y(),d.right(),d.y()+1,RULE);
            g.fill(d.x(),d.y()+1,d.x()+3,d.y()+16,SEAL);
            var l=layout.lead();
            g.fill(l.x(),l.y()+3,l.x()+2,l.bottom()-3,SEAL);
            g.renderOutline(image.x(),image.y(),image.w(),image.h(),INK);
            g.fill(image.x()+1,image.bottom()-19,image.right()-1,image.bottom()-1,0x2425281f);
            if(style==1 || style==3 || style==6 || style==8) {
                int split=style==8?308:image.right()+6;
                g.fill(split,179,split+1,561,RULE);
                if(style==1) g.fill(525,179,526,561,RULE);
                if(style==6) g.fill(48,369,760,370,RULE);
            }
            if(style==5) g.renderOutline(b.x()-2,b.y()-2,b.w()+4,b.h()+4,INK);
            if(style==9) {
                g.fill(74,179,75,561,SEAL);
                for(int y=179;y<558;y+=10) g.fill(433,y,435,y+6,SEAL);
                for(int x=b.x();x<b.right()-6;x+=10) g.fill(x,401,x+6,403,SEAL);
            }
            if(style==10) {
                g.renderOutline(108,195,80,155,SEAL);
                g.renderOutline(112,199,72,147,SEAL);
                for(int y=195;y<=350;y+=5) g.fill(622,y,624,y+3,RULE);
            }
            if(style!=7 && style!=10) g.fill(48,574,760,576,INK);
            g.fill(541,584,760,632,ticket);
            g.renderOutline(545,588,211,40,PAPER);
            stamp(g,flash,false);
        });
        plate.blit(g,art,image.x()+3,image.y()+3,image.w()-6,image.h()-22);
        if (hunter) com.yourname.radaraddon.client.GuiShaderSafeMesh.blitTint(g,
                com.yourname.radaraddon.campaign.client.BionicBadge.ICON,79,40,50,50,0,0,1,1,.13f,.15f,.14f,1);
        // Managed GUI rectangles and glyphs use separate render types. Finish the paper and ink first.
        g.flush();
        var pose=g.pose();
        pose.pushPose();
        pose.translate(0,0,5);
        try {
            g.drawManaged(()->{
                type(g,date,48,15,15,365,INK,0);
                type(g,folio,760,15,15,330,INK,1);
                type(g,"§l第七频道后方日报",404,45,40,428,INK,.5f);
                type(g,"CHANNEL 07    /    THE HOME FRONT DAILY",404,91,13,405,INK,.5f);
                if (!hunter) type(g,"§l07",104,46,36,90,INK,.5f);
                type(g,"OKB  PRESS",104,89,13,102,INK,.5f);
                stamp(g,flash,true);
                type(g,headline,404,125,style==2?35:30,705,ink,.5f);
                type(g,style==3?"§l"+caption:caption,image.mid(),image.bottom()-17,14,image.w()-10,INK,.5f);
                type(g,"§l前线来电",w.mid(),w.y()+3,17,w.w()-16,PAPER,.5f);
                type(g,"§l本日战况",b.mid(),b.y()+3,17,b.w()-16,PAPER,.5f);
                type(g,style==6?"§l传真机杂谈":"§l后方花边",d.x()+9,d.y()+2,13,d.w()-15,SEAL,0);
                block(g,layout.lead(),lead,0,INK);
                block(g,w,wires,24,INK);
                block(g,b,board,24,INK);
                block(g,d,gossip,18,INK);
                if(style==9) for(int i=0;i<4;i++)
                    type(g,String.valueOf("阅后归档".charAt(i)),58,188+20*i,15,25,SEAL,.5f);
                if(style==10) {
                    type(g,flash?"§l号":"§l专",148,211,52,62,SEAL,.5f);
                    type(g,flash?"§l外":"§l电",148,282,52,62,SEAL,.5f);
                    type(g,"§l第七频道",693,228,21,114,INK,.5f);
                    type(g,"后方印刷所",693,264,18,118,INK,.5f);
                    type(g,flash?"EXTRA":"DAILY",693,301,14,118,SEAL,.5f);
                }
                if(style!=7 && style!=10) {
                    type(g,NOTES[(int)Math.floorMod(page.getLong("no")-1,(long)NOTES.length)],48,585,15,475,INK,0);
                    type(g,"第七频道报社   ·   轮转印刷      /      方向键或滚轮翻阅往期",48,612,12,470,INK,0);
                }
                type(g,signed?"§l本期已签收":space?"请腾出背包":pending?"确认中…":"§l签收本期   +20 券",650,599,18,195,PAPER,.5f);
            });
        } finally { pose.popPose(); }
    }

    private static void band(GuiGraphics g,DispatchBox area,int c) {
        g.fill(area.x(),area.y(),area.right(),area.y()+23,c);
        g.fill(area.x(),area.y()+24,area.right(),area.y()+25,c);
        for(int x:new int[]{area.x()+9,area.right()-14})
            g.fill(x,area.y()+9,x+5,area.y()+14,PAPER);
    }

    private void stamp(GuiGraphics g,boolean flash,boolean letters) {
        var p=g.pose();
        p.pushPose();
        p.translate(684,75,0);
        p.mulPose(Axis.ZP.rotationDegrees(-9));
        if(letters) {
            type(g,flash?"§l加急号外":"§l后方发行",0,-19,20,103,SEAL,.5f);
            type(g,flash?"EXTRA":"PRESS   07",0,5,12,103,SEAL,.5f);
        } else {
            g.renderOutline(-61,-25,122,50,SEAL);
            g.renderOutline(-58,-22,116,44,SEAL);
        }
        p.popPose();
    }

    private void block(GuiGraphics g,DispatchBox box,DispatchTypeset set,int header,int color) {
        float y=box.y()+header+5;
        for(String line:set.lines()) {
            type(g,line,box.x()+8,y,set.size(),box.w()-16,color,0);
            y+=set.step();
        }
    }

    private void type(GuiGraphics g,String s,float x,float y,float size,int max,int color,float align) {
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
