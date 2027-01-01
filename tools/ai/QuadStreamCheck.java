import java.nio.*;
import java.util.Arrays;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL45.*;
import com.yourname.radaraddon.client.perf.*;
class QuadStreamCheck {
 static ByteBuffer data=ByteBuffer.allocateDirect(8<<20);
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
    if(!DynamicVertexUpload.tryUpload(normal,GL_ARRAY_BUFFER,data,GL_DYNAMIC_DRAW))throw new AssertionError();
    QuadStream.draw(0,n);
   }else{
    glBindVertexArray(ring);
    QuadStream.draw(base,n);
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
  try(QuadStream q=new QuadStream(8<<20)){
   short[] ix=new short[6*16384];
   int j=0;for(int i=0;i<65536;i+=4)for(int k:new int[]{0,1,2,2,3,0})ix[j++]=(short)(i+k);
   int ebo=glCreateBuffers();glNamedBufferData(ebo,ix,GL_STATIC_DRAW);
   normal=glCreateBuffers();vao=setup(normal,ebo);ring=setup(q.buffer(),ebo);
   int p=glCreateProgram();glAttachShader(p,DynamicUploadCheck.shader(GL_VERTEX_SHADER,"layout(location=0) in vec3 v;void main(){gl_Position=vec4(v,1);}"));
   glAttachShader(p,DynamicUploadCheck.shader(GL_FRAGMENT_SHADER,"out vec4 col;void main(){col=vec4(1);}"));
   glLinkProgram(p);glUseProgram(p);
   if(q.append(ByteBuffer.allocate(144),36)!=-1||q.append(data.limit(33),36)!=-1)throw new AssertionError();
   for(int i=0;i<96;i++){
    int stride=16+4*(i%6);
    data.clear().limit(12+stride*8192).position(12);
    for(int k=12;k<data.limit();k++)data.put(k,(byte)(k+i));
    int base=q.append(data,stride);
    if(base<0||base%4!=0||data.position()!=12)throw new AssertionError();
    ByteBuffer check=ByteBuffer.allocateDirect(data.remaining());
    glGetNamedBufferSubData(q.buffer(),(long)base*stride,check);
    if(!check.equals(data)||glGetError()!=0)throw new AssertionError("bad read");
   }
   // Verify non-zero base vertices, all six strides, and high unsigned-short indices via actual pixels.
   glViewport(0,0,32,32);
   for(int stride:new int[]{16,20,24,28,32,36})for(int vertices:new int[]{4,8,64,1024,4096,16384,25024,65532,65536,100000,150000,232000}){
    int temp=setup(q.buffer(),ebo);
    glVertexAttribPointer(0,3,GL_FLOAT,false,stride,0L);
    ByteBuffer sample=ByteBuffer.allocateDirect(vertices*stride).order(ByteOrder.nativeOrder());
    for(int corner=0;corner<4;corner++){
     int pos=(vertices-4+corner)*stride;
     sample.putFloat(pos,corner==0||corner==3?-.5f:.5f);
     sample.putFloat(pos+4,corner<2?-.5f:.5f);
    }
    int base=q.append(sample,stride);
    if(base<0)throw new AssertionError("stream busy after readback");
    glClearColor(0,0,0,1);glClear(GL_COLOR_BUFFER_BIT);
    QuadStream.draw(base,vertices);
    ByteBuffer pixels=ByteBuffer.allocateDirect(32*32*4);
    glReadPixels(0,0,32,32,GL_RGBA,GL_UNSIGNED_BYTE,pixels);
    for(int y=0;y<32;y++)for(int x=0;x<32;x++){
     int want=x>=8&&x<24&&y>=8&&y<24?255:0;
     if((pixels.get(4*(32*y+x))&255)!=want)throw new AssertionError("pixel mismatch "+stride+" "+x+" "+y);
    }
    if(glGetError()!=0)throw new AssertionError("raster failure");
    glDeleteVertexArrays(temp);
   }
   System.out.println("Readback and all 72 32x32 raster checks passed");
   glEnable(GL_RASTERIZER_DISCARD);
   for(int n:new int[]{96,1024,4096,16384,25024,32768,65532,82000,110000,150000,200000,232000}){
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
