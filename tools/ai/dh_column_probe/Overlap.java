import java.nio.file.*;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33C.*;

/** Link the real shader pair, then isolate the ownership branch and test it against known depth pixels. */
public class Overlap {
    static int shader(int stage, String source) {
        int shader = glCreateShader(stage);
        glShaderSource(shader, source);
        glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == 0) throw new AssertionError(glGetShaderInfoLog(shader));
        return shader;
    }

    static int link(String v, String f) {
        int program = glCreateProgram();
        glAttachShader(program, shader(GL_VERTEX_SHADER, v));
        glAttachShader(program, shader(GL_FRAGMENT_SHADER, f));
        glLinkProgram(program);
        if (glGetProgrami(program, GL_LINK_STATUS) == 0) throw new AssertionError(glGetProgramInfoLog(program));
        return program;
    }

    public static void main(String[] args) throws Exception {
        if (!glfwInit()) throw new AssertionError("GLFW");
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
        long window = glfwCreateWindow(16,16,"DH overlap",0,0);
        if (window == 0) throw new AssertionError("GL context");
        glfwMakeContextCurrent(window);
        org.lwjgl.opengl.GL.createCapabilities();
        try {
            Path dir = Path.of(args[0]);
            String f = Files.readString(dir.resolve("far_mesh.fsh"));
            link(Files.readString(dir.resolve("far_mesh.vsh")), f);
            int begin = f.indexOf("if (owners.y != 0) discard;");
            int end = f.indexOf("coarseSource = coarseSource",begin);
            int program = link("#version 150\nvoid main(){gl_Position=vec4(gl_VertexID==1?3:-1,gl_VertexID==2?3:-1,0,1);}",
                    "#version 150\nuniform sampler2D DhDepth; uniform vec2 relXZ; uniform int vanilla; out vec4 color;"
                    +"void main(){ivec4 owners=ivec4(1,vanilla,0,0); float FarDhOwnershipRadius=1024.;"
                    +"float FarPass=1.;vec4 FarDh=vec4(0,1,1./16.,1./16.);vec4 FarVanillaSquare=vec4(208,0,0,0);"
                    +f.substring(begin,end)+"color=vec4(0,1,0,1);}");
            glUseProgram(program);
            glBindVertexArray(glGenVertexArrays());
            glViewport(0,0,16,16);
            glBindTexture(GL_TEXTURE_2D,glGenTextures());
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);
            float[] samples=new float[64];
            for(int i=0;i<64;i++) samples[i]=i%2==0 ? 1f : .5f;
            glTexImage2D(GL_TEXTURE_2D,0,GL_R32F,8,8,0,GL_RED,GL_FLOAT,samples);
            int[] rgba=new int[256];
            for(int test=0;test<3;test++){
                glUniform2f(glGetUniformLocation(program,"relXZ"),test==2?700:185,0);
                glUniform1i(glGetUniformLocation(program,"vanilla"),test==1?1:0);
                glClearColor(0,0,1,1); glClear(GL_COLOR_BUFFER_BIT);
                glDrawArrays(GL_TRIANGLES,0,3);
                glReadPixels(0,0,16,16,GL_RGBA,GL_UNSIGNED_BYTE,rgba);
                assert glGetError()==GL_NO_ERROR;
                for(int i=0;i<256;i++) assert rgba[i]==(test==0 && i%4<2 ? 0xff00ff00 : 0xffff0000):test+" pixel "+i;
            }
            int roof = link("#version 150\nvoid main(){gl_Position=vec4(gl_VertexID==1?3:-1,gl_VertexID==2?3:-1,0,1);}",
                    "#version 150\nuniform float FarObject;uniform int FarPreviewMask;out vec4 color;"
                    +"void main(){ivec2 worldCell=ivec2(gl_FragCoord.xy)/4-ivec2(4);"
                    +f.substring(f.indexOf("if (FarObject > 1.5)"), f.indexOf("bool coarseSource = false;"))
                    +"color=vec4(0,1,0,1);}");
            glUseProgram(roof);
            for(int mask:new int[]{65535,65534,0x8001,0,-1}){
                glUniform1f(glGetUniformLocation(roof,"FarObject"),mask<0?1:2);
                glUniform1i(glGetUniformLocation(roof,"FarPreviewMask"),Math.max(mask,0));
                glClear(GL_COLOR_BUFFER_BIT);
                glDrawArrays(GL_TRIANGLES,0,3);
                glReadPixels(0,0,16,16,GL_RGBA,GL_UNSIGNED_BYTE,rgba);
                for(int i=0;i<256;i++){
                    boolean show=(mask&(1<<((i%16/4)*4+i/64)))!=0;
                    assert rgba[i]==(show?0xff00ff00:0xffff0000):"handoff "+mask+"/"+i;
                }
            }
            System.out.println("PASS preview mask, partial and complete handoff at negative coordinates");
            System.out.println("PASS far_mesh link, 128 missing pixels filled, 128 DH pixels preserved, vanilla and distant cases preserved");
        } finally { glfwDestroyWindow(window); glfwTerminate(); }
    }
}
