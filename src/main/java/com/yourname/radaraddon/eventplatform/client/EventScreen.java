package com.yourname.radaraddon.eventplatform.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;
import static com.yourname.radaraddon.eventplatform.client.TacticalUiKit.*;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.text;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.right;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.center;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.fit;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.side;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.insignia;
import static com.yourname.radaraddon.eventplatform.client.EventClient.*;

final class EventScreen extends Screen {
    static final int W=460,H=302;
    private static final String[] OPS={"总览","载具池","投稿审核","基地防空","军械库","活动设置"};
    private static final String[] PILOT={"选择阵营","战局名单","载具出击","军械库","蓝图投稿"};
    private final boolean director;
    private final EventDirector ops=new EventDirector(this);
    private final EventArmory armory=new EventArmory(this);
    private final EventFleetPage fleet=new EventFleetPage(this);
    private final Map<String,String> edits=new HashMap<>();
    private final List<EditBox> fields=new ArrayList<>();
    private final List<String> keys=new ArrayList<>();
    private int x0,y0,view,offset;
    private float scale;
    int canvasW,canvasH;
    private int insetX,insetY;
    private boolean dirty,reset;
    private int lastKills=-1, lastLimit=-1, red, blue;
    private boolean lastBalance,lastMode;
    private String tooltip;
    private int confirm;
    private String request="";

    EventScreen(String open) {
        super(Component.literal("联合作战活动"));
        director=open.equals("ops");
        view=director ? 0 : switch(open) {
            case "teams" -> 0;
            case "roster" -> 1;
            default -> !active() ? 4 : team().isEmpty() ? 0 : 2;
        };
    }

    boolean director() { return director; }
    Font face() { return font; }
    int page() { return view; }
    private boolean kitPage() { return director ? view==4 : view==3; }
    private boolean fleetPage() { return director ? view==1 || view==2 : view==2 || view==4; }

    void refresh(boolean change) {
        dirty=true;
        reset|=change;
    }

    void switchTo(int page) {
        if (page==view) return;
        view=page;
        offset=0;
        confirm=0;
        fleet.clear();
        armory.clear();
        ops.switchTab();
        refresh(true);
    }

    void thumbnail(CompoundTag packet) { fleet.icon.receive(packet); }
    void hint(String message) { tooltip=message; }

    EventButton button(int x,int y,int w,String title,int color,Runnable action) {
        return button(x,y,w,16,()->title,color,false,action);
    }

    EventButton button(int x,int y,int w,int h,Supplier<String> title,int color,boolean selected,Runnable action) {
        return addRenderableWidget(new EventButton(x+insetX,y+insetY,w,h,title,color,selected,action));
    }

    EditBox field(int x,int y,int w,String key,String prompt,String value,int length) {
        var box=new EditBox(font,x+insetX+5,y+insetY+4,w-10,10,Component.literal(prompt));
        box.setBordered(false);
        box.setMaxLength(length);
        box.setTextColor(TEXT);
        box.setHint(Component.literal(prompt));
        box.setValue(edits.getOrDefault(key,value));
        box.setResponder(s->edits.put(key,s));
        keys.add(key);
        fields.add(addRenderableWidget(box));
        return box;
    }

    EditBox number(int x,int y,int w,String key,int val) {
        var box=field(x,y,w,key,"数值",String.valueOf(val),5);
        box.setFilter(t->t.chars().allMatch(c->c>='0'&&c<='9'));
        return box;
    }

    static int value(EditBox box,int min,int max) {
        int n=box.getValue().isEmpty()?min:Integer.parseInt(box.getValue());
        return Mth.clamp(n,min,max);
    }

    void forget(String prefix) { edits.keySet().removeIf(k->k.startsWith(prefix)); }

    void confirm(String key,String warning,Runnable send) {
        if (request.equals(key) && confirm>0) {
            confirm=0;
            send.run();
        } else {
            request=key;
            confirm=60;
            overlay.note(warning+"  ·  3 秒内再次点击确认");
        }
    }

