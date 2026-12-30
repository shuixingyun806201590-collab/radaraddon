package com.yourname.radaraddon.eventplatform.client;

import com.yourname.radaraddon.client.eventveh.EventVehTarget;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.*;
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
    private boolean enabled;

    EventFleetPage(EventScreen s) { this.s=s; }
    private boolean pending() { return s.director() && s.page()==2; }
    private boolean submit() { return !s.director() && s.page()==4; }

    void clear() {
        icon.clear();
        selected="";
        start=0;
        s.forget("fleet.");
    }

    void page(int d) {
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
        for (int i=start;i<vehicles.size() && i<start+PAGE;i++) {
            var e=vehicles.get(i);
            String item=e.getString("id");
            String tag=e.getBoolean("live")?"出击":e.getBoolean("pending")?"待审":
                    !e.getBoolean("enabled")?"停用":e.getBoolean("official")?"官方":"投稿";
            String label=tag+"  /  "+e.getString("name");
            s.button(14,75+(i-start)*19,141,17,()->label,item.equals(selected)?CYAN:MUTED,item.equals(selected),()->select(item));
        }
        s.button(14,215,43,"上页",MUTED,start>0?()->page(-1):null);
        s.button(111,215,44,"下页",MUTED,start+PAGE<vehicles.size()?()->page(1):null);
        s.button(61,215,46,"刷新",MUTED,()->send("panel","open",""));
        if (submit() || s.director() && !pending()) {
            int y=submit()?260:214;
            name=s.field(174,y,140,"capture","可选载具名", "",32);
            s.button(320,y,119,submit()?"提交准星载具":"采集为官方载具",CYAN,
                    !submit()||state().getBoolean("submissions")?this::capture:null);
        }
        if (!s.director() && !submit()) {
            s.button(174,212,166,20,()->"进入三维选位",CYAN,true,row==null || !state().getBoolean("base")
                    ?null:()->preview.begin(selected));
            s.button(347,212,93,20,()->"回收我的载具",GOLD,false,state().getString("liveId").isEmpty()?null:
                    ()->s.confirm("recall","回收当前出击载具",()->send("fleet_recall")));
            s.button(175,260,121,"打开军械库",CYAN,()->s.switchTo(3));
            s.button(301,260,138,"查看战况与重部署",MUTED,()->s.switchTo(1));
        }
        if (pending()) s.button(91,54,64,14,()->state().getBoolean("submissions")?"关闭投稿":"开启投稿",GOLD,false,
                ()->send("fleet_open","enabled",!state().getBoolean("submissions")));
        if (row==null || !s.director()) return;
        s.button(174,149,84,16,()->SCOPES[scope],CYAN,false,()->scope=(scope+1)%4);
        quota=s.number(290,149,45,"fleet.quota",row.getInt("quota"));
        cooldown=s.number(391,149,47,"fleet.cooldown",row.getInt("cooldown"));
        if (pending()) {
            reason=s.field(174,181,264,"fleet.reject","驳回原因（可选）","",110);
            s.button(174,210,126,"通过审核",GREEN,()->save("fleet_approve"));
            s.button(309,210,129,"驳回",RED,()->s.confirm("reject"+selected,"驳回本次投稿",
                    ()->send("fleet_reject","id",selected,"reason",reason.getValue())));
        } else {
            s.button(174,177,74,16,()->enabled?"已启用":"已停用",GOLD,false,()->enabled=!enabled);
            s.button(256,177,105,"保存载具配置",GREEN,()->save("fleet_edit"));
            s.button(367,177,72,"下架删除",RED,()->s.confirm("delete"+selected,"删除活动蓝图",()->send("fleet_delete","id",selected)));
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
        box(g,9,51,151,188,WELL,EDGE);
        text(g,f,(submit()?"我的投稿":pending()?"待审核":"载具")+"  "+vehicles.size(),15,58,TEXT);
        if (!pending()) right(g,f,(start/PAGE+1)+" / "+Math.max(1,(vehicles.size()+PAGE-1)/PAGE),153,58,MUTED);
        box(g,166,51,284,188,WELL,EDGE);
        if (row!=null) {
            String size=(int)Math.ceil(2*row.getDouble("hx"))+" × "+(int)Math.ceil(2*row.getDouble("hy"))
                    +" × "+(int)Math.ceil(2*row.getDouble("hz"))+" 格";
            text(g,f,fit(f,row.getString("name")+"  /  "+row.getString("author"),Math.max(32,257-f.width(size))),175,58,TEXT);
            right(g,f,size,441,58,MUTED);
            g.fill(174,73,308,140,0xff0c1720);
            for (int j=0;j<13;j++) g.fill(180+j*10,73,181+j*10,140,0x284d8a95);
            for (int j=0;j<7;j++) g.fill(174,77+j*10,308,78+j*10,0x284d8a95);
            brackets(g,174,73,134,67,EDGE);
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
            } else if (!submit()) {
                text(g,f,"部署时  R 旋转    滚轮调距    右键取消",175,153,MUTED);
                text(g,f,state().getBoolean("base")?"已进入本方基地":"在己方基地内可部署",175,171,state().getBoolean("base")?GREEN:GOLD);
                if (row.getInt("left")>0) text(g,f,"上次刷新剩余冷却 "+row.getInt("left")+" 秒",175,188,MUTED);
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
