package com.yourname.radaraddon.eventplatform.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import static com.yourname.radaraddon.eventplatform.client.EventClient.*;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.*;
import static com.yourname.radaraddon.eventplatform.client.EventScreen.value;

final class EventDirector {
    private static final String[] SCOPE={"all","red","blue","spec"}, TARGET={"全服","红方","蓝方","观察者"};
    private static final String[] LEVEL={"info","warn","alert"}, LEVEL_TITLE={"通告","指令","警报"};
    private static final String[] QUICK={"比赛开始","开赛 60 秒","暂停整备","停火结算"};
    private static final String[] DEFAULT={"正式比赛开始！","距离开赛还有 60 秒","暂停休整，请返回机场整备","比赛结束，请停火结算！"};
    private final EventScreen s;
    private int audience,urgency,offset;
    private EditBox message,seconds,speed,refill,limit,dragging;
    private boolean balance,isolate,submissions,editing;

    EventDirector(EventScreen s) { this.s=s; }
    void switchTab() {
        editing=false;
        dragging=null;
        s.forget("rules.");
    }

    void broadcast() {
        for (int i=0;i<4;i++) {
            int slot=i;
            String text=preset(slot).getString("text");
            s.button(10+i*78,249,74,DEFAULT[slot].equals(text)?QUICK[slot]:text,MUTED,()->{
                if (Screen.hasShiftDown()) publish(slot);
                else {
                    CompoundTag p=preset(slot);
                    send("bc","text",p.getString("text"),"level",p.getString("level"),
                            "audience",p.getString("audience"),"seconds",p.getInt("seconds"));
                }
            });
        }
        s.button(325,249,64,16,()->TARGET[audience],CYAN,false,()->audience=(audience+1)%4);
        s.button(393,249,57,16,()->LEVEL_TITLE[urgency],GOLD,false,()->urgency=(urgency+1)%3);
        message=s.field(11,274,294,"broadcast","广播内容", "",180);
        seconds=s.number(313,274,33,"seconds",6);
        s.button(363,274,87,"发送广播",CYAN,()->publish(-1));
    }

    private CompoundTag preset(int slot) {
        var presets=rows("presets");
        if (presets.size()>slot && !presets.getCompound(slot).getString("text").isBlank()) return presets.getCompound(slot);
        return data("text",DEFAULT[slot],"audience","all","level","warn","seconds",6);
    }

    private void publish(int slot) {
        if (message.getValue().isBlank()) { overlay.note("请先输入广播文字"); return; }
        send(slot<0?"bc":"preset","id",slot,"text",message.getValue().strip(),
                "level",LEVEL[urgency],"audience",SCOPE[audience],"seconds",value(seconds,1,30));
    }

    void drawBroadcast(GuiGraphics g,int x,int y) {
        var f=s.face();
        g.fill(8,243,452,244,EDGE);
        text(g,f,"秒",350,278,MUTED);
        if (x>=10 && x<322 && y>=249 && y<265) {
            int k=(x-10)/78;
            var tag=preset(k);
            String audience=tag.getString("audience");
            s.hint(("all".equals(audience)?"全服":side(audience))+" · "+tag.getInt("seconds")+" 秒   "
                    +fit(f,tag.getString("text"),202)+"   /   Shift 点击保存下方内容");
        }
    }

    void build() {
        switch (s.page()) {
            case 0 -> {
                s.button(357,219,87,"原载具库",MUTED,active()?null:()->
                        com.yourname.radaraddon.eventveh.net.EventVehNetwork.sendToServer(
                                new com.yourname.radaraddon.eventveh.net.EventVehActionPacket(
                                        com.yourname.radaraddon.eventveh.EventVehAction.REQUEST_STATE,null,0L,3,"")));
                s.button(18,193,126,20,()->active()?"结束比赛并收场":"开始比赛",active()?RED:GREEN,true,
                        ()->{if (active()) s.confirm("stop","收场并恢复玩家状态",()->send("stop")); else send("start");});
                s.button(154,193,96,20,()->"参战面板",CYAN,false,()->send("panel","open","player"));
                s.button(260,193,87,20,()->"刷新状态",MUTED,false,()->send("panel","open",""));
                s.button(357,193,87,20,()->"活动设置",GOLD,false,()->s.switchTo(5));
            }
            case 3 -> bases();
            case 5 -> {
                if (!editing) {
                    balance=state().getBoolean("balance");
                    isolate=state().getBoolean("isolate");
                    submissions=state().getBoolean("submissions");
                    editing=true;
                }
                speed=s.number(206,88,54,"rules.speed",state().getInt("maxspeed"));
                refill=s.number(206,142,54,"rules.refill",state().getInt("refill"));
                limit=s.number(206,195,54,"rules.limit",state().getInt("limit"));
                s.button(288,76,145,20,()->"阵营人数均衡    "+on(balance),CYAN,false,()->balance=!balance);
                s.button(288,104,145,20,()->"隔离原背包    "+on(isolate),CYAN,false,active()?null:()->isolate=!isolate);
                s.button(288,132,145,20,()->"接受玩家投稿    "+on(submissions),CYAN,false,()->submissions=!submissions);
                s.button(288,160,145,20,()->"纯净大陆    "+on(state().getBoolean("continent")),CYAN,false,
                        ()->send("venue","on",!state().getBoolean("continent")));
                s.button(288,195,145,20,()->"保存活动规则",GREEN,true,()->{
                    if (active()) isolate=state().getBoolean("isolate");
                    send("settings","maxspeed",value(speed,0,1000),"refill",value(refill,1,600),"limit",value(limit,1,256),
                            "balance",balance,"isolate",isolate,"submissions",submissions);
                    switchTab();
                });
            }
        }
    }

