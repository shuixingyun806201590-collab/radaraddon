import static org.lwjgl.opengl.GL33C.*;
import static org.lwjgl.glfw.GLFW.*;
import org.lwjgl.opengl.GL;
import org.lwjgl.BufferUtils;
import org.joml.Matrix4f;
import java.nio.*;
import java.nio.file.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.util.*;

/** Real-driver shader QA, independent of Minecraft. No window is shown. */
public class CloudTemporalCheck {
    static final Path ROOT=Path.of("D:/CodexBuilds/radar-chunk-r1-1201/src/main/resources/assets/radaraddon");
    static final Path OUT=Path.of("D:/CodexBuilds/radar-bench-1129/cloud-temporal-1201");
    static final int W=2560,H=1600;
    static int depth,noise,shape,output,outputTex;
    static boolean realWeather;
    static final FloatBuffer MAT=BufferUtils.createFloatBuffer(16);
    static final Matrix4f PROJ=new Matrix4f().perspective((float)Math.toRadians(90),W/(float)H,.05f,65536);
    static final Matrix4f INV=new Matrix4f(PROJ).invert();
    static void bind(int unit,int kind,int tex){glActiveTexture(GL_TEXTURE0+unit);glBindTexture(kind,tex);}
    static void integer(int p,String n,int v){glUniform1i(glGetUniformLocation(p,n),v);}
    static void scalar(int p,String n,float v){glUniform1f(glGetUniformLocation(p,n),v);}
    static void pair(int p,String n,float x,float y){glUniform2f(glGetUniformLocation(p,n),x,y);}
    static void vector(int p,String n,float x,float y,float z){glUniform3f(glGetUniformLocation(p,n),x,y,z);}
    static void matrix(int p,String n,Matrix4f m){glUniformMatrix4fv(glGetUniformLocation(p,n),false,m.get(MAT));}
    static int shader(int type,String source){
        int id=glCreateShader(type);glShaderSource(id,source);glCompileShader(id);
        if(glGetShaderi(id,GL_COMPILE_STATUS)==0)throw new IllegalStateException(glGetShaderInfoLog(id));return id;
    }
    static int program(String file,boolean base,boolean storm)throws Exception{
        Path p=base?OUT.resolve("base-"+file):ROOT.resolve("shaders/cloud/"+file);
        String src=Files.readString(p);
        if(file.equals("cumulus.frag")&&!realWeather)src=src.replaceAll("(?s)vec4 weatherAt\\(vec3 p\\) \\{.*?\\n\\}","vec4 weatherAt(vec3 p) { return "+(storm?"vec4(0.85,0.4,0.95,0.5)":"vec4(0.53,0.3,0.0,0.5)")+";\n}");
        int v=shader(GL_VERTEX_SHADER,Files.readString(ROOT.resolve("shaders/cloud/cumulus.vert"))),f=shader(GL_FRAGMENT_SHADER,src),id=glCreateProgram();
        glAttachShader(id,v);glAttachShader(id,f);glLinkProgram(id);glDeleteShader(v);glDeleteShader(f);
        if(glGetProgrami(id,GL_LINK_STATUS)==0)throw new IllegalStateException(glGetProgramInfoLog(id));return id;
    }
    static int texture(int format,int comp,int w,int h,int filter){
        int t=glGenTextures();bind(0,GL_TEXTURE_2D,t);glTexImage2D(GL_TEXTURE_2D,0,format,w,h,0,comp,GL_FLOAT,(ByteBuffer)null);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,filter);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,filter);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);return t;
    }
    static int[] target(int w,int h){
        int f=glGenFramebuffers();glBindFramebuffer(GL_FRAMEBUFFER,f);
        int c=texture(GL_RGBA16F,GL_RGBA,w,h,GL_LINEAR),m=texture(GL_RGBA32F,GL_RGBA,w,h,GL_NEAREST);
        glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,c,0);glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT1,GL_TEXTURE_2D,m,0);
        glDrawBuffers(new int[]{GL_COLOR_ATTACHMENT0,GL_COLOR_ATTACHMENT1});
        if(glCheckFramebufferStatus(GL_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE)throw new IllegalStateException("FBO");return new int[]{f,c,m};
    }
    static void common(int p,int w,int h){
        bind(0,GL_TEXTURE_2D,depth);integer(p,"SceneDepth",0);integer(p,"FarDepth",0);integer(p,"HasFar",0);matrix(p,"InverseProjection",INV);pair(p,"Resolution",w,h);
    }
    static int left(int frame){return 650+frame*4;}
    static void scene(int frame,boolean occluder){
        FloatBuffer b=BufferUtils.createFloatBuffer(W*H);float z= (PROJ.m22()*-12+PROJ.m32())/12*.5f+.5f;
        for(int y=0;y<H;y++)for(int x=0;x<W;x++)b.put(occluder&&x>=left(frame)&&x<left(frame)+440&&y>=500&&y<1100?z:1);
        b.flip();bind(0,GL_TEXTURE_2D,depth);glTexSubImage2D(GL_TEXTURE_2D,0,0,0,W,H,GL_DEPTH_COMPONENT,GL_FLOAT,b);
    }
    static void save(String name,boolean occluder,int frame)throws Exception{
        FloatBuffer pixels=BufferUtils.createFloatBuffer(W*H*4);glReadBuffer(GL_COLOR_ATTACHMENT0);glReadPixels(0,0,W,H,GL_RGBA,GL_FLOAT,pixels);
        BufferedImage im=new BufferedImage(W,H,BufferedImage.TYPE_INT_RGB);float maxNear=0;long nonempty=0;
        for(int y=0;y<H;y++)for(int x=0;x<W;x++){
            int k=(y*W+x)*4;float a=pixels.get(k+3);if(!Float.isFinite(a))throw new IllegalStateException("Nonfinite alpha");if(a>.02)nonempty++;
            if(occluder&&x>=left(frame)+12&&x<left(frame)+428&&y>=512&&y<1088)maxNear=Math.max(maxNear,a);
            int rgb=0;for(int c=0;c<3;c++){float color=pixels.get(k+c)+(1-a)*(c==0?.4f:c==1?.62f:.87f);if(!Float.isFinite(color))throw new IllegalStateException("Nonfinite color");rgb=(rgb<<8)|Math.max(0,Math.min(255,Math.round(color*255)));}
            im.setRGB(x,H-1-y,rgb);
        }
        ImageIO.write(im,"png",OUT.resolve(name+".png").toFile());
        System.out.println("IMAGE "+name+" cloudPixels="+nonempty+" nearAlphaMax="+maxNear);
        if(nonempty<1000 || maxNear>.001)throw new IllegalStateException("Cloud coverage/near-depth check");
    }
    static void run(String role,String test)throws Exception{
        boolean base=role.equals("base"),storm=!test.equals("cumulus"),moving=test.equals("flight"),turn=test.equals("turn"),occluder=test.equals("occluder"),reset=test.equals("reset");
        realWeather=test.startsWith("real");
        int cw=base?W/2:960,ch=base?H/2:600;
        int march=program("cumulus.frag",base,storm),composite=program("composite.frag",base,storm),resolve=base?0:program("resolve.frag",false,storm);
        int[][] history={target(cw,ch),target(cw,ch)};int[] trace=base?null:target(cw/2,ch/2);
        Matrix4f previous=new Matrix4f(PROJ),previousInverse=new Matrix4f(previous).invert();
        float px=0,py=450,pz=0;int[] phases={0,3,1,2};int[] q=new int[96*2];glGenQueries(q);
        scene(0,false);
        for(int frame=0;frame<96;frame++){
            if(occluder)scene(frame,true);
            int k=frame&1,phase=phases[frame&3];float time=55+frame/60f;
            float x=moving?frame*3.5f:0,y=(moving||turn)?450:80,z=0;
            if(realWeather){y=1000;z=-13200-frame*3.5f;}
            if(reset&&frame>=48)x+=2000;
            float yaw=turn?(frame<48?frame*.008f:1.3f+(frame-48)*.008f):0;
            Matrix4f inverseV=new Matrix4f().rotateY(yaw).rotateX((float)Math.toRadians(realWeather?-25:8));
            Matrix4f current=new Matrix4f(PROJ).mul(new Matrix4f(inverseV).invert());
            boolean valid=frame>0&&!(reset&&frame==48)&&!(test.equals("realcut")&&frame>=48&&frame<=55);
            glQueryCounter(q[frame*2],GL_TIMESTAMP);
            glBindFramebuffer(GL_FRAMEBUFFER,base?history[k][0]:trace[0]);glViewport(0,0,base?cw:cw/2,base?ch:ch/2);glUseProgram(march);common(march,cw,ch);
            bind(2,GL_TEXTURE_3D,noise);bind(3,GL_TEXTURE_2D,history[1-k][1]);bind(4,GL_TEXTURE_2D,history[1-k][2]);bind(5,GL_TEXTURE_3D,shape);
            integer(march,"Noise",2);integer(march,"Shape",5);integer(march,"SunSamples",5);integer(march,"History",3);integer(march,"HistoryMeta",4);
            matrix(march,"InverseView",inverseV);matrix(march,"PreviousViewProjection",previous);vector(march,"Camera",x,y,z);vector(march,"CameraDelta",x-px,y-py,z-pz);
            vector(march,"Sun",.7071f,.7071f,0);vector(march,"CloudLight",1,1,1);vector(march,"SkyLight",.4f,.62f,.87f);
            scalar(march,"Time",time);scalar(march,"WindDelta",1/60f);scalar(march,"SeaLevel",63);scalar(march,"Frame",frame);scalar(march,"HistoryWeight",valid?.88f:0);
            pair(march,"SampleOffset",phase&1,phase>>1);glDrawArrays(GL_TRIANGLES,0,3);
            if(!base){
                glBindFramebuffer(GL_FRAMEBUFFER,history[k][0]);glViewport(0,0,cw,ch);glUseProgram(resolve);common(resolve,cw,ch);
                bind(2,GL_TEXTURE_2D,trace[1]);bind(3,GL_TEXTURE_2D,trace[2]);bind(4,GL_TEXTURE_2D,history[1-k][1]);bind(5,GL_TEXTURE_2D,history[1-k][2]);
                integer(resolve,"Fresh",2);integer(resolve,"FreshMeta",3);integer(resolve,"History",4);integer(resolve,"HistoryMeta",5);integer(resolve,"HistoryValid",valid?1:0);
                pair(resolve,"SampleOffset",phase&1,phase>>1);matrix(resolve,"InverseView",inverseV);matrix(resolve,"PreviousViewProjection",previous);matrix(resolve,"PreviousInverseViewProjection",previousInverse);matrix(resolve,"CurrentViewProjection",current);
                vector(resolve,"CameraDelta",x-px,y-py,z-pz);scalar(resolve,"WindDelta",1/60f);glDrawArrays(GL_TRIANGLES,0,3);
            }
            glBindFramebuffer(GL_FRAMEBUFFER,output);glViewport(0,0,W,H);glUseProgram(composite);common(composite,cw,ch);
            bind(2,GL_TEXTURE_2D,history[k][1]);bind(3,GL_TEXTURE_2D,history[k][2]);integer(composite,"Cloud",2);integer(composite,"Metadata",3);glDrawArrays(GL_TRIANGLES,0,3);
            glQueryCounter(q[frame*2+1],GL_TIMESTAMP);
            if(frame==49||frame==94||frame==95)save(role+"-"+test+"-"+frame,occluder,frame);
            if(!base && frame==95){
                glBindFramebuffer(GL_READ_FRAMEBUFFER,history[k][0]);glReadBuffer(GL_COLOR_ATTACHMENT1);
                FloatBuffer ages=BufferUtils.createFloatBuffer(cw*ch*4);glReadPixels(0,0,cw,ch,GL_RGBA,GL_FLOAT,ages);
                int reused=0;float maxAge=0;
                for(int j=0;j<cw*ch;j++){float age=ages.get(j*4+2);if(age>0)reused++;maxAge=Math.max(maxAge,age);}
                if(reused==0||maxAge>4.0f)throw new IllegalStateException("History reuse/age gate");
                System.out.println("HISTORY "+test+" reused="+reused+" total="+(cw*ch)+" maxAge="+maxAge);
            }
            px=x;py=y;pz=z;previous.set(current);previousInverse.set(current).invert();
        }
        double sum=0;for(int i=32;i<96;i++)sum+=(glGetQueryObjecti64(q[2*i+1],GL_QUERY_RESULT)-glGetQueryObjecti64(q[2*i],GL_QUERY_RESULT))/1e6;
        System.out.println("PERF "+role+" "+test+" gpuMeanMs="+sum/64+" glError="+glGetError());
        glDeleteQueries(q);glDeleteProgram(march);glDeleteProgram(composite);if(resolve!=0)glDeleteProgram(resolve);
        for(int[] t:history){glDeleteFramebuffers(t[0]);glDeleteTextures(t[1]);glDeleteTextures(t[2]);}
        if(trace!=null){glDeleteFramebuffers(trace[0]);glDeleteTextures(trace[1]);glDeleteTextures(trace[2]);}
    }
    public static void main(String[] args)throws Exception{
        glfwInit();glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE);glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,3);glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,3);glfwWindowHint(GLFW_OPENGL_PROFILE,GLFW_OPENGL_CORE_PROFILE);
        long window=glfwCreateWindow(W,H,"Cloud temporal shader QA",0,0);if(window==0)throw new IllegalStateException("Window");glfwMakeContextCurrent(window);GL.createCapabilities();glBindVertexArray(glGenVertexArrays());
        depth=texture(GL_DEPTH_COMPONENT24,GL_DEPTH_COMPONENT,W,H,GL_NEAREST);
        ByteBuffer bytes=BufferUtils.createByteBuffer(32*32*32*4);int random=0x61c88647;while(bytes.hasRemaining()){random^=random<<13;random^=random>>>17;random^=random<<5;bytes.put((byte)(random>>>24));}bytes.flip();noise=glGenTextures();bind(2,GL_TEXTURE_3D,noise);glTexImage3D(GL_TEXTURE_3D,0,GL_RGBA8,32,32,32,0,GL_RGBA,GL_UNSIGNED_BYTE,bytes);glTexParameteri(GL_TEXTURE_3D,GL_TEXTURE_MIN_FILTER,GL_LINEAR);glTexParameteri(GL_TEXTURE_3D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
        byte[] data=Files.readAllBytes(ROOT.resolve("clouds/shape128.rgba8"));ByteBuffer field=BufferUtils.createByteBuffer(data.length).put(data);field.flip();shape=glGenTextures();bind(5,GL_TEXTURE_3D,shape);glTexImage3D(GL_TEXTURE_3D,0,GL_RGBA8,128,128,128,0,GL_RGBA,GL_UNSIGNED_BYTE,field);glTexParameteri(GL_TEXTURE_3D,GL_TEXTURE_MIN_FILTER,GL_LINEAR_MIPMAP_LINEAR);glTexParameteri(GL_TEXTURE_3D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);glGenerateMipmap(GL_TEXTURE_3D);
        output=glGenFramebuffers();glBindFramebuffer(GL_FRAMEBUFFER,output);outputTex=texture(GL_RGBA16F,GL_RGBA,W,H,GL_NEAREST);glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,outputTex,0);glDrawBuffer(GL_COLOR_ATTACHMENT0);
        System.out.println("GPU "+glGetString(GL_RENDERER));
        for(String test:args.length>0?args:new String[]{"cumulus","storm","flight","turn","occluder","reset"})for(String role:new String[]{"base","candidate"})run(role,test);
        glfwDestroyWindow(window);glfwTerminate();
    }
}
