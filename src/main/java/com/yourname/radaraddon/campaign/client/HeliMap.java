package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.ai.tac.*;
import com.yourname.radaraddon.farshell.FarTargets;
import com.yourname.radaraddon.client.worldmap.RadioMapChrome;
import com.yourname.radaraddon.client.worldmap.RadioNatoSymbology;
import com.yourname.radaraddon.radionet.RadioMarkSnap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.*;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import static com.yourname.radaraddon.ai.tac.HeliRequest.*;

/** Per-screen snapshot. Server authority is by sortie, never by client coordinates or ship name. */
public final class HeliMap {
    // Bind snapshots to the currently ticking tactical screen, never to its parent or a closed map.
    private static final Map<net.minecraft.client.gui.screens.Screen,HeliMap> screens=new WeakHashMap<>();
    public static void deliver(CompoundTag packet){
        var screen=Minecraft.getInstance().screen;
        if(screen instanceof com.yourname.radaraddon.client.screen.TacticalRadioScreen){
            var layer=screens.get(screen);
            if(layer!=null)layer.receive(packet);
        }
    }
    private String feedback="";
    private long feedbackUntil;
    public boolean active(){return !selected.isEmpty();}
    public void center(OperationView m){
        int index=Math.floorMod(page,selected.size());
        for(int i=0;i<units.size();i++){
            var t=units.getCompound(i);
            if(selected.contains(t.getLong("id")) && index--==0){
                m.v.center(t.getDouble("x"),t.getDouble("z"));
                return;
            }
        }
    }
    public void cancel(){selected.clear();foes.clear();feedbackUntil=0;}
    public void reset(){cancel();units.clear();screens.values().removeIf(v->v==this);}

    private static final int RADIUS=10, CORNER=RADIUS+3;
    private static final int CYAN=0xff79efdf,RED=0xffff5852,WHITE=0xffe2eae8,GOLD=0xffffc777;
    private static final String[] ACTIONS={"自由开火 F","禁火 H","返航补给 R","取消选择"};
    private final Set<Long> selected=new LinkedHashSet<>();
    private ListTag units=new ListTag(),foes=new ListTag();
    private long expires;
    private int page;
    private void receive(CompoundTag t){
        units=t.getList("units",10);foes=t.getList("foes",10);
        selected.removeIf(id->!contains(id));
        expires=System.currentTimeMillis()+3000;
        if(t.contains("note")){feedback=t.getString("note");feedbackUntil=System.currentTimeMillis()+1800;}
        for(int i=0;i<units.size();i++){
            var row=units.getCompound(i);
            String stance=row.getBoolean("hold")?"禁火":"自由";
            String status=switch(row.getInt("state")){
                case 1 -> "返航";
                case 2 -> {int sec=row.getInt("seconds");yield "补给 "+String.format(Locale.ROOT,"%02d:%02d",sec/60,sec%60);}
                case 3 -> "归队";
                case 4 -> "入库";
                default -> row.getBoolean("ready")?"锁定待发":row.contains("tx")?"集火":"";
            };
            StringBuilder b=new StringBuilder("炮").append(row.getInt("gun"));
            ammo(b,row,"laser","激");ammo(b,row,"tv","图");ammo(b,row,"ir","空");ammo(b,row,"pod","火");
            row.putString("name","武直 "+row.getLong("id"));
            row.putString("title",row.getString("name")+"  "+stance+" "+status);
            row.putString("ammo",b.toString());
        }
    }
    private static void ammo(StringBuilder b,CompoundTag t,String key,String name){
        if(t.getInt(key)>0 || t.getBoolean(key+"Rack"))b.append("  ").append(name).append(t.getInt(key));
    }
    private boolean contains(long id){
        for(int i=0;i<units.size();i++)if(units.getCompound(i).getLong("id")==id)return true;
        return false;
    }
    private long[] ids(){return selected.stream().mapToLong(Long::longValue).toArray();}
    public void poll(){
        var screen=Minecraft.getInstance().screen;
        if(!(screen instanceof com.yourname.radaraddon.client.screen.TacticalRadioScreen))return;
        screens.put(screen,this);
        if(System.currentTimeMillis()>expires){selected.clear();units.clear();foes.clear();}
        HeliNet.send(new HeliRequest(READ,ids(),0,null,0,0));
    }
    private void action(int key){
        if(key==4){cancel();return;}
        HeliNet.send(new HeliRequest(key,ids(),0,null,0,0));
    }
    public boolean key(int key){
        if(selected.isEmpty())return false;
        switch(key){
            case 70 -> action(FREE);
            case 72 -> action(HOLD);
            case 82 -> action(SUPPLY);
            case 256 -> action(4);
            case 258 -> page++;
            default -> {return false;}
        }
        return true;
    }
    private int top(OperationView m){return m.y+m.h-73;}
    private int width(OperationView m){return Math.min(248,m.w-(m.h>=240 && m.w>=230?110:36));}
    private int left(OperationView m){return m.x+m.w-width(m)-6;}
    private CompoundTag nearest(ListTag list,OperationView m,double x,double y){
        double best=list==units?(RADIUS+2)*(RADIUS+2):100;CompoundTag found=null;
        for(int i=0;i<list.size();i++){
            var t=list.getCompound(i);
            double dx=x-m.sx(t.getDouble("x")),dy=y-m.sy(t.getDouble("z"));
            if(dx*dx+dy*dy<best){found=t;best=dx*dx+dy*dy;}
        }
        return found;
    }
    public boolean click(OperationView m,double x,double y,int button,boolean shift){
        int left=left(m),top=top(m),w=width(m);
        if(!m.v.valid())return false;
        if(active() && x>=left && x<left+w && y>=top && y<top+48){
            if(button==0){
                if(y>=top+29)action(1+(((int)(x-left)+1)*4-1)/w);
                else page++;
            }
            return true;
        }
        if(button==0){
            var t=nearest(units,m,x,y);
            if(t==null)return false;
            long id=t.getLong("id");
            if(!shift)selected.clear();
            if(!selected.remove(id) && selected.size()<16)selected.add(id);
            page=0;poll();
            return true;
        }
        if(button!=1 || selected.isEmpty())return false;
        int wx=m.wx(x),wz=m.wz(y);
        var t=nearest(foes,m,x,y);
        var level=Minecraft.getInstance().level;
        long far=level==null?0:FarTargets.pick(level,new Vec3(wx,2048,wz),new Vec3(wx,-512,wz));
        if(t==null && far>0){
            for(int i=0;i<foes.size();i++)if(foes.getCompound(i).getLong("ship")==far)t=foes.getCompound(i);
        }
        HeliNet.send(new HeliRequest(t==null?MOVE:FOCUS,ids(),t==null?0:t.getLong("ship"),
                t!=null && t.hasUUID("mob")?t.getUUID("mob"):null,wx,wz));
        return true;
    }

