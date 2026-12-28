package com.yourname.radaraddon.factory.client;

import com.yourname.radaraddon.factory.FactoryNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import static com.yourname.radaraddon.factory.client.ConsoleCanvas.*;

final class DispatchTerminalScreen extends TerminalScreen {
    private EditBox name;
    private String tooltip;
    DispatchTerminalScreen(FactoryNetwork.Reply r) { super(r,"出货终端","LOGISTICS   /   DISPATCH"); }
    @Override protected void init() {
        String last=name==null?state.getString("name"):name.getValue();
        name=new EditBox(font,389,73,182,14,Component.literal("出货口名称"));
        name.setMaxLength(24);
        name.setBordered(false);
        name.setTextColor(PAPER);
        name.setValue(last);
    }
    @Override public void tick() { super.tick(); name.tick(); }
    @Override public boolean mouseClicked(double x,double y,int button) {
        boolean field=name.mouseClicked(ui.x(x),ui.y(y),button);
        name.setFocused(field);
        return field || super.mouseClicked(x,y,button);
    }
    @Override public boolean keyPressed(int key,int scan,int mods) {
        if(key==257 || key==335) { save(false); return true; }
        if(key!=256 && name.keyPressed(key,scan,mods)) return true;
        return super.keyPressed(key,scan,mods);
    }
    @Override public boolean charTyped(char c,int mods) { return name.charTyped(c,mods); }
    private void save(boolean select) { send("save",name.getValue().strip(),0,select); }
    @Override String draw(GuiGraphics g,float pt) {
        tooltip="";
        slots(g,"input",9,MINT,"01    原料输入");
        slots(g,"output",191,BLUE,"02    成品输出");
        ui.card(373,39,218,118,LINE);
        boolean active=state.getBoolean("selected");
        ui.label(384,50,115,"出货口名称",PAPER);
        ui.label(499,50,85,active?"■  默认口":"□  备用口",active?MINT:MUTED);
        ui.fill(383,67,198,20,DARK);
        ui.fill(383,86,198,1,name.isFocused()?MINT:LINE);
        name.render(g,ui.mx,ui.my,pt);
        ui.button(383,96,90,20,"保存名称",AQUA,false,()->save(false));
        ui.button(479,96,102,20,"设为默认口",MINT,active,()->save(true));
        ui.label(384,132,195,"坐标   "+pos.toShortString(),MUTED);
        ui.card(373,165,218,136,LINE);
        ui.label(384,178,192,"周边基地   /   128 m",BLUE);
        CompoundTag closest=null;
        double best=128*128;
        for(var e:state.getList("bases",10)) {
            var t=(CompoundTag)e;
            double dx=t.getInt("x")-state.getDouble("worldX"),dz=t.getInt("z")-state.getDouble("worldZ");
            double d=dx*dx+dz*dz;
            if(d<=best) { best=d; closest=t; }
        }
        if(closest==null) ui.label(384,204,194,"周边暂无本方后方基地",MUTED);
        else {
            boolean ok=closest.getBoolean("ready");
            ui.label(384,201,195,(closest.getBoolean("sea")?"航母  /  ":"陆地  /  ")+closest.getString("name"),PAPER);
            ui.label(384,223,195,ok?"可接收战略物资":closest.getString("reason"),ok?MINT:GOLD);
            ui.label(384,245,195,"建材 "+closest.getInt("materials")+"     燃料 "+closest.getInt("fuel"),AQUA);
        }
        ui.label(384,266,195,"地图选后方基地可直发弹药",AQUA);
        ui.label(384,282,195,"贴近已接入的补给箱也可入库",MUTED);
        if(!tooltip.isEmpty()) return tooltip;
        return ui.over(373,39,218,118)?"潜行手持战术电台右键可快速绑定    /    输入只投料，输出只取货":AMMO_GUIDE;
    }
    private void slots(GuiGraphics g,String key,int x,int color,String title) {
        var list=state.getList(key,10);
        ui.card(x,39,174,262,LINE);
        ui.label(x+12,52,150,title,color);
        int occupied=0;
        for(int i=0;i<9;i++) {
            int a=x+13+i%3*50,b=81+i/3*50;
            var stack=ItemStack.of(list.getCompound(i));
            ui.card(a,b,46,46,ui.over(a,b,46,46)?color:LINE);
            if(stack.isEmpty()) { ui.label(a+20,b+18,12,"·",LINE); continue; }
            occupied++;
            g.renderItem(stack,a+15,b+8);
            ui.label(a+11,b+30,34,"×"+stack.getCount(),PAPER);
            if(ui.over(a,b,46,46)) tooltip=stack.getHoverName().getString()+"   ×"+stack.getCount();
        }
        ui.label(x+13,247,150,"槽位占用   "+occupied+" / 9",MUTED);
        ui.bar(x+13,269,146,4,occupied/9.0,occupied==9?GOLD:color);
    }
}
