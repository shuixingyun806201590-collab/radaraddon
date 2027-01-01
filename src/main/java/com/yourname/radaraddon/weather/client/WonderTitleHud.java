package com.yourname.radaraddon.weather.client;

import com.yourname.radaraddon.worldgen.continent.WonderLandmark;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Quiet upper-left caption. No boss bar, notification, chat or server state. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class WonderTitleHud {
    private static final WonderVisits VISITS = new WonderVisits();
    private static long catalogue;
    private static WonderLandmark title;
    private static int age, wait;
    private static boolean shown;

    private WonderTitleHud() {}

    static void suspend() {
        title = null;
        age = wait = 0;
    }

    static void reset() {
        suspend();
        catalogue = 0;
        VISITS.close();
    }

    static void tick(Minecraft mc, WonderLandmark[] sites, long id, boolean silent) {
        if (id != catalogue) {
            reset();
            catalogue = id;
            VISITS.open(mc.gameDirectory.toPath(),id);
        }
        if (!VISITS.ready()) return;
        if (wait > 0) --wait;
        if (silent || title != null && ++age >= 70) {
            title = null;
            return;
        }
        if (title != null || wait != 0 || mc.screen != null || mc.options.hideGui || mc.player == null) return;
        title = WonderAtmosphereState.entered(sites,mc.player.getX(),mc.player.getZ(),VISITS.seen());
        if (title != null) {
            age = 0;
            shown = false;
            wait = 120;
        }
    }

    @SubscribeEvent public static void draw(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (title == null || mc.player == null || mc.level == null || mc.screen != null || mc.options.hideGui
                || WonderAtmosphereClient.silent()) return;
        int opacity = (int)(222 * WonderAtmosphereState.alpha(age + event.getPartialTick()));
        if (opacity < 5) return;
        if (!shown) {
            shown = true;
            VISITS.mark(title.id());
        }
        var g = event.getGuiGraphics();
        int x = Math.max(13,g.guiWidth()/12), y = Math.max(22,g.guiHeight()/6);
        int width = mc.font.width(title.note());
        float scale = Math.min(.90f,(g.guiWidth() - x*2f) / Math.max(1,width));
        var pose = g.pose();
        pose.pushPose();
        try {
            pose.translate(x,y,0);
            pose.scale(1.35f,1.35f,1);
            g.drawString(mc.font, title.name(), 0,0, opacity<<24 | 0xf6f4e8,true);
            pose.translate(0,13,0);
            pose.scale(scale/1.35f,scale/1.35f,1);
            g.drawString(mc.font, title.note(), 0,0, (opacity*4/5)<<24 | 0xdce0db,true);
        } finally {
            pose.popPose();
        }
    }
}
