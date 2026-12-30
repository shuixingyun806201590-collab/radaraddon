package com.yourname.radaraddon.eventplatform.air.client;

import com.yourname.radaraddon.campaign.client.EventAirLayer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class AirClient {
    private static final AirMark[] NONE=new AirMark[0];
    private static AirMark[] nodes=NONE, flights=NONE;
    private static ClientLevel level;
    private static int ttl, speed;
    private static boolean warning;

    private AirClient() {}

    public static void receive(String type,CompoundTag packet) {
        var current=Minecraft.getInstance().level;
        if (!"air_view".equals(type) || current==null ||
                !current.dimension().location().toString().equals(packet.getString("dim"))) {
            clear();
            return;
        }
        level=current;
        ttl=30;
        speed=packet.getInt("limit");
        warning=packet.getBoolean("warning");
        String side=packet.getString("team");
        int color="red".equals(side)?0xff4d4f:0x38bdf8;
        var rows=packet.getList("flights",Tag.TAG_COMPOUND);
        flights=new AirMark[Math.min(128,rows.size())];
        for (int i=0;i<flights.length;i++) {
            var m=rows.getCompound(i);
            flights[i]=new AirMark(m.getDouble("x"),m.getDouble("z"),m.getFloat("yaw"),m.getString("name"),0,color);
        }
        var sites=packet.getList("nodes",Tag.TAG_COMPOUND);
        nodes=new AirMark[Math.min(32,sites.size())];
        for (int i=0;i<nodes.length;i++) {
            var n=sites.getCompound(i);
            nodes[i]=new AirMark(n.getInt("x")+.5,n.getInt("z")+.5,0,
                    "close".equals(n.getString("kind"))?"近防":"远防",n.getInt("range"),
                    switch(n.getString("state")) {
                        case "DESTROYED" -> 0x969da8;
                        case "SILENT" -> 0xadb6bf;
                        default -> side.equals(n.getString("team"))?0x5fe3ef:0xff5357;
                    });
        }
    }

    public static int limit() {return speed;}
    public static boolean visible() {return ttl>0 && level==Minecraft.getInstance().level && (nodes.length>0 || flights.length>0);}

    public static void map(GuiGraphics g,int w,int h,double x,double z,double scale,double divisor) {
        if (visible()) EventAirLayer.draw(g,w,h,x,z,divisor,1,0,scale,false,nodes,flights);
    }

    /** Local framebuffer origin is the viewer, after the host's map transform. */
    public static void mini(GuiGraphics g,double x,double z,double div,double ps,double pc,double zoom,float half) {
        if (!visible() || !(half>0 && half<8192) || Math.abs(div-1)>1e-6) return;
        int r=(int)Math.ceil(half);
        g.pose().pushPose();
        try {
            g.pose().translate(-r,-r,0);
            EventAirLayer.draw(g,2*r,2*r,x,z,div,ps,pc,zoom,true,nodes,flights);
        } finally {g.pose().popPose();}
    }

    @SubscribeEvent public static void draw(RenderGuiEvent.Post e) {
        var mc=Minecraft.getInstance();
        if (!warning || ttl<=0 || mc.level!=level || mc.options.hideGui || mc.screen!=null) return;
        var g=e.getGuiGraphics();
        int cx=g.guiWidth()/2,y=g.guiHeight()/2-69;
        String text="已进入敌方基地防空禁区";
        int r=mc.font.width(text)/2+10;
        g.fill(cx-r,y-4,cx+r,y+13,0xd265171d);
        g.fill(cx-r,y-4,cx-r+2,y+13,0xffff5361);
        g.drawCenteredString(mc.font,text,cx,y,0xffffc1b6);
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase!=TickEvent.Phase.END || level==null) return;
        var mc=Minecraft.getInstance();
        if (level!=mc.level || (!mc.isPaused() && --ttl<=0)) clear();
    }
    @SubscribeEvent public static void login(ClientPlayerNetworkEvent.LoggingIn event) {clear();}
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {clear();}
    public static void clear() {level=null;ttl=speed=0;warning=false;nodes=flights=NONE;}
}
