package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.client.screen.SchematicGui3dRenderer;
import com.yourname.radaraddon.crew.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.joml.Vector3f;
import java.util.*;
import static com.yourname.radaraddon.crew.client.CrewPanel.*;
import static com.yourname.radaraddon.crew.CrewConsoleAction.NONE;

public final class CrewVehicleScreen extends Screen {
    private final List<CompoundTag> items=new ArrayList<>();
    private final List<Runnable> clicks=new ArrayList<>();
    private final String[] tabs={"岗位","车组","组件","拖挂","显示"};
    private int tab,selected,offset,listX,limit,hover=-1;
    private boolean xray=true,drag;
    private float angle=36,tilt=24,zoom=1.0f;
    private CrewModel model;
    private UUID assigning=NONE;
    private String modelKey="";
    private final Map<Long,String> hullNames=new LinkedHashMap<>();
    private long focusHull;
    private int builtAt=-100, componentTotal, integrated;
    private boolean integratedOnly;
    private int mx,my;
    private int buttonY,buttonX;

    public CrewVehicleScreen() { super(Component.literal("车辆管理")); }
    @Override protected void init() { update(); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void removed() { SchematicGui3dRenderer.invalidateCache(); }
    private static String key(CompoundTag row) {
        String kind=row.getString("kind");
        return kind+":"+(row.contains("part")?row.getLong("part"):row.getUUID("id"))+":"+row.getLong("pos");
    }
    private void changeHull() {
        var keys=new ArrayList<>(hullNames.keySet());
        if (keys.isEmpty()) return;
        int next=keys.indexOf(focusHull)+1;
        focusHull=next==keys.size()?0:keys.get(next);
        selected=offset=0;
        zoom=1;
        update();
    }
    private void select(int i) {
        selected=i;
        if (selected<offset || selected>=offset+limit)
            offset=Mth.clamp(selected-limit/2,0,Math.max(0,items.size()-limit));
    }
    private static String status(CompoundTag row) {
        if (row.getString("family").isEmpty()) return "仅结构";
        if (row.getBoolean("original")) return "原控制";
        if (!row.getBoolean("live")) return "空岗";
        if ("drive".equals(row.getString("family"))) return state.getBoolean("driver")?"驾驶中":"在岗";
        if (row.getString("family").equals("view")) return row.getBoolean("camera")?"可调整":"可观察";
        return row.getBoolean("panel")?"可查看":"待授权";
    }
    void update() {
        String prev=selected<items.size()?key(items.get(selected)):"";
        items.clear();
        clicks.clear(); hover=-1;
        long root=state.getLong("ship");
        hullNames.clear(); hullNames.put(root,"主车");
        var rows=rows(state);
        Set<Long> trailers=new HashSet<>();
        for (CompoundTag r:rows) if ("link".equals(r.getString("kind")) && r.getBoolean("joined")) trailers.add(r.getLong("pos"));
        int child=0,trailer=0;
        for (CompoundTag r:rows) if ("hull".equals(r.getString("kind"))) {
            long id=r.getLong("part");
            if (id!=root) hullNames.put(id,trailers.contains(id)?"拖挂 "+(++trailer):"附属 "+(++child));
        }
        if (focusHull!=0 && !hullNames.containsKey(focusHull)) { focusHull=0; zoom=1; }
        StringBuilder k=new StringBuilder().append(hullNames.keySet());
        componentTotal=integrated=0;
        for (CompoundTag r:rows) {
            String kind=r.getString("kind");
            if (kind.equals("hull")) continue;
            if (r.contains("part")) k.append(r.getLong("pos")).append(',');
            int t=switch(kind){case "seat"->0; case "part"->2; case "link"->3; default->1;};
            if (t!=tab) continue;
            if ((t==0 || t==2) && focusHull!=0 && (r.contains("part")?r.getLong("part"):root)!=focusHull) continue;
            if (t==2) {
                componentTotal++;
                if (!r.getString("family").isEmpty() && !r.getBoolean("original")) integrated++;
                else if (integratedOnly) continue;
            }
            items.add(r);
        }
        if (tab==2) items.sort(Comparator.<CompoundTag>comparingInt(r->r.getString("family").isEmpty()?1:0)
                .thenComparingLong(r->r.getLong("part")).thenComparing(r->r.getString("family")).thenComparingLong(r->r.getLong("pos")));
        else items.sort(Comparator.comparingInt(a -> a.getInt("role")));
        if (!modelKey.contentEquals(k) || model==null || CrewPanel.tick-builtAt>=24) {
            var next=new CrewModel(state);
            next.keepView(model);
            modelKey=k.toString(); model=next; builtAt=CrewPanel.tick;
        }
        for (int i=0;i<items.size();i++) if (key(items.get(i)).equals(prev)) { selected=i; break; }
        selected=Mth.clamp(selected,0,Math.max(0,items.size()-1));
        listX=Math.max(118,width*49/100);
        limit=Math.max(1,(height-(tab==2?157:139))/16);
        offset=Mth.clamp(offset,0,Math.max(0,items.size()-limit));
    }
    void tab(int index) { tab=index; offset=selected=0; update(); }
    private void button(GuiGraphics g,int x,int y,int w,String text,boolean accent,Runnable action) {
        boolean over=mx>=x && my>=y && mx<x+w && my<y+15;
        g.fill(x,y,x+w,y+15,over?0xff236451:accent?0xff175344:0xff112e2b);
        g.fill(x,y,x+2,y+15,over||accent?MINT:0xff31574d);
        g.drawCenteredString(font,font.plainSubstrByWidth(text,w-6),x+w/2,y+4,accent?MINT:WHITE);
        if (over) clicks.add(action);
    }
    private void action(GuiGraphics g,String text,Runnable run) {
        int w=font.width(text)+15;
        if (buttonX+w>width-7) { buttonX=listX; buttonY+=17; }
        button(g,buttonX,buttonY,w,text,buttonX==listX,run);
        buttonX+=w+3;
    }
    private void op(GuiGraphics g,String text,String cmd,CompoundTag row) {
        action(g,text,()->send(cmd,row.getUUID("id"),row.getLong("pos")));
    }
    private void info(GuiGraphics g,String text) {
        g.drawString(font,font.plainSubstrByWidth(text,width-listX-9),listX,height-71,DIM);
    }
    private String title(CompoundTag r) {
        String name=r.getString("name");
        return switch (r.getString("kind")) {
            case "seat" -> ROLES[r.getInt("role")]+"   "+(r.getBoolean("reserved")?"已预留":name)
                    +(r.getBoolean("self")?"  · 本人":r.getBoolean("remote")?"  · 附属":"");
            case "npc" -> "NPC    "+name;
            case "enlist" -> "可编入   "+name;
            case "owner" -> "车主   "+name;
            case "officer" -> "授权车长   "+name;
            case "invited" -> "邀请中   "+name;
            case "player" -> "在线   "+name;
            case "grant","grantPanel" -> "待授权   "+name;
            case "revoke","revokePanel" -> "已授权   "+name;
            case "link" -> (r.getBoolean("remember")?"已记住":r.getBoolean("joined")?"已编入":r.getBoolean("pending")?"待同意":"待确认")+"  "+name;
            case "part" -> {
                BlockPos pos=BlockPos.of(r.getLong("pos"));
                if (r.contains("part") && minecraft.level!=null && minecraft.level.hasChunkAt(pos)) name=minecraft.level.getBlockState(pos).getBlock().getName().getString();
                String category=switch(r.getString("family")) {
                    case "drive" -> "行驶"; case "view" -> "观察"; case "radio" -> "通信"; case "nav" -> "导航"; default -> "结构";
                };
                String panel=focusHull==0 && r.getBoolean("remote") ? hullNames.getOrDefault(r.getLong("part"),"附属")+"  " : "";
                yield panel+category+"  "+name;
            }
            default -> "成员   "+name;
        };
    }
    private void actions(GuiGraphics g,CompoundTag row) {
        buttonX=listX; buttonY=height-57;
        boolean owner=state.getBoolean("owner"), manager=state.getBoolean("manage");
        if (tab==4) {
            info(g,"显示偏好保存在本机，跟随玩家");
            action(g,"画质 "+new String[]{"自动","低","中","高"}[quality],()->{quality=(quality+1)%4;settings(true);});
            action(g,"位置 "+new String[]{"右上","左上","右下","左下"}[corner],()->{corner=(corner+1)%4;settings(true);});
            action(g,"尺寸 "+(size+1),()->{size=(size+1)%3;settings(true);});
            action(g,"灵敏度 "+(sensitivity+1),()->{sensitivity=(sensitivity+1)%3;settings(true);});
            return;
        }
        if (row==null) { info(g,tab==3?"连接后由双方分别确认":"暂无可操作项目"); return; }
        String kind=row.getString("kind");
        boolean remote=row.getBoolean("remote");
        info(g,title(row));
        if (state.getBoolean("member") && !remote && !row.getString("slot").isEmpty() && !"drive".equals(row.getString("family")))
            action(g,favorite(row)?"取消常用":"设为常用",()->toggleFavorite(row));
        switch (kind) {
            case "seat" -> {
                if (!remote) {
                    op(g,"入座","sit",row);
                    if (manager && !assigning.equals(NONE)) action(g,"确认调岗",()->{send("assign",assigning,row.getLong("pos")); assigning=NONE;});
                    if (manager && row.getInt("role")==3) op(g,"用途 "+USAGE[row.getInt("usage")],"usage",row);
                }
                if (state.getBoolean("aboard") && row.getBoolean("live")) {
                    action(g,"观察",()->{choose(row.getLong("pos")); onClose();});
                    if (!remote && state.getBoolean("commander") && row.getBoolean("human") && !row.getBoolean("self")) {
                        if (!row.getBoolean("camera")) op(g,"申请镜头","request",row);
                        if (!row.getBoolean("panel")) op(g,"申请面板","requestPanel",row);
                    }
                }
            }
            case "owner" -> { if (owner) action(g,"友方搭乘 "+(state.getBoolean("rides")?"允许":"禁止"),()->send("ridePolicy")); }
            case "officer","member" -> {
                if (owner) op(g,kind.equals("officer")?"撤销车长":"任命车长","rank",row);
                if (manager && kind.equals("member")) op(g,"移除","remove",row);
            }
            case "player" -> op(g,"邀请","invite",row);
            case "invited" -> op(g,"取消邀请","remove",row);
            case "enlist" -> op(g,"确认编入","enlist",row);
            case "npc" -> {
                if (manager) action(g,"调岗",()->{assigning=row.getUUID("id");focusHull=state.getLong("ship");tab(0);});
                if (manager || row.getBoolean("recruiter")) op(g,"退出编组","retire",row);
            }
            case "grant","grantPanel","revoke","revokePanel" -> {
                if (kind.startsWith("grant")) op(g,kind.endsWith("Panel")?"同意面板":"同意镜头",kind,row);
                op(g,kind.startsWith("grant")?"拒绝":kind.endsWith("Panel")?"收回面板":"收回镜头",kind.replace("grant","revoke"),row);
            }
            case "link" -> {
                if (!row.getBoolean("joined")) op(g,"临时编入","join",row);
                if (owner && !row.getBoolean("remember")) op(g,"同意记住","remember",row);
                op(g,"解除","unlink",row);
            }
            case "part" -> {
                String role=new String[]{"自动","驾驶员","炮手","车长"}[row.getInt("group")];
                String type=row.getString("family");
                if (type.isEmpty()) { info(g,"仅供预览 · 未接入车组操作"); break; }
                String detail=ROLES[row.getInt("role")]+"  /  "+status(row);
                if (type.equals("radio")) detail+="  "+row.getString("callsign");
                info(g,detail);
                if (manager && !remote) {
                    op(g,"岗位 "+role,type.equals("nav")?"navGroup":"group",row);
                    if (row.getBoolean("scripted")) op(g,row.getBoolean("script")?"原控制优先":"车组优先","script",row);
                }
                if (state.getBoolean("aboard") && !type.equals("drive") && row.getBoolean("live") && (type.equals("view") || row.getBoolean("panel")))
                    action(g,type.equals("view")?"观察":"显示",()->{choose(row.getLong("pos"));onClose();});
                if (row.getBoolean("human") && row.getBoolean("live") && state.getBoolean("commander") && !remote) {
                    if (type.equals("view") && !row.getBoolean("camera"))
                        action(g,"申请镜头",()->send("request",NONE,row.getLong("post")));
                    if ((type.equals("radio") || type.equals("nav")) && !row.getBoolean("panel"))
                        action(g,"申请面板",()->send("requestPanel",NONE,row.getLong("post")));
                }
            }
        }
    }
    @Override public void render(GuiGraphics g,int x,int y,float partial) {
        mx=x; my=y; clicks.clear(); hover=-1;
        if (!state.hasUUID("vehicle")) { onClose(); return; }
        int left=10, top=44, w=listX-20, h=height-95;
        g.fill(0,0,width,height,0xf3051417);
        g.fill(0,0,width,23,0xff0c2826);
        g.fill(0,22,width,23,0xff29604e);
        g.drawString(font,"车辆管理   /   #"+state.getLong("ship"),10,8,MINT);
        String holder=state.getString("holder");
        g.drawString(font,font.plainSubstrByWidth(holder.isBlank()?"尚未认领":"车主  "+holder,width-listX-34),listX,8,WHITE);
        button(g,width-29,4,20,"×",false,this::onClose);
        int tw=(width-listX-8)/tabs.length;
        for (int i=0;i<tabs.length;i++) { int t=i; button(g,listX+i*tw,29,tw-2,tabs[t],tab==t,()->tab(t)); }
        g.fill(left,top,left+w,top+h,0xff0b2022);
        for (int i=left;i<left+w;i+=18) g.fill(i,top,i+1,top+h,0xff102d2c);
        for (int i=top;i<top+h;i+=18) g.fill(left,i,left+w,i+1,0xff102d2c);
        String name=focusHull==0?"整车":hullNames.getOrDefault(focusHull,"主车");
        if (hullNames.size()>1) button(g,left,26,Math.min(w,74),name+"  ›",true,this::changeHull);
        else g.drawString(font,"主车预览",left,30,MINT);
        g.enableScissor(left,top,left+w,top+h);
        boolean visible=false;
        try {
            visible=model!=null && model.draw(g,focusHull,left,top,w,h,angle,tilt,zoom,partial);
            if (visible) {
                g.pose().pushPose();
                try {
                    g.pose().translate(0,0,650);
                    double best=64;
                    for (int i=0;i<items.size();i++) {
                        var r=items.get(i);
                        if (!r.contains("part") || !xray && i!=selected) continue;
                        Vector3f point=model.marker(r.getLong("part"),r.getLong("pos"));
                        if (point==null) continue;
                        int a=Math.round(point.x),b=Math.round(point.y);
                        int color=i==selected?AMBER:MINT;
                        g.fill(a-3,b-3,a+4,b+4,0xeb051717); g.fill(a-2,b-2,a+3,b+3,color);
                        if (i==selected) g.drawString(font,font.plainSubstrByWidth(title(r),Math.max(w-16,10)),left+6,top+6,color);
                        double d=(x-a)*(x-a)+(y-b)*(y-b);
                        if (d<best && x>=left && x<left+w && y>=top && y<top+h) { hover=i; best=d; }
                    }
                } finally { g.pose().popPose(); }
            } else g.drawCenteredString(font,"等待结构加载",left+w/2,top+h/2,DIM);
        } finally { g.disableScissor(); }
        if (visible) {
            int x0=left+(hullNames.size()>1?78:57);
            String summary=(model.partial?"简览  ":"")+(model.moving>0?"活动 "+model.moving:"");
            g.drawString(font,font.plainSubstrByWidth(summary,Math.max(0,left+w-x0)),x0,30,model.partial?AMBER:DIM);
        }
        button(g,left,height-46,42,"透视",xray,()->xray=!xray);
        button(g,left+45,height-46,42,"复位",false,()->{angle=36;tilt=24;zoom=1;model=new CrewModel(state);});
        if (state.getUUID("vehicle").equals(NONE)) button(g,left,height-25,w,"认领本车",true,()->send("claim"));
        else if (state.getBoolean("invited")) button(g,left,height-25,w,"接受邀请",true,()->send("accept"));
        else g.drawString(font,font.plainSubstrByWidth(!assigning.equals(NONE)?"请选择调往的空座":state.getBoolean("ready")?"拖动旋转  ·  滚轮缩放":"在车组页编入 NPC",w),left,height-20,DIM);
        if (tab==4) {
            String[] text={"短按切换最近两项","长按轮盘，居中松开取消","按住控制键调整小窗","松开后交还原乘员"};
            for (int i=0;i<text.length;i++) g.drawString(font,text[i],listX+3,55+i*14,WHITE);
        }
        int rowTop=tab==2?67:49;
        if (tab==2) {
            int bw=width-listX-12;
            String cap="已接入 "+integrated+" / "+componentTotal;
            button(g,listX,48,bw,cap+(integratedOnly?"    显示全部":"    仅看接入"),integratedOnly,()->{
                integratedOnly=!integratedOnly; offset=selected=0; update(); select(selected);
            });
        }
        for (int i=offset;i<Math.min(items.size(),offset+limit);i++) {
            int k=i, ry=rowTop+(i-offset)*16;
            CompoundTag item=items.get(i);
            int right=width-12;
            if (tab==2) {
                String badge=status(item);
                right-=font.width(badge)+9;
                int ink=item.getString("family").isEmpty()?DIM:!item.getBoolean("live")?AMBER:MINT;
                g.fill(right+1,ry,width-12,ry+15,0xff0d2725);
                g.drawString(font,badge,right+5,ry+4,ink);
                if (x>=right && x<width-12 && y>=ry && y<ry+15) clicks.add(()->selected=k);
            }
            button(g,listX,ry,right-listX,title(item),i==selected,()->selected=k);
        }
        if (items.size()>limit) {
            int sy=rowTop+offset*limit*16/items.size();
            g.fill(width-9,sy,width-7,sy+Math.max(3,limit*limit*16/items.size()),MINT);
        }
        actions(g,items.isEmpty()?null:items.get(selected));
    }
    @Override public boolean mouseClicked(double x,double y,int button) {
        if (button!=0) return false;
        if (!clicks.isEmpty()) { clicks.get(0).run(); clicks.clear(); return true; }
        if (hover>=0 && hover<items.size()) { select(hover); return true; }
        drag=x<listX; return drag;
    }
    @Override public boolean mouseReleased(double x,double y,int button) { drag=false;return true; }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy) {
        if (!drag) return false;
        angle+=(float)dx;tilt=Mth.clamp(tilt+(float)dy,-89,89);return true;
    }
    @Override public boolean mouseScrolled(double x,double y,double delta) {
        if (x<listX && y>=24 && y<=43 && hullNames.size()>1) changeHull();
        else if (x<listX) zoom=Mth.clamp(zoom*(float)Math.pow(1.15,delta),.4f,3f);
        else offset=Mth.clamp(offset-(int)Math.signum(delta),0,Math.max(0,items.size()-limit));
        return true;
    }
}