    @Override protected void init() {
        scale=director?EventLayout.scale(width,height):Math.min(1f,Math.min(width/(float)W,height/(float)H));
        canvasW=director?W:Math.round(width/scale);
        canvasH=director?H:Math.round(height/scale);
        x0=director?Math.round((width-W*scale)*.5f):0;
        y0=director?Math.round((height-H*scale)*.5f):0;
        insetX=insetY=0;
        fields.clear();
        keys.clear();
        dirty=reset=false;
        lastKills=rows("players").size();
        lastLimit=state().getInt("limit");
        red=state().getInt("red");
        blue=state().getInt("blue");
        lastBalance=state().getBoolean("balance");
        lastMode=playerMode();
        button(canvasW-24,director?4:7,18,17,()->"×",TEXT,false,this::onClose);
        if (director) button(W-119,4,91,17,()->playerMode()?"退出玩家体验":"加入玩家体验",GOLD,false,()->send("playmode"));
        else if (op()) button(canvasW-87,7,58,17,()->"导演台",TEXT,false,()->send("panel","open","ops"));
        String[] names=director?OPS:PILOT;
        int pending=0;
        for (int i=0;i<rows("fleet").size();i++) if (rows("fleet").getCompound(i).getBoolean("pending")) pending++;
        int span=director?W-16:Math.min(canvasW-106,390);
        for (int i=0;i<names.length;i++) {
            int tab=i,x=8+i*span/names.length;
            int w=8+(i+1)*span/names.length-x;
            boolean allowed=director || i==4 || active() && (i<2 || !team().isEmpty());
            button(x,director?23:0,w,director?22:32,()->names[tab],TEXT,tab==view,
                    allowed ? ()->switchTo(tab) : null).tab(director && tab==2?pending:0);
        }
        if (!director && (view==1 || view==4)) {
            insetX=(canvasW-W)/2;
            insetY=(canvasH-H)/2;
        }
        if (director) ops.broadcast();
        if (kitPage()) armory.build();
        else if (fleetPage()) fleet.build();
        else if (director) ops.build();
        else if (view==0) teams();
        else roster();
    }

    @Override public void tick() {
        for (var field:fields) field.tick();
        if (fleetPage()) fleet.icon.tick();
        if (confirm>0) confirm--;
        if (lastMode!=playerMode() || lastLimit!=state().getInt("limit") || lastBalance!=state().getBoolean("balance")
                || lastKills!=rows("players").size() || red!=state().getInt("red") || blue!=state().getInt("blue")) refresh(false);
    }

    private void refreshWidgets() {
        String focused="";
        int caret=0;
        if (!reset && getFocused() instanceof EditBox edit && fields.contains(edit)) {
            focused=keys.get(fields.indexOf(edit));
            caret=edit.getCursorPosition();
        }
        setFocused(null);
        rebuildWidgets();
        int index=keys.indexOf(focused);
        if (index>=0) {
            var edit=fields.get(index);
            setFocused(edit);
            edit.setCursorPosition(Math.min(edit.getValue().length(),caret));
            edit.setHighlightPos(edit.getCursorPosition());
        }
    }

