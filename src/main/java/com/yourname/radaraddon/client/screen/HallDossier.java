package com.yourname.radaraddon.client.screen;

import com.mojang.math.Axis;
import com.yourname.radaraddon.client.ReconPhotoTextures;
import com.yourname.radaraddon.company.CompanyContract;
import com.yourname.radaraddon.company.CompanyOps;
import com.yourname.radaraddon.company.strike.*;
import com.yourname.radaraddon.network.CompanyHallActionPacket.Action;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

import static com.yourname.radaraddon.client.screen.HallDossierButton.*;

/** A two-leaf paper file. Drawing, scrolling and hit testing share the same logical coordinates. */
final class HallDossier {
    static final int INK=0xff1b1e1d;
    private static final int SUB=0xff4a463d, PAPER=0xffd7ceb8, BOARD=0xff9a8f76, FOLD=0xffb6ac95;
    private static final int RED=0xff9e2a22, STAMP=0xffa62b24, DESKTOP=0xff0e1714;
    private static final int TOP=48, LEFT=31;
    private final int width,height,mid,end,foot,leftW,rx,rw,row,originX,originY;
    private final float scale;
    private final Font font;
    private final HallOrderBook book;
    private final int[] top=new int[3], rows=new int[3], scroll=new int[3];
    private final List<List<HallOrder>> groups;
    final List<Button> buttons=new ArrayList<>();
    private final Button campaign,claim,abandon,photo,big,issue;

    HallDossier(CompanyHallScreen parent, HallOrderBook book, Font font, int sw, int sh) {
        this.font=font;
        this.book=book;
        groups=List.of(book.urgent,book.available,book.signed);
        scale=Math.min(Math.min(sw/720f,sh/410f),Math.max(.82f,Math.min(sw/890f,sh/505f)));
        width=Math.min(1000,Math.round(sw/scale));
        height=Math.min(570,Math.round(sh/scale));
        mid=width/2;
        end=height-18;
        foot=end-39;
        leftW=mid-LEFT-20;
        rx=mid+20;
        rw=width-LEFT-rx;
        row=height>=470 ? 21 : 18;
        originX=Math.round((sw/scale-width)/2);
        originY=Math.round((sh/scale-height)/2);
        add(width-126,8,112,22,DESK,"返回指挥室",parent::closeDossier);
        campaign=add(14,8,103,22,DESK,"领取战役奖励",() -> parent.orderAction(Action.CLAIM_CAMPAIGN,null,0));
        int unit=(leftW-18)/4;
        claim=add(LEFT,foot,unit,24,PAPER_KEY,"结算",() -> parent.signedAction(Action.COMPLETE));
        abandon=add(LEFT+unit+6,foot,unit,24,PAPER_KEY,"放弃",() -> parent.signedAction(Action.ABANDON));
        add(LEFT+2*unit+12,foot,unit,24,PAPER_KEY,"刷新",() -> parent.orderAction(Action.REFRESH,null,1));
        photo=add(LEFT+3*unit+18,foot,leftW-3*unit-18,24,PAPER_KEY,"补领照片",() -> parent.signedAction(Action.STRIKE_PHOTO));
        big=add(rx,foot,96,24,PAPER_KEY,"查看大图",parent::openBigPhoto);
        issue=add(rx+rw-106,foot,106,24,SEAL,"签发行动",() -> {
            var offer=book.sign();
            if (offer!=null) parent.orderAction(Action.ACCEPT_OFFER,offer.id,0);
        });
        update();
    }

    private Button add(int x,int y,int w,int h,int stock,String label,Runnable press) {
        var key=new HallDossierButton(font,scale,x+originX,y+originY,w,h,stock,label,press);
        buttons.add(key);
        return key;
    }

    void update() {
        var c=book.contract();
        campaign.active=book.snapshot.pendingMoney>0 || book.snapshot.pendingRp>0;
        claim.active=abandon.active=c!=null;
        photo.active=c!=null && c.strike!=null;
        big.active=photo.active && ((c.strike.photo!=null && c.strike.photo.length>0)
                || ReconPhotoTextures.bytes(c.id)!=null);
        issue.active=book.selected!=null && book.selected.offer()!=null;
        top[0]=TOP+63;
        rows[0]=Math.max(1,Math.min(3,book.urgent.size()));
        top[1]=top[0]+rows[0]*row+28;
        rows[2]=Math.max(2,Math.min(height>=470 ? 4 : 3,book.signed.size()));
        top[2]=foot-14-rows[2]*row;
        rows[1]=(top[2]-top[1]-31)/row;
        for (int i=0;i<3;i++) {
            if (book.reveal && i==2) scroll[i]=Math.max(0,book.signed.indexOf(book.selected)-rows[i]+1);
            clamp(i);
        }
        book.reveal=false;
    }

