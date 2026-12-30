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
import static com.yourname.radaraddon.eventplatform.client.EventStyle.*;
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

    void button(int x,int y,int w,String title,int color,Runnable action) {
        button(x,y,w,16,()->title,color,false,action);
    }

    void button(int x,int y,int w,int h,Supplier<String> title,int color,boolean selected,Runnable action) {
        addRenderableWidget(new EventButton(x,y,w,h,title,color,selected,action));
    }

    EditBox field(int x,int y,int w,String key,String prompt,String value,int length) {
        var box=new EditBox(font,x,y,w,16,Component.literal(prompt));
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
        scale=EventLayout.scale(width,height);
        x0=Math.round((width-W*scale)*.5f);
        y0=Math.round((height-H*scale)*.5f);
        fields.clear();
        keys.clear();
        dirty=reset=false;
        lastKills=rows("players").size();
        lastLimit=state().getInt("limit");
        red=state().getInt("red");
        blue=state().getInt("blue");
        lastBalance=state().getBoolean("balance");
        lastMode=playerMode();
        button(W-23,6,17,14,()->"×",RED,false,this::onClose);
        if (director) button(W-119,6,91,14,()->playerMode()?"退出玩家体验":"加入玩家体验",GOLD,false,()->send("playmode"));
        else if (op()) button(W-94,6,65,14,()->"导演台",CYAN,false,()->send("panel","open","ops"));
        String[] names=director?OPS:PILOT;
        int pending=0;
        for (int i=0;i<rows("fleet").size();i++) if (rows("fleet").getCompound(i).getBoolean("pending")) pending++;
        for (int i=0;i<names.length;i++) {
            int tab=i,x=8+i*(W-14)/names.length;
            int w=8+(i+1)*(W-14)/names.length-x-3;
            String title=names[i]+(director && i==2 && pending>0 ? " "+pending : "");
            boolean allowed=director || i==4 || active() && (i<2 || !team().isEmpty());
            button(x,26,w,17,()->title,tab==view ? CYAN : MUTED,tab==view,allowed ? ()->switchTo(tab) : null);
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
        g.fill(0,0,width,height,0x64202a33);
        var pose=g.pose();
        pose.pushPose();
        pose.translate(x0,y0,0);
        pose.scale(scale,scale,1);
        panel(g,0,0,W,H);
        boolean progress=redeploy>0 || service>0;
        text(g,font,director ? "联合行动    /    活动导演台" : "联合行动    /    参战面板",11,progress?4:9,TEXT);
        if (!overlay.header(g,font,director?335:op()?360:431)) {
            text(g,font,active() ? "●  活动中" : "○  筹备中",152,9,active()?GREEN:MUTED);
            if (!team().isEmpty()) text(g,font,side(team())+"  "+(state().getBoolean("base")?"基地":"外场"),217,9,tint(team()));
        }
        g.fill(8,46,W-8,47,EDGE);
        if (director) ops.drawBroadcast(g,x,y);
        if (kitPage()) armory.draw(g,x,y);
        else if (fleetPage()) fleet.draw(g,x,y);
        else if (director) ops.draw(g,x,y);
        else if (view==0) drawTeams(g);
        else drawRoster(g);
        super.render(g,x,y,pt);
        if (tooltip!=null) {
            String s=fit(font,tooltip,W-26);
            int tw=font.width(s)+12,tx=Mth.clamp(x+8,3,W-tw-3),ty=y>H-24 ? y-18 : y+9;
            pose.pushPose();
            pose.translate(0,0,300);
            box(g,tx,ty,tw,15,0xff08131b,EDGE);
            text(g,font,s,tx+6,ty+4,TEXT);
            pose.popPose();
        }
        pose.popPose();
    }

    private void teams() {
        for (int i=0;i<2;i++) {
            String side=i==0 ? "red" : "blue";
            String reason=joinReason(side);
            button(54+i*186,221,166,21,()->reason.isEmpty()?"加入"+side(side):reason,tint(side),true,
                    reason.isEmpty() ? ()->{ if (joinReason(side).isEmpty()) send("join","team",side); } : null);
        }
        if (op() && !playerMode()) button(164,265,132,"进入玩家体验模式",GOLD,()->send("playmode"));
    }

    private String joinReason(String side) {
        return EventLayout.joinReason(active(),playerMode(),team(),side,state().getInt(side),
                state().getInt(side.equals("red")?"blue":"red"),state().getInt("limit"),state().getBoolean("balance"));
    }

    private void drawTeams(GuiGraphics g) {
        center(g,font,"选 择 阵 营",W/2,62,TEXT);
        for (int i=0;i<2;i++) {
            String team=i==0?"red":"blue";
            int ink=tint(team), x=49+i*186, mid=x+88;
            g.fillGradient(x,82,x+176,250,alpha(ink,22),alpha(ink,49));
            g.renderOutline(x,82,176,168,alpha(ink,180));
            brackets(g,x,82,176,168,ink);
            center(g,font,side(team)+"阵营",mid,99,ink);
            insignia(g,mid,148,ink);
            int count=state().getInt(team),limit=state().getInt("limit");
            center(g,font,count+"  /  "+limit+" 人",mid,187,TEXT);
            progress(g,x+19,205,138,count/(double)Math.max(1,limit),ink);
        }
        if (playerMode()) center(g,font,"选队后前往己方基地    ·    Shift + Tab 查看在线名单",W/2,271,MUTED);
    }

    private void roster() {
        button(14,267,84,"切换阵营",CYAN,()->switchTo(0));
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
            box(g,x,55,217,200,WELL,EDGE);
            text(g,font,side(team)+"  /  "+state().getInt(i==0?"rscore":"bscore")+" 分",x+8,62,ink);
            right(g,font,"击杀    阵亡",x+210,62,MUTED);
            int n=0;
            for (int j=0;j<players.size();j++) {
                var p=players.getCompound(j);
                if (!team.equals(p.getString("team")) || n++<offset) continue;
                int row=n-offset-1;
                if (row>=12) break;
                int y=80+14*row;
                if (row%2==0) g.fill(x+3,y-3,x+214,y+10,0x303f5462);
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
        if (kitPage() && armory.down(mx,my,b)) return true;
        if (director && ops.down(mx,my,b)) return true;
        return super.mouseClicked(mx,my,b);
    }

    @Override public boolean mouseDragged(double x,double y,int b,double dx,double dy) {
        if (director && ops.drag(u(x),b)) return true;
        return super.mouseDragged(u(x),v(y),b,dx/scale,dy/scale);
    }

    @Override public boolean mouseReleased(double x,double y,int b) {
        ops.release();
        if (kitPage() && armory.up(u(x),v(y),b)) return true;
        return super.mouseReleased(u(x),v(y),b);
    }

    @Override public boolean mouseScrolled(double x,double y,double d) {
        if (d==0) return false;
        int step=d>0?-1:1;
        if (fleetPage()) fleet.page(step);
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
