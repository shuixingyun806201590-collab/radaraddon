package com.yourname.radaraddon.client.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/** TAOV owns the paper. Associate only the screen opened in response to this hall's request. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class HallPaperReturn {
    private static Screen issue;
    private static CompanyHallScreen parent;

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void opening(ScreenEvent.Opening event) {
        var next=event.getNewScreen();
        if(next!=null && event.getCurrentScreen() instanceof CompanyHallScreen hall && hall.expectingPaper()
                && (next instanceof NewsPaperEditorScreen ||
                "com.verr1.taov.items.economy_daily.EconomyDailyScreen".equals(next.getClass().getName()))) {
            parent=hall;
            issue=next;
        }
    }
    @SubscribeEvent
    public static void close(ScreenEvent.Closing event) {
        if(event.getScreen()==issue) { issue=null; parent=null; }
    }
    @SubscribeEvent
    public static void escape(ScreenEvent.KeyPressed.Pre event) {
        if(parent==null || event.getScreen()!=issue || event.getKeyCode()!=GLFW.GLFW_KEY_ESCAPE) return;
        var mc=Minecraft.getInstance();
        if(mc.player==null || mc.level==null || mc.screen!=issue) return;
        event.setCanceled(true);
        mc.setScreen(parent);
    }
}
