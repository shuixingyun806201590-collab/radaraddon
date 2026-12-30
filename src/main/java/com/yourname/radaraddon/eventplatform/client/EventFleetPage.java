package com.yourname.radaraddon.eventplatform.client;

import com.yourname.radaraddon.client.eventveh.EventVehTarget;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import static com.yourname.radaraddon.eventplatform.client.TacticalUiKit.*;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.text;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.right;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.center;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.fit;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.insignia;
import static com.yourname.radaraddon.eventplatform.client.EventClient.*;
import static com.yourname.radaraddon.eventplatform.client.EventScreen.value;

final class EventFleetPage {
    final FleetIcon icon=new FleetIcon();
    private static final int PAGE=7;
    private static final String[] SCOPES={"仅投稿人","全服共享","红方共享","蓝方共享"};
    private final List<CompoundTag> vehicles=new ArrayList<>();
    private final EventScreen s;
    private EditBox name,quota,cooldown,reason;
    private int start,scope;
    private String selected="";
    private CompoundTag row;
    private boolean enabled,rotating;
    private boolean hangar() { return !s.director() && s.page()==2; }

    EventFleetPage(EventScreen s) { this.s=s; }
    private boolean pending() { return s.director() && s.page()==2; }
    private boolean submit() { return !s.director() && s.page()==4; }

    void clear() {
        icon.clear();
        row=null;
        rotating=false;
        selected="";
        start=0;
        s.forget("fleet.");
    }

    void page(int d) {
        if (hangar()) {
            if (vehicles.isEmpty()) return;
            int n=Mth.clamp(vehicles.indexOf(row)+d,0,vehicles.size()-1);
            start=n/PAGE*PAGE;
            select(vehicles.get(n).getString("id"));
            return;
        }
        start=Mth.clamp(start+PAGE*d,0,Math.max(0,vehicles.size()-1)/PAGE*PAGE);
        if (start<vehicles.size()) select(vehicles.get(start).getString("id"));
    }

    private void select(String id) {
        if (!selected.equals(id)) {
            selected="";
            s.forget("fleet.");
            row=null;
            for (var v:vehicles) if (id.equals(v.getString("id"))) row=v;
            s.refresh(true);
        }
    }

