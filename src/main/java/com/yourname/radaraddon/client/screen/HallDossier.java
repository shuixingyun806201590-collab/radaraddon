package com.yourname.radaraddon.client.screen;

import com.mojang.math.Axis;
import com.yourname.radaraddon.client.DailyMissionBearing;
import com.yourname.radaraddon.company.DailyMission;
import com.yourname.radaraddon.network.CompanyHallActionPacket.Action;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

import static com.yourname.radaraddon.client.screen.HallDossierButton.*;

/** Fixed paper coordinates; the same transform drives ink, buttons and pointer picking. */
final class HallDossier {
    static final int INK=0xff1b1e1d;
    private static final int SUB=0xff4a463d, PAPER=0xffd7ceb8, BOARD=0xff9a8f76, FOLD=0xffb6ac95;
    private static final int RED=0xff9e2a22, STAMP=0xffa62b24, GREEN=0xff25584b, DESKTOP=0xff0e1714;
    private static final int WIDTH=1000, HEIGHT=570, MID=500, TOP=48, END=552;
    private static final int LEFT=31, RX=521, W=448, ROW=43, AIR=131, GROUND=265, FOOT=510;
    private final int originX,originY;
    private final float scale;
    private final Font font;
    private final HallOrderBook book;
    private final HallDossierFlipAnim flip;
    private final Button all,claim,abandon,photo,big,issue;
    final List<Button> buttons=new ArrayList<>();
    private boolean magnified;

    HallDossier(CompanyHallScreen parent, HallOrderBook book, Font font, int sw, int sh, HallDossierFlipAnim flip) {
        this.font=font;
        this.book=book;
        this.flip=flip;
        scale=Math.min(sw/(float)WIDTH,sh/(float)HEIGHT);
        originX=Math.round((sw/scale-WIDTH)/2);
        originY=Math.round((sh/scale-HEIGHT)/2);
        add(854,8,121,24,DESK,"返回指挥室",parent::closeDossier);
        all=add(335,412,126,39,PAYOUT,"一键领取",() -> parent.orderAction(Action.CLAIM_ALL_REWARDS,null,0));
        claim=add(LEFT,FOOT,142,26,PAPER_KEY,"结算",() -> parent.signedAction(Action.COMPLETE));
        abandon=add(LEFT+153,FOOT,142,26,PAPER_KEY,"放弃",() -> parent.signedAction(Action.ABANDON));
        photo=add(LEFT+306,FOOT,142,26,PAPER_KEY,"补领照片",() -> parent.signedAction(Action.STRIKE_PHOTO));
        big=add(RX,FOOT,115,26,PAPER_KEY,"查看大图",() -> { magnified=true; update(); });
        issue=add(RX+W-148,FOOT,148,26,SEAL,"签发行动",() -> {
            if (book.canIssue()) parent.orderAction(Action.ACCEPT_OFFER,book.mission.id,0);
        });
        update();
    }

    private Button add(int x,int y,int w,int h,int stock,String label,Runnable press) {
        var key=new HallDossierButton(font,scale,x+originX,y+originY,w,h,stock,label,press);
        buttons.add(key);
        return key;
    }

    void update() {
        var m=book.mission;
        if (m==null) magnified=false;
        for (var button:buttons) button.visible=!flip.active() && !magnified;
        all.active=book.canClaim();
        claim.active=book.signed(m) && m.complete;
        abandon.active=book.signed(m) && !m.complete;
        photo.active=book.signed(m) && m.strike!=null && !m.kind.fighter();
        big.active=m!=null;
        issue.active=book.canIssue();
    }

    boolean dismissPrint() {
        if (!magnified) return false;
        magnified=false;
        update();
        return true;
    }