    @Override public void render(GuiGraphics g,int mx,int my,float pt) {
        if (dirty) refreshWidgets();
        tooltip=null;
        int x=(int)u(mx),y=(int)v(my);
        if (director) drawBackdrop(g,width,height,true,false);
        var pose=g.pose();
        pose.pushPose();
        pose.translate(x0,y0,0);
        pose.scale(scale,scale,1);
        if (director) {
            drawMatteCard(g,0,0,W,H,CARD);
            text(g,font,"联合行动  /  导演台",11,redeploy>0 || service>0?4:8,TEXT);
            if (!overlay.header(g,font,335)) text(g,font,active()?"●  活动中":"●  筹备中",141,9,active()?GREEN:GOLD);
            g.fill(8,44,W-8,45,EDGE);
            ops.drawBroadcast(g,x,y);
        } else {
            drawBackdrop(g,canvasW,canvasH,false,view==0);
            drawTopNavBar(g,canvasW);
            int end=canvasW-(op()?95:34);
            String status=team().isEmpty()?(active()?"活动中":"筹备中"):side(team())+(state().getBoolean("base")?"  /  基地":"  /  外场");
            if (end-font.width(status)>405) right(g,font,status,end,12,TEXT);
        }
        pose.pushPose();
        pose.translate(insetX,insetY,0);
        if (kitPage()) armory.draw(g,x,y);
        else if (fleetPage()) fleet.draw(g,x-insetX,y-insetY);
        else if (director) ops.draw(g,x,y);
        else if (view==0) drawTeams(g);
        else drawRoster(g);
        pose.popPose();
        for (var box:fields) drawInputSlot(g,box.getX()-5,box.getY()-4,box.getWidth()+10,box.isFocused());
        super.render(g,x,y,pt);
        if (!director && overlay.hasHeader()) {
            pose.pushPose();
            pose.translate(0,32,250);
            g.fill(0,0,canvasW,25,CARD);
            overlay.header(g,font,canvasW-10);
            pose.popPose();
        }
        if (tooltip!=null) {
            String s=fit(font,readable(tooltip),canvasW-26);
            int tw=font.width(s)+12,tx=Mth.clamp(x+8,3,canvasW-tw-3),ty=y>canvasH-24 ? y-18 : y+9;
            pose.pushPose();
            pose.translate(0,0,300);
            drawMatteCard(g,tx,ty,tw,15,INK);
            text(g,font,s,tx+6,ty+4,TEXT);
            pose.popPose();
        }
        pose.popPose();
    }

    private int teamCenter(int i) { return i==0 ? canvasW/5 : canvasW-canvasW/5; }
    private int teamWidth() { return Math.min(172,canvasW*27/100); }
    private void teams() {
        for (int i=0;i<2;i++) {
            String side=i==0 ? "red" : "blue";
            String reason=joinReason(side);
            button(teamCenter(i)-teamWidth()/2,canvasH/2+56,teamWidth(),23,()->reason.isEmpty()?"加入"+side(side):reason,tint(side),true,
                    reason.isEmpty() ? ()->{ if (joinReason(side).isEmpty()) send("join","team",side); } : null).primary();
        }
        if (op() && !playerMode()) button(canvasW/2-66,canvasH-24,132,"进入玩家体验模式",GOLD,()->send("playmode"));
    }

    private String joinReason(String side) {
        return EventLayout.joinReason(active(),playerMode(),team(),side,state().getInt(side),
                state().getInt(side.equals("red")?"blue":"red"),state().getInt("limit"),state().getBoolean("balance"));
    }

    private void drawTeams(GuiGraphics g) {
        int w=teamWidth(), y=canvasH/2;
        for (int i=0;i<2;i++) {
            String team=i==0?"red":"blue", title=side(team)+"联队";
            int ink=tint(team), mid=teamCenter(i);
            insignia(g,mid,y-54,ink);
            heading(g,font,title,mid-Math.round(font.width(title)*.9f),y-20,1.8f,TEXT);
            center(g,font,i==0?"RED COALITION":"BLUE COALITION",mid,y+2,i==0?0xffffa09d:0xffa9c9ed);
            int count=state().getInt(team),limit=state().getInt("limit");
            center(g,font,"已入队   "+count+" / "+limit,mid,y+22,TEXT);
            drawSquadPips(g,mid-w/2,y+39,w,count,limit,ink);
        }
        int mw=Math.min(230,canvasW*29/100),mh=Math.min(142,canvasH/3);
        drawMiniAirspaceMap(g,font,(canvasW-mw)/2,canvasH-mh-32,mw,mh);
        if (playerMode()) center(g,font,"选队后前往己方基地    ·    Shift + Tab 查看在线名单",canvasW/2,canvasH-18,TEXT);
    }

