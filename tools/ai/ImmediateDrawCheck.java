import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.client.perf.LargeQuadDraw;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import java.lang.invoke.MethodHandles;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.joml.Matrix4f;
import java.io.File;
import java.nio.ByteBuffer;
import java.util.Optional;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL45.*;

/** Standalone hidden context, with the local client resource archive as the sole argument. */
public class ImmediateDrawCheck {
    private static void set(String name,Object value) throws ReflectiveOperationException {
        var field=ShaderPipelineCompat.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null,value);
    }

    // Exercise both skip gates without loading an external shader pack.
    private static void checkExternalPasses() throws ReflectiveOperationException {
        set("irisKnown",true);
        set("irisLoaded",true);
        set("apiKnown",true);
        int vao=glGenVertexArrays(), vbo=glGenBuffers();
        VertexBuffer.unbind();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER,vbo);
        for (boolean shadow : new boolean[]{false,true}) {
            set("isPackInUse", MethodHandles.constant(boolean.class,!shadow));
            set("isShadowPass", MethodHandles.constant(boolean.class,shadow));
            for (int i=0;i<48;i++) {
                var input=batch(i);
                if (LargeQuadDraw.tryDraw(input)) throw new AssertionError("unexpected custom draw");
                input.release();
                if (glGetInteger(GL_VERTEX_ARRAY_BINDING)!=vao || glGetInteger(GL_ARRAY_BUFFER_BINDING)!=vbo)
                    throw new AssertionError("external bindings changed");
            }
        }
        glDeleteVertexArrays(vao);
        glDeleteBuffers(vbo);
        if (glGetError()!=0) throw new AssertionError("GL error");
        System.out.println("PASS pack and shadow gate simulation: 96 skips, external VAO/VBO unchanged");
    }

    static final int SIZE=64;
    static BufferBuilder.RenderedBuffer batch(int i) {
        BufferBuilder b = new BufferBuilder(96);
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        double x = (i % 5) * 0.0625;
        b.vertex(x-.625, -.75, 0).color(254, i, 39, 255).endVertex();
        b.vertex(x+.625, -.75, 0).color(143, i, 39, 255).endVertex();
        b.vertex(x+.625, .75, 0).color(122, i, 39, 255).endVertex();
        b.vertex(x-.625, .75, 0).color(121, i, 39, 255).endVertex();
        return b.end();
    }

    static ByteBuffer read() {
        ByteBuffer dst=ByteBuffer.allocateDirect(SIZE*SIZE*4);
        glReadPixels(0,0,SIZE,SIZE,GL_RGBA,GL_UNSIGNED_BYTE,dst);
        if (glGetError()!=0 || dst.getInt((SIZE*SIZE/2+SIZE/2)*4)==0) throw new AssertionError("blank/error");
        glClear(GL_COLOR_BUFFER_BIT);
        return dst;
    }

    public static void main(String[] args) throws Exception {
        if(!glfwInit())throw new Error();
        glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE);
        long w=glfwCreateWindow(SIZE,SIZE,"isolation",0,0);
        if(w==0) throw new AssertionError();
        glfwMakeContextCurrent(w);
        org.lwjgl.opengl.GL.createCapabilities();
        RenderSystem.initRenderThread();
        RenderSystem.setProjectionMatrix(new Matrix4f(),VertexSorting.DISTANCE_TO_ORIGIN);
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setShaderColor(1,1,1,1);
        glViewport(0,0,SIZE,SIZE);
        glClear(GL_COLOR_BUFFER_BIT);
        try(FilePackResources pack = new FilePackResources("client", new File(args[0]),false)) {
            ResourceProvider provider=id->Optional.ofNullable(pack.getResource(PackType.CLIENT_RESOURCES,id)).map(s -> new Resource(pack,s));
            try(ShaderInstance shader = new ShaderInstance(provider,"position_color",DefaultVertexFormat.POSITION_COLOR)) {
                RenderSystem.setShader(()->shader);
                int mapped=0;
                for (int i=1;i<=120;i++) {
                    BufferUploader.drawWithShader(batch(i));
                    ByteBuffer expected=read();
                    var input=batch(i);
                    boolean streamed=LargeQuadDraw.tryDraw(input);
                    if (streamed) {
                        mapped++;
                        if (glGetInteger(GL_VERTEX_ARRAY_BINDING)!=0 || glGetInteger(GL_ARRAY_BUFFER_BINDING)!=0) throw new AssertionError("bindings");
                    } else {
                        BufferUploader.drawWithShader(input);
                        LargeQuadDraw.finishBaseline(input);
                    }
                    if (!expected.equals(read())) throw new AssertionError("raster at "+i);
                }
                if (mapped==0 || mapped==120)throw new AssertionError("mapped count "+mapped);
                System.out.println("PASS 120 immediate draws vs original, mapped="+mapped+", exact RGBA and clean VAO/VBO, same-layout rebind");
                checkExternalPasses();
                LargeQuadDraw.shutdown(null);
            }
        } finally {glfwDestroyWindow(w);glfwTerminate();}
    }
}
