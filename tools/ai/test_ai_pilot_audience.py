"""Only the new audience cleanup hook; reuses fixtures without rerunning prior tests."""
from pathlib import Path
import ast,subprocess,tempfile,os
ROOT=Path(__file__).resolve().parents[2]
tree=ast.parse((ROOT/'tools/ai/test_ai_pilot_client_work.py').read_text(encoding='utf8'))
S=next(ast.literal_eval(n.value) for n in tree.body if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='S' for t in n.targets))
S['net/minecraft/server/level/ServerPlayer.java']=S['net/minecraft/server/level/ServerPlayer.java'].replace('public int getId()', 'public ServerPlayer connection=this;public int getId()')
S.update({
'org/spongepowered/asm/mixin/Final.java':'package org.spongepowered.asm.mixin;public @interface Final{}',
'net/minecraft/server/level/ServerEntity.java':'package net.minecraft.server.level;public class ServerEntity{public java.util.function.Consumer<ServerPlayer> removed;public void removePairing(ServerPlayer p){removed.accept(p);}}',
'org/spongepowered/asm/mixin/Mixin.java':'package org.spongepowered.asm.mixin;public @interface Mixin{String[] targets();}',
'org/spongepowered/asm/mixin/Shadow.java':'package org.spongepowered.asm.mixin;public @interface Shadow{String[] aliases() default {};boolean remap();}',
'org/spongepowered/asm/mixin/injection/At.java':'package org.spongepowered.asm.mixin.injection;public @interface At{String value();}',
'org/spongepowered/asm/mixin/injection/Inject.java':'package org.spongepowered.asm.mixin.injection;public @interface Inject{String[] method();At at();boolean cancellable();boolean remap();int require();}',
'org/spongepowered/asm/mixin/injection/callback/CallbackInfo.java':'package org.spongepowered.asm.mixin.injection.callback;public class CallbackInfo{public boolean cancelled;public void cancel(){cancelled=true;}}',
'Probe.java':'''import com.yourname.radaraddon.mixin.perf.MixinAiPilotEntityAudience;import net.minecraft.server.level.ServerPlayer;import net.minecraftforge.common.util.FakePlayer;import com.verr1.taov.unstable.blocks.AiBoundFakePlayer;import com.verr1.controlcraft.foundation.camera.CameraBoundFakePlayer;import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;import java.util.*;
public class Probe extends MixinAiPilotEntityAudience {Set<ServerPlayer> seen=new HashSet<>();int removes;public Probe(){try{var f=MixinAiPilotEntityAudience.class.getDeclaredField("f_140475_");f.setAccessible(true);f.set(this,seen);var e=MixinAiPilotEntityAudience.class.getDeclaredField("f_140471_");e.setAccessible(true);var se=new net.minecraft.server.level.ServerEntity();se.removed=p->removes++;e.set(this,se);}catch(Exception e){throw new RuntimeException(e);}}static java.lang.reflect.Method hook;static int n;static void check(boolean b){n++;if(!b)throw new AssertionError("case "+n);}boolean update(ServerPlayer p)throws Exception{CallbackInfo ci=new CallbackInfo();hook.invoke(this,p,ci);return ci.cancelled;}public static void main(String[] args)throws Exception{hook=MixinAiPilotEntityAudience.class.getDeclaredMethod("radar$headlessAudience",ServerPlayer.class,CallbackInfo.class);hook.setAccessible(true);Probe h=new Probe();ServerPlayer ai=new AiBoundFakePlayer(),real=new ServerPlayer(),camera=new CameraBoundFakePlayer(),generic=new FakePlayer();h.seen.add(ai);h.seen.add(real);h.seen.add(camera);h.seen.add(generic);check(h.update(ai)&&!h.seen.contains(ai)&&h.removes==1);check(h.update(ai)&&h.removes==1);check(!h.update(real)&&h.seen.contains(real));check(!h.update(camera)&&h.seen.contains(camera));check(!h.update(generic)&&h.seen.contains(generic));for(int i=0;i<2000;i++){Probe p=new Probe();p.seen.add(ai);p.seen.add(real);check(p.update(ai)&&p.seen.size()==1&&p.seen.contains(real));}System.out.println("PASS actual audience hook "+n+" checks; stale fake pairings removed, real viewers retained");}}
'''})
FAST=next((Path.home()/'.gradle/caches/modules-2/files-2.1/it.unimi.dsi/fastutil/8.5.9').rglob('fastutil-8.5.9.jar'))
for name in ['ai/AiPilotClientWork','mixin/perf/MixinAiPilotEntityAudience']:
 S['com/yourname/radaraddon/'+name+'.java']=(ROOT/'src/main/java/com/yourname/radaraddon'/f'{name}.java').read_text(encoding='utf8')
def run(mutant=False):
 with tempfile.TemporaryDirectory(prefix='ai-audience-') as t:
  root=Path(t);files=[]
  for name,body in S.items():
   if mutant and name.endswith('MixinAiPilotEntityAudience.java'):body=body.replace('if (f_140475_.remove(player.connection)) f_140471_.removePairing(player);','')
   p=root/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body,encoding='utf8');files.append(str(p))
  subprocess.run(['javac','-J-Xmx128m','--release','17','-encoding','UTF-8','-cp',str(FAST),'-d',str(root/'out'),*files],check=True)
  return subprocess.run(['java','-Xmx128m','-cp',str(root/'out')+os.pathsep+str(FAST),'Probe'],text=True,capture_output=True)
r=run();print(r.stdout,end='');assert r.returncode==0,r.stderr
r=run(True);assert r.returncode!=0 and 'AssertionError' in r.stderr;print('PASS stale-pair leak regression rejected')
