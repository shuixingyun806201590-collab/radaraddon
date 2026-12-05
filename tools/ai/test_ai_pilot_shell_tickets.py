"""Execute the actual AiPilotTickets class; fixtures model leases and world-scoped shells.
Does not claim ChunkMap weaving or game performance. --baseline reproduces shell regression.
"""
from pathlib import Path
import argparse,shutil,subprocess,tempfile
ROOT=Path(__file__).resolve().parents[2]
REL='src/main/java/com/yourname/radaraddon/ai/AiPilotTickets.java'
STUBS={
'com/yourname/radaraddon/RadarAddonMod.java':'''package com.yourname.radaraddon; public class RadarAddonMod {public static final Log LOGGER=new Log();public static class Log {public void warn(String s,Object... x){} public void info(String s,Object... x){}}}''',
'net/minecraft/server/level/ServerLevel.java':'''package net.minecraft.server.level; import java.util.*;public class ServerLevel {public boolean live=true;public Set<Long> leases=new HashSet<>(),shells=new HashSet<>(),participants=new HashSet<>();}''',
'net/minecraft/server/level/ServerPlayer.java':'''package net.minecraft.server.level; public class ServerPlayer {public Object world; public ServerPlayer(Object w){world=w;} public Object level(){return world;}}''',
'com/verr1/taov/unstable/blocks/AiBoundFakePlayer.java':'''package com.verr1.taov.unstable.blocks; import net.minecraft.server.level.ServerPlayer;public class AiBoundFakePlayer extends ServerPlayer {private long ownerId;public AiBoundFakePlayer(Object w,long id){super(w);ownerId=id;}}''',
'com/verr1/taov/unstable/blocks/DerivedPilot.java':'''package com.verr1.taov.unstable.blocks;public class DerivedPilot extends AiBoundFakePlayer {public DerivedPilot(Object w,long id){super(w,id);}}''',
'com/yourname/radaraddon/vs2/VS2ReflectionHelper.java':'''package com.yourname.radaraddon.vs2; import net.minecraft.server.level.ServerLevel; public class VS2ReflectionHelper {public static boolean isLiveMinecraftLevel(ServerLevel l){return l.live;}}''',
'com/yourname/radaraddon/ai/AiFarKeep.java':'''package com.yourname.radaraddon.ai;import net.minecraft.server.level.ServerLevel;public class AiFarKeep {public static boolean holdsChunksFor(ServerLevel l,long id){return l.leases.contains(id);}}''',
'com/yourname/radaraddon/ai/distant/CombatRetention.java':'''package com.yourname.radaraddon.ai.distant;import net.minecraft.server.level.ServerLevel;public class CombatRetention {public static boolean participant(ServerLevel l,long id){return l.participants.contains(id);}}''',
'com/yourname/radaraddon/campaign/CampaignShell.java':'''package com.yourname.radaraddon.campaign;import net.minecraft.server.level.ServerLevel;public class CampaignShell {public static boolean isShell(ServerLevel l,long id){return l.shells.contains(id);}}''',
}
HARNESS=r'''import net.minecraft.server.level.*;import com.verr1.taov.unstable.blocks.*;import com.yourname.radaraddon.ai.AiPilotTickets;
public class Probe {static int n;static void ck(boolean ok,String s){n++;if(!ok)throw new AssertionError(s);}
public static void main(String[] args){
ServerLevel a=new ServerLevel(),b=new ServerLevel();AiBoundFakePlayer pilot=new AiBoundFakePlayer(a,7);
a.shells.add(7L);ck(AiPilotTickets.skip(pilot),"campaign shell without a follow ticket must not regain view-distance loading");
ck(!AiPilotTickets.skip(new AiBoundFakePlayer(b,7)),"shell status is world scoped");
a.shells.clear();ck(!AiPilotTickets.skip(pilot),"released shell without a lease returns to ordinary ticket handling");
a.leases.add(7L);ck(AiPilotTickets.skip(pilot),"physical owned hull with lease still skipped");
ck(!AiPilotTickets.skip(new ServerPlayer(a)),"real player retains tickets");
ck(!AiPilotTickets.skip(new AiBoundFakePlayer(a,8)),"wild hull retains tickets");
ck(!AiPilotTickets.skip(new DerivedPilot(a,7)),"unrecognized subclass remains untouched");
ck(!AiPilotTickets.skip(new AiBoundFakePlayer(a,0)),"invalid hull id rejected");
a.live=false;ck(!AiPilotTickets.skip(pilot),"fake world guarded");a.live=true;
ck(!AiPilotTickets.skip(new AiBoundFakePlayer(new Object(),7)),"non-server world guarded");
a.leases.clear();ck(!AiPilotTickets.skip(pilot),"stale or released lease retains original rule");
a.participants.add(7L);ck(AiPilotTickets.skip(pilot),"combat pilot without world ticket must be skipped, including while awaiting range expiry");
ck(!AiPilotTickets.skip(new AiBoundFakePlayer(b,7)),"participant without tickets is dimension scoped");
a.participants.clear();ck(!AiPilotTickets.skip(pilot),"released combat pilot without other custody is ordinary");
ck(!AiPilotTickets.skip(null),"null guarded");System.out.println("PASS actual pilot gate: "+n+" cases; runtime weaving not tested");}}
'''
def run(source):
 with tempfile.TemporaryDirectory(prefix='ai-pilot-gate-') as tmp:
  root=Path(tmp);entries=dict(STUBS);entries['com/yourname/radaraddon/ai/AiPilotTickets.java']=source;entries['Probe.java']=HARNESS;files=[]
  for name,text in entries.items():
   p=root/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text,encoding='utf-8');files.append(str(p))
  compiler=[shutil.which('javac'),'--release','17'] if shutil.which('javac') else ['java','-m','jdk.compiler/com.sun.tools.javac.Main','-source','17','-target','17','-Xlint:-options']
  result=subprocess.run([*compiler,'-encoding','UTF-8','-d',str(root/'out'),*files],capture_output=True,text=True)
  if result.returncode:raise RuntimeError(result.stderr)
  return subprocess.run([shutil.which('java'),'-cp',str(root/'out'),'Probe'],capture_output=True,text=True)
if __name__=='__main__':
 parser=argparse.ArgumentParser();parser.add_argument('--baseline',action='store_true');args=parser.parse_args()
 source=(ROOT/REL).read_text(encoding='utf-8')
 if args.baseline:source=subprocess.check_output(['git','show','cf9c5b88b:'+REL],cwd=ROOT).decode('utf-8')
 result=run(source);print(result.stdout+result.stderr,end='')
 if args.baseline:
  assert result.returncode!=0 and 'campaign shell without a follow ticket' in result.stderr
  print('EXPECTED BASELINE FAILURE: shell pilot regains view-distance loading')
 else:
  if result.returncode:raise SystemExit(result.returncode)
  old='&& !com.yourname.radaraddon.campaign.CampaignShell.isShell(sl, id)'
  assert old in source
  result=run(source.replace(old,'&& true'))
  assert result.returncode!=0 and 'campaign shell without a follow ticket' in result.stderr
  print('EXPECTED MUTANT FAILURE: shell exception removed')