    private void clamp(int i) {
        scroll[i]=Math.max(0,Math.min(scroll[i],groups.get(i).size()-rows[i]));
    }

    private int section(double mx,double my) {
        double x=mx/scale-originX, y=my/scale-originY;
        if (x<LEFT || x>=LEFT+leftW) return -1;
        for (int i=0;i<3;i++) if (y>=top[i] && y<top[i]+rows[i]*row) return i;
        return -1;
    }

    boolean click(double mx,double my) {
        int i=section(mx,my);
        if (i<0) return false;
        int index=scroll[i]+(int)((my/scale-originY-top[i])/row);
        var group=groups.get(i);
        if (index>=group.size()) return false;
        book.select(group.get(index));
        update();
        return true;
    }

    boolean scroll(double mx,double my,double amount) {
        int i=section(mx,my);
        if (i<0) return false;
        scroll[i]-=(int)Math.signum(amount);
        clamp(i);
        return true;
    }

    void render(GuiGraphics g,int sw,int sh,int mx,int my,String feedback) {
        update();
        g.fill(0,0,sw,sh,DESKTOP);
        var pose=g.pose();
        pose.pushPose();
        try {
            pose.scale(scale,scale,1);
            pose.translate(originX,originY,0);
            g.drawManaged(() -> {
                paper(g,feedback);
                directory(g,mx/scale-originX,my/scale-originY);
                brief(g);
            });
        } finally {
            pose.popPose();
        }
    }

    private void paper(GuiGraphics g,String feedback) {
        var s=book.snapshot;
        String money="待领  "+s.pendingMoney+" 券  /  "+s.pendingRp+" 研发点";
        String wallet="持有  "+s.chequePoints+" 券  ·  "+s.walletRp+" 研发点";
        line(g,feedback.isEmpty() ? money : ChatFormatting.stripFormatting(feedback),126,8,mid-132,PAPER);
        line(g,wallet,126,22,mid-132,0xffbdb59e);
        int tab=mid+17;
        g.fill(13,TOP-5,width-7,end+11,0x80020201);
        g.fill(9,TOP-7,width-10,end+7,BOARD);
        g.fill(tab,TOP-25,tab+151,TOP-4,BOARD);
        g.fill(tab+3,TOP-22,tab+148,TOP-3,0xffc3b695);
        g.drawString(font,"07-OPS  机密卷宗",tab+14,TOP-18,INK,false);
        g.fill(15,TOP+3,width-13,end+4,0xff726953);
        g.fill(14,TOP,width-14,end,PAPER);
        // Static fibres and a narrow spine shadow. No frame-dependent noise.
        int seed=0x7119;
        for (int i=0;i<620;i++) {
            seed=seed*1664525+1013904223;
            int x=16+(seed>>>16)%(width-36), y=TOP+2+(seed&65535)%(end-TOP-4);
            g.fill(x,y,x+1+(seed&3),y+1,(seed&4)==0 ? 0x12584524 : 0x24fff1d4);
        }
        for (int i=1;i<=15;i++) {
            int shade=((16-i)*4)<<24 | 0x675839;
            g.fill(mid-i,TOP,mid-i+1,end,shade);
            g.fill(mid+i,TOP,mid+i+1,end,shade);
        }
        g.fill(mid-2,TOP,mid+2,end,FOLD);
        g.fill(mid-1,TOP,mid,end,0xff897c63);
        g.fill(mid+2,TOP,mid+3,end,0xffefe5cf);
        g.fill(14,TOP,width-14,TOP+1,0xffece4d2);
        g.fill(14,end-1,width-14,end,0xffc1b599);
    }

    private void directory(GuiGraphics g,double mx,double my) {
        doubleRule(g,LEFT,TOP+9,leftW);
        bold(g,"分类：行动指令",LEFT,TOP+19,leftW-90);
        right(g,"第 07 号   /   目录",LEFT+leftW,TOP+20,SUB);
        doubleRule(g,LEFT,TOP+35,leftW);
        section(g,0,"紧急特殊行动","暂无紧急指令",mx,my);
        section(g,1,"战术打击",CompanyHallScreen.EMPTY_OFFERS,mx,my);
        border(g,LEFT,top[2]-22,leftW,rows[2]*row+26,INK);
        section(g,2,"进行中 / 待结算","暂无已签发行动",mx,my);
    }

