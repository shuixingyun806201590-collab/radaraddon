package haihou.frame.continuity;

import io.homo.superresolution.common.presentation.window.PresentationWindowState;
import io.homo.superresolution.core.graphics.impl.texture.ITexture;
import io.homo.superresolution.core.graphics.impl.texture.TextureFormat;
import org.lwjgl.opengl.GL;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL43.*;

/** Run standalone with -ea and the pinned dependencies. Uses a hidden test context. */
public final class CaptureGlChecks {
    private static Field field(String name) throws ReflectiveOperationException {
        var f = NativeInputs.class.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static ITexture image(int w, int h, int format) {
        int tex = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, tex);
        glTexStorage2D(GL_TEXTURE_2D, 1, format, w, h);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        return (ITexture) Proxy.newProxyInstance(ITexture.class.getClassLoader(), new Class<?>[]{ITexture.class},
                (p, m, args) -> switch (m.getName()) {
                    case "getWidth" -> w;
                    case "getHeight" -> h;
                    case "handle" -> (long) tex;
                    default -> throw new AssertionError(m.getName());
                });
    }

    private static void verify(int w, int h) throws Exception {
        field("w").setInt(null, w);
        field("h").setInt(null, h);
        var z = CaptureInput.of("depth",TextureFormat.R32F,w,h);
        var v = CaptureInput.of("motion",TextureFormat.RG16F,w,h);
        field("depth").set(null,z);
        field("motion").set(null,v);
        ITexture depth = image(w,h,GL_R32F);
        ITexture motion = image(w,h,GL_RG16F);
        int source = (int) image(w,h,GL_R32F).handle();
        float[] pattern = new float[w*h];
        for (int i=0;i<pattern.length;i++) pattern[i] = (float)i/pattern.length;
        glTexSubImage2D(GL_TEXTURE_2D,0,0,0,w,h,GL_RED,GL_FLOAT,pattern);
        field("source").setInt(null,source);
        float[] matrix = (float[])field("matrix").get(null);
        new org.joml.Matrix4f().translation(.5f,.25f,0).get(matrix);
        field("writes").setInt(null,0);
        glActiveTexture(GL_TEXTURE3);
        NativeInputs.flip(z,depth);
        NativeInputs.flipMotion(v,motion);
        assert glGetInteger(GL_ACTIVE_TEXTURE)==GL_TEXTURE3;
        assert glGetInteger(GL_CURRENT_PROGRAM)==0;
        assert field("writes").getInt(null)==3;
        assert glGetError()==GL_NO_ERROR;
        glMemoryBarrier(GL_TEXTURE_UPDATE_BARRIER_BIT);
        glActiveTexture(GL_TEXTURE0);
        assert glGetInteger(GL_TEXTURE_BINDING_2D)==source;
        float[] copy = new float[w*h], velocity = new float[2*w*h];
        glBindTexture(GL_TEXTURE_2D,(int)depth.handle());
        glGetTexImage(GL_TEXTURE_2D,0,GL_RED,GL_FLOAT,copy);
        glBindTexture(GL_TEXTURE_2D,(int)motion.handle());
        glGetTexImage(GL_TEXTURE_2D,0,GL_RG,GL_FLOAT,velocity);
        for (int y=0;y<h;y++) for (int x=0;x<w;x++) {
            int i=y*w+x;
            assert copy[i]==pattern[(h-1-y)*w+x];
            assert Math.abs(velocity[i*2]-.25f)<.001;
            assert Math.abs(velocity[i*2+1]+.125f)<.001;
        }
        glDeleteTextures(new int[]{source,(int)depth.handle(),(int)motion.handle()});
        assert glGetError()==GL_NO_ERROR;
    }

    public static void main(String[] args) throws Exception {
        if (!CaptureGlChecks.class.desiredAssertionStatus()) throw new IllegalStateException("Use -ea");
        if (!glfwInit()) throw new IllegalStateException("GLFW init");
        try {
            glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,4);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,3);
            long display=glfwCreateWindow(32,32,"Hidden display",0,0);
            long window=glfwCreateWindow(32,32,"Capture test",0,0);
            if (window==0 || display==0) throw new IllegalStateException("GL context");
            PresentationWindowState.attachPresentation(display);
            PresentationWindowState.attachRender(window);
            glfwMakeContextCurrent(window);
            GL.createCapabilities();
            NativeInputs.enable();
            int program=field("program").getInt(null), copyProgram=field("copyProgram").getInt(null);
            assert glIsProgram(program) && glIsProgram(copyProgram);
            verify(17,31);
            for(int cut=0;cut<128;cut++){
                NativeInputs.resetHistory();
                NativeInputs.warmup();
                assert field("program").getInt(null)==program;
                assert field("copyProgram").getInt(null)==copyProgram;
            }
            verify(320,191);
            NativeInputs.release();
            assert !glIsProgram(program) && !glIsProgram(copyProgram);
            assert glGetError()==GL_NO_ERROR;
            System.out.println("PASS "+glGetString(GL_RENDERER)+" direct depth and motion, 128 cuts, resize, shutdown");
        } finally {
            glfwTerminate();
        }
    }
}
