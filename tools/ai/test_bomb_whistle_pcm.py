"""Check all whistle tiers in memory. Only explicit --device or --capture-device opens the output."""
import argparse
import os
from pathlib import Path
import subprocess
import tempfile

# The tier lookup is production code. These stand in only for the game-provided registry and payload.
TIER_STUBS = {
    'net.minecraft.core.registries.BuiltInRegistries': '''public class BuiltInRegistries {
 public static final BuiltInRegistries ENTITY_TYPE=new BuiltInRegistries();
 public Key getKey(String path){return new Key(path);}
 public record Key(String path){
  public String getNamespace(){return "radaraddon";}
  public String getPath(){return path;}
 }
}''',
    'com.yourname.radaraddon.munitions.heavy.HeavyBombEntity': '''public interface HeavyBombEntity {
 Kind kind();
 class Kind {public int massKg;}
}''',
}

HARNESS = r'''package com.yourname.radaraddon.client;
import java.util.*;
import java.io.*;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import javax.sound.sampled.*;
import com.yourname.radaraddon.bread.BombWhistleTier;
import static com.yourname.radaraddon.bread.BombWhistleTier.*;
import static com.yourname.radaraddon.client.BombWhistlePcmMixer.*;

public final class TestPcm {
 static void check(boolean ok,String text){if(!ok)throw new AssertionError(text);}
 static int sample(byte[] data,int frame,int channel){int n=frame*4+channel*2;return (short)((data[n]&255)|(data[n+1]<<8));}
 static final String[] names={"whistle_carrier_light_pcm","whistle_ground_light_pcm",
     "sonic_boom_near_pcm","sonic_boom_mid_pcm","sonic_boom_far_pcm",
     "whistle_carrier_medium_pcm","whistle_ground_medium_pcm",
     "whistle_carrier_heavy_pcm","whistle_ground_heavy_pcm",
     "whistle_carrier_super_heavy_pcm","whistle_ground_super_heavy_pcm"};
 static final Key ground=new Key(new UUID(8187,17903),true), air=new Key(ground.id(),false);

 static void phaseBounds(){
  var random=new Random(335);
  Set<Double> detunes=new HashSet<>();
  for(boolean incoming:new boolean[]{true,false}){
   Set<Integer> phases=new HashSet<>();
   for(int i=0;i<64;i++){
    var id=new UUID(random.nextLong(),random.nextLong());
    double factor=detune(id);
    check(factor>=.965 && factor<=1.035 && detune(id)==factor,"stable detune within limits");
    detunes.add(factor);
    int delta=offset(id,incoming);
    check(delta>=0 && delta<=RATE*(incoming?90:24)/1000 && offset(id,incoming)==delta,"stable initial phase within limits");
    phases.add(delta);
   }
   check(phases.size()>1,"different bombs should not all begin at the same sample");
  }
  check(detunes.size()>1,"layered bombs should not share the same pitch");
 }

 static void salvo(short[][] sounds,int count){
  var m=new BombWhistlePcmMixer(i->sounds[i]);
  var targets=new HashMap<Key,Target>();
  var starts=new ArrayList<Start>();
  var tones=new HashSet<Double>();
  var offsets=new HashSet<Integer>();
  byte[] block=new byte[BLOCK*4];
  int peak=0;
  for(int i=0;i<count;i++){
   UUID id=new UUID(6020,i+7);
   double drift=detune(id);
   check(drift>=.98 && drift<=1.02 && drift==detune(id),"deterministic detune bounds");
   tones.add(drift);
   offsets.add(offset(id,true));
   targets.put(new Key(id,true),new Target(1,0,incomingPitch(drift,60,55),SUPER_HEAVY));
  }
  check(tones.size()==count && offsets.size()>=count*.90,"accidental unison at launch");
  m.sync(targets);
  for(int n=0;n<360;n++){
   if(n==180){
    targets.replaceAll((key,old)->new Target(1,0,incomingPitch(detune(key.id()),160,35),SUPER_HEAVY));
    m.sync(targets);
   }
   m.render(block,BLOCK,starts);
   for(int i=0;i<BLOCK;i++)peak=Math.max(peak,Math.abs(sample(block,i,0)));
  }
  check(starts.size()==count && peak>1000 && peak<32767,"salvo count or hard clip");
  m.sync(Map.of());m.render(block,BLOCK,starts);
  check(!m.active() && sample(block,BLOCK-1,0)==0,"salvo did not stop");
  System.out.printf("PASS salvo=%d uniquePitch=%d uniqueOffset=%d peak=%d/32767, silent within one block%n",
    count,tones.size(),offsets.size(),peak);
 }

 static void testTier(short[][] sounds,BombWhistleTier tier,int baseIndex,String export) throws Exception {
  short[] loop=sounds[baseIndex+1], carrier=sounds[baseIndex];
  var m=new BombWhistlePcmMixer(i->sounds[i]);
  var targets=Map.of(ground,new Target(.5,-1,1,tier));
  var starts=new ArrayList<Start>(); byte[] block=new byte[BLOCK*4];
  int frames=Math.max(12*RATE,loop.length+3*BLOCK);
  int phase=offset(ground.id(),true);
  int[] audible=new int[4];
  var wave=export.equals("-")?null:new ByteArrayOutputStream(frames*4);
  for(int base=0;base<frames;base+=BLOCK){
   m.sync(targets);
   int n=Math.min(BLOCK,frames-base);m.render(block,n,starts);
   if(wave!=null)wave.write(block,0,n*4);
   for(int f=0;f<n;f++){
    int t=base+f,l=sample(block,f,0);
    if(t>=8*RATE && t<12*RATE && l!=0)audible[t/RATE-8]++;
    if((t>=220 && l!=Math.round(.5*loop[(phase+t)%loop.length])) || sample(block,f,1)!=0)
     throw new AssertionError(tier+" loop or pan at "+t);
   }
  }
  for(int count:audible)check(count>RATE/10,"ground loop went silent between 8s and 12s");
  check(m.active() && starts.equals(List.of(new Start(ground.id(),1))),"ground repeated its attack");
  if(wave!=null){
   var fmt=new AudioFormat(RATE,16,2,true,false);
   try(var stream=new AudioInputStream(new ByteArrayInputStream(wave.toByteArray()),fmt,frames)){
    AudioSystem.write(stream,AudioFileFormat.Type.WAVE,Path.of(export).toFile());
   }
  }
  m.sync(Map.of());m.render(block,BLOCK,starts);
  check(!m.active() && sample(block,BLOCK-1,0)==0,"finite release ramp ends in silence");
  m.sync(targets);m.render(block,BLOCK,starts);
  check(starts.size()==1,"reacquired voice repeated its attack");
  // Only the 219 nonzero frames of the stop ramp advance the saved cursor.
  int resumed=phase+frames+219;
  for(int f=220;f<BLOCK;f++)check(sample(block,f,0)==Math.round(.5*loop[(resumed+f)%loop.length]),"resumed loop cursor");

  m.clear();starts.clear();
  var release=Map.of(air,new Target(.5,-1,1,tier));
  int start=offset(air.id(),false);
  for(int base=0;base<carrier.length+3*BLOCK;base+=BLOCK){
   m.sync(release);m.render(block,BLOCK,starts);
   for(int f=0;f<BLOCK;f++){
    int t=base+f;
    if(t<220)continue;
    long expected=t+start<carrier.length?Math.round(.5*carrier[t+start]):0;
    if(sample(block,f,0)!=expected || sample(block,f,1)!=0)
     throw new AssertionError(tier+" release phase or sample mismatch at "+t);
   }
  }
  check(!m.active() && starts.equals(List.of(new Start(air.id(),0))),"carrier cannot repeat while requested");
  m.sync(Map.of());m.sync(release);m.render(block,BLOCK,starts);
  check(!m.active() && starts.size()==1,"completed carrier remains finished");
  for(byte b:block)check(b==0,"samples after natural end");
  m.clear();m.render(block,BLOCK,null);for(byte b:block)check(b==0,"clear leaks samples");
  System.out.printf("PASS %s ground=%s (%d loop frames, active at 8-12s) release=%s (once) offsets=%d/%d%n",
    tier,names[baseIndex+1],frames,names[baseIndex],phase,start);
 }

 public static void main(String[] args) throws Exception {
  short[][] sounds=new short[names.length][];
  for(int i=0;i<names.length;i++)sounds[i]=BombWhistleOutput.readWave(names[i]);
  phaseBounds();
  for(double drift:new double[]{.98,1,1.02}){
   check(carrierPitch(drift)==drift,"fixed carrier pitch");
   check(incomingPitch(drift,0,5)==drift,"level flyby does not pitch down");
   check(incomingPitch(drift,190,300)==drift,"no premature boost");
   check(Math.abs(incomingPitch(drift,180,20)-(drift+.04))<1e-9,"terminal rise");
   for(int v=-400;v<=500;v+=5)for(int r=0;r<=1100;r+=5){
    double value=incomingPitch(drift,v,r);
    check(value>=.96 && value<=1.06 && value>=drift && value<=drift+.040001,"ground pitch bound");
   }
  }
  check(limitPitch(true,.5)==.96 && limitPitch(true,2)==1.06,"ground safety clamp");
  check(limitPitch(false,.5)==.98 && limitPitch(false,2)==1.02,"release safety clamp");
  System.out.println("PASS carrier 1.00 solo / 0.98..1.02 salvo, incoming 0.98..1.06, no radial shift");
  salvo(sounds,8);salvo(sounds,32);
  testTier(sounds,LIGHT,0,args[0]);
  testTier(sounds,MEDIUM,5,"-");
  testTier(sounds,HEAVY,7,"-");
  testTier(sounds,SUPER_HEAVY,9,"-");
  var starts=new ArrayList<Start>(); byte[] block=new byte[BLOCK*4];
  short[] marker=new short[RATE/4];
  for(int i=0;i<marker.length;i++)marker[i]=(short)(i+100);
  var m=new BombWhistlePcmMixer(i->marker);
  m.sync(Map.of(ground,new Target(1,-1,1.05,LIGHT)));m.render(block,BLOCK,starts);
  check(sample(block,240,0)==marker[offset(ground.id(),true)+252],"pitch advances the cursor");
  short[] steady=new short[RATE/8];Arrays.fill(steady,(short)10000);
  m=new BombWhistlePcmMixer(i->i==1?steady:Arrays.copyOf(steady,3*BLOCK));starts.clear();
  m.sync(Map.of(ground,new Target(1,-1,1,LIGHT)));m.render(block,BLOCK,starts);
  m.sync(Map.of(ground,new Target(1,1,1,LIGHT)));m.render(block,BLOCK,starts);
  check(sample(block,0,0)>9900 && sample(block,0,1)<60,"pan jump at first sample");
  for(int f=1;f<220;f++)check(Math.abs(sample(block,f,1)-sample(block,f-1,1))<=46,"pan discontinuity");
  check(sample(block,220,0)==0 && sample(block,220,1)==10000,"pan converges sample-by-sample");
  m.clear(); starts.clear();m.boom(0,.5,-1);m.boom(2,.5,-1);m.render(block,BLOCK,starts);
  check(starts.size()==2 && sample(block,BLOCK-1,0)==10000,"two genuine booms mix");
  for(int n=0;n<3;n++)m.render(block,BLOCK,starts);check(!m.active() && starts.size()==2,"booms play exactly once");
  System.out.println("PASS pitch, pan ramps, release/reclaim, phase limits and one-shot booms (no device)");
  if(!args[2].equals("-"))captureDevice(sounds,Path.of(args[2]));
  else if(args[1].equals("device")){
   var bytes=new AtomicLong(); var begin=new CountDownLatch(1);
   check(BombWhistleOutput.installProbe((b,n)->bytes.addAndGet(n),(id,role)->{if(role==0)begin.countDown();}),"probe was disabled");
   // Sub-LSB gain yields silence. The real backend opens, writes, and acknowledges its first device block.
   BombWhistleOutput.publish(air.id(),false,1e-10,0,1,LIGHT);
   check(begin.await(6,TimeUnit.SECONDS) && bytes.get()>=BLOCK*4,"no accepted playback bytes from default Java Sound output");
   BombWhistleOutput.clear(); BombWhistleOutput.installProbe(null,null);
   System.out.println("PASS real default Java Sound device acknowledged "+bytes.get()+" mod PCM bytes (silent test)");
  }
 }

 static void captureDevice(short[][] sounds,Path file) throws Exception {
  int count=((Math.max(12*RATE,sounds[1].length+BLOCK)+BLOCK-1)/BLOCK)*BLOCK;
  double gain=.4*.03, pan=.25; // quiet listener with 40% master and 3% weather.
  var ready=new CountDownLatch(1);var first=new CountDownLatch(1);
  var hits=new AtomicInteger();var accepted=new AtomicLong();var pcm=new ByteArrayOutputStream(count*4);
  check(BombWhistleOutput.installProbe((b,n)->{
   accepted.addAndGet(n);
   int need=count*4-pcm.size();
   if(need>0)pcm.write(b,0,Math.min(need,n));
   if(pcm.size()==count*4)ready.countDown();
  },(id,kind)->{if(kind==1 && ground.id().equals(id)){hits.incrementAndGet();first.countDown();}}),"capture disabled");
  long wall=System.nanoTime();
  BombWhistleOutput.publish(ground.id(),true,gain,pan,1,LIGHT);
  check(first.await(4,TimeUnit.SECONDS),"no acknowledged device onset");
  // During both gaps the game stops publishing these parameters. The physical PCM clock must continue.
  Thread.sleep(900);
  for(int i=0;i<15;i++){BombWhistleOutput.publish(ground.id(),true,gain,pan,1,LIGHT);Thread.sleep(37);}
  Thread.sleep(1150);
  for(int i=0;i<15;i++){BombWhistleOutput.publish(ground.id(),true,gain,pan,1,LIGHT);Thread.sleep(23);}
  check(ready.await(count/RATE+4,TimeUnit.SECONDS),"device did not accept the full recording");
  double elapsed=(System.nanoTime()-wall)*1e-9;

  BombWhistleOutput.stop(ground.id(),true);
  Thread.sleep(130);
  long bytesAtEnd=accepted.get();
  BombWhistleOutput.publish(ground.id(),true,gain*1.5,-.6,1,LIGHT);
  Thread.sleep(230);
  check(accepted.get()>bytesAtEnd && hits.get()==1,"ground cursor did not resume or played a repeated attack");
  BombWhistleOutput.stop(ground.id(),true);
  BombWhistleOutput.installProbe(null,null);
  byte[] raw=pcm.toByteArray();
  long nonzero=0;int peak=0;double square=0;int errors=0;
  double theta=(pan+1)*Math.PI/4;
  int phase=offset(ground.id(),true);
  for(int i=0;i<count;i++){
   short expected=sounds[1][(phase+i)%sounds[1].length];
   int l=sample(raw,i,0),r=sample(raw,i,1);
   if(i>=220 && (l!=Math.round(expected*(gain*Math.cos(theta))) || r!=Math.round(expected*(gain*Math.sin(theta))))) errors++;
   if(l!=0||r!=0)nonzero++;
   peak=Math.max(peak,Math.max(Math.abs(l),Math.abs(r)));square+=.5*((double)l*l+(double)r*r);
  }
  check(errors==0 && hits.get()==1 && nonzero>RATE,"non-contiguous or silent device output: mismatches="+errors+", starts="+hits.get()+", active="+nonzero);
  try(var in=new AudioInputStream(new ByteArrayInputStream(raw),new AudioFormat(RATE,16,2,true,false),count)){
   AudioSystem.write(in,AudioFileFormat.Type.WAVE,file.toFile());
  }
  Thread.sleep(120);BombWhistleOutput.clear();
  System.out.printf(Locale.ROOT,"PASS real default device: %d saved frames, %d non-silent, %d starts, %d mismatches, peak %.2f dBFS RMS %.2f dBFS, submission %.3fs, %d accepted bytes. File %s%n",
      count,nonzero,hits.get(),errors,20*Math.log10(peak/32768.),20*Math.log10(Math.sqrt(square/count)/32768.),elapsed,accepted.get(),file);
 }
}'''

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--wav',type=Path,help='export the light ground loop to a stereo WAV')
    p.add_argument('--device',action='store_true',help='exercise the default playback device with silent PCM')
    p.add_argument('--capture-device',type=Path,metavar='WAV',help='save a low-volume ground loop submitted to the actual default device')
    args=p.parse_args()
    repo=Path(__file__).resolve().parents[2]
    pkg=repo/'src/main/java/com/yourname/radaraddon/client'
    with tempfile.TemporaryDirectory(prefix='radar-pcm-') as tmp:
        directory=Path(tmp); harness=directory/'TestPcm.java'
        harness.write_text(HARNESS,encoding='utf-8')
        sources=[]
        for name,body in {**TIER_STUBS, 'net.minecraft.world.entity.Entity':
                'public class Entity {public String getType(){throw new UnsupportedOperationException();}}'}.items():
            package, _, cls=name.rpartition('.')
            path=directory/(cls+'.java')
            path.write_text(f'package {package};\n{body}',encoding='utf-8')
            sources.append(str(path))
        audio=pkg.parent/'audio'
        cache=Path(os.environ.get('GRADLE_USER_HOME',Path.home()/'.gradle'))/'caches/modules-2/files-2.1'
        deps=[next((cache/group/lib/version).glob('*/'+lib+'-'+version+'.jar'))
              for group,lib,version in [('com.google.code.gson','gson','2.10'),('org.lwjgl','lwjgl','3.3.1'),('org.lwjgl','lwjgl-stb','3.3.1')]]
        classpath=os.pathsep.join(map(str,deps))
        subprocess.run(['javac','-encoding','UTF-8','-cp',classpath,*(str(audio/(name+'.java')) for name in
                        ['OggPcmDecoder','RadarPcmMixer','RadarSoundCatalog','IndependentAudioOutput']),'-J-Xmx72m','-J-XX:+UseSerialGC','-J-XX:-UsePerfData','-d',tmp,
                        *sources,str(pkg.parent/'bread/BombWhistleTier.java'),str(pkg/'BombWhistleOutput.java'),str(pkg/'BombWhistlePcmMixer.java'),str(harness)],check=True)
        cp=tmp+os.pathsep+classpath+os.pathsep+str(repo/'src/main/resources')
        subprocess.run(['java','-Xmx48m','-XX:+UseSerialGC','-XX:-UsePerfData','-Djava.awt.headless=true','-Dradaraddon.pcmProbe=true','-cp',cp,
                        'com.yourname.radaraddon.client.TestPcm',str(args.wav or '-'),'device' if args.device else 'offline',
                        str(args.capture_device or '-')],check=True)

if __name__=='__main__': main()