    void build() {
        vehicles.clear();
        String local=Minecraft.getInstance().player.getGameProfile().getName();
        var all=rows("fleet");
        for (int i=0;i<all.size();i++) {
            var e=all.getCompound(i);
            if (s.director()?e.getBoolean("pending")==pending()
                    :submit()?local.equals(e.getString("author"))&&!e.getBoolean("official"):e.getBoolean("allowed"))
                vehicles.add(e);
        }
        start=Math.min(start,Math.max(0,vehicles.size()-1)/PAGE*PAGE);
        String wanted=row==null ? "" : row.getString("id");
        row=null;
        for (int i=start;i<vehicles.size() && i<start+PAGE;i++) {
            var e=vehicles.get(i);
            if (row==null || e.getString("id").equals(wanted)) row=e;
        }
        String id=row==null ? "" : row.getString("id");
        if (!id.equals(selected)) {
            selected=id;
            s.forget("fleet.");
            if (row!=null) {
                enabled=row.getBoolean("enabled") || pending();
                scope=switch(row.getString("scope")) {
                    case "all" -> 1;
                    case "team" -> row.getString("team").equals("red")?2:3;
                    default -> 0;
                };
            }
        }
        icon.select(row!=null && (s.director()||row.getBoolean("allowed")) ? selected : "");
        if (hangar()) {
            java.util.Arrays.fill(peak,0);
            for (var v:vehicles) for (int j=0;j<peak.length;j++) peak[j]=Math.max(peak[j],v.getDouble(METRICS[j]));
            buildHangar();
            return;
        }
        for (int i=start;i<vehicles.size() && i<start+PAGE;i++) {
            var e=vehicles.get(i);
            String item=e.getString("id");
            String tag=e.getBoolean("live")?"出击":e.getBoolean("pending")?"待审":
                    !e.getBoolean("enabled")?"停用":e.getBoolean("official")?"官方":"投稿";
            String label=tag+"  /  "+readable(e.getString("name"));
            s.button(14,75+(i-start)*19,141,17,()->label,item.equals(selected)?GOLD:MUTED,item.equals(selected),()->select(item));
        }
        s.button(14,215,43,"上页",MUTED,start>0?()->page(-1):null);
        s.button(111,215,44,"下页",MUTED,start+PAGE<vehicles.size()?()->page(1):null);
        s.button(61,215,46,"刷新",MUTED,()->send("panel","open",""));
        if (submit() || s.director() && !pending()) {
            int y=submit()?260:214;
            name=s.field(174,y,140,"capture","可选载具名", "",32);
            s.button(320,y,119,submit()?"提交准星载具":"采集为官方载具",GOLD,
                    !submit()||state().getBoolean("submissions")?this::capture:null).primary();
        }
        if (pending()) s.button(91,54,64,14,()->state().getBoolean("submissions")?"关闭投稿":"开启投稿",GOLD,false,
                ()->send("fleet_open","enabled",!state().getBoolean("submissions")));
        if (row==null || !s.director()) return;
        s.button(174,149,84,16,()->SCOPES[scope],GOLD,false,()->scope=(scope+1)%4);
        quota=s.number(290,149,45,"fleet.quota",row.getInt("quota"));
        cooldown=s.number(391,149,47,"fleet.cooldown",row.getInt("cooldown"));
        if (pending()) {
            reason=s.field(174,181,264,"fleet.reject","驳回原因（可选）","",110);
            s.button(174,210,126,"通过审核",GOLD,()->save("fleet_approve")).primary();
            s.button(309,210,129,"驳回",RED,()->s.confirm("reject"+selected,"驳回本次投稿",
                    ()->send("fleet_reject","id",selected,"reason",reason.getValue())));
        } else {
            s.button(174,177,74,"启用",TEXT,()->enabled=!enabled).toggle(()->enabled);
            s.button(256,177,105,"保存载具配置",GOLD,()->save("fleet_edit")).primary();
            s.button(367,177,72,"下架删除",RED,()->s.confirm("delete"+selected,"删除活动蓝图",()->send("fleet_delete","id",selected)));
        }
    }

    private int sideWidth() { return Mth.clamp(s.canvasW/4,148,194); }
    private int sideX() { return s.canvasW-sideWidth()-12; }
    private int stripY() { return s.canvasH-55; }
    private int stripWidth() { return Math.min(94,(s.canvasW-60)/PAGE); }
    private int stripX() { return (s.canvasW-Math.min(vehicles.size()-start,PAGE)*stripWidth())/2; }
    private int cardTop() { return Math.max(50,(stripY()-196)/2+16); }

    private void buildHangar() {
        int x=sideX()+9,w=sideWidth()-18,y=cardTop();
        s.button(x,y+171,w,22,()->"进入三维部署",GOLD,true,row==null || !state().getBoolean("base")
                ?null:()->preview.begin(selected)).primary();
        s.button(12,stripY()-23,79,"回收我的载具",TEXT,state().getString("liveId").isEmpty()?null:
                ()->s.confirm("recall","回收当前出击载具",()->send("fleet_recall")));
        s.button(95,stripY()-23,68,"打开军械库",TEXT,()->s.switchTo(3));
        s.button(167,stripY()-23,94,"战况与重部署",TEXT,()->s.switchTo(1));
        s.button(12,45,42,"刷新",TEXT,()->send("panel","open",""));
        int w0=stripWidth(),left=stripX(),top=stripY();
        for (int i=start;i<vehicles.size() && i<start+PAGE;i++) {
            var e=vehicles.get(i);
            String item=e.getString("id"),label=readable(e.getString("name"));
            s.button(left+(i-start)*w0,top,w0-3,48,()->label,TEXT,item.equals(selected),()->select(item)).thumbnail();
        }
        if (vehicles.size()>1) {
            int index=vehicles.indexOf(row);
            s.button(left-24,top+10,20,26,()->"‹",TEXT,false,index>0?()->page(-1):null);
            s.button(s.canvasW-left+1,top+10,20,26,()->"›",TEXT,false,index+1<vehicles.size()?()->page(1):null);
        }
    }

