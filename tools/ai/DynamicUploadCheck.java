import java.nio.*;
import java.util.*;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL45.*;
import com.yourname.radaraddon.client.perf.DynamicVertexUpload;
class DynamicUploadCheck {
 static boolean tracks;
 static final ByteBuffer data=ByteBuffer.allocateDirect(4<<20);
 static int shader(int type,String src){int s=glCreateShader(type);glShaderSource(s,"#version 330 core\n"+src);glCompileShader(s);if(glGetShaderi(s,GL_COMPILE_STATUS)==0)throw new Error(glGetShaderInfoLog(s));return s;}
 static long trial(int m,int bytes,int count){
  int b=glGenBuffers(); glBindBuffer(GL_ARRAY_BUFFER,b);glBufferData(GL_ARRAY_BUFFER,bytes,GL_DYNAMIC_DRAW);
  glVertexAttribPointer(0,4,GL_FLOAT,false,16,0L);glEnableVertexAttribArray(0);
  glFinish();long start=System.nanoTime();
  for(int i=0;i<count;i++){
   int size=tracks ? bytes/(m+1) : bytes-((i*17)%13)*bytes/32;
   data.limit(size);data.putInt(8,i);
   if((!tracks && m==0) || !DynamicVertexUpload.tryUpload(b,GL_ARRAY_BUFFER,data,GL_DYNAMIC_DRAW))
    glBufferData(GL_ARRAY_BUFFER,data,GL_DYNAMIC_DRAW);
   glDrawArrays(GL_TRIANGLES,0,size/16);
  }
  glFinish();long end=System.nanoTime();int err=glGetError();if(err!=0)throw new Error("err="+err);
  glDeleteBuffers(b);
  return (end-start)/count;
 }
 public static void main(String[]args){
  if(!glfwInit())throw new Error();glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE);long win=glfwCreateWindow(32,32,"isolated",0,0);if(win==0)throw new Error();glfwMakeContextCurrent(win);org.lwjgl.opengl.GL.createCapabilities();System.out.println(glGetString(GL_RENDERER));
  int buffer=glGenBuffers();
  glBindBuffer(GL_ARRAY_BUFFER,buffer);
  if(args.length>0 && args[0].equals("--fallback")){
   if(DynamicVertexUpload.lane(GL_ARRAY_BUFFER,data,GL_DYNAMIC_DRAW)!=null ||
      DynamicVertexUpload.tryUpload(buffer,GL_ARRAY_BUFFER,data,GL_DYNAMIC_DRAW))throw new AssertionError("fast path active");
   glBufferData(GL_ARRAY_BUFFER,data,GL_DYNAMIC_DRAW);
   if(glGetBufferParameteri(GL_ARRAY_BUFFER,GL_BUFFER_SIZE)!=data.remaining() || glGetError()!=0)throw new AssertionError();
   System.out.println("Fallback passed, OpenGL45="+org.lwjgl.opengl.GL.getCapabilities().OpenGL45);
   glDeleteBuffers(buffer);glfwDestroyWindow(win);glfwTerminate();return;
  }
  for(int usage:new int[]{GL_DYNAMIC_DRAW,GL_STATIC_DRAW}) for(int n:new int[]{0,63,64,128,2048,32768,262144,1048580,524288,262143}){
   data.clear().limit(n+12).position(12);
   for(int i=0;i<n;i++)data.put(i+12,(byte)(i*17+n));
   if(DynamicVertexUpload.tryUpload(buffer,GL_ARRAY_BUFFER,data,GL_STREAM_DRAW))throw new AssertionError();
   boolean hit=DynamicVertexUpload.tryUpload(buffer,GL_ARRAY_BUFFER,data,usage);
   if(hit!=(n>=64))throw new AssertionError("Unexpected selection "+n);
   if(!hit)continue;
   ByteBuffer read=ByteBuffer.allocateDirect(n);
   glGetBufferSubData(GL_ARRAY_BUFFER,0,read);
   if(!read.equals(data)||data.position()!=12||glGetInteger(GL_ARRAY_BUFFER_BINDING)!=buffer
     ||glGetBufferParameteri(GL_ARRAY_BUFFER,GL_BUFFER_SIZE)!=n
     ||glGetBufferParameteri(GL_ARRAY_BUFFER,GL_BUFFER_USAGE)!=usage
     ||glGetError()!=0)throw new AssertionError("Bad storage "+n);
  }
  for(int usage:new int[]{GL_DYNAMIC_DRAW,GL_STATIC_DRAW}){
   data.clear().position(12).limit(65548);
   var lane=DynamicVertexUpload.lane(GL_ARRAY_BUFFER,data,usage);
   int named=0;
   for(int i=0;i<160;i++){
    data.putInt(12,i);
    boolean trial=lane.choose();
    long start=System.nanoTime();
    if(trial){
     if(!DynamicVertexUpload.tryUpload(buffer,GL_ARRAY_BUFFER,data,usage))throw new AssertionError();
     named++;
    }else glBufferData(GL_ARRAY_BUFFER,data,usage);
    lane.record(trial,data.remaining(),System.nanoTime()-start);
    if(glGetNamedBufferParameteri(buffer,GL_BUFFER_SIZE)!=65536)throw new AssertionError();
    ByteBuffer copy=ByteBuffer.allocateDirect(65536);
    glGetNamedBufferSubData(buffer,0,copy);
    if(!copy.equals(data)||glGetError()!=0)throw new AssertionError("adaptive bytes "+i);
   }
   if(named<9||named>151)throw new AssertionError();
   System.out.println("adaptive readback passed: "+named+"/160 named");
  }
  data.clear();
  glDeleteBuffers(buffer);
  for (int missing : new int[]{0,-1}) {
   if(DynamicVertexUpload.tryUpload(missing,GL_ARRAY_BUFFER,data,GL_DYNAMIC_DRAW))throw new AssertionError();
  }
  System.out.println("Readback and guards passed. Median ns per upload + draw, bound vs selected");
  glBindVertexArray(glGenVertexArrays());int p=glCreateProgram();glAttachShader(p,shader(GL_VERTEX_SHADER,"layout(location=0) in vec4 v;void main(){gl_Position=v;}"));glAttachShader(p,shader(GL_FRAGMENT_SHADER,"out vec4 col;void main(){col=vec4(1);}"));glLinkProgram(p);glUseProgram(p);
  glEnable(GL_RASTERIZER_DISCARD);
  tracks=args.length>0 && args[0].equals("--tracks");
  if(tracks)System.out.println("Track bytes before culling, then ns for full vs half payload. Same upload path.");
  for(int size:tracks ? new int[]{3456,55296,110592,221184,442368,884736} : new int[]{256,4096,32768,131072,393216,524288,1048576,2097152}){
   int n=Math.min(4000,Math.max(24,16777216/size));
   long[][] samples=new long[2][11];
   for(int j=-4;j<11;j++)for(int k=0;k<2;k++){int m=(k+j+4)%2;long t=trial(m,size,n);if(j>=0)samples[m][j]=t;}
   System.out.print(size+" ns");for(long[] a:samples){Arrays.sort(a);System.out.print(" "+a[5]);}System.out.println();
  }
  glfwDestroyWindow(win);glfwTerminate();
 }
}