    private void roster() {
        button(14,267,84,"切换阵营",GOLD,()->switchTo(0));
        button(104,267,84,"退出阵营",RED,team().isEmpty()?null:()->confirm("leave","返回观察模式",()->send("leave")));
        button(194,267,110,16,()->redeploy>0?"取消重部署":"重部署回基地",GOLD,false,
                team().isEmpty()?null:()->send("redeploy"));
        button(335,267,54,"上页",MUTED,()->rosterPage(-1));
        button(394,267,54,"下页",MUTED,()->rosterPage(1));
    }

    private void rosterPage(int d) {
        offset=Mth.clamp(offset+d*12,0,Math.max(0,(Math.max(state().getInt("red"),state().getInt("blue"))-1)/12*12));
    }

    private void drawRoster(GuiGraphics g) {
        ListTag players=rows("players");
        for (int i=0;i<2;i++) {
            String team=i==0?"red":"blue";
            int ink=tint(team), x=10+i*223;
            drawMatteCard(g,x,55,217,200,CARD);
            g.fill(x,55,x+217,57,ink);
            text(g,font,side(team)+"  /  "+state().getInt(i==0?"rscore":"bscore")+" 分",x+8,62,ink);
            right(g,font,"击杀    阵亡",x+210,62,MUTED);
            int n=0;
            for (int j=0;j<players.size();j++) {
                var p=players.getCompound(j);
                if (!team.equals(p.getString("team")) || n++<offset) continue;
                int row=n-offset-1;
                if (row>=12) break;
                int y=80+14*row;
                if (row%2==0) g.fill(x+3,y-3,x+214,y+10,0x0effffff);
                text(g,font,fit(font,p.getString("name"),133),x+9,y,TEXT);
                right(g,font,Integer.toString(p.getInt("kills")),x+171,y,ink);
                right(g,font,Integer.toString(p.getInt("deaths")),x+209,y,TEXT);
            }
        }
        center(g,font,"第 "+(1+offset/12)+" 页   /   Shift + Tab 查看在线名单",W/2,289,MUTED);
    }

    private double u(double x) { return (x-x0)/scale; }
    private double v(double y) { return (y-y0)/scale; }

    @Override public boolean mouseClicked(double x,double y,int b) {
        double mx=u(x),my=v(y);
        if (fleetPage() && fleet.down(mx,my,b)) return true;
        if (kitPage() && armory.down(mx,my,b)) return true;
        if (director && ops.down(mx,my,b)) return true;
        return super.mouseClicked(mx,my,b);
    }

    @Override public boolean mouseDragged(double x,double y,int b,double dx,double dy) {
        if (fleetPage() && fleet.drag(dx/scale,b)) return true;
        if (director && ops.drag(u(x),b)) return true;
        return super.mouseDragged(u(x),v(y),b,dx/scale,dy/scale);
    }

    @Override public boolean mouseReleased(double x,double y,int b) {
        ops.release();
        fleet.release();
        if (kitPage() && armory.up(u(x),v(y),b)) return true;
        return super.mouseReleased(u(x),v(y),b);
    }

    @Override public boolean mouseScrolled(double x,double y,double d) {
        if (d==0) return false;
        int step=d>0?-1:1;
        if (fleetPage()) fleet.page(step);
        else if (!director && kitPage()) armory.page(step);
        else if (director && view==3) ops.page(step);
        else if (!director && view==1) rosterPage(step);
        else return super.mouseScrolled(u(x),v(y),d);
        return true;
    }

    @Override public boolean keyPressed(int key,int scan,int modifiers) {
        if (key==GLFW.GLFW_KEY_ESCAPE) { onClose(); return true; }
        if (!(getFocused() instanceof EditBox) && minecraft.options.keyPlayerList.matches(key,scan)) {
            EventClient.closeList();
            onClose();
            return true;
        }
        return super.keyPressed(key,scan,modifiers);
    }

    @Override public void removed() { fleet.clear(); }
    @Override public boolean isPauseScreen() { return false; }
}
