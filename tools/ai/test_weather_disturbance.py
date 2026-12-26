"""Actual bounded timeline + packet codec with minimal Minecraft transport fixtures; no game acceptance."""
from pathlib import Path
import subprocess,tempfile,shutil
ROOT=Path(__file__).resolve().parents[2]
STUBS={
'net/minecraft/resources/ResourceLocation.java':r'package net.minecraft.resources; public record ResourceLocation(String name){public String toString(){return name;}}',
'net/minecraft/network/FriendlyByteBuf.java':r"""package net.minecraft.network;
import java.io.*;import net.minecraft.resources.ResourceLocation;
public final class FriendlyByteBuf {
 final ByteArrayOutputStream bytes=new ByteArrayOutputStream();final DataOutputStream out=new DataOutputStream(bytes);DataInputStream in;
 public FriendlyByteBuf(){}public FriendlyByteBuf(byte[] b){in=new DataInputStream(new ByteArrayInputStream(b));}
 public byte[] bytes(){return bytes.toByteArray();}
 public void writeBoolean(boolean v){writeByte(v?1:0);} public boolean readBoolean(){return readUnsignedByte()!=0;}
 public void writeByte(int v){try{out.writeByte(v);}catch(IOException e){throw new RuntimeException(e);}}
 public int readUnsignedByte(){try{return in.readUnsignedByte();}catch(IOException e){throw new RuntimeException(e);}}
 public void writeLong(long v){try{out.writeLong(v);}catch(IOException e){throw new RuntimeException(e);}}
 public long readLong(){try{return in.readLong();}catch(IOException e){throw new RuntimeException(e);}}
 public void writeDouble(double v){try{out.writeDouble(v);}catch(IOException e){throw new RuntimeException(e);}}
 public double readDouble(){try{return in.readDouble();}catch(IOException e){throw new RuntimeException(e);}}
 public void writeFloat(float v){try{out.writeFloat(v);}catch(IOException e){throw new RuntimeException(e);}}
 public float readFloat(){try{return in.readFloat();}catch(IOException e){throw new RuntimeException(e);}}
 public void writeResourceLocation(ResourceLocation v){try{out.writeUTF(v.toString());}catch(IOException e){throw new RuntimeException(e);}}
 public ResourceLocation readResourceLocation(){try{return new ResourceLocation(in.readUTF());}catch(IOException e){throw new RuntimeException(e);}}
}""",
'net/minecraftforge/network/NetworkEvent.java':r'package net.minecraftforge.network; public final class NetworkEvent{public static class Context{public void enqueueWork(Runnable r){r.run();}public void setPacketHandled(boolean b){}}}',
'com/yourname/radaraddon/network/SafeClientDispatch.java':r'package com.yourname.radaraddon.network; public final class SafeClientDispatch{public static void run(String c,String m,Class<?> t,Object o){}}'
}
JAVA=r"""
package com.yourname.radaraddon.weather.client;
import com.yourname.radaraddon.weather.*;
import com.yourname.radaraddon.weather.net.WeatherSnapshotPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.FriendlyByteBuf;
import java.nio.file.*;
public class DisturbanceProbe {
static int count;
static void ok(boolean v,String why){count++;if(!v)throw new AssertionError(why);}
static void reject(Runnable f,String why){boolean failed=false;try{f.run();}catch(IllegalArgumentException e){failed=true;}ok(failed,why);}
static double warm(WeatherTimeline t,WeatherImpulseSample s,int n){double total=0;for(int i=0;i<n;i++){t.sample(1100,.5,100+i%500,250,50,s);total+=s.densityScale;}return total;}
public static void main(String[] args)throws Exception{
 WeatherTimeline t=new WeatherTimeline(),late=new WeatherTimeline();WeatherImpulseSample a=new WeatherImpulseSample(),b=new WeatherImpulseSample();
 t.sample(0,0,0,0,0,a);ok(a.densityScale==1&&a.flash==0,"empty identity");
 for(int i=0;i<1000;i++){t.add(1000+i,0,63,0,36);ok(t.size()<=8,"fixed capacity");}
 ok(t.size()==8&&t.get(0).id()==993&&t.get(7).id()==1000,"oldest evicted deterministically");
 t.expire(3799);ok(t.size()==0,"expiry at 90 seconds");
 t.add(10000,0,63,0,36);late.replace(t.snapshot());
 for(int i=0;i<2000;i++){t.sample(10000+i,.7,100+i%1900,250,0,a);late.sample(10000+i,.7,100+i%1900,250,0,b);ok(a.densityScale==b.densityScale&&a.flash==b.flash,"late join same simulation age");}
 t.sample(9999,0,0,63,0,a);ok(a.densityScale==1&&a.flash==0,"future event hidden");
 t.sample(10010,0,100000,63,0,a);ok(a.densityScale==1&&a.flash==0,"strict spatial bound");
 t.sample(10000,0,0,63,0,a);ok(a.flash>1,"initial cloud flash");
 t.sample(10200,0,0,63,0,a);ok(a.flash<.00001&&a.densityScale<.6,"flash stops but clearing remains");
 t.sample(11800,0,0,63,0,a);ok(a.densityScale==1&&a.flash==0,"fully recovered");
 t.sample(11799,.999,0,63,0,a);ok(Math.abs(a.densityScale-1)<1e-8,"smooth expiry");
 CloudImpulseHistory optical=new CloudImpulseHistory();
 optical.update(10001,t.snapshot());optical.update(11000,t.snapshot());
 optical.update(11000,new WeatherImpulse[]{new WeatherImpulse(9,10000,0,63,0,2300,1.2f)});
 ok(optical.size()==1 && optical.get(0).id()==9,"same birth and centre deduplicated, strongest wins");
 optical.update(11800,new WeatherImpulse[0]);
 ok(optical.size()==1 && optical.get(0).born()==10000,"pressure expired, optical tail stays on original clock");
 optical.update(14799,new WeatherImpulse[0]);ok(optical.size()==1,"updraft lasts 240 s");
 optical.update(14800,new WeatherImpulse[0]);ok(optical.size()==0,"visual expired");
 for(int i=0;i<15;i++)optical.update(20000+i,new WeatherImpulse[]{new WeatherImpulse(i+1,20000+i,0,63,0,1800,1)});
 ok(optical.size()==8 && optical.get(0).id()==8 && optical.get(7).id()==15,"optical budget and eviction");
 optical.clear();ok(optical.size()==0,"world leave clears optical history");
 t.clear();ok(t.size()==0,"dimension/logout clear");
 t.add(Long.MAX_VALUE-1000,0,63,0,36);t.sample(Long.MAX_VALUE-999,.5,0,63,0,a);ok(Double.isFinite(a.flash)&&a.flash>0,"ancient world no timestamp float loss");
 reject(()->new WeatherImpulse(1,1,Double.NaN,0,0,1800,1),"NaN position rejected");
 reject(()->new WeatherImpulse(1,1,0,0,0,Float.POSITIVE_INFINITY,1),"infinite radius rejected");
 reject(()->new WeatherImpulse(1,1,0,0,0,1800,2),"strength bounded");
 t.clear();for(int i=0;i<8;i++)t.add(1000,0,63,0,36);
 ResourceLocation dim=new ResourceLocation("minecraft:overworld");
 var snap=t.snapshot();var packet=new WeatherSnapshotPacket(dim,1100,snap);snap[0]=null;ok(packet.impulses()[0]!=null,"snapshot defensive input");
 var leaked=packet.impulses();leaked[0]=null;ok(packet.impulses()[0]!=null,"snapshot defensive output");
 var wire=new FriendlyByteBuf();WeatherSnapshotPacket.encode(packet,wire);
 var decoded=WeatherSnapshotPacket.decode(new FriendlyByteBuf(wire.bytes()));
 ok(java.util.Arrays.equals(packet.impulses(),decoded.impulses())&&packet.dimension().equals(decoded.dimension())&&packet.serverTick()==decoded.serverTick(),"codec round trip");
 ok(wire.bytes().length<512,"bounded snapshot bytes");
 var bad=new FriendlyByteBuf();bad.writeResourceLocation(dim);bad.writeLong(1100);bad.writeBoolean(true);bad.writeByte(255);
 reject(()->WeatherSnapshotPacket.decode(new FriendlyByteBuf(bad.bytes())),"oversized count rejected before allocation");
 reject(()->new WeatherSnapshotPacket(dim,1100,new WeatherImpulse[9]),"oversized outbound rejected");
 reject(()->new WeatherSnapshotPacket(dim,1100,new WeatherImpulse[]{new WeatherImpulse(1,1200,0,0,0,1800,1)}),"future birth rejected");
 reject(()->new WeatherSnapshotPacket(dim,3000,new WeatherImpulse[]{new WeatherImpulse(1,1000,0,0,0,1800,1)}),"expired birth rejected");
 reject(()->new WeatherSnapshotPacket(dim,1100,new WeatherImpulse[]{t.get(2),t.get(1)}),"unordered ids rejected");
 late.replace(decoded.impulses());t.sample(1150,.25,300,200,20,a);late.sample(1150,.25,300,200,20,b);ok(a.densityScale==b.densityScale&&a.flash==b.flash,"wire late join matches");
 warm(t,a,200000);var bean=(com.sun.management.ThreadMXBean)java.lang.management.ManagementFactory.getThreadMXBean();long thread=Thread.currentThread().getId(),before=bean.getThreadAllocatedBytes(thread);double checksum=warm(t,a,100000);long allocated=bean.getThreadAllocatedBytes(thread)-before;ok(allocated<=1024,"zero steady allocations "+allocated);
 // Oracle uses exactly representable shader inputs; compares production Java with production GLSL.
 StringBuilder csv=new StringBuilder("age,x,y,z,count,density,flash\n");
 for(int i=0;i<768;i++){
  double age=(i%32)*2.875, x=((i*271)%5200)-2600,y=63+(i%7)*173,z=((i*173)%1600)-800;
  int n=i%9;WeatherTimeline oracle=new WeatherTimeline();for(int j=0;j<n;j++)oracle.add(0,j*40,63,j*-25,36);
  long tick=(long)(age*20);double partial=age*20-tick;oracle.sample(tick,partial,x,y,z,a);
  ok(Double.isFinite(a.densityScale)&&a.densityScale>=.08&&a.densityScale<=1.8&&a.flash>=0&&a.flash<=2,"bounded simultaneous result");
  csv.append(age).append(',').append(x).append(',').append(y).append(',').append(z).append(',').append(n).append(',').append(a.densityScale).append(',').append(a.flash).append('\n');
 }
 Files.writeString(Path.of(args[0],"disturbance-oracle.csv"),csv.toString());
 System.out.println("PASS "+count+" disturbance/codec assertions; 100000 x 8 samples allocated="+allocated+"; wire bytes="+wire.bytes().length+"; checksum="+checksum);
}
}
"""
if __name__=='__main__':
 out=ROOT/'build/weather-tests';out.mkdir(parents=True,exist_ok=True)
 with tempfile.TemporaryDirectory(prefix='weather-disturbance-') as td:
  td=Path(td)
  for name,text in STUBS.items():
   p=td/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text,encoding='utf8')
  (td/'DisturbanceProbe.java').write_text(JAVA,encoding='utf8')
  base=ROOT/'src/main/java/com/yourname/radaraddon/weather'
  src=[base/(name+'.java') for name in ('WeatherTimeline','WeatherImpulse','WeatherImpulseSample','WeatherMotion',
       'RegionalWeatherField','WeatherSample','WeatherNoise','client/CloudImpulseHistory','net/WeatherSnapshotPacket')]+list(td.rglob('*.java'))
  r=subprocess.run([shutil.which('javac'),'--release','17','-encoding','UTF-8','-d',str(td),*[str(p) for p in src]],capture_output=True,text=True);assert r.returncode==0,r.stderr
  r=subprocess.run([shutil.which('java'),'-cp',str(td),'com.yourname.radaraddon.weather.client.DisturbanceProbe',str(out)],capture_output=True,text=True)
  (out/'disturbance-test.log').write_text(r.stdout+r.stderr,encoding='utf8');print(r.stdout+r.stderr,end='');assert r.returncode==0
