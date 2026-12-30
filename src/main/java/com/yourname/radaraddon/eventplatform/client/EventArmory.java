package com.yourname.radaraddon.eventplatform.client;

import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import static com.yourname.radaraddon.eventplatform.client.EventClient.*;
import static com.yourname.radaraddon.eventplatform.client.TacticalUiKit.*;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.text;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.right;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.center;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.fit;

/** Inventory slots are read-only sources. Only a registry key and count leave the screen. */
final class EventArmory {
    private static final int X=18, Y=77, CELL=22, INVENTORY_X=242;
    private final EventScreen s;
    private final ItemStack[] kit=new ItemStack[54];
    private EditBox key,limit;
    private ItemStack held=ItemStack.EMPTY;

    EventArmory(EventScreen s) { this.s=s; }

    void clear() {
        held=ItemStack.EMPTY;
        first=0;
        s.forget("supply.");
    }

    void build() {
        held=ItemStack.EMPTY;
        Arrays.fill(kit,ItemStack.EMPTY);
        var entries=rows("kit");
        for (int i=0;i<Math.min(kit.length,entries.size());i++) {
            var row=entries.getCompound(i);
            ResourceLocation id=ResourceLocation.tryParse(row.getString("id"));
            if (id==null || !ForgeRegistries.ITEMS.containsKey(id)) continue;
            var item=ForgeRegistries.ITEMS.getValue(id);
            if (item!=null) kit[i]=new ItemStack(item,row.getInt("count"));
        }
        if (s.director()) {
            key=s.field(243,193,141,"supply.id","物品编号或留空取手持","",189);
            limit=s.number(392,193,47,"supply.count",1);
            s.button(242,216,93,"清空输入",MUTED,()->{key.setValue("");limit.setValue("1");});
            s.button(340,216,100,"保存配给",GOLD,this::save).primary();
        } else supplies();
    }

    private int first;
    private int left() { return Math.max(12,s.canvasW/22); }
    private int listW() { return Math.min(210,s.canvasW/3); }
    private int packX() { return s.canvasW-left()-218; }
    private int top() { return (s.canvasH-218)/2+16; }

    private void supplies() {
        int x=packX(),y=top();
        int max=Math.max(0,Math.min(54,rows("kit").size())-1)/6*6;
        first=Math.min(first,max);
        if (max>0) {
            s.button(left()+9,y+192,23,"‹",TEXT,first>0?()->page(-1):null);
            s.button(left()+listW()-32,y+192,23,"›",TEXT,first<max?()->page(1):null);
        }
        s.button(x+10,y+161,198,23,()->"一键补齐标准配给",GOLD,true,state().getBoolean("base") && !rows("kit").isEmpty()
                ? ()->send("kit","id","") : null).primary();
        s.button(x+10,y+192,198,"返回载具列表",MUTED,()->s.switchTo(2));
    }

    void page(int d) {
        int n=Math.max(0,Math.min(54,rows("kit").size())-1)/6*6;
        first=Math.max(0,Math.min(first+6*d,n));
        s.refresh(false);
    }

    private int supplyAt(double x,double y) {
        int px=left()+9,py=top()+36;
        if (x<px || x>=left()+listW()-9 || y<py || y>=py+150 || (y-py)%25>=23) return -1;
        return first+(int)(y-py)/25;
    }

    private void drawSupplies(GuiGraphics g,int mx,int my) {
        int l=left(),x=packX(),w=listW(),y=top(),hover=supplyAt(mx,my);
        var f=s.face();
        drawMatteCard(g,l,y,w,218,CARD);
        heading(g,f,"标准出击配给",l+9,y+11,1.45f,TEXT);
        int count=Math.min(kit.length,rows("kit").size());
        for (int i=first;i<Math.min(first+6,count);i++) {
            int ty=y+36+(i-first)*25;
            g.fill(l+9,ty,l+w-9,ty+23,i==hover?0xff403125:TILE);
            if (i==hover) g.fill(l+9,ty,l+11,ty+23,GOLD);
            if (kit[i].isEmpty()) continue;
            ItemStack stack=kit[i];
            String label=stack.getHoverName().getString(), amount="× "+stack.getCount();
            g.renderItem(stack,l+15,ty+3);
            text(g,f,fit(f,label,w-54-f.width(amount)),l+36,ty+7,TEXT);
            right(g,f,amount,l+w-15,ty+7,i==hover?HOT:TEXT);
            if (hover==i) s.hint(label+"  "+amount+"  ·  点击领取");
        }
        if (count==0) center(g,f,"暂无配给",l+w/2,y+106,MUTED);
        center(g,f,count>6?(first/6+1)+" / "+((count+5)/6):"点击单项领取",l+w/2,y+196,MUTED);
        int a=l+w+6,b=x-6;
        if (b-a>100) center(g,f,"领取至背包",(a+b)/2,y+86,TEXT);
        g.fill(a,y+108,b,y+110,GOLD);
        for (int i=0;i<7;i++) g.fill(b-i-2,y+108-i,b-i,y+110-i,GOLD);
        for (int i=1;i<7;i++) g.fill(b-i-2,y+108+i,b-i,y+110+i,GOLD);
        drawMatteCard(g,x,y,218,218,CARD);
        heading(g,f,"个人背包",x+10,y+11,1.45f,TEXT);
        right(g,f,state().getBoolean("base")?"可领取":"请先返回己方基地",x+208,y+13,state().getBoolean("base")?GREEN:GOLD);
        for (int i=0;i<36;i++) slot(g,x+10+CELL*(i%9),y+36+CELL*(i/9)+(i>=27?4:0),inventory(i),mx,my);
        text(g,f,state().getBoolean("isolate")?"离场后恢复入场前的背包":"请预留足够的背包空间",x+10,y+138,MUTED);
    }

