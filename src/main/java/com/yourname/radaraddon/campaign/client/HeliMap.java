package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.ai.tac.*;
import com.yourname.radaraddon.farshell.FarTargets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.*;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import static com.yourname.radaraddon.ai.tac.HeliRequest.*;

/** Per-screen snapshot. Server authority is by sortie, never by client coordinates or ship name. */
final class HeliMap {
    private static final int CYAN=0xff79efdf,RED=0xffff5852,WHITE=0xffe2eae8,GOLD=0xffffc777;
    private static final String[] ACTIONS={"自由开火 F","禁火 H","返航补给 R","取消选择"};
    private final Set<Long> selected=new LinkedHashSet<>();
    private ListTag units=new ListTag(),foes=new ListTag();
    private long expires;
    private int page;
    void receive(CompoundTag t){
        units=t.getList("units",10);foes=t.getList("foes",10);
        selected.removeIf(id->!contains(id));
        expires=System.currentTimeMillis()+3000;
        if(t.contains("note"))OperationView.message(t.getString("note"));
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
            row.putString("title","武直 "+row.getLong("id")+"  "+stance+" "+status);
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
    void poll(){
        if(System.currentTimeMillis()>expires){selected.clear();units.clear();foes.clear();}
        HeliNet.send(new HeliRequest(READ,ids(),0,null,0,0));
    }
    private void action(int key){
        if(key==4){selected.clear();return;}
        HeliNet.send(new HeliRequest(key,ids(),0,null,0,0));
    }
    boolean key(int key){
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
    private int top(OperationView m){return m.y+m.h-65;}
    private int width(OperationView m){return Math.min(248,m.w-12);}
    private CompoundTag nearest(ListTag list,OperationView m,double x,double y){
        double best=100;CompoundTag found=null;
        for(int i=0;i<list.size();i++){
            var t=list.getCompound(i);
            double dx=x-m.sx(t.getDouble("x")),dy=y-m.sy(t.getDouble("z"));
            if(dx*dx+dy*dy<best){found=t;best=dx*dx+dy*dy;}
        }
        return found;
    }
    boolean click(OperationView m,double x,double y,int button,boolean shift){
        if(button==0){
            int left=m.x+5,top=top(m),w=width(m);
            if(!selected.isEmpty() && x>=left && x<left+w && y>=top && y<top+48){
                if(y>=top+29)action(1+(int)((x-left)*4/w));
                else page++;
                return true;
            }
            var t=nearest(units,m,x,y);
            if(t==null)return false;
            long id=t.getLong("id");
            if(!shift)selected.clear();
            if(!selected.remove(id) && selected.size()<16)selected.add(id);
            page=0;poll();
            return true;
        }
        if(button!=1 || shift || selected.isEmpty())return false;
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

    void draw(GuiGraphics g,OperationView m,int mx,int my){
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
            int color=active?GOLD:CYAN;
            g.fill(x-6,y-6,x+7,y+7,0xff102629);
            g.fill(x-5,y-3,x+6,y-2,color);g.fill(x-1,y-2,x+2,y+5,color);g.fill(x-3,y,x+4,y+2,color);
            if(active)g.renderOutline(x-7,y-7,15,15,color);
            if(Math.abs(mx-x)<=8 && Math.abs(my-y)<=8 || detail==t){
                String a=t.getString("title"),b=t.getString("ammo");
                int w=Math.max(font.width(a),font.width(b))+8;
                int left=x+10+w>=m.x+m.w?x-w-10:x+10;
                g.fill(left,y-12,left+w,y+13,0xee101b20);
                g.drawString(font,a,left+4,y-9,color,false);g.drawString(font,b,left+4,y+2,WHITE,false);
            }
        }
        if(detail==null)return;
        int left=m.x+5,top=top(m),w=width(m);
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
    String hint(){
        return selected.isEmpty()?"点武直选中  ·  Shift 多选":"右键红标集火 / 空地移动  ·  Tab 切换详情";
    }
    boolean visible(){return !units.isEmpty();}
}
