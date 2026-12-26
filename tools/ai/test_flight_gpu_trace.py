from pathlib import Path
from tempfile import TemporaryDirectory
import subprocess
root=Path(__file__).resolve().parents[2]
src=root/'src/main/java/com/yourname/radaraddon'
files={
'GpuProbe':'''package com.yourname.radaraddon.client.perf;
public class GpuProbe { public static boolean supported(){return true;} }''',
'GL15C':'''package org.lwjgl.opengl;
public class GL15C {
 public static int GL_QUERY_RESULT_AVAILABLE=1,GL_QUERY_RESULT=2;
 public static boolean ready=true;
 public static void glGenQueries(int[] ids){for(int i=0;i<ids.length;i++)ids[i]=i+1;}
 public static int glGetQueryObjecti(int id,int mode){return ready?1:0;}
 public static void glDeleteQueries(int[] ids){}
}''',
'GL33C':'''package org.lwjgl.opengl;
public class GL33C {
 public static int GL_TIMESTAMP=3;
 public static long now;
 static long[] times=new long[100];
 public static void glQueryCounter(int id,int type){times[id]=now;}
 public static long glGetQueryObjecti64(int id,int mode){
  if(!GL15C.ready)throw new AssertionError("blocking query");
  return times[id];
 }
}''',
'FlightCheck':'''package com.yourname.radaraddon.dhground.client;
import org.lwjgl.opengl.*;
import java.util.Arrays;
public class FlightCheck {
 public static void main(String[] args) {
  long[][] pages=new long[13][8*3];
  for(long[] page:pages) Arrays.fill(page,-1);
  FlightGpuTrace.start();
  FlightGpuTrace.boundary(null,-1);
  for(int i=0;i<100;i++){
   GL33C.now+=3+i;
   if(i!=5) FlightGpuTrace.mark(1);
   GL33C.now+=8;
   FlightGpuTrace.mark(2);
   GL33C.now+=4;
   GL15C.ready=i!=11;
   FlightGpuTrace.boundary(pages[i/8],i%8*3);
  }
  FlightGpuTrace.stop();
  for(int i=0;i<100;i++){
   long[] out=pages[i/8];
   assert out[3*(i%8)]==(i==0?-1:15+i):i;
   assert out[3*(i%8)+1]==(i==0||i==5?-1:3+i):i;
   assert out[3*(i%8)+2]==(i==0||i==5?-1:8):i;
  }
  System.out.println("PASS 100 delayed GPU rows, unavailable sample, missing stage, page boundaries, ring reuse and final drain");
 }
}'''}
with TemporaryDirectory() as td:
 paths=[]
 for name,code in files.items():
  f=Path(td)/(name+'.java')
  f.write_text(code,encoding='utf8')
  paths.append(f)
 subprocess.run(['javac','-encoding','UTF-8','--release','17','-d',td,*paths,src/'dhground/client/FlightGpuTrace.java'],check=True)
 subprocess.run(['java','-ea','-cp',td,'com.yourname.radaraddon.dhground.client.FlightCheck'],check=True)