    private void save() {
        send("kit_set","id",key.getValue().strip(),"count",EventScreen.value(limit,1,999));
    }

    private static int index(double x,double y,int x0,int rows) {
        return EventLayout.slot(x,y,x0,Y,CELL,rows);
    }

    private static ItemStack inventory(int i) {
        return Minecraft.getInstance().player.getInventory().getItem((i+9)%36);
    }

    private static String id(ItemStack stack) {
        ResourceLocation name=ForgeRegistries.ITEMS.getKey(stack.getItem());
        return name==null?"":name.toString();
    }

    private void choose(ItemStack stack) {
        key.setValue(id(stack));
        limit.setValue(Integer.toString(Math.min(stack.getCount(),stack.getMaxStackSize())));
    }

    boolean down(double x,double y,int button) {
        int i=s.director()?index(x,y,X,6):supplyAt(x,y);
        if (i>=0 && !kit[i].isEmpty()) {
            String id=id(kit[i]);
            if (!s.director()) {
                if (button==0) send("kit","id",id);
            } else if (button==1) s.confirm("remove:"+id,"从白名单移除",()->send("kit_set","id",id,"count",0));
            else choose(kit[i]);
            return true;
        }
        i=index(x,y,INVENTORY_X,4);
        if (s.director() && i>=0 && button==0 && !inventory(i).isEmpty()) {
            held=inventory(i).copy();
            choose(held);
            return true;
        }
        return false;
    }

    boolean up(double x,double y,int button) {
        if (held.isEmpty() || button!=0) return false;
        if (index(x,y,X,6)>=0) save();
        held=ItemStack.EMPTY;
        return true;
    }

    void draw(GuiGraphics g,int mx,int my) {
        var f=s.face();
        if (!s.director()) { drawSupplies(g,mx,my); return; }
        drawMatteCard(g,10,53,214,184,TILE);
        text(g,f,"标准出击配给",X,61,TEXT);
        right(g,f,rows("kit").size()+" / 54",216,61,MUTED);
        for (int i=0;i<54;i++) slot(g,X+CELL*(i%9),Y+CELL*(i/9),kit[i],mx,my);
        text(g,f,"左键编辑    ·    右键移除",X,218,MUTED);
        drawMatteCard(g,234,53,214,184,TILE);
        text(g,f,"从背包拖入左侧白名单",INVENTORY_X,61,TEXT);
        for (int i=0;i<36;i++) slot(g,INVENTORY_X+CELL*(i%9),Y+CELL*(i/9),inventory(i),mx,my);
        text(g,f,"物品编号",243,177,MUTED);
        text(g,f,"单次上限",392,177,MUTED);
        if (!held.isEmpty()) {
            g.pose().pushPose();
            g.pose().translate(0,0,220);
            g.renderItem(held,mx-8,my-8);
            g.pose().popPose();
        }
    }

    private void slot(GuiGraphics g,int x,int y,ItemStack stack,int mx,int my) {
        boolean hover=mx>=x && mx<x+CELL && my>=y && my<y+CELL;
        g.fill(x,y,x+CELL-1,y+CELL-1,hover?0xff403125:WELL);
        if (hover) g.fill(x,y+CELL-2,x+CELL-1,y+CELL-1,GOLD);
        if (stack.isEmpty()) return;
        g.renderItem(stack,x+2,y+2);
        g.renderItemDecorations(s.face(),stack,x+2,y+2);
        if (hover && held.isEmpty()) s.hint(stack.getHoverName().getString()+"   × "+stack.getCount());
    }
}
