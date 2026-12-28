package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.campaign.BionicProbe;
import com.yourname.radaraddon.campaign.client.BionicBadge;
import com.yourname.radaraddon.campaign.client.BionicMapProbe;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.*;
import java.nio.file.*;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class BionicClientProbe extends net.minecraft.client.gui.screens.Screen {
    private BionicClientProbe(){super(net.minecraft.network.chat.Component.literal("T6"));}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void render(GuiGraphics graphics,int x,int y,float partial){
        draw(Minecraft.getInstance(),graphics);
    }
    static int frames;
    static String prior="";
    @SubscribeEvent public static void frame(TickEvent.RenderTickEvent e) {
        if (e.phase!=TickEvent.Phase.END || System.getProperty("tk017.clientId")==null)return;
        String request=BionicProbe.photo;
        if (request.isEmpty())return;
        var game=Minecraft.getInstance();
        if (game.level==null)return;
        if (!request.equals(prior)){prior=request;frames=0;}
        if (request.equals("insignia") && !(game.screen instanceof BionicClientProbe)){
            game.setScreen(new BionicClientProbe());
            return;
        }
        if (++frames<(request.equals("leap")?1:request.equals("patrol")?14:request.equals("reenter")?9:5))return;
        try {
            var client=game.level;
            long live=BionicProbe.tails.stream().filter(uuid -> {
                for(var ent:client.entitiesForRendering()) if(ent.isAlive() && ent.getUUID().equals(uuid))return true;
                return false;
            }).count();
            RadarAddonMod.LOGGER.info("[BionicProbe] CLIENT shot={} tail={}",request,live);

            try(var image=Screenshot.takeScreenshot(game.getMainRenderTarget())){
                var path=Path.of("screenshots",request+".png");
                Files.createDirectories(path.getParent());
                image.writeToFile(path.toFile());
            }
        } catch(Throwable ex) {RadarAddonMod.LOGGER.error("[BionicProbe] client",ex);}
        if(game.screen instanceof BionicClientProbe) game.setScreen(null);
        if(BionicProbe.photo.equals(request))BionicProbe.photo="";
    }

    static void draw(Minecraft game,GuiGraphics gfx) {
        var page=new CompoundTag();
        page.putLong("no",14);page.putLong("day",14);page.putString("time","08:00");
        page.putInt("layout",1);page.putInt("plate",4);
        page.putString("headline","S50 猎杀蛛随仿生部队出动");
        page.putString("body","牧蜘者班在公路上发出信标。灰雾行者从侧翼穿插。");
        page.putString("weather","雾");
        if (!BionicBadge.article(page) || BionicBadge.article(new CompoundTag()))throw new AssertionError("edition");
        float scale=Math.min(gfx.guiWidth()/1130f,gfx.guiHeight()/652f);
        gfx.pose().pushPose();
        gfx.pose().scale(scale,scale,1);
        gfx.fill(0,0,808,650,0xfff6f0da);
        gfx.fill(808,0,1130,650,0xff172829);
        gfx.flush();
        var paper=new DispatchPress(game.font);
        paper.print(gfx,page,false,true,false,true,false);
        paper.close();
        gfx.flush();
        BionicMapProbe.draw(gfx);
        com.yourname.radaraddon.client.GuiShaderSafeMesh.blit(gfx,BionicBadge.ICON,836,270,256,256,0,0,1,1);
        gfx.flush();
        gfx.pose().popPose();
    }
}