    boolean click(double mx,double my) {
        double x=mx/scale-originX,y=my/scale-originY;
        if (x<LEFT || x>=LEFT+W || y<AIR) return false;
        var list=y>=GROUND ? book.ground : book.fighters;
        int index=(int)((y-(y>=GROUND ? GROUND : AIR))/ROW);
        if (index>=list.size()) return false;
        book.mission=list.get(index);
        update();
        return true;
    }

    void render(GuiGraphics g,int sw,int sh,int mx,int my,String feedback) {
        g.fill(0,0,sw,sh,DESKTOP);
        var pose=g.pose();
        pose.pushPose();
        try {
            pose.scale(scale,scale,1);
            pose.translate(originX,originY,0);
            g.drawManaged(() -> {
                int ms=flip.elapsed(net.minecraft.Util.getMillis());
                if (ms<HallDossierFlipAnim.FLAT) {
                    opening(g,ms);
                    return;
                }
                paper(g,ms);
                if (ms<HallDossierFlipAnim.INK) return;
                line(g,feedback.isEmpty() ? "持有    "+book.snapshot.chequePoints+" 券    /    "+book.snapshot.walletRp+" RP"
                        : feedback,LEFT,16,435,PAPER);
                g.drawString(font,"07-OPS    /    机密卷宗",MID+42,29,INK,false);
                directory(g,mx/scale-originX,my/scale-originY);
                brief(g);
                if (ms<HallDossierFlipAnim.END) {
                    int a=(int)(255*(1-HallDossierFlipAnim.eased(ms,HallDossierFlipAnim.INK,HallDossierFlipAnim.END)));
                    g.flush();
                    g.fill(LEFT-4,TOP+5,MID-15,END-5,(a<<24)|(PAPER&0xffffff));
                    g.fill(RX-4,TOP+5,RX+W+4,END-5,(a<<24)|(PAPER&0xffffff));
                }
                if (magnified) {
                    g.flush();
                    g.fill(0,0,WIDTH,HEIGHT,0xe708100e);
                    HallReconPrint.draw(g,font,244,12,512,book.mission,book.signed(book.mission));
                    String label=book.mission.kind.title()+"    /    单击或按 Esc 收起";
                    g.drawString(font,label,MID-font.width(label)/2,538,PAPER,false);
                }
            });
        } finally {
            pose.popPose();
        }
    }

    // Pan the camera from a centred closed file while its cover turns at the spine.
    private void opening(GuiGraphics g,int ms) {
        float cos=HallDossierFlipAnim.fold(ms);
        float sin=(float)Math.sqrt(Math.max(0,1-cos*cos));
        float pan=250*(1-HallDossierFlipAnim.eased(ms,HallDossierFlipAnim.LIFT,HallDossierFlipAnim.FLAT));
        var pose=g.pose();
        pose.pushPose();
        try {
            pose.translate(MID-pan,0,0);
            g.fill(4,TOP,MID+4,END+8,0x77000000);
            g.fill(0,TOP-6,MID,END+6,BOARD);
            g.fill(0,TOP,MID-13,END,PAPER);
            int shade=(int)(110*sin);
            for (int i=0;i<16;i++) {
                int edge=(int)(Math.max(0,cos)*MID)+i*5;
                if (edge>=MID-13) break;
                g.fill(edge,TOP,Math.min(MID-13,edge+5),END,(shade*(16-i)/16)<<24 | 0x392817);
            }
            if (Math.abs(cos)<.002f) return;
            var mat=pose.last().pose();
            mat.scale(Math.abs(cos),1,1);
            mat.m01(mat.m01()-.032f*sin);
            if (cos<0) {
                pose.translate(-MID,0,0);
                g.fill(0,TOP-6,MID,END+6,BOARD);
                g.fill(14,TOP,MID,END,PAPER);
                g.fill(14,TOP,MID,END,shade<<24 | 0x503823);
            } else {
                g.fill(0,TOP-6,MID,END+6,BOARD);
                g.fill(10,TOP-6,12,END+6,0xff756b54);
                g.fill(13,TOP-6,14,END+6,0xffc6b99c);
                border(g,40,TOP+29,429,445,SUB);
                doubleRule(g,68,174,367);
                pose.pushPose();
                pose.translate(68,195,0);
                pose.scale(2.45f,2.45f,1);
                bold(g,"07-OPS / 每日作战指令",0,0,150);
                pose.popPose();
                doubleRule(g,68,234,367);
                bold(g,"DAY "+day(),68,254,295);
                seal(g,357,367);
                g.fill(0,TOP-6,MID,END+6,shade<<24 | 0x423321);
            }
        } finally {
            pose.popPose();
        }
    }