    private void section(GuiGraphics g,int index,String title,String empty,double mx,double my) {
        var list=groups.get(index);
        int start=scroll[index], stop=Math.min(start+rows[index],list.size());
        int x=LEFT+6, r=LEFT+leftW-7, y=top[index];
        bold(g,title,x,y-16,leftW-96);
        String count=list.size()>rows[index] ? (start+1)+"–"+stop+" / "+list.size()+"  滚轮"
                : list.size()+" 项";
        right(g,count,r,y-16,SUB);
        g.fill(LEFT,y-4,LEFT+leftW,y-3,INK);
        if (list.isEmpty()) line(g,empty,x,y+4,r-x,SUB);
        for (int i=start;i<stop;i++,y+=row) {
            HallOrder entry=list.get(i);
            boolean urgent=index==0, chosen=entry.same(book.selected);
            if (mx>=LEFT && mx<LEFT+leftW && my>=y && my<y+row)
                g.fill(LEFT+1,y,LEFT+leftW-1,y+row-1,0x17473b25);
            int baseline=y+(row-9)/2;
            String state=entry.status(book.time());
            int place=x+leftW*44/100;
            int at=r-font.width(state);
            line(g,(urgent ? "[急] " : "")+entry.title(),x,baseline,place-x-5,urgent ? RED : INK);
            line(g,entry.place(),place,baseline,at-place-4,SUB);
            g.drawString(font,state,at,baseline,urgent ? RED : INK,false);
            if (chosen) {
                int by=y+row-3;
                g.fill(x-2,by,r-6,by+2,RED);
                g.fill(r-26,by-1,r+1,by+1,0xce9e2a22);
                g.fill(x+7,by+2,x+leftW/3,by+3,0x759e2a22);
            }
        }
    }

    private void brief(GuiGraphics g) {
        var entry=book.selected;
        if (entry==null) {
            String prompt="请从左页翻阅行动指令";
            g.drawString(font,prompt,rx+(rw-font.width(prompt))/2,(TOP+foot)/2,SUB,false);
            return;
        }
        var target=entry.target();
        var field=entry.field();
        String title=target==null ? entry.title() : target.code+"（"+target.facility()+"）";
        bold(g,"行动代号："+title,rx,TOP+16,rw-108);
        String mode=field!=null ? "战役急令" : entry.offer()!=null ? "待签发" : "已签发";
        line(g,mode+"    /    "+entry.place(),rx,TOP+34,rw-110,SUB);
        seal(g,rx+rw-53,TOP+27);
        doubleRule(g,rx,TOP+53,rw);
        int y=TOP+66, h=height>=470 ? 37 : 31;
        int second=foot-10-h, first=second-6-h;
        if (target!=null) {
            int side=Math.min(Math.min((rw-12)*46/100,220),first-y-33);
            HallReconPrint.draw(g,font,rx,y,side,target,entry.contract());
            int x=rx+side+12, w=rx+rw-x, step=(side-9)/7;
            line(g,"坐标    X "+Math.round(target.cx)+"   Z "+Math.round(target.cz),x,y,w,INK);
            line(g,"面积    "+Math.round(target.area())+" 平方格",x,y+step,w,INK);
            line(g,"需当量  "+(int)StrikeConfig.REQUIRED_YIELD+"  (约 "+Math.round(StrikeConfig.REQUIRED_YIELD/32)+" 枚 × 32)",x,y+step*2,w,INK);
            line(g,"时限    "+HallOrder.duration(StrikeConfig.DURATION_TICKS/20)+"  游戏时间",x,y+step*3,w,INK);
            g.fill(x,y+step*4-3,x+w,y+step*4-2,SUB);
            line(g,"奖励    满当量 / 券",x,y+step*4+2,w,INK);
            line(g,"S "+StrikeScoring.reward(StrikeGrade.S,1)+"    A "+StrikeScoring.reward(StrikeGrade.A,1)
                    +"    B "+StrikeScoring.reward(StrikeGrade.B,1),x,y+step*5+2,w,INK);
            line(g,"底片    "+target.filmCode(),x,y+step*6+2,w,SUB);
            line(g,entry.offer()!=null ? "仅计本人投弹" : "状态    "+entry.status(book.time()),x,y+step*7,w,INK);
            progress(g,entry,first-25);
            consequence(g,first,h,"成功收益","按投量与精度给券，S / A / B 档声望 +"+StrikeConfig.REP_S+" / +"
                    +StrikeConfig.REP_A+" / +"+StrikeConfig.REP_B);
            consequence(g,second,h,"超时后果","未投罚 "+StrikeConfig.PENALTY_TIMEOUT+" 券，偏离罚 "+StrikeConfig.PENALTY_FAIL+" 券，已投按实绩");
        } else if (field!=null) {
            int pitch=(first-y)/5;
            detail(g,y,pitch,"行动地域",field.place());
            detail(g,y+pitch,pitch,"当前坐标",field.coordinates());
            detail(g,y+pitch*2,pitch,"现场时限",field.clock());
            detail(g,y+pitch*3,pitch,"任务要求",field.objective());
            detail(g,y+pitch*4,pitch,"执行方式","战役进行中，直接参战，无需签发");
            consequence(g,first,h,"成功收益",field.success());
            consequence(g,second,h,"超时后果",field.timeout());
        } else {
            support(g,entry,y,first,second,h);
        }
    }

