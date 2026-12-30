package com.yourname.radaraddon.eventplatform.client;

import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import static com.yourname.radaraddon.eventplatform.client.EventClient.*;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.*;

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
            s.button(340,216,100,"保存配给",GREEN,this::save);
        } else {
            s.button(243,127,195,21,()->"领取整套出击配给",CYAN,true,state().getBoolean("base") && !entries.isEmpty()
                    ? ()->send("kit","id","") : null);
            s.button(243,159,195,"返回载具列表",MUTED,()->s.switchTo(2));
        }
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
        int i=index(x,y,X,6);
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
        box(g,10,53,214,184,WELL,EDGE);
        text(g,f,"标准出击配给",X,61,TEXT);
        right(g,f,rows("kit").size()+" / 54",216,61,MUTED);
        for (int i=0;i<54;i++) slot(g,X+CELL*(i%9),Y+CELL*(i/9),kit[i],mx,my);
        text(g,f,s.director()?"左键编辑    ·    右键移除":"点击格子单独领取对应物品",X,218,MUTED);
        box(g,234,53,214,184,WELL,EDGE);
        if (s.director()) {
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
        } else {
            text(g,f,state().getBoolean("base")?"本方基地   /   可以领取":"请先返回己方基地",244,72,state().getBoolean("base")?GREEN:GOLD);
            text(g,f,"请预留足够的背包空间。",244,94,TEXT);
            text(g,f,"每格数字为单次配给数量。",244,108,MUTED);
            text(g,f,state().getBoolean("isolate")?"离场后恢复入场前的背包":"仅在本场活动中使用配给物品",244,205,MUTED);
        }
    }

    private void slot(GuiGraphics g,int x,int y,ItemStack stack,int mx,int my) {
        boolean hover=mx>=x && mx<x+CELL && my>=y && my<y+CELL;
        box(g,x,y,CELL-1,CELL-1,hover?0xff254457:0xff10202d,hover?CYAN:EDGE);
        if (stack.isEmpty()) return;
        g.renderItem(stack,x+2,y+2);
        g.renderItemDecorations(s.face(),stack,x+2,y+2);
        if (hover && held.isEmpty()) s.hint(stack.getHoverName().getString()+"   × "+stack.getCount());
    }
}
