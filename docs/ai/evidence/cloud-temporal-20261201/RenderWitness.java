package hsebench;
import java.lang.reflect.*;
import java.nio.file.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.api.distmarker.Dist;

@Mod.EventBusSubscriber(modid="hsebenchprobe",value=Dist.CLIENT)
public final class RenderWitness {
    static Field draws, applies, culled, width, height, cloudWidth, cloudHeight;
    static int actualWidth,actualHeight,historyWidth,historyHeight,changedSize;
    static Method status;
    static boolean ready,saved;
    static long frames, sumDraws, sumApplies;
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void frame(TickEvent.RenderTickEvent e)throws Exception {
        if(e.phase!=TickEvent.Phase.END||!TransitionFlight.active||TransitionFlight.latest==null)return;
        if(!ready) {
            var mesh=Class.forName("com.yourname.radaraddon.dhground.client.DhGroundMesh");
            draws=mesh.getDeclaredField("lastPartDraws");draws.setAccessible(true);
            applies=mesh.getDeclaredField("lastShaderApplies");applies.setAccessible(true);
            try {culled=mesh.getDeclaredField("culledParts");culled.setAccessible(true);}catch(NoSuchFieldException old){}
            var comp=Class.forName("com.yourname.radaraddon.dhground.client.DhGroundComposite");
            status=comp.getDeclaredMethod("status");status.setAccessible(true);
            long handle=org.lwjgl.glfw.GLFW.glfwGetCurrentContext();
            org.lwjgl.glfw.GLFW.glfwSetWindowAttrib(handle,org.lwjgl.glfw.GLFW.GLFW_DECORATED,org.lwjgl.glfw.GLFW.GLFW_FALSE);
            org.lwjgl.glfw.GLFW.glfwSetWindowSize(handle,2560,1600);
            org.lwjgl.glfw.GLFW.glfwSetWindowPos(handle,0,0);
            var cloud=Class.forName("com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer");
            width=cloud.getDeclaredField("width");width.setAccessible(true);
            height=cloud.getDeclaredField("height");height.setAccessible(true);
            cloudWidth=cloud.getDeclaredField("halfWidth");cloudWidth.setAccessible(true);
            cloudHeight=cloud.getDeclaredField("halfHeight");cloudHeight.setAccessible(true);
            ready=true;
        }
        int phase=TransitionFlight.latest.phase();
        if(phase<1||phase>8)return;
        int w=width.getInt(null),h=height.getInt(null);
        if(frames==0){actualWidth=w;actualHeight=h;historyWidth=cloudWidth.getInt(null);historyHeight=cloudHeight.getInt(null);}
        else if(w!=actualWidth||h!=actualHeight)changedSize++;
        frames++;sumDraws+=draws.getInt(null);sumApplies+=applies.getInt(null);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void end(TickEvent.ClientTickEvent e)throws Exception {
        if(e.phase!=TickEvent.Phase.END||!TransitionFlight.done||saved||!ready)return;
        saved=true;
        Files.writeString(TransitionFlight.OUT.resolve("render-witness.txt"),"actualWidth="+actualWidth+"\nactualHeight="+actualHeight+"\nhistoryWidth="+historyWidth+"\nhistoryHeight="+historyHeight+"\nchangedSize="+changedSize+"\nframes="+frames+"\nmeanPartDraws="+sumDraws/(double)frames+"\nmeanShaderApplies="+sumApplies/(double)frames+"\nculled="+(culled==null?0:culled.getLong(null))+"\n"+status.invoke(null)+"\n");
    }
}
