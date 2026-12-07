"""Production helper tests plus actual Minecraft bytecode placement and TAOV cancellation contract."""
from pathlib import Path
import subprocess,tempfile,os
ROOT=Path(__file__).resolve().parents[2]
FAST=next((Path.home()/'.gradle/caches/modules-2/files-2.1/it.unimi.dsi/fastutil/8.5.9').rglob('fastutil-8.5.9.jar'))
MC=ROOT/'build/fg_cache/net/minecraftforge/forge/1.20.1-47.2.0_mapped_official_1.20.1/forge-1.20.1-47.2.0_mapped_official_1.20.1.jar'
TAOV=Path('D:/CodexBuilds/radar-ai-perf-1203/build/ai-perf-live/game/mods/The Adventure of Valkyrien-Skies Forge-1.20.1-0.7.21-all.jar')
def disasm(jar,cls):return subprocess.check_output(['javap','-classpath',str(jar),'-c','-p',cls],text=True)
s=disasm(MC,'net.minecraft.server.level.ChunkMap');a=s.index('  public void move(');lines=s[a:].splitlines();end=next(i for i,l in enumerate(lines) if i and l.startswith('  ') and not l.startswith('    ') and l.strip());body='\n'.join(lines[:end])
first=body.index('// Field viewDistance:I')
assert body.index('DistanceManager.addPlayer:')<first
assert body.index('DistanceManager.removePlayer:')<first
assert body.index('PlayerMap.ignorePlayer:')<first
assert body.index('PlayerMap.unIgnorePlayer:')<first
assert body.index('PlayerMap.updatePlayer:')<first
assert body.count('Int2ObjectMap.values:')==1
assert 'iconst_1' in body[first:first+100] and 'iadd' in body[first:first+140]
assert body.index('TrackedEntity.updatePlayers:')<first
s=disasm(TAOV,'com.verr1.taov.mixin.cursed.MixinChunkMap')
assert 'AiBoundFakePlayer' in s and 'CallbackInfo.cancel:()V' in s
print('PASS actual Minecraft bookkeeping precedes send radius; TAOV cancels inner sends')
S={
'net/minecraft/server/level/ServerPlayer.java':'package net.minecraft.server.level; public class ServerPlayer{public int getId(){return 7;}}',
'net/minecraftforge/common/util/FakePlayer.java':'package net.minecraftforge.common.util; public class FakePlayer extends net.minecraft.server.level.ServerPlayer{}',
'com/verr1/taov/unstable/blocks/AiBoundFakePlayer.java':'package com.verr1.taov.unstable.blocks;public class AiBoundFakePlayer extends net.minecraftforge.common.util.FakePlayer{}',
'com/verr1/controlcraft/foundation/camera/CameraBoundFakePlayer.java':'package com.verr1.controlcraft.foundation.camera;public class CameraBoundFakePlayer extends net.minecraftforge.common.util.FakePlayer{}',
'Probe.java':'''import com.yourname.radaraddon.ai.AiPilotClientWork;import net.minecraft.server.level.ServerPlayer;import net.minecraftforge.common.util.FakePlayer;import com.verr1.taov.unstable.blocks.AiBoundFakePlayer;import com.verr1.controlcraft.foundation.camera.CameraBoundFakePlayer;import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
public class Probe{static int n;static void check(boolean b){n++;if(!b)throw new AssertionError("case "+n);}public static void main(String[] args){ServerPlayer real=new ServerPlayer(),ai=new AiBoundFakePlayer(),other=new FakePlayer(),camera=new CameraBoundFakePlayer();check(!AiPilotClientWork.headless(real));check(AiPilotClientWork.headless(ai));check(!AiPilotClientWork.headless(other));check(!AiPilotClientWork.headless(camera));check(!AiPilotClientWork.headless(null));for(int r:new int[]{0,2,13,32}){check(AiPilotClientWork.sendLoopRadius(r,real)==r);check(AiPilotClientWork.sendLoopRadius(r,camera)==r);check(AiPilotClientWork.sendLoopRadius(r,ai)==-1);}Int2ObjectOpenHashMap<Object> map=new Int2ObjectOpenHashMap<>();for(int i=0;i<2000;i++)map.put(i,new Object());Object self=map.get(7);var chosen=AiPilotClientWork.selfTracker(map,ai);check(chosen.size()==1&&chosen.iterator().next()==self);check(map.size()==2000);map.remove(7);check(AiPilotClientWork.selfTracker(map,ai).isEmpty());check(map.size()==1999);System.out.println("PASS actual helper "+n+" checks; 2000 candidates -> self only, no map mutation");}}
'''}
source=(ROOT/'src/main/java/com/yourname/radaraddon/ai/AiPilotClientWork.java').read_text(encoding='utf8')
def run(src):
 with tempfile.TemporaryDirectory(prefix='ai-client-work-') as t:
  root=Path(t);entries=dict(S);entries['com/yourname/radaraddon/ai/AiPilotClientWork.java']=src;files=[]
  for name,body in entries.items():
   p=root/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body,encoding='utf8');files.append(str(p))
  subprocess.run(['javac','-J-Xmx128m','--release','17','-encoding','UTF-8','-cp',str(FAST),'-d',str(root/'out'),*files],check=True)
  return subprocess.run(['java','-Xmx128m','-cp',str(root/'out')+os.pathsep+str(FAST),'Probe'],text=True,capture_output=True)
r=run(source);print(r.stdout,end='');assert r.returncode==0,r.stderr
for label,changed in [('old-radius',source.replace('return -1;', 'return original;')),('lose-own-tracker',source.replace('ObjectLists.singleton(self)','ObjectLists.emptyList()'))]:
 r=run(changed);assert r.returncode!=0 and 'AssertionError' in r.stderr,(label,r.stderr);print('PASS regression rejected:',label)
