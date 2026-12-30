package com.yourname.radaraddon.eventplatform.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import static com.yourname.radaraddon.eventplatform.client.EventClient.*;
import static com.yourname.radaraddon.eventplatform.client.TacticalUiKit.*;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.text;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.right;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.center;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.fit;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.side;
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
            s.button(10+i*78,249,74,DEFAULT[slot].equals(text)?QUICK[slot]:readable(text),MUTED,()->{
                if (Screen.hasShiftDown()) publish(slot);
                else {
                    CompoundTag p=preset(slot);
                    send("bc","text",p.getString("text"),"level",p.getString("level"),
                            "audience",p.getString("audience"),"seconds",p.getInt("seconds"));
                }
            }).preset();
        }
        s.button(325,249,64,16,()->TARGET[audience],GOLD,false,()->audience=(audience+1)%4);
        s.button(393,249,57,16,()->LEVEL_TITLE[urgency],GOLD,false,()->urgency=(urgency+1)%3);
        message=s.field(11,274,294,"broadcast","广播内容", "",180);
        seconds=s.number(313,274,33,"seconds",6);
        s.button(363,274,87,"发送广播",GOLD,()->publish(-1)).primary();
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
        drawMatteCard(g,0,243,460,59,0xb6101215);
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
                s.button(358,140,92,42,()->active()?"结束并收场":"开始比赛",active()?WARN:GOLD,true,
                        ()->{if (active()) s.confirm("stop","收场并恢复玩家状态",()->send("stop")); else send("start");}).primary();
                s.button(191,189,78,18,()->"参战面板",GOLD,false,()->send("panel","open","player"));
                s.button(276,189,78,18,()->"刷新状态",MUTED,false,()->send("panel","open",""));
                s.button(361,189,83,18,()->"活动设置",GOLD,false,()->s.switchTo(5));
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
                s.button(288,76,145,"阵营人数均衡",TEXT,()->balance=!balance).toggle(()->balance);
                s.button(288,104,145,"隔离原背包",TEXT,active()?null:()->isolate=!isolate).toggle(()->isolate);
                s.button(288,132,145,"接受玩家投稿",TEXT,()->submissions=!submissions).toggle(()->submissions);
                s.button(288,160,145,"纯净大陆",TEXT,
                        ()->send("venue","on",!state().getBoolean("continent"))).toggle(()->state().getBoolean("continent"));
                s.button(288,195,145,20,()->"保存活动规则",GOLD,true,()->{
                    if (active()) isolate=state().getBoolean("isolate");
                    send("settings","maxspeed",value(speed,0,1000),"refill",value(refill,1,600),"limit",value(limit,1,256),
                            "balance",balance,"isolate",isolate,"submissions",submissions);
                    switchTab();
                }).primary();
            }
        }
    }

    private void bases() {
        for (int i=0;i<2;i++) {
            String team=i==0?"red":"blue";
            int x=10+223*i, ink=tint(team);
            var tag=state().getCompound(team+"base");
            var r=s.number(x+162,172,46,"radius."+team,tag.getInt("radius"));
            s.button(x+7,195,63,"设出生点",ink,()->send("base","team",team,"kind","spawn","radius",value(r,4,512)));
            s.button(x+74,195,63,"设整备区",ink,()->send("base","team",team,"kind","center","radius",value(r,4,512)));
            s.button(x+141,195,67,"绑定准星",ink,()->send("air_bind","team",team));
            int slot=x+7;
            s.button(slot,216,106,i==0?"红 · 绯垒四联":"蓝 · 苍垣四联",ink,()->send("air_place","team",team,"kind","long"));
            s.button(slot+111,216,90,i==0?"红 · 近防":"蓝 · 近防",ink,()->send("air_place","team",team,"kind","close"));
        }
        s.button(401,54,22,"‹",MUTED,()->page(-1));
        s.button(427,54,22,"›",MUTED,()->page(1));
        var nodes=rows("nodes");
        offset=Math.min(offset,Math.max(0,nodes.size()-1)/4*4);
        for (int i=0;i<4 && i+offset<nodes.size();i++) {
            String id=nodes.getCompound(i+offset).getString("id");
            s.button(404,78+22*i,42,"解除",WARN,()->send("air_unbind","id",id));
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
                drawMatteCard(g,10,54,261,180,TILE);
                drawMatteCard(g,277,54,173,180,TILE);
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

    private static final String[] LABELS={"目标限速","补弹间隔","防空节点","标准配给"};
    private void overview(GuiGraphics g) {
        var f=s.face();
        for (int i=0;i<2;i++) {
            String team=i==0?"red":"blue";
            int x=10+i*223,ink=tint(team),count=state().getInt(team),limit=state().getInt("limit");
            var tag=state().getCompound(team+"base");
            drawMatteCard(g,x,54,217,78,TILE);
            g.fill(x,54,x+217,56,ink);
            heading(g,f,side(team)+"联队",x+10,63,1.3f,TEXT);
            String score=Integer.toString(state().getInt(i==0?"rscore":"bscore"));
            heading(g,f,score,x+206-Math.round(1.6f*f.width(score)),64,1.6f,TEXT);
            text(g,f,count+" / "+limit+" 人",x+83,65,MUTED);
            drawSquadPips(g,x+10,84,199,count,limit,ink);
            text(g,f,fit(f,"出生点  "+pos(tag,"spawn")+"    半径  "+tag.getInt("radius"),197),x+10,97,MUTED);
            text(g,f,fit(f,"整备区  "+pos(tag,"center"),197),x+10,111,MUTED);
        }
        int speed=state().getInt("maxspeed");
        for (int i=0;i<4;i++) {
            int x=10+87*i;
            drawMatteCard(g,x,140,81,42,TILE);
            text(g,f,LABELS[i],x+7,147,MUTED);
            String amount=switch (i) {
                case 0 -> speed==0?"不限":speed+" m/s";
                case 1 -> state().getInt("refill")+" 秒";
                case 2 -> String.valueOf(rows("nodes").size());
                default -> rows("kit").size()+" 项";
            };
            heading(g,f,amount,x+7,162,1.25f,TEXT);
        }
        text(g,f,"均衡 "+on(state().getBoolean("balance"))+"   背包隔离 "+on(state().getBoolean("isolate"))
                +"   投稿 "+on(state().getBoolean("submissions")),16,193,MUTED);
        text(g,f,"按住 Shift 点击预设，可保存下方广播内容",16,222,MUTED);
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
        drawMiniAirspaceMap(g,f,10,52,181,111);
        var nodes=rows("nodes");
        text(g,f,"已部署阵地   "+nodes.size(),201,58,TEXT);
        right(g,f,(offset/4+1)+" / "+Math.max(1,(nodes.size()+3)/4),395,58,MUTED);
        if (nodes.isEmpty()) center(g,f,"暂无防空节点",323,108,MUTED);
        for (int i=0;i<4 && i+offset<nodes.size();i++) {
            var n=nodes.getCompound(i+offset);
            int top=76+i*22,ink=status(n),ammo=n.getInt("ammo");
            String team=n.getString("team"),kind=n.getString("kind");
            int number=1;
            for (int j=0;j<i+offset;j++) {
                var prev=nodes.getCompound(j);
                if (team.equals(prev.getString("team")) && kind.equals(prev.getString("kind"))) number++;
            }
            boolean down="DESTROYED".equals(n.getString("state"));
            String label=side(team)+" · "+("long".equals(kind)?"远防":"近防")+" #"+number;
            String status=down?"重建":ammo==0?"弹尽":"SILENT".equals(n.getString("state"))?"静默":n.getBoolean("ready")?"就绪":"待命";
            g.fill(198,top,450,top+20,i%2==0?TILE:0x66101215);
            g.fill(202,top+4,205,top+16,tint(team));
            text(g,f,fit(f,label,81),211,top+6,TEXT);
            pill(g,294,top+3,35,14,EventStyle.alpha(ink,43));
            pill(g,297,top+8,4,4,ink);
            text(g,f,status,305,top+6,ink);
            String stock=down?((n.getInt("remaining")+19)/20)+" 秒":"余弹 "+ammo;
            right(g,f,fit(f,stock,63),397,top+6,!down && ammo==0?WARN:TEXT);
            if (y>=top && y<top+20 && x>=198 && x<=399)
                s.hint(label+"   "+worldName(n)+"  "+n.getInt("x")+", "+n.getInt("y")+", "+n.getInt("z")+"   半径 "+n.getInt("range")+" m");
        }
        for (int i=0;i<2;i++) {
            String team=i==0?"red":"blue";
            var tag=state().getCompound(team+"base");
            int l=10+223*i;
            drawMatteCard(g,l,168,217,70,TILE);
            text(g,f,side(team),l+7,176,tint(team));
            text(g,f,fit(f,"出生 "+pos(tag,"spawn"),91),l+33,176,TEXT);
            text(g,f,"半径",l+134,176,MUTED);
            if (x>=l && x<l+217 && y>=168 && y<238) {
                if (y>=216) s.hint("对准基地空地建站，四联节点需在侧方预留八格");
                else if (y>=193 && x<l+140) s.hint("取当前位置设点，整备区半径 4 至 512 格");
                else if (y>=193) s.hint("请先对准本方基地内 32 格以内的四联远防或自动近防");
                else s.hint("维度  "+worldName(tag)+"    出生  "+pos(tag,"spawn")+"    整备  "+pos(tag,"center"));
            }
        }
    }

    private void rail(GuiGraphics g,int y,EditBox field,int lo,int hi) {
        double p=(value(field,lo,hi)-lo)/(double)(hi-lo);
        g.fill(21,y-1,191,y+4,WELL);
        g.fill(21,y-1,21+(int)(170*p),y+4,GOLD);
        for (int i=0;i<=10;i++) g.fill(21+i*17,y+5,22+i*17,y+8,EDGE);
        int thumb=21+(int)(p*170);
        g.fill(thumb-2,y-4,thumb+3,y+7,HOT);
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
