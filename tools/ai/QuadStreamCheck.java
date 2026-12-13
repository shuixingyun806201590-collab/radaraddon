import java.nio.*;
import java.util.Arrays;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL45.*;
import com.yourname.radaraddon.client.perf.*;
class QuadStreamCheck {
 static ByteBuffer data=ByteBuffer.allocateDirect(3<<20);
 static int vao, normal, ring, fallbacks;
 static long run(QuadStream stream,int vertices,int count){
  glFinish();
  long start=System.nanoTime();
  for(int i=0;i<count;i++){
   int n=vertices-4*(i%5);
   data.limit(12+n*36).position(12).putInt(12,i);
   int base=stream==null?-1:stream.append(data,36);
   if(base<0){
    if(stream!=null)fallbacks++;
    glBindVertexArray(vao);glBindBuffer(GL_ARRAY_BUFFER,normal);
    if(!DynamicVertexUpload.tryUpload(GL_ARRAY_BUFFER,data,GL_DYNAMIC_DRAW))throw new AssertionError();
    glDrawElements(GL_TRIANGLES,n/4*6,GL_UNSIGNED_SHORT,0L);
   }else{
    glBindVertexArray(ring);
    glDrawElementsBaseVertex(GL_TRIANGLES,n/4*6,GL_UNSIGNED_SHORT,0L,base);
    glBindVertexArray(0);
   }
  }
  glFinish();long time=System.nanoTime()-start;
  if(glGetError()!=0)throw new AssertionError();
  return time/count;
 }
 static int setup(int vbo,int ebo){
  int id=glGenVertexArrays();glBindVertexArray(id);glBindBuffer(GL_ARRAY_BUFFER,vbo);
  glVertexAttribPointer(0,3,GL_FLOAT,false,36,0L);glEnableVertexAttribArray(0);
  glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,ebo);return id;
 }
 public static void main(String[]args){
  if(!glfwInit())throw new Error();
  glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE);
  long win=glfwCreateWindow(32,32,"test",0,0);glfwMakeContextCurrent(win);
  org.lwjgl.opengl.GL.createCapabilities();System.out.println(glGetString(GL_RENDERER));
  try(QuadStream q=new QuadStream(4<<20)){
   short[] ix=new short[6*16384];
   int j=0;for(int i=0;i<65536;i+=4)for(int k:new int[]{0,1,2,2,3,0})ix[j++]=(short)(i+k);
   int ebo=glCreateBuffers();glNamedBufferData(ebo,ix,GL_STATIC_DRAW);
   normal=glCreateBuffers();vao=setup(normal,ebo);ring=setup(q.buffer(),ebo);
   int p=glCreateProgram();glAttachShader(p,DynamicUploadCheck.shader(GL_VERTEX_SHADER,"layout(location=0) in vec3 v;void main(){gl_Position=vec4(v,1);}"));
   glAttachShader(p,DynamicUploadCheck.shader(GL_FRAGMENT_SHADER,"out vec4 col;void main(){col=vec4(1);}"));
   glLinkProgram(p);glUseProgram(p);
   if(q.append(ByteBuffer.allocate(144),36)!=-1||q.append(data.limit(33),36)!=-1)throw new AssertionError();
   for(int i=0;i<96;i++){
    int stride=i%2==0?36:32;
    data.clear().limit(12+stride*8192).position(12);
    for(int k=12;k<data.limit();k++)data.put(k,(byte)(k+i));
    int base=q.append(data,stride);
    if(base<0||base%4!=0||data.position()!=12)throw new AssertionError();
    ByteBuffer check=ByteBuffer.allocateDirect(data.remaining());
    glGetNamedBufferSubData(q.buffer(),(long)base*stride,check);
    if(!check.equals(data)||glGetError()!=0)throw new AssertionError("bad read");
   }
   glEnable(GL_RASTERIZER_DISCARD);
   for(int n:new int[]{96,1024,4096,16384,32768,65532}){
    int count=Math.max(8,160000/n);fallbacks=0;
    long[][] samples=new long[2][11];
    for(int j1=-3;j1<11;j1++)for(int k=0;k<2;k++){
     int m=(j1+4+k)%2;long t=run(m==0?null:q,n,count);
     if(j1>=0)samples[m][j1]=t;
    }
    for(long[] a:samples)Arrays.sort(a);
    System.out.println(n+" vertices: named="+samples[0][5]+" stream="+samples[1][5]+" ns fallbacks="+fallbacks+"/"+14*count);
   }
  }finally{glfwDestroyWindow(win);glfwTerminate();}
 }
}
