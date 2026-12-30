package com.yourname.radaraddon.testflight.craft.client;

import com.yourname.radaraddon.bread.entity.Seat2Entity;
import com.yourname.radaraddon.testflight.craft.CraftNetwork;
import com.yourname.radaraddon.testflight.craft.SeatWireFrame;
import com.yourname.radaraddon.testflight.craft.SeatWireInput;
import com.yourname.radaraddon.testflight.craft.SeatWireLayout;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class SeatWireClient {
    private static SeatWireScreen editor;
    private static SeatWireFrame riding;
    private static int sent,ignored;

    public static void receive(SeatWireFrame frame) {
        switch (frame.target()) {
            case SeatWireFrame.EDIT -> {
                var layout=frame.layout();
                editor=new SeatWireScreen(layout.keys(),layout.toggleMask(),layout.notes(),
                        frame.signals(),(keys,toggles,notes)->finish(new SeatWireLayout(keys,toggles,notes)));
                Minecraft.getInstance().setScreen(editor);
            }
            case SeatWireFrame.LAMPS -> { if (editor!=null) editor.signals(frame.signals()); }
            default -> {
                riding=frame.target()>0 ? frame : null;
                sent=0;
                ignored=physical();
            }
        }
    }

    private static void finish(SeatWireLayout edit) {
        editor=null;
        if (Minecraft.getInstance().getConnection()!=null)
            CraftNetwork.CHANNEL.sendToServer(new SeatWireInput(SeatWireFrame.EDIT,0,edit));
    }

    private static int physical() {
        if (riding==null) return 0;
        long window=Minecraft.getInstance().getWindow().getWindow();
        int mask=0;
        for (int i=0;i<4;i++) {
            int key=riding.layout().keys()[i];
            if (key==-1) continue;
            int action=key<0 ? GLFW.glfwGetMouseButton(window,-2-key) : GLFW.glfwGetKey(window,key);
            if (action==GLFW.GLFW_PRESS) mask|=1<<i;
        }
        return mask;
    }

    private static void sample(int eventKey,int action) {
        if (riding==null) return;
        var mc=Minecraft.getInstance();
        if (mc.player==null || mc.getConnection()==null) return;
        int current=physical();
        // GLFW may already report RELEASE when queued press and release events arrive in one tick.
        if (eventKey!=-1) for (int i=0;i<4;i++) if (riding.layout().keys()[i]==eventKey) {
            if (action==GLFW.GLFW_PRESS) current|=1<<i;
            if (action==GLFW.GLFW_RELEASE) current&=~(1<<i);
        }
        // A held key across a menu, focus change or remount must not toggle a latched channel again.
        if (!mc.player.isAlive() || !(mc.player.getVehicle() instanceof Seat2Entity seat)
                || seat.getId()!=riding.target() || mc.screen!=null || mc.getOverlay()!=null || !mc.isWindowActive())
            ignored=current;
        ignored &= current;
        int down=current & ~ignored;
        if (sent!=down) {
            sent=down;
            CraftNetwork.CHANNEL.sendToServer(new SeatWireInput(riding.target(),down,null));
        }
    }

    // Preserve taps shorter than a client tick. The tick also catches focus loss and missed releases.
    @SubscribeEvent public static void key(InputEvent.Key event) { sample(event.getKey(),event.getAction()); }
    @SubscribeEvent public static void mouse(InputEvent.MouseButton.Post event) { sample(-2-event.getButton(),event.getAction()); }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END) return;
        if (editor!=null && Minecraft.getInstance().screen!=editor) finish(null);
        sample(-1,0);
    }

    @SubscribeEvent public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        riding=null;
        editor=null;
        sent=ignored=0;
    }
}
