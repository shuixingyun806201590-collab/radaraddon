package com.yourname.radaraddon.factory.client;

import com.yourname.radaraddon.factory.FactoryNetwork;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import static com.yourname.radaraddon.factory.client.ConsoleCanvas.*;

abstract class TerminalScreen extends Screen {
    final ConsoleCanvas ui=new ConsoleCanvas();
    final BlockPos pos;
    private final FactoryNetwork.Kind kind;
    private final String type;
    CompoundTag state;
    private String message="";
    private long until;
    private int tick;

    TerminalScreen(FactoryNetwork.Reply r,String title,String type) {
        super(Component.literal(title));
        this.type=type; kind=r.kind(); pos=r.pos(); state=r.data();
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() { if(++tick%20==0) send("","",0,false); }
    void send(String op,String key,int n,boolean flag) {
        FactoryNetwork.request(kind,pos,op,key,n,flag);
    }
    final void update(FactoryNetwork.Reply reply) {
        if(kind!=reply.kind() || !pos.equals(reply.pos())) return;
        if(reply.data().isEmpty()) { onClose(); return; }
        state=reply.data();
        if(!reply.message().isBlank()) {
            message=reply.message();
            until=Util.getMillis()+3700;
        }
    }
    @Override public boolean mouseClicked(double x,double y,int b) {
        return ui.click(x,y,b) || super.mouseClicked(x,y,b);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float pt) {
        ui.begin(g,width,height,mx,my,getTitle().getString(),type,"关闭",this::onClose);
        ui.label(283,11,kind==FactoryNetwork.Kind.FOB?110:308,state.getString("name"),AQUA);
        String note=draw(g,pt);
        ui.fill(9,310,W-18,1,LINE);
        ui.label(12,319,575,Util.getMillis()<until?message:note,MUTED);
        ui.end();
    }
    static final String AMMO_GUIDE="真实弹药可在地图选定后方基地直发入库，也可将出货终端紧贴后方核心 8 格内的补给箱自动入库。";
    abstract String draw(GuiGraphics g,float pt);
}
