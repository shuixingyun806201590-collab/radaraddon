// Java 17 + lwjgl, lwjgl-glfw, lwjgl-opengl (3.3.1 and matching natives).
// From the repository root, compile with the three jars, then run LightProbe.
// Uses one invisible GL context and a 64x1 RGBA32F readback. No game or saves.
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import static org.lwjgl.glfw.GLFW.*;
import org.lwjgl.opengl.GL;
import static org.lwjgl.opengl.GL43C.*;

public final class LightProbe {
    static final Path ROOT = Path.of("src/main/resources/assets/radaraddon/shaders/cloud");
    static String source(String file) throws IOException {
        StringBuilder text = new StringBuilder();
        for (String line : Files.readAllLines(ROOT.resolve(file))) {
            if (line.strip().startsWith("#include ")) text.append(source(line.split("\"")[1]));
            else text.append(line).append('\n');
        }
        return text.toString();
    }

    static void check(boolean valid,String label) {
        if (!valid) throw new AssertionError(label);
    }

    static void attach(int program, int stage, String code) {
        int s=glCreateShader(stage);
        glShaderSource(s,code);
        glCompileShader(s);
        check(glGetShaderi(s,GL_COMPILE_STATUS)!=0,glGetShaderInfoLog(s));
        glAttachShader(program,s);
        glDeleteShader(s);
    }

    static int program(String code, boolean compute) throws IOException {
        int p=glCreateProgram();
        if (compute) attach(p,GL_COMPUTE_SHADER,code);
        else {
            attach(p,GL_VERTEX_SHADER,source("cumulus.vert"));
            attach(p,GL_FRAGMENT_SHADER,code);
        }
        glLinkProgram(p);
        check(glGetProgrami(p,GL_LINK_STATUS)!=0,glGetProgramInfoLog(p));
        return p;
    }

    // Independent of the rest of the weather scene: actual inverse + forward
    // projection, local radiance and shaft sampling against a known sunbreak.
    static final String PIXELS="""
        out vec4 result;
        void main() {
            int i=int(gl_FragCoord.x);
            vec2 axis=vec2(gl_FragCoord.x/32.0-1.0);
            float u=shadowAxis(axis).x;
            float roundtrip=shadowUv(vec2(u)).x*64.0;
            vec3 c=cloudRadiance(520.0,0.0,0.08,0.7,3.0);
            if (i==1) c=cloudRadiance(520.0,0.0,0.08,0.7,460.0);
            if (i==2) c=cloudRadiance(520.0,1.0,0.08,0.7,460.0);
            if (i==3) c=cloudRadiance(520.0,0.0,0.01,6.0,3.0);
            if (i==4) c=cloudRadiance(520.0,0.0,0.18,6.0,3.0);
            if (i==5) c=farCloudLight(vec3(0,300,0),vec4(.6,.7,0,.6),.1,.5,63000.0);
            if (i==6) c=shaftLight(vec3(0,115,0),Sun,300.0,vec4(.5,.7,0,.4))*10000.0;
            if (i==7) c=shaftLight(vec3(0,115,300),Sun,300.0,vec4(.5,.7,0,.4))*10000.0;
            if (i==8) c=shaftLight(vec3(0,115,0),Sun,10.0,vec4(.5,.7,0,.4))*10000.0;
            if (i==9) c=shaftLight(vec3(0,115,0),Sun,3200.0,vec4(.5,.7,0,.4))*10000.0;
            if (i==10) c=shaftLight(vec3(0,810,0),Sun,300.0,vec4(.5,.7,0,.4))*10000.0;
            if (i==11) c=cloudOverLitSurface(vec4(.2,.3,.4,1),vec3(0,0,-1),300.0,false).rgb;
            if (i==12) c=vec3(cloudSurfaceLight(vec3(0,0,-1),300.0));
            if (i==13) c=vec3(cloudSurfaceLight(vec3(0,0,-1),REACH));
            if (i==14 || i==15) {
                float range = i==14 ? 20000.0 : 12000.0;
                c=farCloudLight(vec3(range,300,0),vec4(.6,.7,0,.6),.1,.5,range);
            }
            if (i>=20) c=vec3(u*8192.0);
            result=vec4(c,roundtrip);
        }
        """;

    static float[] draw(int p,float sx,float sy,boolean ready) {
        glUniform3f(glGetUniformLocation(p,"Sun"),sx,sy,0f);
        glUniform1i(glGetUniformLocation(p,"GroundShadowReady"),ready?1:0);
        glDrawArrays(GL_TRIANGLES,0,3);
        float[] image=new float[64*4];
        glReadPixels(0,0,64,1,GL_RGBA,GL_FLOAT,image);
        check(glGetError()==GL_NO_ERROR,"GL error");
        for (int i=0;i<64;i++) {
            for (int j=0;j<4;j++) check(Float.isFinite(image[4*i+j]),"finite");
            check(Math.abs(image[4*i+3]-i-.5)<0.0001,"axis roundtrip "+i);
        }
        return image;
    }