    public void draw(GuiGraphics g,OperationView m,int mx,int my){
        if(units.isEmpty())return;
        var font=Minecraft.getInstance().font;
        if(!selected.isEmpty()){
            for(int i=0;i<foes.size();i++){
                var t=foes.getCompound(i);
                int x=m.sx(t.getDouble("x")),y=m.sy(t.getDouble("z"));
                int r=t.hasUUID("mob")?2:4;
                g.fill(x-r,y-r,x+r+1,y+r+1,0xff471c24);g.renderOutline(x-r,y-r,2*r+1,2*r+1,RED);
            }
        }
        CompoundTag detail=null;
        int n=0;
        for(int i=0;i<units.size();i++){
            var t=units.getCompound(i);long id=t.getLong("id");
            int x=m.sx(t.getDouble("x")),y=m.sy(t.getDouble("z"));
            boolean active=selected.contains(id);
            if(active && n++==Math.floorMod(page,selected.size()))detail=t;
            if(t.contains("tx"))m.line(g,x,y,m.sx(t.getDouble("tx")),m.sy(t.getDouble("tz")),RED,2);
            if(x<m.x || x>=m.x+m.w || y<m.y || y>=m.y+m.h-21)continue;
            boolean hot=Math.abs(mx-x)<=RADIUS && Math.abs(my-y)<=RADIUS;
            RadioNatoSymbology.drawSymbol(g,font,x,y,RadioMarkSnap.AFF_FRIEND,RadioMarkSnap.FN_RW_A,"",null,RADIUS);
            if(active || hot)RadioMapChrome.brackets(g,x,y,CORNER,CORNER,active?0xff79f49f:GOLD);
            boolean expanded=hot || detail==t;
            String a=t.getString(expanded?"title":"name"),b=expanded?t.getString("ammo"):"";
            int w=Math.max(font.width(a),font.width(b))+8;
            int gap=CORNER+4;
            boolean right=x+gap+w<=m.x+m.w-2;
            int left=right?x+gap:x-gap-w;
            int mid=Math.max(m.y+40,Math.min(y,m.y+m.h-35));
            int height=expanded?12:6;
            g.fill(left,mid-height,left+w,mid+height+1,0xee101b20);
            g.drawString(font,a,left+4,mid-height+3,expanded?CYAN:WHITE,false);
            if(expanded)g.drawString(font,b,left+4,mid+2,WHITE,false);
            if(t.getBoolean("hold")){
                int hx=right?x-gap-11:x+gap;
                if(hx<m.x || hx+11>=m.x+m.w)hx=right?left+w+2:left-13;
                g.fill(hx,y-6,hx+11,y+7,GOLD);
                g.drawString(font,"H",hx+(12-font.width("H"))/2,y-4,0xff211604,false);
            }
        }
        if(detail==null)return;
        int left=left(m),top=top(m),w=width(m);
        g.fill(left,top,left+w,top+48,0xf20b171b);
        g.fill(left,top,left+2,top+27,CYAN);
        String label=detail.getString("title")+(n>1?"   "+(Math.floorMod(page,n)+1)+"/"+n+" Tab":"");
        g.drawString(font,font.plainSubstrByWidth(label,w-10),left+6,top+4,CYAN,false);
        g.drawString(font,font.plainSubstrByWidth(detail.getString("ammo"),w-10),left+6,top+16,WHITE,false);
        for(int i=0;i<4;i++){
            int a=left+i*w/4,b=left+(i+1)*w/4;
            boolean hot=mx>=a && mx<b && my>=top+29 && my<top+48;
            g.fill(a+1,top+29,b-1,top+47,hot?0xff34535a:0xff203337);
            String s=ACTIONS[i];
            if(font.width(s)>b-a-4)s=switch(i){case 0->"自由";case 1->"禁火";case 2->"返航";default->"取消";};
            g.drawCenteredString(font,s,(a+b)/2,top+34,i==(detail.getBoolean("hold")?1:0)?GOLD:WHITE);
        }
    }
    public String hint(){
        if(System.currentTimeMillis()<feedbackUntil)return feedback;
        return selected.isEmpty()?"点武直选中  ·  Shift 多选":"右键红标集火 / 空地移动  ·  Tab 切换详情";
    }
    public boolean visible(){return !units.isEmpty();}
}