    private void bases() {
        for (int i=0;i<2;i++) {
            String team=i==0?"red":"blue";
            int x=10+223*i, ink=tint(team);
            var tag=state().getCompound(team+"base");
            var r=s.number(x+165,77,41,"radius."+team,tag.getInt("radius"));
            s.button(x+7,102,63,"设出生点",ink,()->send("base","team",team,"kind","spawn","radius",value(r,4,512)));
            s.button(x+74,102,63,"设整备区",ink,()->send("base","team",team,"kind","center","radius",value(r,4,512)));
            s.button(x+141,102,67,"绑定准星",ink,()->send("air_bind","team",team));
            int slot=10+171*i;
            s.button(slot,130,84,i==0?"红 · 绯垒四联":"蓝 · 苍垣四联",ink,()->send("air_place","team",team,"kind","long"));
            s.button(slot+87,130,78,i==0?"红 · 近防":"蓝 · 近防",ink,()->send("air_place","team",team,"kind","close"));
        }
        s.button(366,130,38,"上页",MUTED,()->page(-1));
        s.button(408,130,39,"下页",MUTED,()->page(1));
        var nodes=rows("nodes");
        offset=Math.min(offset,Math.max(0,nodes.size()-1)/4*4);
        for (int i=0;i<4 && i+offset<nodes.size();i++) {
            String id=nodes.getCompound(i+offset).getString("id");
            s.button(393,151+21*i,55,"解除",RED,()->send("air_unbind","id",id));
        }
    }

    void page(int delta) {
        offset=Mth.clamp(offset+4*delta,0,Math.max(0,rows("nodes").size()-1)/4*4);
        s.refresh(true);
    }

    private static String on(boolean b) { return b?"开":"关"; }

    void draw(GuiGraphics g,int x,int y) {
        switch (s.page()) {
            case 0 -> overview(g);
            case 3 -> drawBases(g,x,y);
            case 5 -> {
                box(g,10,54,261,180,WELL,EDGE);
                box(g,277,54,173,180,WELL,EDGE);
                text(g,s.face(),"飞行与补给",20,63,TEXT);
                text(g,s.face(),"入场与安全",289,63,TEXT);
                text(g,s.face(),"战斗机目标速度上限   m/s   0 不限",20,80,MUTED);
                text(g,s.face(),"手动绑定节点补弹间隔   秒",20,134,MUTED);
                text(g,s.face(),"每队人数上限",20,187,MUTED);
                rail(g,98,speed,0,1000);
                rail(g,152,refill,1,600);
                rail(g,205,limit,1,256);
                text(g,s.face(),"开赛后锁定背包隔离",289,219,MUTED);
            }
        }
    }

    private void overview(GuiGraphics g) {
        var f=s.face();
        for (int i=0;i<2;i++) {
            String team=i==0?"red":"blue";
            int x=13+i*222,ink=tint(team);
            var tag=state().getCompound(team+"base");
            box(g,x,56,211,86,WELL,EDGE);
            g.fill(x,56,x+3,142,ink);
            text(g,f,side(team)+"阵营",x+12,66,ink);
            right(g,f,state().getInt(i==0?"rscore":"bscore")+"  分",x+201,66,TEXT);
            text(g,f,state().getInt(team)+" / "+state().getInt("limit")+" 人",x+12,84,TEXT);
            progress(g,x+12,99,187,state().getInt(team)/(double)Math.max(1,state().getInt("limit")),ink);
            text(g,f,"出生点  "+pos(tag,"spawn")+"     整备半径  "+tag.getInt("radius"),x+12,110,MUTED);
            text(g,f,"整备区  "+pos(tag,"center"),x+12,125,MUTED);
        }
        int speed=state().getInt("maxspeed");
        text(g,f,"限速    "+(speed==0?"不限":speed+" m/s")+"      补弹    "+state().getInt("refill")+" 秒      防空节点    "
                +rows("nodes").size()+"      配给    "+rows("kit").size()+" 项",18,156,TEXT);
        text(g,f,"平衡    "+on(state().getBoolean("balance"))+"       背包隔离    "+on(state().getBoolean("isolate"))
                +"       投稿    "+on(state().getBoolean("submissions")),18,173,MUTED);
        text(g,f,"下方可一键广播，输入文字后按住 Shift 点击预设保存",17,224,MUTED);
    }

