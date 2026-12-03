package rainperf;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.nio.IntBuffer;
import org.lwjgl.opengl.*;
import static org.lwjgl.opengl.GL43.*;

/** Probe only: preserve the existing callback; scoped filter controls; never installed in the pack. */
public final class RainDriverWatch extends GLDebugMessageCallback {
    private static final AtomicInteger seen=new AtomicInteger();
    private static final AtomicInteger stacks=new AtomicInteger();
    private static final AtomicReferenceArray<String> messages=new AtomicReferenceArray<>(256);
    private static RainDriverWatch self;
    private static GLDebugMessageCallback previous;
    private static long previousAddress,previousUser;
    private static boolean wasOutput,started;
    private static String info="NOT_STARTED";
    public void invoke(int source,int type,int id,int severity,int length,long message,long user){
        if(type==GL_DEBUG_TYPE_PERFORMANCE||type==GL_DEBUG_TYPE_ERROR){
            int n=seen.getAndIncrement();if(n<messages.length())messages.set(n,"DEBUG nano="+System.nanoTime()+" source="+source+" type="+type+" id="+id+" severity="+severity+" message="+getMessage(Math.min(length,4096),message));
        }
        if(type==GL_DEBUG_TYPE_PERFORMANCE&&id==131186&&stacks.getAndIncrement()<4){
            int n=seen.getAndIncrement();if(n<messages.length()){long start=System.nanoTime();StackTraceElement[] frames=Thread.currentThread().getStackTrace();StringBuilder b=new StringBuilder("DRIVER_STACK nano="+start+" thread="+Thread.currentThread().getName()+" captureMs="+(System.nanoTime()-start)/1e6+"\n");for(int i=0;i<Math.min(frames.length,22);i++)b.append(" at ").append(frames[i]).append('\n');messages.set(n,b.toString());}
        }
        if(previous!=null)previous.invoke(source,type,id,severity,length,message,previousUser);
    }
    static void start(){
        if(!GL.getCapabilities().OpenGL43&&!GL.getCapabilities().GL_KHR_debug){info="UNSUPPORTED";return;}
        previousAddress=GL11.glGetPointer(GL_DEBUG_CALLBACK_FUNCTION);previousUser=GL11.glGetPointer(GL_DEBUG_CALLBACK_USER_PARAM);
        previous=previousAddress==0?null:GLDebugMessageCallback.create(previousAddress);wasOutput=glIsEnabled(GL_DEBUG_OUTPUT);
        self=new RainDriverWatch();glDebugMessageCallback(self,0);glEnable(GL_DEBUG_OUTPUT);
        glPushDebugGroup(GL_DEBUG_SOURCE_APPLICATION,200312,"isolated rain driver witness");
        glDebugMessageControl(GL_DONT_CARE,GL_DEBUG_TYPE_PERFORMANCE,GL_DONT_CARE,(IntBuffer)null,true);
        glDebugMessageControl(GL_DONT_CARE,GL_DEBUG_TYPE_ERROR,GL_DONT_CARE,(IntBuffer)null,true);
        started=true;info="contextFlags="+glGetInteger(GL_CONTEXT_FLAGS)+" synchronous="+glIsEnabled(GL_DEBUG_OUTPUT_SYNCHRONOUS)+" previousCallback="+(previousAddress!=0);
        glDebugMessageInsert(GL_DEBUG_SOURCE_APPLICATION,GL_DEBUG_TYPE_PERFORMANCE,200312,GL_DEBUG_SEVERITY_NOTIFICATION,"isolated callback control sample");
    }
    static String stop(){
        if(started){glPopDebugGroup();nglDebugMessageCallback(previousAddress,previousUser);if(!wasOutput)glDisable(GL_DEBUG_OUTPUT);started=false;}
        // Retain self until this disposable process exits: a driver callback may still be in flight.
        StringBuilder b=new StringBuilder("KHR_debug observational messages, not FPS acceptance; absence in a non-debug context does not disprove driver recompilation.\n"+info+" messages="+seen.get()+"\n");
        for(int i=0;i<Math.min(seen.get(),messages.length());i++){String s=messages.get(i);if(s!=null)b.append(s).append('\n');}
        return b.toString();
    }
}