    static void run() throws IOException {
        System.out.println(glGetString(GL_RENDERER));
        for (String stage:new String[]{"cumulus.frag","composite.frag","ground_shadow.frag","prefix.comp"}) {
            boolean trace=stage.equals("cumulus.frag") || stage.equals("composite.frag") || stage.equals("prefix.comp");
            int p=program(source(stage),stage.endsWith(".comp"));
            check((glGetUniformLocation(p,"GroundShadowMap")>=0)==trace, stage+" sampler liveness");
            glDeleteProgram(p);
        }
        String atlas=source("ground_shadow.frag");
        int begin=atlas.indexOf("vec2 shadowAxis(");
        int p=program("#version 330 core\n"+source("depth.glsl")+source("volume.glsl")
            +atlas.substring(begin,atlas.indexOf("void main()",begin))+PIXELS,false);
        glUseProgram(p);
        glBindVertexArray(glGenVertexArrays());
        glBindFramebuffer(GL_FRAMEBUFFER,glGenFramebuffers());
        int target=glGenTextures();
        glBindTexture(GL_TEXTURE_2D,target);
        glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA32F,64,1,0,GL_RGBA,GL_FLOAT,0L);
        glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,target,0);
        check(glCheckFramebufferStatus(GL_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE,"FBO");
        glViewport(0,0,64,1);

        float[] slit=new float[64*512];
        for (int y=0;y<512;y++) for (int x=0;x<64;x++) {
            if (y%64==31 || y%64==32) slit[y*64+x]=1f;
        }
        glActiveTexture(GL_TEXTURE8);
        glBindTexture(GL_TEXTURE_2D,glGenTextures());
        glTexImage2D(GL_TEXTURE_2D,0,GL_R16F,64,512,0,GL_RED,GL_FLOAT,slit);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
        glUniform1i(glGetUniformLocation(p,"GroundShadowMap"),8);
        glUniform2f(glGetUniformLocation(p,"GroundShadowLayout"),64,8);
        glUniform2f(glGetUniformLocation(p,"GroundShadowHeights"),51,3340);
        glUniform4f(glGetUniformLocation(p,"GroundShadowBounds"),0,0,8192,1);
        glUniform3f(glGetUniformLocation(p,"Camera"),0,115,0);
        glUniform3f(glGetUniformLocation(p,"CloudLight"),1,1,1);
        glUniform3f(glGetUniformLocation(p,"SkyLight"),.68f,.78f,.92f);
        glUniformMatrix4fv(glGetUniformLocation(p,"InverseView"),false,
            new float[]{1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1});
        float[] day=draw(p,.6f,.8f,true);
        float[] dusk=draw(p,.995f,.10f,true);
        float[] night=draw(p,.6f,-.8f,true);
        float[] disabled=draw(p,.6f,.8f,false);
        glUniform1i(glGetUniformLocation(p,"ImpulseCount"),1);
        glUniform4f(glGetUniformLocation(p,"ImpulseCenterAge[0]"),20000,300,0,.1f);
        glUniform2f(glGetUniformLocation(p,"ImpulseRadiusStrength[0]"),600,1);
        glUniform1i(glGetUniformLocation(p,"StormCount"),1);
        glUniform4f(glGetUniformLocation(p,"StormOrigin[0]"),12000,500,0,1);
        glUniform2f(glGetUniformLocation(p,"StormShape[0]"),500,0);
        float[] flash=draw(p,.6f,.8f,true);
        check(flash[56]>day[56]+.4 && flash[60]>day[60]+.2 && flash[20]==day[20],
                "20 km weather impulse, 12 km storm light, unaffected distant sample");
        glUniform1i(glGetUniformLocation(p,"ImpulseCount"),0);
        glUniform1i(glGetUniformLocation(p,"StormCount"),0);
        check(day[0]>day[4]+.12 && day[4]>day[8],"direct/core/thunder ordering");
        check(day[12]>day[16]+.02,"silver edge");
        check(dusk[0]>dusk[2]+.12 && day[0]-day[2]<.08,"warm dusk, neutral day");
        check(day[24]>.2 && day[28]==0 && day[32]==0 && day[36]==0 && day[40]==0,"local shafts");
        check(night[24]==0 && disabled[24]==0,"night and disabled");
        check(day[44]==.2f && day[45]==.3f && day[46]==.4f,"no double lighting");
        check(Math.abs(day[48]-.70f)<.0001 && disabled[48]==1 && day[52]==1,"surface and sky clipping");
        check(day[33*4]-day[32*4]==64 && day[46*4]-day[45*4]==256
                && day[60*4]-day[59*4]==512,"three ground spacings");
        for (float transmission:new float[]{0f,.25f,.50f,.95f,1f}) {
            java.util.Arrays.fill(slit,transmission);
            glTexSubImage2D(GL_TEXTURE_2D,0,0,0,64,512,GL_RED,GL_FLOAT,slit);
            check(draw(p,.6f,.8f,true)[24]==0,"uniform transmission has no shaft: "+transmission);
        }
        System.out.printf(java.util.Locale.ROOT,
            "PASS 4 shader links, 64 axial centres. day/core/thunder R %.3f %.3f %.3f, rim %.3f, dusk R/B %.3f %.3f, shaft R/100m %.4f%n",
            day[0],day[4],day[8],day[12]-day[16],dusk[0],dusk[2],day[24]*.01);
    }

    public static void main(String[] args) throws IOException {
        check(glfwInit(),"GLFW");
        glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,4);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,3);
        glfwWindowHint(GLFW_OPENGL_PROFILE,GLFW_OPENGL_CORE_PROFILE);
        long window=glfwCreateWindow(8,8,"Cloud lighting probe",0,0);
        check(window!=0,"OpenGL 4.3");
        try {
            glfwMakeContextCurrent(window);
            GL.createCapabilities();
            run();
        } finally {
            glfwDestroyWindow(window);
            glfwTerminate();
        }
    }
}