    private void paper(GuiGraphics g,int ms) {
        g.fill(13,TOP-5,WIDTH-7,END+11,0x80020201);
        g.fill(9,TOP-7,WIDTH-10,END+7,BOARD);
        g.fill(MID+17,TOP-25,MID+167,TOP-4,BOARD);
        g.fill(MID+20,TOP-22,MID+164,TOP-3,0xffc3b695);
        g.fill(15,TOP+3,WIDTH-13,END+4,0xff726953);
        g.fill(14,TOP,WIDTH-14,END,PAPER);
        int seed=0x7119;
        for (int i=0;i<320;i++) {
            seed=seed*1664525+1013904223;
            int x=16+(seed>>>16)%(WIDTH-36), y=TOP+2+(seed&65535)%(END-TOP-4);
            g.fill(x,y,x+1+(seed&3),y+1,(seed&4)==0 ? 0x12584524 : 0x24fff1d4);
        }
        int depth=4+Math.round(5*(1-HallDossierFlipAnim.eased(ms,HallDossierFlipAnim.FLAT,HallDossierFlipAnim.INK)));
        for (int i=1;i<=15;i++) {
            int shade=((16-i)*depth)<<24 | 0x675839;
            g.fill(MID-i,TOP,MID-i+1,END,shade);
            g.fill(MID+i,TOP,MID+i+1,END,shade);
        }
        g.fill(MID-2,TOP,MID+2,END,FOLD);
        g.fill(MID-1,TOP,MID,END,0xff897c63);
        g.fill(MID+2,TOP,MID+3,END,0xffefe5cf);
        g.fill(14,TOP,WIDTH-14,TOP+1,0xffece4d2);
        g.fill(14,END-1,WIDTH-14,END,0xffc1b599);
    }

    private String day() {
        long day=book.snapshot.missionBoardDay+1;
        return day<10 ? "0"+day : Long.toString(day);
    }

    private void directory(GuiGraphics g,double mx,double my) {
        var s=book.snapshot;
        doubleRule(g,LEFT,TOP+9,W);
        bold(g,"第 "+day()+" 日  ·  每日任务",LEFT+5,TOP+22,220);
        right(g,s.carriedOver ? "跨日锁定中" : "下次刷新    "+HallOrder.duration(book.refreshSeconds()),
                LEFT+W-5,TOP+22,s.carriedOver ? RED : SUB);
        doubleRule(g,LEFT,TOP+40,W);
        section(g,AIR,book.fighters,"战斗机任务",mx,my);
        section(g,GROUND,book.ground,"对地任务",mx,my);
        border(g,LEFT,373,W,118,INK);
        g.fill(LEFT+1,374,LEFT+W-1,399,0x18463920);
        bold(g,"当前可领奖励",LEFT+13,382,220);
        g.fill(LEFT,399,LEFT+W,400,SUB);
        line(g,"待领任务奖金",LEFT+13,412,135,SUB);
        line(g,"待领研发点",LEFT+13,439,135,SUB);
        line(g,"待领战役奖励",LEFT+13,466,135,SUB);
        right(g,s.pendingMissionCheque+" 券",305,412,INK);
        right(g,(s.pendingMissionRp+s.pendingRp)+" RP",305,439,INK);
        right(g,s.pendingMoney+" 券",305,466,INK);
        right(g,book.canClaim() ? "含战役研发点" : "暂无待领取奖励",438,465,SUB);
    }

