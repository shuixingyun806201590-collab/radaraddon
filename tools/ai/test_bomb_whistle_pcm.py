"""Check the production mixer. --device is silent; --capture-device WAV plays the full original whistle quietly."""
import argparse
import os
from pathlib import Path
import subprocess
import tempfile

HARNESS = r'''package com.yourname.radaraddon.client;
import java.util.*;
import java.io.*;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import javax.sound.sampled.*;
import static com.yourname.radaraddon.client.BombWhistlePcmMixer.*;
public final class TestPcm {
 static void check(boolean ok,String text){if(!ok)throw new AssertionError(text);}
 static int sample(byte[] data,int frame,int channel){int n=frame*4+channel*2;return (short)((data[n]&255)|(data[n+1]<<8));}
 static final String[] names={"whistle_carrier_pcm","whistle_ground_pcm",
     "sonic_boom_near_pcm","sonic_boom_mid_pcm","sonic_boom_far_pcm"};
 static final Key ground=new Key(UUID.randomUUID(),true), air=new Key(ground.id(),false);
 public static void main(String[] args) throws Exception {
  short[][] sounds=new short[names.length][];
  for(int i=0;i<names.length;i++) sounds[i]=BombWhistleOutput.readWave(names[i]);
  // SHA-256 of the complete signed-16 LE, mono, 44100 Hz decode of the mod's original jdam_whistle_fall.ogg.
  var md=java.security.MessageDigest.getInstance("SHA-256");
  for(short v:sounds[1]){md.update((byte)v);md.update((byte)(v>>8));}
  check(HexFormat.of().formatHex(md.digest()).equals("a3d265eb50f4afd10c07f6ac073e32b505af110271c7f1c8e739a47b48436dd3"),"ground WAV differs from original recording");
  BombWhistlePcmMixer m=new BombWhistlePcmMixer(i->sounds[i]);
  var targets=new HashMap<Key,Target>(); targets.put(ground,new Target(.5,-1));
  var starts=new ArrayList<Start>(); byte[] block=new byte[BLOCK*4];
  int frames=sounds[1].length+3*BLOCK;
  ByteArrayOutputStream wave=new ByteArrayOutputStream();
  for(int base=0;base<frames;base+=BLOCK){
   m.sync(targets); // repeatedly republish an unchanged UUID at arbitrary PCM block boundaries
   int n=Math.min(BLOCK,frames-base); m.render(block,n,starts); wave.write(block,0,n*4);
   for(int f=0;f<n;f++){
    int t=base+f;
    short ref=t<sounds[1].length?sounds[1][t]:0;
    check(sample(block,f,0)==Math.round(.5*ref) && sample(block,f,1)==0,"ground cursor or pan at "+t);
   }
  }
  check(!m.active() && starts.size()==1 && starts.get(0).role()==1,"one complete ground recording");
  m.sync(Map.of());m.sync(targets);m.render(block,BLOCK,starts);
  check(!m.active() && starts.size()==1,"completed ground whistle cannot restart after reacquisition");
  for(byte b:block)check(b==0,"samples after natural end");
  m.clear();starts.clear();
  m.sync(targets);for(int i=0;i<4;i++)m.render(block,BLOCK,starts);
  m.sync(Map.of());m.render(block,BLOCK,starts);
  check(!m.active() && sample(block,BLOCK-1,0)==0,"finite release ramp ends in silence");
  m.sync(targets);m.render(block,BLOCK,starts);
  check(starts.size()==1,"reacquired voice never repeats its attack");
  // Cursor advances through the last nonzero part of the stop ramp, then pauses.
  int resumed=4*BLOCK+219;
  check(sample(block,247,0)==Math.round(.5*sounds[1][resumed+247]),"rescued original ground sample cursor");
  m.clear(); starts.clear(); targets.clear();targets.put(air,new Target(.5,-1));
  int played=0;
  while(played<sounds[0].length+3*BLOCK){m.sync(targets);m.render(block,BLOCK,starts);played+=BLOCK;}
  check(!m.active() && starts.size()==1 && starts.get(0).role()==0,"carrier cannot repeat while requested");
  m.sync(Map.of());m.sync(targets);m.render(block,BLOCK,starts);check(!m.active() && starts.size()==1,"finished carrier remains finished");
  m.clear();m.render(block,BLOCK,null);for(byte b:block)check(b==0,"clear leaks samples");
  short[] steady=new short[3*BLOCK];Arrays.fill(steady,(short)10000);
  m=new BombWhistlePcmMixer(i->steady);starts.clear();
  m.sync(Map.of(ground,new Target(1,-1)));m.render(block,BLOCK,starts);
  m.sync(Map.of(ground,new Target(1,1)));m.render(block,BLOCK,starts);
  check(sample(block,0,0)>9900 && sample(block,0,1)<60,"pan jump at first sample");
  for(int f=1;f<220;f++)check(Math.abs(sample(block,f,1)-sample(block,f-1,1))<=46,"pan discontinuity");
  check(sample(block,220,0)==0 && sample(block,220,1)==10000,"pan converges sample-by-sample");
  m.clear(); starts.clear();m.boom(0,.5,-1);m.boom(2,.5,-1);m.render(block,BLOCK,starts);
  check(starts.size()==2 && sample(block,BLOCK-1,0)==10000,"two genuine booms mix");
  for(int n=0;n<3;n++)m.render(block,BLOCK,starts);check(!m.active() && starts.size()==2,"booms play exactly once");
  if(!args[0].equals("-")){
   AudioFormat fmt=new AudioFormat(RATE,16,2,true,false);
   try(var stream=new AudioInputStream(new ByteArrayInputStream(wave.toByteArray()),fmt,frames)){
    AudioSystem.write(stream,AudioFileFormat.Type.WAVE,Path.of(args[0]).toFile());
   }
  }
  System.out.printf("PASS %d original ground frames plus %d silent frames checked on both channels; mid-recording stop/reclaim, no replay at end, pan ramps, independent carrier and booms.%n",
    sounds[1].length,frames-sounds[1].length);
  if(!args[2].equals("-"))captureDevice(sounds,Path.of(args[2]));
  else if(args[1].equals("device")){
   var bytes=new AtomicLong(); var begin=new CountDownLatch(1);
   check(BombWhistleOutput.installProbe((b,n)->bytes.addAndGet(n),(id,role)->{if(role==0)begin.countDown();}),"probe was disabled");
   // Sub-LSB gain yields silence. The real backend opens, writes, and acknowledges its first device block.
   BombWhistleOutput.publish(air.id(),false,1e-10,0);
   check(begin.await(6,TimeUnit.SECONDS) && bytes.get()>=BLOCK*4,"no accepted playback bytes from default Java Sound output");
   BombWhistleOutput.clear(); BombWhistleOutput.installProbe(null,null);
   System.out.println("PASS real default Java Sound device acknowledged "+bytes.get()+" mod PCM bytes (silent test)");
  }
 }

 static void captureDevice(short[][] sounds,Path file) throws Exception {
  int count=((sounds[1].length+BLOCK-1)/BLOCK)*BLOCK;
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
  BombWhistleOutput.publish(ground.id(),true,gain,pan);
  check(first.await(4,TimeUnit.SECONDS),"no acknowledged device onset");
  // During both gaps the game stops publishing these parameters. The physical PCM clock must continue.
  Thread.sleep(900);
  for(int i=0;i<15;i++){BombWhistleOutput.publish(ground.id(),true,gain,pan);Thread.sleep(37);}
  Thread.sleep(1150);
  for(int i=0;i<15;i++){BombWhistleOutput.publish(ground.id(),true,gain,pan);Thread.sleep(23);}
  check(ready.await(4,TimeUnit.SECONDS),"device did not accept the full recording");
  double elapsed=(System.nanoTime()-wall)*1e-9;
  long bytesAtEnd=accepted.get();
  BombWhistleOutput.stop(ground.id(),true);
  Thread.sleep(130);
  BombWhistleOutput.publish(ground.id(),true,gain*1.5,-.6);
  Thread.sleep(230);
  check(accepted.get()==bytesAtEnd && hits.get()==1,"device submitted another completed UUID");
  BombWhistleOutput.stop(ground.id(),true);
  BombWhistleOutput.installProbe(null,null);
  byte[] raw=pcm.toByteArray();
  long nonzero=0;int peak=0;double square=0;int errors=0;
  double theta=(pan+1)*Math.PI/4;
  for(int i=0;i<count;i++){
   short expected=i<sounds[1].length?sounds[1][i]:0;
   int l=sample(raw,i,0),r=sample(raw,i,1);
   if(l!=Math.round(expected*(gain*Math.cos(theta))) || r!=Math.round(expected*(gain*Math.sin(theta)))) errors++;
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
    p.add_argument('--wav',type=Path)
    p.add_argument('--device',action='store_true')
    p.add_argument('--capture-device',type=Path,metavar='WAV',help='save a low-volume non-silent output submitted to the actual default device')
    args=p.parse_args()
    repo=Path(__file__).resolve().parents[2]
    pkg=repo/'src/main/java/com/yourname/radaraddon/client'
    with tempfile.TemporaryDirectory(prefix='radar-pcm-') as tmp:
        directory=Path(tmp); harness=directory/'TestPcm.java'
        harness.write_text(HARNESS,encoding='utf-8')
        audio=pkg.parent/'audio'
        cache=Path(os.environ.get('GRADLE_USER_HOME',Path.home()/'.gradle'))/'caches/modules-2/files-2.1'
        deps=[next((cache/group/lib/version).glob('*/'+lib+'-'+version+'.jar'))
              for group,lib,version in [('com.google.code.gson','gson','2.10'),('org.lwjgl','lwjgl','3.3.1'),('org.lwjgl','lwjgl-stb','3.3.1')]]
        classpath=os.pathsep.join(map(str,deps))
        subprocess.run(['javac','-cp',classpath,*(str(audio/(name+'.java')) for name in
                        ['OggPcmDecoder','RadarPcmMixer','RadarSoundCatalog','IndependentAudioOutput']),'-J-Xmx72m','-J-XX:+UseSerialGC','-J-XX:-UsePerfData','-d',tmp,
                        str(pkg/'BombWhistleOutput.java'),str(pkg/'BombWhistlePcmMixer.java'),str(harness)],check=True)
        cp=tmp+os.pathsep+classpath+os.pathsep+str(repo/'src/main/resources')
        subprocess.run(['java','-Xmx32m','-XX:+UseSerialGC','-XX:-UsePerfData','-Dradaraddon.pcmProbe=true','-cp',cp,
                        'com.yourname.radaraddon.client.TestPcm',str(args.wav or '-'),'device' if args.device else 'offline',
                        str(args.capture_device or '-')],check=True)

if __name__=='__main__': main()
