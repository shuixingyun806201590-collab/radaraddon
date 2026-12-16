// Java 17, compile alongside LightProbe.java with LWJGL 3.3.1 core/glfw/opengl.
// From repository root: java -Dorg.lwjgl.librarypath=<natives> -cp <classes+jars> RangeProbe
// Controlled inputs, production shaders. No pack, game, world, or external target.
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Locale;
import org.lwjgl.opengl.GL;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33C.*;

public final class RangeProbe {
    private static final int WIDTH = 128;
    private static final int[] sources = new int[9];
    private static final float[] near = {1, 128, 0, 0, 0, 0, 64};
    private static final float[] far = {65536, 98304, 0, 0, 0, 0, 131072};
    private static int program, traces;
    private static int at(String name) { return glGetUniformLocation(program, name); }

    private static void init() {
        glBindVertexArray(glGenVertexArrays());
        glBindFramebuffer(GL_FRAMEBUFFER, glGenFramebuffers());
        for (int k = 0; k < 2; k++) {
            int t = glGenTextures();
            glBindTexture(GL_TEXTURE_2D,t);
            glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA32F,WIDTH,1,0,GL_RGBA,GL_FLOAT,0L);
            glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0+k,GL_TEXTURE_2D,t,0);
        }
        glDrawBuffers(new int[]{GL_COLOR_ATTACHMENT0,GL_COLOR_ATTACHMENT1});
        LightProbe.check(glCheckFramebufferStatus(GL_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE,"FBO");
        for (int k=0;k<sources.length;k++) {
            glActiveTexture(GL_TEXTURE0+k);
            int target=(k==4||k==5)?GL_TEXTURE_3D:GL_TEXTURE_2D;
            sources[k]=glGenTextures();
            glBindTexture(target,sources[k]);
            glTexParameteri(target,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
            glTexParameteri(target,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
            glTexParameteri(target,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
            glTexParameteri(target,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
            if (target==GL_TEXTURE_2D) glTexImage2D(target,0,GL_RGBA32F,1,1,0,GL_RGBA,GL_FLOAT,new float[]{1,1,1,1});
            // Rain without storms, and a shape value too low to form ordinary
            // cumulus. A nonempty sky must come from the production wet deck.
            else glTexImage3D(target,0,GL_RGBA32F,1,1,1,0,GL_RGBA,GL_FLOAT,
                    k==4?new float[]{.73f,.68f,.5f,0}:new float[]{0,0,0,0});
        }
    }

    private static void use(int p) {
        glUseProgram(program=p);
        String[] names={"SceneDepth","FarDepth","Cloud","Metadata","Noise","Shape","DhDepth","WaterCoverage","GroundShadowMap"};
        for(int k=0;k<names.length;k++) glUniform1i(at(names[k]),k);
        glUniform2f(at("FarPlanes"),near[1],far[1]);
        glUniform2f(at("DhPlanes"),near[6],far[6]);
        glUniform1i(at("HasFar"),1); glUniform1i(at("HasDh"),1);
        float a=.5f/far[0]-.5f/near[0],b=.5f/far[0]+.5f/near[0];
        glUniformMatrix4fv(at("InverseProjection"),false,new float[]{1,0,0,0,0,1,0,0,0,0,0,a,0,0,-1,b});
        glUniform3f(at("Sun"),0,1,0);
        glUniform3f(at("CloudLight"),1,1,1);
        glUniform3f(at("SkyLight"),.65f,.8f,.96f);
        glUniform1i(at("SunSamples"),5);
        glUniform1f(at("SeaLevel"),63);
        glUniform1i(at("FullResolution"),1);
        glUniform2f(at("Resolution"),1,1);
    }

    private static void view(float height,float downward) {
        float z=(float)Math.sqrt(1-downward*downward);
        glUniform3f(at("Camera"),0,height,0);
        glUniformMatrix4fv(at("InverseView"),false,new float[]{1,0,0,0, 0,z,-downward,0, 0,downward,z,0, 0,0,0,1});
    }

    // 0 means sky in this fixture. A negative value explicitly supplies the
    // zero (excluded tile) marker used by FarMesh instead of an opaque plane.
    private static void depth(int unit, float distance, int width) {
        float[] plane=new float[width];
        Arrays.fill(plane,1);
        double n=near[unit], f=far[unit];
        if(distance!=0) plane[width/2]=distance<0?0:(float)(f/(f-n)*(1-n/distance));
        glActiveTexture(GL_TEXTURE0+unit);
        glTexImage2D(GL_TEXTURE_2D,0,GL_R32F,width,1,0,GL_RED,GL_FLOAT,plane);
    }

    private static float[] pixels(int attachment,int width) {
        float[] out=new float[4*width];
        glReadBuffer(GL_COLOR_ATTACHMENT0+attachment);
        glReadPixels(0,0,width,1,GL_RGBA,GL_FLOAT,out);
        LightProbe.check(glGetError()==GL_NO_ERROR,"readback");
        for(float v:out) LightProbe.check(Float.isFinite(v),"finite");
        return out;
    }

    private static float trace(float local,float mesh,float dh,float expected,boolean visible) {
        depth(0,local,1); depth(1,mesh,1); depth(6,dh,1);
        glViewport(0,0,1,1);
        glDrawArrays(GL_TRIANGLES,0,3);
        float[] cloud=pixels(0,1), meta=pixels(1,1);
        String label="trace "+(++traces)+" "+Arrays.toString(cloud)+" "+Arrays.toString(meta);
        LightProbe.check(Math.abs(meta[1]-expected)<Math.max(.02f,expected*.00006f),label+" depth");
        if(visible) {
            // The long-range wet shelf has k=.004*d and intentional optical fade from
            // 46.5 km onwards. The 58 km case must be visible and also substantially
            // thinner than the same shelf before the fade.
            if (meta[0]>46500) LightProbe.check(cloud[3]>.005f && cloud[3]<.03f && cloud[0]>.003f,label+" far fade");
            else LightProbe.check(cloud[3]>.04f && cloud[0]>.01f,label+" hidden deck");
            LightProbe.check(meta[3]==1,label+" wet certificate");
            LightProbe.check(meta[0]>14000 && meta[0]<meta[1],label+" bad moment");
        } else {
            for(float v:cloud) LightProbe.check(v==0,label+" leak");
            LightProbe.check(meta[3]==2,label+" invalid clear certificate");
        }
        return meta[0];
    }

    private static void ranges() throws Exception {
        use(LightProbe.program(LightProbe.source("cumulus.frag"),false));
        // The whole visible deck is beyond the old cutoff, not merely its far edge.
        view(20000,1);
        float mean=trace(0,0,0,64000,true);
        trace(0,14000,0,14000,false);
        trace(0,-1,0,64000,true);
        trace(0,0,18500,18500,false);
        trace(0,18500,22000,18500,false);
        trace(0,22000,18500,18500,false);
        trace(12,22000,18500,12,false);
        trace(0,22000,20200,20200,true);
        trace(0,70000,80000,64000,true);
        view(20000,.5f);
        float oblique=trace(0,0,0,64000,true);
        LightProbe.check(Math.abs(oblique/mean-2)<.04f,"slant range");
        trace(0,37000,42000,37000,false);
        trace(0,42000,40100,40100,true);
        view(58300,1);
        float distant=trace(0,0,0,64000,true);
        LightProbe.check(distant>57000,"far fog replaced distant cloud");
        view(70000,1);
        trace(0,0,0,64000,false);
        glDeleteProgram(program);
        System.out.printf(Locale.ROOT,"%d range checks, cloud means %.1f / %.1f oblique / %.1f m%n",traces,mean,oblique,distant);
    }

    private static void silhouette() throws Exception {
        use(LightProbe.program(LightProbe.source("composite.frag"),false));
        view(20000,1);
        // Deliberately give every low-res tap an opaque white cloud behind
        // the one-pixel post. The compositor has to re-integrate only that ray.
        glActiveTexture(GL_TEXTURE3);
        glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA32F,1,1,0,GL_RGBA,GL_FLOAT,new float[]{19500,64000,0,1});
        glDrawBuffer(GL_COLOR_ATTACHMENT0);
        glViewport(0,0,9,1);
        for(int mode:new int[]{0,1}) for(int unit:new int[]{0,1,6}) {
            glUniform1i(at("RepairWaterOnly"),mode);
            for(int k:new int[]{0,1,6}) depth(k,k==unit?(unit==0?15:18500):0,9);
            glDrawArrays(GL_TRIANGLES,0,3);
            float[] out=pixels(0,9);
            for(int k=0;k<out.length;k++)
                LightProbe.check(Math.abs(out[k]-(k/4==4?0:1))<.0001f,"silhouette "+unit+" mode "+mode+" component "+k);
        }
        glDeleteProgram(program);
    }

    private static void rain() throws Exception {
        String probe="""
            out vec4 support;
            void main() {
                float s=floor(gl_FragCoord.x);
                vec4 w=vec4(.73,.68,mod(s,3.)*.5,s/127.);
                float rain=.75+mod(s,5.)*.0625;
                bool detail=mod(s,2.)==0.;
                float peak=0., total=0., dry=0.;
                for(int j=0;j<29;++j) {
                    float y=180.+140.*w.w+float(j)*24.+mod(s,24.);
                    vec3 p=vec3(45.*s,y,-22.*s);
                    peak=max(peak,frontalCloud(p,w,rain,detail));
                    dry=max(dry,frontalCloud(p,w,0.,detail));
                    total+=cloudMedium(p,w,vec2(.4,rain),detail);
                }
                support=vec4(peak,total,dry,rain);
            }
            """;
        use(LightProbe.program("#version 330 core\n"+LightProbe.source("depth.glsl")
                +LightProbe.source("volume.glsl")+probe,false));
        glViewport(0,0,WIDTH,1);
        float min=1;
        for(int k=0;k<4;k++) {
            glActiveTexture(GL_TEXTURE5);
            glTexImage3D(GL_TEXTURE_3D,0,GL_RGBA32F,1,1,1,0,GL_RGBA,GL_FLOAT,
                    new float[]{k%2,(k>>1)&1,1-k%2,1-((k>>1)&1)});
            glDrawArrays(GL_TRIANGLES,0,3);
            float[] row=pixels(0,WIDTH);
            for(int j=0;j<row.length;j+=4) {
                LightProbe.check(row[j]>.002f && row[j+1]>=row[j] && row[j+2]==0 && row[j+3]>=.75f,"rain column "+k+"/"+j);
                min=Math.min(min,row[j]);
            }
        }
        glDeleteProgram(program);
        System.out.printf(Locale.ROOT,"PASS 6 silhouette cases, %d wet columns, minimum peak %.5f, dry shelf 0%n",4*WIDTH,min);
    }

    private static void links() throws Exception {
        glDeleteProgram(LightProbe.program(LightProbe.source("resolve.frag"),false));
        String fragment=Files.readString(LightProbe.ROOT.resolve("precipitation.frag"))
                .replace("#include \"depth.glsl\"",LightProbe.source("depth.glsl"))
                .replace("#include \"shared/cloud_prefix.glsl\"",Files.readString(LightProbe.ROOT.resolve("../include/cloud_prefix.glsl")));
        int p=glCreateProgram();
        LightProbe.attach(p,GL_VERTEX_SHADER,LightProbe.source("precipitation.vert"));
        LightProbe.attach(p,GL_FRAGMENT_SHADER,fragment);
        glLinkProgram(p);
        LightProbe.check(glGetProgrami(p,GL_LINK_STATUS)!=0,glGetProgramInfoLog(p));
        glDeleteProgram(p);
    }

    public static void main(String... args) throws Exception {
        LightProbe.check(glfwInit(),"GLFW");
        glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,3);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,3);
        glfwWindowHint(GLFW_OPENGL_PROFILE,GLFW_OPENGL_CORE_PROFILE);
        long window=glfwCreateWindow(8,8,"Cloud range",0,0);
        LightProbe.check(window!=0,"GL 3.3");
        try {
            glfwMakeContextCurrent(window);
            GL.createCapabilities();
            init();
            links();
            System.out.println(glGetString(GL_RENDERER)+" linked resolve, precipitation");
            ranges();
            silhouette();
            rain();
        } finally {
            glfwDestroyWindow(window);
            glfwTerminate();
        }
    }
}