    boolean down(double x,double y,int button) {
        rotating=hangar() && row!=null && button==0 && x>6 && x<sideX()-5 && y>=62 && y<stripY()-28;
        return rotating;
    }

    boolean drag(double dx,int button) {
        if (!rotating || button!=0) return false;
        icon.rotate(dx*2*Math.PI/(sideX()-10));
        return true;
    }

    void release() { rotating=false; }

    private static final String[] METRICS={"engines","weapons","blocks","mass"};
    private static final String[] LABELS={"推进器","武器","方块","质量"};
    private final double[] peak=new double[4];

    private void hangar(GuiGraphics g,int mx,int my) {
        var f=s.face();
        int top=stripY(), x=sideX(), y=cardTop(), w=sideWidth();
        int centerX=x/2, deck=top-49;
        int r=Math.min((x-42)/2,(deck-58)*2);
        ring(g,centerX,deck,r,r*.16f,0x77eceae4,false,true);
        ring(g,centerX,deck,r*.8f,r*.128f,0x3feceae4,false,false);
        drawMatteCard(g,x,y,w,196,CARD);
        if (row==null) {
            center(g,f,"暂无可用载具",centerX,top/2,TEXT);
            text(g,f,"等待开放出击",x+10,y+13,MUTED);
            return;
        }
        int previewH=Math.min(deck-43,(x-12)/2);
        if (!icon.draw(g,6,deck+10-previewH,x-12,previewH)) center(g,f,"读取预览",centerX,top/2,MUTED);
        center(g,f,"按住左键旋转",centerX,49,0xffc1c4c6);
        heading(g,f,fit(f,readable(row.getString("name")),(int)((w-18)/1.6f)),x+9,y+9,1.6f,TEXT);
        text(g,f,row.getBoolean("clean")?"✓  载荷已清空":"物资待检查",x+9,y+29,row.getBoolean("clean")?GREEN:GOLD);
        for (int i=0;i<4;i++) {
            double amount=row.getDouble(METRICS[i]);
            int ty=y+46+i*14;
            text(g,f,LABELS[i],x+9,ty,TEXT);
            String number=i==3?Math.round(amount/100.)/10.+" t":Long.toString(Math.round(amount));
            right(g,f,fit(f,number,45),x+w-9,ty,TEXT);
            drawSegmentedBar(g,x+43,ty+2,w-100,amount/Math.max(1.,peak[i]));
        }
        if (mx>x && mx<x+w && my>y+44 && my<y+102) s.hint("按可用载具中每项的最大值对比");
        int rad=x+w/2;
        drawMiniAirspaceMap(g,f,x+8,y+103,w-16,49);
        if (mx>x && mx<x+w && my>=y+8 && my<y+42)
            s.hint(row.getString("name")+"   "+(int)Math.ceil(2*row.getDouble("hx"))+" × "
                    +(int)Math.ceil(2*row.getDouble("hy"))+" × "+(int)Math.ceil(2*row.getDouble("hz"))
                    +" 格   冷却 "+row.getInt("cooldown")+" 秒");
        String status=!state().getBoolean("base")?"请返回己方基地":row.getInt("left")>0?"冷却 "+row.getInt("left")+" 秒":"本方基地  /  可选位";
        center(g,f,status,rad,y+157,state().getBoolean("base")?TEXT:GOLD);
        int w0=stripWidth();
        for (int i=start;i<vehicles.size() && i<start+PAGE;i++) {
            int l=stripX()+(i-start)*w0;
            var e=vehicles.get(i);
            String id=e.getString("id");
            drawMatteCard(g,l,top,w0-3,48,id.equals(selected)?0xee38332e:CARD);
            if (!icon.thumbnail(g,id,l+2,top+1,w0-7,31)) {
                g.pose().pushPose();
                g.pose().translate(l+w0/2-1,top+16,0);
                g.pose().scale(.48f,.48f,1);
                insignia(g,0,0,MUTED);
                g.pose().popPose();
            }
            if (mx>=l && mx<l+w0-3 && my>=top && my<top+48)
                s.hint(e.getString("name")+"  /  "+e.getString("author")+"  ·  "+(e.getBoolean("live")?"出击中":e.getBoolean("official")?"官方":"投稿"));
        }
    }