    private static String worldName(CompoundTag tag) {
        String dim=tag.getString("dim");
        if (dim.isEmpty()) return "未设置";
        if (dim.equals(net.minecraft.world.level.Level.OVERWORLD.location().toString())) return "主世界";
        if (dim.equals(net.minecraft.world.level.Level.NETHER.location().toString())) return "下界";
        if (dim.equals(net.minecraft.world.level.Level.END.location().toString())) return "末地";
        return "独立场地";
    }

    private static String pos(CompoundTag tag,String field) {
        if (!tag.getBoolean(field.equals("spawn")?"hasSpawn":"hasCenter")) return "未设置";
        var p=BlockPos.of(tag.getLong(field));
        return p.getX()+","+p.getY()+","+p.getZ();
    }

    private void drawBases(GuiGraphics g,int x,int y) {
        var f=s.face();
        for (int i=0;i<2;i++) {
            String team=i==0?"red":"blue";
            var tag=state().getCompound(team+"base");
            int l=10+223*i;
            box(g,l,52,217,72,WELL,EDGE);
            text(g,f,side(team),l+8,60,tint(team));
            text(g,f,fit(f,"出生 "+pos(tag,"spawn"),124),l+38,60,TEXT);
            text(g,f,fit(f,"整备 "+pos(tag,"center"),122),l+8,81,TEXT);
            text(g,f,"半径",l+137,81,MUTED);
            if (x>=l && x<l+217 && y>=52 && y<124) {
                if (y>=102 && x<l+140) s.hint("取当前位置设点，整备区半径 4 至 512 格");
                else if (y>=102) s.hint("请先对准本方基地内 32 格以内的四联远防或自动近防");
                else s.hint("维度  "+worldName(tag)+"    出生  "+pos(tag,"spawn")+"    整备  "+pos(tag,"center"));
            }
        }
        var nodes=rows("nodes");
        if (x>=10 && x<349 && y>=130 && y<148) s.hint("对准基地空地建站，四联节点需在侧方预留八格");
        for (int i=0;i<4 && i+offset<nodes.size();i++) {
            var n=nodes.getCompound(i+offset);
            int top=151+i*21;
            g.fill(10,top,389,top+17,WELL);
            text(g,f,side(n.getString("team"))+("long".equals(n.getString("kind"))?"  四联远防":"  自动近防"),15,top+4,tint(n.getString("team")));
            text(g,f,n.getInt("x")+", "+n.getInt("y")+", "+n.getInt("z"),96,top+4,TEXT);
            text(g,f,"半径 "+n.getInt("range")+" m",221,top+4,MUTED);
            boolean ready=n.getBoolean("ready");
            if ("DESTROYED".equals(n.getString("state")))
                text(g,f,"重建 "+((n.getInt("remaining")+19)/20)+" 秒",291,top+4,MUTED);
            else {
                text(g,f,"余弹 "+n.getInt("ammo"),288,top+4,TEXT);
                text(g,f,"SILENT".equals(n.getString("state"))?"静默":ready?"就绪":"待命",353,top+4,ready?GREEN:GOLD);
            }
            if (y>=top && y<top+17 && x>=10 && x<92) s.hint(worldName(n)+" · "+n.getString("id"));
        }
    }

    private void rail(GuiGraphics g,int y,EditBox field,int lo,int hi) {
        double p=(value(field,lo,hi)-lo)/(double)(hi-lo);
        progress(g,21,y,170,p,CYAN);
        for (int i=0;i<=10;i++) g.fill(21+i*17,y+5,22+i*17,y+8,EDGE);
        int thumb=21+(int)(p*170);
        g.fill(thumb-2,y-3,thumb+3,y+6,CYAN);
        text(g,s.face(),Integer.toString(lo),21,y+12,MUTED);
        right(g,s.face(),Integer.toString(hi),191,y+12,MUTED);
    }

    boolean down(double x,double y,int button) {
        if (s.page()!=5 || button!=0 || x<18 || x>195) return false;
        dragging=Math.abs(y-98)<7 ? speed : Math.abs(y-152)<7 ? refill : Math.abs(y-205)<7 ? limit : null;
        return drag(x,button);
    }

    boolean drag(double x,int button) {
        if (dragging==null || button!=0) return false;
        int min=dragging==speed?0:1, max=dragging==speed?1000:dragging==refill?600:256;
        dragging.setValue(Integer.toString(min+(int)Math.round((max-min)*Mth.clamp((x-21)/170.,0,1))));
        return true;
    }

    void release() { dragging=null; }
}
