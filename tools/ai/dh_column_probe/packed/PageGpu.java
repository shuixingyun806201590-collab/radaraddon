package com.yourname.radaraddon.dhground.client;

import java.nio.ByteBuffer;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33C.*;

/** Paired untextured preview. Same transforms, light, depth, AO and tint on both paths. */
final class PageGpu implements AutoCloseable {
    private static final String PLAIN="""
        layout(location=0) in vec3 position;
        layout(location=1) in vec4 tint;
        layout(location=2) in vec2 flags;
        layout(location=3) in vec3 normal;
        layout(location=4) in ivec2 light;
        void main(){ emitVertex(position,tint,flags,normal,light.x); }
        """;
    private static final String PULL="""
        uniform usamplerBuffer quads;
        void main(){
            uvec4 d=texelFetch(quads,gl_VertexID>>2);
            int a=int(d.x>>28u), corner=gl_VertexID&3;
            if((a==1||a==3||a==4) && (corner&1)!=0)corner=4-corner;
            bool flipU=corner==1||corner==2, flipV=corner>=2;
            float u=float((d.x>>(flipU?7u:0u))&127u);
            float q=float((d.x>>(flipV?21u:14u))&127u);
            float y=float(flipV? int(d.y)>>16 : (int(d.y)<<16)>>16);
            vec3 p=a<2?vec3(q,y,u):vec3(u,y,q);
            vec3 n=vec3(0.0);n[a>>1]=(a&1)==0?-1.:1.;
            int kind=int((d.z>>24u)&15u);
            vec4 c=vec4((d.z>>16u)&255u,(d.z>>8u)&255u,d.z&255u,kind==4?64u:255u)/255.;
            emitVertex(p,c,vec2(kind==5?1.:0.,float(d.z>>28u)/15.),n,int(d.w));
        }
        """;
    private static final String VS="""
        #version 330 core
        uniform vec4 camera;
        uniform int tilt;
        out vec4 color;
        void emitVertex(vec3 p,vec4 c,vec2 flags,vec3 n,int light){
            vec2 xy=(p.xz-camera.xy)*camera.z;
            if(tilt==1)xy.y=xy.y*.71+(p.y-72.)*camera.z*.52;
            gl_Position=vec4(xy, -p.y/1024.,1.);
            if(tilt==2){color=c;return;}
            float sun=max(float(light&15),float((light>>4)&15))/15.;
            float shade=(dot(n,vec3(.18,.35,.12))+.62)*(.30+sun*.70)*(.5+flags.y*.5);
            color=vec4(c.rgb*mix(shade,1.,flags.x),c.a);
        }
        """;
    private static final String FS="""
        #version 330 core
        in vec4 color;
        out vec4 pixel;
        void main(){ pixel=floor(color*255.+.5)/255.; }
        """;
    private static int shader(int type,String source){
        int s=glCreateShader(type);
        glShaderSource(s,source);glCompileShader(s);
        if(glGetShaderi(s,GL_COMPILE_STATUS)==GL_FALSE)throw new AssertionError(glGetShaderInfoLog(s));
        return s;
    }
    private static int program(String source) {
        int p=glCreateProgram();
        glAttachShader(p,shader(GL_VERTEX_SHADER,VS+source));
        glAttachShader(p,shader(GL_FRAGMENT_SHADER,FS));
        glLinkProgram(p);
        if(glGetProgrami(p,GL_LINK_STATUS)==GL_FALSE)throw new AssertionError(glGetProgramInfoLog(p));
        return p;
    }
    private final long window;
    private final int ordinary,pull,vao,tex,vbo,indices;
    private int w,h;
    PageGpu(){
        if(!glfwInit())throw new AssertionError("GLFW");
        glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE);
        glfwWindowHint(GLFW_SAMPLES,0);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,3);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,3);
        window=glfwCreateWindow(1280,720,"Offscreen page comparison",0,0);
        if(window==0)throw new AssertionError("GL");
        glfwMakeContextCurrent(window);org.lwjgl.opengl.GL.createCapabilities();
        System.out.println("device "+glGetString(GL_RENDERER)+" GL "+glGetString(GL_VERSION));
        glEnable(GL_DEPTH_TEST);glDisable(GL_DITHER);
        glClearColor(0,0,0,0);
        ordinary=program(PLAIN);pull=program(PULL);
        vao=glGenVertexArrays();glBindVertexArray(vao);
        tex=glGenTextures();glBindTexture(GL_TEXTURE_BUFFER,tex);
        vbo=glGenBuffers();
        indices=glGenBuffers();glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,indices);
        int[] idx=new int[PackedPage.LIMIT*6];
        for(int f=0;f<PackedPage.LIMIT;f++){
            int k=f*6,u=f*4;
            idx[k]=u;idx[k+1]=u+1;idx[k+2]=u+2;
            idx[k+3]=u;idx[k+4]=u+2;idx[k+5]=u+3;
        }
        glBufferData(GL_ELEMENT_ARRAY_BUFFER,idx,GL_STATIC_DRAW);
        check();
    }
    void restoreVao(){glBindVertexArray(vao);}
    void begin(boolean packed,int tilt,int width,int height){
        int p=packed?pull:ordinary;
        restoreVao();glUseProgram(p);w=width;h=height;
        glViewport(0,0,w,h);
        glUniform1i(glGetUniformLocation(p,"tilt"),tilt);
        glClear(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);
        if(packed)for(int i=0;i<5;i++)glDisableVertexAttribArray(i);
    }
    void position(boolean packed,float cx,float cz,float scale){
        int p=packed?pull:ordinary;
        glUniform4f(glGetUniformLocation(p,"camera"),cx,cz,scale,0);
    }
    void draw(boolean packed,ByteBuffer data){
        if(!data.hasRemaining())return;
        glBindBuffer(GL_ARRAY_BUFFER,vbo);
        glBufferData(GL_ARRAY_BUFFER,data,GL_STREAM_DRAW);
        drawBuffer(packed,vbo,data.remaining());
    }
    void drawBuffer(boolean packed,int id,int bytes){
        if(packed){
            glTexBuffer(GL_TEXTURE_BUFFER,GL_RGBA32UI,id);
            glDrawElements(GL_TRIANGLES,6*(bytes/16),GL_UNSIGNED_INT,0L);
        }else{
            bindPlain(id);
            glDrawArrays(GL_TRIANGLES,0,bytes/32);
        }
    }
    static void bindPlain(int id){
            glBindBuffer(GL_ARRAY_BUFFER,id);
            for(int i=0;i<5;i++)glEnableVertexAttribArray(i);
            glVertexAttribPointer(0,3,GL_FLOAT,false,32,0L);
            glVertexAttribPointer(1,4,GL_UNSIGNED_BYTE,true,32,20L);
            glVertexAttribPointer(2,2,GL_FLOAT,false,32,12L);
            glVertexAttribPointer(3,3,GL_BYTE,true,32,24L);
            glVertexAttribIPointer(4,2,GL_SHORT,32,28L);
    }
    void simple(boolean packed,int tilt){begin(packed,tilt,256,256);position(packed,32,32,1f/32);}
    int[] pixels(){
        int[] buf=new int[w*h];glReadPixels(0,0,w,h,GL_RGBA,GL_UNSIGNED_BYTE,buf);check();
        return buf;
    }
    static void check(){int e=glGetError();if(e!=0)throw new AssertionError("GL "+e);}
    @Override public void close(){glfwDestroyWindow(window);glfwTerminate();}
}
