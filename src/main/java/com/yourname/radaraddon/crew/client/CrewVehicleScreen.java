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
    private int mx,my;
    private int buttonY,buttonX;

    public CrewVehicleScreen() { super(Component.literal("车辆管理")); }
    @Override protected void init() { update(); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void removed() { SchematicGui3dRenderer.invalidateCache(); }
    private static String key(CompoundTag row) { return row.getString("kind")+":"+row.getUUID("id")+":"+row.getLong("pos"); }
    void update() {
        String prev=selected<items.size()?key(items.get(selected)):"";
        items.clear();
        StringBuilder k=new StringBuilder();
        for (CompoundTag r:rows(state)) {
            String kind=r.getString("kind");
            if (kind.equals("hull")) { k.append('/').append(r.getLong("part")); continue; }
            k.append(r.getLong("pos")).append(',');
            int t=switch(kind){case "seat"->0; case "part"->2; case "link"->3; default->1;};
            if (t==tab) items.add(r);
        }
        items.sort(Comparator.comparingInt(a -> a.getInt("role")));
        if (!modelKey.contentEquals(k) || model==null) { modelKey=k.toString(); model=new CrewModel(state); }
        for (int i=0;i<items.size();i++) if (key(items.get(i)).equals(prev)) selected=i;
        selected=Mth.clamp(selected,0,Math.max(0,items.size()-1));
        listX=Math.max(118,width*49/100);
        limit=Math.max(2,(height-127)/16);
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
        g.drawString(font,font.plainSubstrByWidth(text,width-listX-9),listX,height-62,DIM);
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
                if (minecraft.level!=null && minecraft.level.hasChunkAt(pos)) name=minecraft.level.getBlockState(pos).getBlock().getName().getString();
                String category=switch(r.getString("family")) {
                    case "drive" -> "行驶"; case "view" -> "观察"; case "radio" -> "通信"; case "nav" -> "导航"; default -> "结构";
                };
                yield (r.getBoolean("remote")?"附属  ":category+"  ")+name;
            }
            default -> "成员   "+name;
        };
    }
    private void actions(GuiGraphics g,CompoundTag row) {
        buttonX=listX; buttonY=height-47;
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
                if (manager) action(g,"调岗",()->{assigning=row.getUUID("id");tab(0);});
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
                if (type.isEmpty()) { info(g,"结构组件 · 保留原有操作"); break; }
                String detail=ROLES[row.getInt("role")]+"  /  "+(row.getBoolean("original")?"原控制":!row.getBoolean("live")?"空岗":
                        row.getBoolean("panel")?"可操作":"仅查看");
                if (type.equals("radio")) detail+="  "+row.getString("callsign");
                info(g,detail);
                if (manager && !remote) {
                    op(g,"岗位 "+role,type.equals("nav")?"navGroup":"group",row);
                    if (row.getBoolean("scripted")) op(g,row.getBoolean("script")?"原控制优先":"车组优先","script",row);
                }
                if (state.getBoolean("aboard") && !type.equals("drive") && row.getBoolean("live"))
                    action(g,type.equals("view")?"观察":"显示",()->{choose(row.getLong("pos"));onClose();});
                if (row.getBoolean("human") && !row.getBoolean("panel") && state.getBoolean("commander") && !remote)
                    action(g,"申请面板",()->send("requestPanel",NONE,row.getLong("post")));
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
        g.drawString(font,holder.isBlank()?"尚未认领":"车主  "+holder,listX,8,WHITE);
        button(g,width-29,4,20,"×",false,this::onClose);
        int tw=(width-listX-8)/tabs.length;
        for (int i=0;i<tabs.length;i++) { int t=i; button(g,listX+i*tw,29,tw-2,tabs[t],tab==t,()->tab(t)); }
        g.fill(left,top,left+w,top+h,0xff0b2022);
        for (int i=left;i<left+w;i+=18) g.fill(i,top,i+1,top+h,0xff102d2c);
        for (int i=top;i<top+h;i+=18) g.fill(left,i,left+w,i+1,0xff102d2c);
        g.drawString(font,"结构预览  /  "+(xray?"内部":"外观"),left,31,DIM);
        if (model!=null && model.mesh!=null && !model.mesh.isEmpty()) {
            g.enableScissor(left,top,left+w,top+h);
            try {
                SchematicGui3dRenderer.render(g,model.mesh,left,top,w,h,angle,tilt,zoom);
                g.pose().pushPose();
                g.pose().translate(0,0,650);
                double best=64;
                for (int i=0;i<items.size();i++) {
                    var r=items.get(i);
                    if (!r.contains("part") || !xray && i!=selected) continue;
                    Vector3f point=model.marker(r.getLong("pos"),w,h,angle,tilt,zoom);
                    if (point==null) continue;
                    int a=left+Math.round(point.x),b=top+Math.round(point.y);
                    int color=i==selected?AMBER:MINT;
                    g.fill(a-3,b-3,a+4,b+4,0xeb051717); g.fill(a-2,b-2,a+3,b+3,color);
                    if (i==selected) g.drawString(font,font.plainSubstrByWidth(title(r),Math.max(w-16,10)),left+6,top+6,color);
                    double d=(x-a)*(x-a)+(y-b)*(y-b);
                    if (d<best && x>=left && x<left+w && y>=top && y<top+h) { hover=i; best=d; }
                }
                g.pose().popPose();
            } finally { g.disableScissor(); }
        } else g.drawCenteredString(font,"等待车体加载",left+w/2,top+h/2,DIM);
        button(g,left,height-46,42,"透视",xray,()->xray=!xray);
        button(g,left+45,height-46,42,"复位",false,()->{angle=36;tilt=24;zoom=1;model=new CrewModel(state);});
        if (state.getUUID("vehicle").equals(NONE)) button(g,left,height-25,w,"认领本车",true,()->send("claim"));
        else if (state.getBoolean("invited")) button(g,left,height-25,w,"接受邀请",true,()->send("accept"));
        else g.drawString(font,font.plainSubstrByWidth(!assigning.equals(NONE)?"请选择调往的空座":state.getBoolean("ready")?"拖动旋转  ·  滚轮缩放":"在车组页编入 NPC",w),left,height-20,DIM);
        if (tab==4) {
            String[] text={"短按切换上两个镜头","长按轮盘，居中松开取消","按住控制键调整小窗","松开后交还原乘员"};
            for (int i=0;i<text.length;i++) g.drawString(font,text[i],listX+3,55+i*14,WHITE);
        }
        for (int i=offset;i<Math.min(items.size(),offset+limit);i++) {
            int k=i;
            button(g,listX,49+(i-offset)*16,width-listX-12,title(items.get(i)),i==selected,()->selected=k);
        }
        if (items.size()>limit) {
            int sy=49+offset*limit*16/items.size();
            g.fill(width-9,sy,width-7,sy+Math.max(3,limit*limit*16/items.size()),MINT);
        }
        actions(g,items.isEmpty()?null:items.get(selected));
    }
    @Override public boolean mouseClicked(double x,double y,int button) {
        if (button!=0) return false;
        if (!clicks.isEmpty()) { clicks.get(0).run(); clicks.clear(); return true; }
        if (hover>=0) { selected=hover;offset=Mth.clamp(selected-limit/2,0,Math.max(0,items.size()-limit)); return true; }
        drag=x<listX; return drag;
    }
    @Override public boolean mouseReleased(double x,double y,int button) { drag=false;return true; }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy) {
        if (!drag) return false;
        angle+=(float)dx;tilt=Mth.clamp(tilt+(float)dy,-89,89);return true;
    }
    @Override public boolean mouseScrolled(double x,double y,double delta) {
        if (x<listX) zoom=Mth.clamp(zoom*(float)Math.pow(1.15,delta),.4f,3f);
        else offset=Mth.clamp(offset-(int)Math.signum(delta),0,Math.max(0,items.size()-limit));
        return true;
    }
}