    private void save(String op) {
        send(op,"id",selected,"scope",scope==0?"self":scope==1?"all":"team",
                "team",scope==2?"red":scope==3?"blue":"","enabled",enabled,
                "quota",value(quota,0,512),"cooldown",value(cooldown,0,600));
    }

    private void capture() {
        long ship=EventVehTarget.pickNow();
        if (ship<=0) { overlay.note("请先对准载具，再打开面板采集"); return; }
        send("fleet_capture","ship",ship,"name",name.getValue().strip(),"official",s.director());
    }

    void draw(GuiGraphics g,int x,int y) {
        var f=s.face();
        if (hangar()) { hangar(g,x,y); return; }
        drawMatteCard(g,9,51,151,188,CARD);
        text(g,f,(submit()?"我的投稿":pending()?"待审核":"载具")+"  "+vehicles.size(),15,58,TEXT);
        if (!pending()) right(g,f,(start/PAGE+1)+" / "+Math.max(1,(vehicles.size()+PAGE-1)/PAGE),153,58,MUTED);
        drawMatteCard(g,166,51,284,188,CARD);
        if (row!=null) {
            String size=(int)Math.ceil(2*row.getDouble("hx"))+" × "+(int)Math.ceil(2*row.getDouble("hy"))
                    +" × "+(int)Math.ceil(2*row.getDouble("hz"))+" 格";
            text(g,f,fit(f,readable(row.getString("name")+"  /  "+row.getString("author")),Math.max(32,257-f.width(size))),175,58,TEXT);
            right(g,f,size,441,58,MUTED);
            g.fill(174,73,308,140,WELL);
            for (int j=0;j<13;j++) g.fill(180+j*10,73,181+j*10,140,0x0effffff);
            for (int j=0;j<7;j++) g.fill(174,77+j*10,308,78+j*10,0x0effffff);
            if (x>=174 && x<308 && y>=73 && y<140) s.hint("外形尺寸  "+size);
            if (!icon.draw(g,175,74,132,65)) center(g,f,row.getBoolean("pending")?"等待审核":"读取预览",241,103,MUTED);
            text(g,f,"方块  "+row.getInt("blocks"),317,76,TEXT);
            text(g,f,"质量  "+Math.round(row.getDouble("mass"))+" kg",317,89,MUTED);
            text(g,f,"推进  "+row.getInt("engines")+"    武器  "+row.getInt("weapons"),317,102,MUTED);
            text(g,f,row.getBoolean("clean")?"容器与挂架已清空":"物资待检查",317,115,row.getBoolean("clean")?GREEN:GOLD);
            int quota=row.getInt("quota");
            text(g,f,s.director()?"在场  "+row.getInt("used")+" / "+(quota==0?"不限":quota):
                    "冷却  "+row.getInt("cooldown")+" 秒",317,128,MUTED);
            if (s.director()) {
                text(g,f,"配额",264,153,MUTED);
                text(g,f,"冷却秒",345,153,MUTED);
                if (y>=148 && y<166 && x>260) s.hint("同时出击上限 0 表示不限，冷却可设 0 至 600 秒");
            }
        } else center(g,f,pending()?"暂无待审投稿":submit()?"暂无个人投稿":"暂无可用载具",305,99,MUTED);
        if (s.director() && !pending()) g.fill(173,203,440,204,EDGE);
        if (submit()) {
            text(g,f,state().getBoolean("submissions")?"投稿通道开放":"投稿通道暂停",175,157,state().getBoolean("submissions")?GREEN:GOLD);
            text(g,f,"对准自己的载具后打开面板提交。",175,177,TEXT);
            text(g,f,"蓝图会清空容器与挂架，审核通过后方可部署。",175,195,MUTED);
        }
    }
}