    private void section(GuiGraphics g,int y,List<DailyMission> list,String title,double mx,double my) {
        int x=LEFT+6,r=LEFT+W-7;
        bold(g,title,x,y-21,W-96);
        right(g,list.size()+" 项",r,y-21,SUB);
        g.fill(LEFT,y-6,LEFT+W,y-5,INK);
        if (list.isEmpty()) line(g,CompanyHallScreen.EMPTY_OFFERS,x,y+14,W-6,SUB);
        for (int i=0;i<list.size();i++,y+=ROW) {
            DailyMission m=list.get(i);
            boolean active=book.signed(m);
            boolean locked=!active && (m.closed || book.snapshot.activeMissionId!=null);
            boolean chosen=m==book.mission;
            if (active || chosen || mx>=LEFT && mx<LEFT+W && my>=y && my<y+ROW)
                g.fill(LEFT,y,LEFT+W,y+ROW-1,active ? 0x2456775a : 0x17473b25);
            int text=locked ? 0xff807968 : active ? GREEN : INK;
            int baseline=y+16;
            line(g,"["+tag(m)+"]  "+m.kind.title(),x,baseline,179,text);
            line(g,m.region,x+185,baseline,142,locked ? text : SUB);
            String state=active ? book.status(m) : locked ? book.status(m) : "限时 "+book.clock(m);
            right(g,state,r,baseline,active ? GREEN : text);
            if (chosen) {
                int by=y+ROW-5;
                g.fill(x-2,by,r-6,by+2,RED);
                g.fill(r-26,by-1,r+1,by+1,0xce9e2a22);
                g.fill(x+7,by+2,x+W/3,by+3,0x759e2a22);
            }
        }
    }

    private static String tag(DailyMission m) {
        return switch (m.kind) {
            case CAP -> "制空";
            case INTERCEPT -> "拦截";
            case SEAD -> "防空";
            case BASE_DESTROY -> "设施";
            case CAS_FRONTLINE -> "支援";
            case CITY_BOMBING -> "轰炸";
            case HVT_CONVOY -> "车队";
        };
    }

    private void brief(GuiGraphics g) {
        var m=book.mission;
        if (m==null) {
            line(g,CompanyHallScreen.EMPTY_OFFERS,RX+70,273,W-90,SUB);
            return;
        }
        boolean active=book.signed(m);
        int order=book.snapshot.missions.indexOf(m)+1;
        bold(g,"行动代号  DAY"+day()+"-0"+order+"（"+m.kind.title()+"）",RX,TOP+14,W-108);
        line(g,book.status(m)+"    /    "+m.region,RX,TOP+34,W-110,active ? GREEN : SUB);
        seal(g,RX+W-53,TOP+27);
        doubleRule(g,RX,TOP+53,W);
        HallReconPrint.draw(g,font,RX,116,217,m,active);
        int x=RX+231,w=W-231;
        line(g,"坐标     X "+m.x+"    Z "+m.z,x,116,w,INK);
        var player=Minecraft.getInstance().player;
        if (player!=null) {
            double dx=m.x-player.getX(),dz=m.z-player.getZ();
            line(g,"方位     "+DailyMissionBearing.compass(DailyMissionBearing.degrees(dx,dz))
                    +"   ·   "+DailyMissionBearing.range(dx,dz),x,136,w,SUB);
        }
        g.fill(x,155,x+w,156,SUB);
        bold(g,"任务详细设定",x,169,w);
        wrapped(g,m.kind.brief(),x,188,w,INK);
        bold(g,"当前状态",x,232,w);
        String state=active && !m.progress.isBlank() ? m.progress : book.status(m);
        wrapped(g,state,x,251,w,active ? GREEN : SUB);
        g.fill(x,288,x+w,289,SUB);
        line(g,m.closed ? "任务已结束" : (active ? "剩余时间     " : "任务限时     ")+book.clock(m),
                x,307,w,active && !m.complete && m.deadline-book.time()<1200 ? RED : INK);
        String warm=!active ? "签发后准备目标区" : m.ready ? "目标区已就位 · 可起飞"
                : "目标区区块预热中… ("+m.loaded+"/"+m.total+")";
        int bar=RX+211;
        line(g,warm,RX,352,205,active && m.ready ? GREEN : SUB);
        g.fill(bar,354,RX+W,359,0xffb3a990);
        if (active) {
            float pct=m.ready ? 1f : Math.min(1f,m.loaded/(float)Math.max(1,m.total));
            g.fill(bar,354,bar+Math.round((RX+W-bar)*pct),359,m.ready ? GREEN : RED);
        }
        consequence(g,386,"成功收益","任务奖金 "+m.cheque+" 券    ·    研发点 "+m.rp+" RP");
        consequence(g,445,"超时 / 放弃","本次行动无奖励，扣除少量声望");
    }