    private void progress(GuiGraphics g,HallOrder entry,int y) {
        var c=entry.contract();
        if (c==null) {
            line(g,"按框内当量和落点精度评分。命中比低于 "+Math.round(100*StrikeConfig.FAIL_HIT_RATIO)+"% 判偏离。",rx,y+5,rw,SUB);
            return;
        }
        var d=c.strike;
        var r=book.score();
        line(g,"已投 "+Math.round(d.delivered)+" / "+(int)StrikeConfig.REQUIRED_YIELD+"  ("+d.hitCount+" 次)"
                +"     框内 "+Math.round(r.hitRatio*100)+"%     CEP "+Math.round(r.cep)+" 格     精度 "+Math.round(r.accuracy*100)+"%",rx,y,rw,INK);
        String status=d.settled ? r.grade.zh()+(r.payout>=0 ? "    可领 "+r.payout+" 券" : "    罚 "+(-r.payout)+" 券    欠 "+d.debt+" 券")
                : d.reachedTick>=0 ? "当量已达标，即将结算" : "剩余 "+entry.status(book.time())+"    放弃按到期结算";
        line(g,status,rx,y+12,rw,d.debt>0 ? RED : SUB);
    }

    private void support(GuiGraphics g,HallOrder entry,int y,int first,int second,int h) {
        var o=entry.offer();
        var c=entry.contract();
        int pitch=(first-y)/5, bonus=o!=null ? o.bonusCheque : c.bonusCheque;
        String objective=switch (entry.kind()) {
            case CARGO -> "携货至目的地 "+(int)CompanyOps.DELIVERY_RANGE+" 格内结算";
            case SWEEP -> "在岛屿影响范围内击沉敌舰"+(c==null ? "" : "    已击沉 "+c.progress+" / "+c.required);
            case HOLD -> "在岛屿 "+(int)CompanyOps.HOLD_RANGE+" 格内坚守"+(c==null ? "" : "    已驻守 "+c.presenceTicks/20+" 秒");
            case BOMB -> "目标资料不全，请刷新";
        };
        detail(g,y,pitch,"行动地点",entry.place());
        detail(g,y+pitch,pitch,"执行条件",objective);
        detail(g,y+pitch*2,pitch,"时限 / 状态",entry.status(book.time())+"    实时时间");
        detail(g,y+pitch*3,pitch,"风险评估",(o!=null ? o.risk : c.risk) ? "交战区域" : "常规");
        detail(g,y+pitch*4,pitch,"合同报酬",bonus+" 券    今日剩余额度 "+Math.max(0,book.snapshot.dailyCap-book.snapshot.dayNetProfit)+" 券");
        consequence(g,first,h,"成功收益","按当日余额发券，获奖时声望 +"+(entry.kind()==CompanyContract.Kind.SWEEP ? 3 : 2));
        consequence(g,second,h,"超时后果","超时或放弃扣 1 点声望，不罚券");
    }

    private void detail(GuiGraphics g,int y,int pitch,String key,String value) {
        g.drawString(font,key,rx+4,y+6,SUB,false);
        line(g,value,rx+74,y+6,rw-78,INK);
        g.fill(rx,y+pitch-7,rx+rw,y+pitch-6,0x53594d35);
    }

    private void consequence(GuiGraphics g,int y,int h,String label,String value) {
        border(g,rx,y,rw,h,INK);
        bold(g,label,rx+6,y+(h-9)/2,55);
        g.fill(rx+57,y,rx+58,y+h,INK);
        int w=rw-71;
        String first=font.plainSubstrByWidth(value,w);
        if (first.length()==value.length()) line(g,value,rx+65,y+(h-9)/2,w,INK);
        else {
            line(g,first,rx+65,y+h/2-10,w,INK);
            line(g,value.substring(first.length()),rx+65,y+h/2+2,w,INK);
        }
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
