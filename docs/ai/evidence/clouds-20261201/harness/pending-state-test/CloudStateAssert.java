package hsebench;

import java.nio.IntBuffer;
import java.nio.file.*;
import java.util.Arrays;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.BufferUtils;
import static org.lwjgl.opengl.GL33C.*;

/** Diagnostic only: compare actual game GL state across the cloud handler. */
@Mod.EventBusSubscriber(modid="hsebenchprobe",value=Dist.CLIENT)
public final class CloudStateAssert {
    private static final int[] before=new int[40], after=new int[40];
    private static final IntBuffer viewport=BufferUtils.createIntBuffer(4);
    private static long checks, failures;
    private static String first="none";
    private static boolean saved;
    private static void snapshot(int[] out) {
        int i=0;
        out[i++]=glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        out[i++]=glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        out[i++]=glGetInteger(GL_CURRENT_PROGRAM);
        out[i++]=glGetInteger(GL_VERTEX_ARRAY_BINDING);
        int active=glGetInteger(GL_ACTIVE_TEXTURE);out[i++]=active;
        glGetIntegerv(GL_VIEWPORT,viewport);
        for(int j=0;j<4;j++)out[i++]=viewport.get(j);
        for(int cap:new int[]{GL_DEPTH_TEST,GL_BLEND,GL_CULL_FACE,GL_SCISSOR_TEST})out[i++]=glIsEnabled(cap)?1:0;
        out[i++]=glGetBoolean(GL_DEPTH_WRITEMASK)?1:0;
        for(int key:new int[]{GL_BLEND_SRC_RGB,GL_BLEND_DST_RGB,GL_BLEND_SRC_ALPHA,GL_BLEND_DST_ALPHA,GL_BLEND_EQUATION_RGB,GL_BLEND_EQUATION_ALPHA})out[i++]=glGetInteger(key);
        for(int unit=0;unit<6;unit++){
            glActiveTexture(GL_TEXTURE0+unit);
            out[i++]=glGetInteger(GL_TEXTURE_BINDING_2D);
            out[i++]=glGetInteger(GL_TEXTURE_BINDING_3D);
            out[i++]=glGetInteger(GL_SAMPLER_BINDING);
        }
        glActiveTexture(active);
    }
    public static void begin(){snapshot(before);}
    public static void end(){
        snapshot(after);checks++;
        if(!Arrays.equals(before,after)){
            failures++;
            if(first.equals("none"))first="before="+Arrays.toString(before)+" after="+Arrays.toString(after);
        }
    }
    @SubscribeEvent public static void frame(TickEvent.RenderTickEvent event){
        if(event.phase!=TickEvent.Phase.END||!TransitionFlight.done||saved)return;
        try{
            Files.writeString(Path.of(System.getProperty("transition.out"),"cloud-gl-state-proof.txt"),"checks="+checks+" failures="+failures+" first="+first+"\n");saved=true;
        }catch(Exception e){throw new RuntimeException(e);}
    }
}