    private void wrapped(GuiGraphics g,String value,int x,int y,int w,int ink) {
        String first=font.plainSubstrByWidth(value,w);
        line(g,first,x,y,w,ink);
        if (first.length()<value.length()) line(g,value.substring(first.length()),x,y+15,w,ink);
    }

    private void consequence(GuiGraphics g,int y,String label,String value) {
        border(g,RX,y,W,46,INK);
        bold(g,label,RX+10,y+19,76);
        g.fill(RX+88,y,RX+89,y+46,INK);
        line(g,value,RX+103,y+19,W-110,INK);
    }

    private void seal(GuiGraphics g,int cx,int cy) {
        var pose=g.pose();
        pose.pushPose();
        try {
            pose.translate(cx,cy,0);
            pose.mulPose(Axis.ZP.rotationDegrees(-9));
            border(g,-44,-17,88,34,STAMP);
            border(g,-42,-15,84,30,STAMP);
            var text=Component.literal("绝  密").withStyle(ChatFormatting.BOLD);
            g.drawString(font,text,-font.width(text)/2,-11,STAMP,false);
            g.fill(-35,0,35,1,STAMP);
            g.drawString(font,"TOP SECRET",-font.width("TOP SECRET")/2,4,STAMP,false);
        } finally {
            pose.popPose();
        }
    }

    private void line(GuiGraphics g,String text,int x,int y,int w,int ink) {
        if (text.indexOf('§')>=0) text=ChatFormatting.stripFormatting(text);
        if (font.width(text)>w) text=font.plainSubstrByWidth(text,Math.max(0,w-font.width("…")))+"…";
        g.drawString(font,text,x,y,ink,false);
    }

    private void bold(GuiGraphics g,String text,int x,int y,int w) {
        if (text.indexOf('§')>=0) text=ChatFormatting.stripFormatting(text);
        var value=Component.literal(text).withStyle(ChatFormatting.BOLD);
        if (font.width(value)>w) value=Component.literal(font.plainSubstrByWidth(text,w-text.length()-7)+"…").withStyle(ChatFormatting.BOLD);
        g.drawString(font,value,x,y,INK,false);
    }

    private void right(GuiGraphics g,String text,int x,int y,int color) {
        g.drawString(font,text,x-font.width(text),y,color,false);
    }

    private static void doubleRule(GuiGraphics g,int x,int y,int w) {
        g.fill(x,y,x+w,y+1,INK);
        g.fill(x,y+3,x+w,y+4,INK);
    }

    static void border(GuiGraphics g,int x,int y,int w,int h,int ink) {
        g.fill(x,y,x+w,y+1,ink);
        g.fill(x,y+h-1,x+w,y+h,ink);
        g.fill(x,y,x+1,y+h,ink);
        g.fill(x+w-1,y,x+w,y+h,ink);
    }
}
