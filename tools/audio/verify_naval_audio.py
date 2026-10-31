#!/usr/bin/env python3
"""Resource checks and real packet codec tests against minimal API stubs.
Not a substitute for a Forge build or an in-game sound check.
"""
import json,re,subprocess,tempfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[2];JAVA=ROOT/'src/main/java/com/yourname/radaraddon'
def run(args,**kwargs):return subprocess.run(args,check=True,capture_output=True,text=True,**kwargs)
resources=ROOT/'src/main/resources/assets/radaraddon'
sounds=json.loads((resources/'sounds.json').read_text())
for lang in ['zh_cn','en_us']:
 texts=json.loads((resources/f'lang/{lang}.json').read_text())
 for event in ['naval_cannon_fire','naval_cannon_fire_far','naval_shell_explode_near','naval_shell_explode_far']:
  assert sounds[event]['subtitle'] in texts
  entries=sounds[event]['sounds'];assert len(entries)==1
  a=entries[0];assert a['stream'] is False and a['volume']==1.0
  p=resources/'sounds'/(a['name'].split(':')[1]+'.ogg');assert p.exists()
  d=json.loads(run(['ffprobe','-v','error','-show_streams','-of','json',str(p)]).stdout)['streams'][0]
  assert d['codec_name']=='vorbis' and d['channels']==1 and d['sample_rate']=='44100'
# Ported onto integrate-20261014 (10-29): baseline is the integrate commit before the port, not GPT's old main e16ed2e.
BASE='d596b1e4'
base=run(['git','show',BASE+':src/main/java/com/yourname/radaraddon/network/RadarAddonNetwork.java'],cwd=ROOT).stdout
current=(JAVA/'network/RadarAddonNetwork.java').read_text()
def packets(s):
 s=re.sub(r'/\*.*?\*/|//[^\n]*','',s,flags=re.S)
 return re.findall(r'INSTANCE\.registerMessage\(\s*id\+\+,\s*([\w.]+)\.class',s)
assert packets(base)==packets(current)
if len(packets(current))>256: print('BASELINE WARNING: existing main channel has',len(packets(current)),'registrations; this task adds none. Requires separate channel audit.')
_proto=re.search(r'PROTOCOL_VERSION = "(\d+)"',current)
assert _proto and int(_proto.group(1))>=373, 'main protocol at least 373 (naval audio playAudio tail)'
# Sound-only changes must retain the old explosion visuals and damage statements.
for rel in ['munitions/big_cannon/NavalWarhead.java','munitions/WariumBlastFx.java']:
 old=run(['git','show',BASE+':src/main/java/com/yourname/radaraddon/'+rel],cwd=ROOT).stdout
 new=(JAVA/rel).read_text()
 for line in old.splitlines():
  if any(x in line for x in ['sphereBlast(', 'withEntityDamage(', 'onPercent(', 'hurtNearby(', 'new WariumBlastKnock(', 'splashNearbyShips(', 'NavalGunFx.send(']):assert line in new
with tempfile.TemporaryDirectory() as tmp:
 t=Path(tmp)
 def write(name,body):
  p=t/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body)
 write('net/minecraft/network/FriendlyByteBuf.java', '''package net.minecraft.network;
import java.nio.ByteBuffer;
public class FriendlyByteBuf {
 private final ByteBuffer b=ByteBuffer.allocate(1024);
 public void writeDouble(double v){b.putDouble(v);} public double readDouble(){return b.getDouble();}
 public void writeFloat(float v){b.putFloat(v);} public float readFloat(){return b.getFloat();}
 public void writeByte(byte v){b.put(v);} public byte readByte(){return b.get();}
 public void writeBoolean(boolean v){b.put((byte)(v?1:0));} public boolean readBoolean(){return b.get()!=0;}
 public int size(){return b.position();} public void flip(){b.flip();} public int remaining(){return b.remaining();}
}''')
 write('net/minecraftforge/network/NetworkEvent.java','''package net.minecraftforge.network;
public class NetworkEvent { public static class Context {public void enqueueWork(Runnable r){} public void setPacketHandled(boolean b){}} }''')
 write('com/yourname/radaraddon/network/SafeClientDispatch.java','''package com.yourname.radaraddon.network;
public class SafeClientDispatch {public static void run(String name,Class<?> c,Object o){}}''')
 for name in ['NukeSpectaclePacket','WariumBlastFxPacket']:
  write(f'com/yourname/radaraddon/network/{name}.java',(JAVA/f'network/{name}.java').read_text())
 write('PacketRoundTrip.java','''import net.minecraft.network.FriendlyByteBuf;
import com.yourname.radaraddon.network.*;
public class PacketRoundTrip {
 public static void main(String[] args) {
  if(!new NukeSpectaclePacket(1,2,3,(byte)1).playAudio || !new WariumBlastFxPacket(1,2,3,10).playAudio) throw new AssertionError("legacy defaults");
  int cases=0;
  for(boolean audio:new boolean[]{false,true}) for(byte kind=0;kind<6;kind++) {
   FriendlyByteBuf b=new FriendlyByteBuf();
   NukeSpectaclePacket.encode(new NukeSpectaclePacket(-123.25,64.5,9000.125,kind,audio),b);
   if(b.size()!=26)throw new AssertionError("spectacle size");
   WariumBlastFxPacket.encode(new WariumBlastFxPacket(-123.25,64.5,9000.125,22.75f,audio),b);
   if(b.size()!=55)throw new AssertionError("blast size");
   b.flip();NukeSpectaclePacket n=NukeSpectaclePacket.decode(b);WariumBlastFxPacket w=WariumBlastFxPacket.decode(b);
   if(n.x!=-123.25||n.y!=64.5||n.z!=9000.125||n.kind!=kind||n.playAudio!=audio)throw new AssertionError("spectacle roundtrip");
   if(w.x!=-123.25||w.y!=64.5||w.z!=9000.125||w.power!=22.75f||w.playAudio!=audio||b.remaining()!=0)throw new AssertionError("blast roundtrip/boundary");
   cases++;
  }
  System.out.println("Packet codec PASS: "+cases+" paired roundtrips; true/false, all six visual kinds, default audio, exact framing.");
 }
}''')
 run(['javac','--release','17','-d',str(t/'classes')]+[str(p) for p in t.rglob('*.java')])
 print(run(['java','-cp',str(t/'classes'),'PacketRoundTrip']).stdout.strip())
print('Resources PASS: 4 mono Vorbis assets, event references and both subtitle languages.')
print('Packet registration order unchanged:',len(packets(current)),'types; protocol:',re.search(r'PROTOCOL_VERSION\s*=\s*"([^"]+)"',current).group(1))
print('Blast damage/knockback call preservation: PASS (source check only).')
