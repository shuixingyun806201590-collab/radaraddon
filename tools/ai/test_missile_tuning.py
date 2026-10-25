"""Real command tree/Brigadier, SavedData boundary stubs and production flight kernels. No game claim."""
import ast, os, shutil, subprocess, tempfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[2]
SRC=ROOT/'src/main/java/com/yourname/radaraddon'
tree=ast.parse((ROOT/'tools/ai/probe_flight_kernel.py').read_text(encoding='utf8'))
names=next(ast.literal_eval(n.value) for n in ast.walk(tree) if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='names' for t in n.targets))
names += ['flight/'+s+'.java' for s in ['MissileFlightScale','MissileTuningData','MissileTuningCommands']]
STUBS={
'com/yourname/radaraddon/deadlystrike/FoxGuideLog.java':'''package com.yourname.radaraddon.deadlystrike; public final class FoxGuideLog {public static void emit(String h,String l,String m,String d){}}''',
'com/yourname/radaraddon/guidance/SeekerGLimit.java':'''package com.yourname.radaraddon.guidance; public final class SeekerGLimit {public static final double AI_G_MUL=0.92;}''',
'net/minecraft/nbt/CompoundTag.java':'''package net.minecraft.nbt; public class CompoundTag {java.util.Map<String,Double> m=new java.util.HashMap<>();public double getDouble(String k){return m.getOrDefault(k,0d);}public void putDouble(String k,double v){m.put(k,v);}}''',
'net/minecraft/world/level/saveddata/SavedData.java':'''package net.minecraft.world.level.saveddata;public abstract class SavedData{public boolean dirty;public void setDirty(){dirty=true;}public abstract net.minecraft.nbt.CompoundTag save(net.minecraft.nbt.CompoundTag t);}''',
'net/minecraft/server/level/ServerLevel.java':'''package net.minecraft.server.level; public class ServerLevel{public ServerLevel root=this;public final Storage store=new Storage();public ServerLevel getServer(){return root;}public ServerLevel overworld(){return root;}public Storage getDataStorage(){return store;}public static class Storage{java.util.Map<String,net.minecraft.world.level.saveddata.SavedData> m=new java.util.HashMap<>();public <T extends net.minecraft.world.level.saveddata.SavedData>T computeIfAbsent(java.util.function.Function<net.minecraft.nbt.CompoundTag,T> f,java.util.function.Supplier<T> s,String n){return (T)m.computeIfAbsent(n,k->s.get());}}}''',
'net/minecraft/network/chat/Component.java':'''package net.minecraft.network.chat;public record Component(String text){public static Component literal(String s){return new Component(s);}}''',
'net/minecraft/commands/CommandSourceStack.java':'''package net.minecraft.commands;public class CommandSourceStack{public net.minecraft.server.level.ServerLevel level;public int permission=2;public String feedback;public CommandSourceStack(net.minecraft.server.level.ServerLevel l){level=l;}public boolean hasPermission(int i){return permission>=i;}public net.minecraft.server.level.ServerLevel getLevel(){return level;}public void sendFailure(net.minecraft.network.chat.Component c){feedback=c.text();}public void sendSuccess(java.util.function.Supplier<net.minecraft.network.chat.Component> c,boolean b){feedback=c.get().text();}}''',
'net/minecraft/commands/Commands.java':'''package net.minecraft.commands;public class Commands{public static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> literal(String s){return com.mojang.brigadier.builder.LiteralArgumentBuilder.literal(s);}public static <T> com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack,T> argument(String s,com.mojang.brigadier.arguments.ArgumentType<T> a){return com.mojang.brigadier.builder.RequiredArgumentBuilder.argument(s,a);}}''',
'net/minecraftforge/event/RegisterCommandsEvent.java':'''package net.minecraftforge.event;public record RegisterCommandsEvent(com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack> getDispatcher){}''',
'net/minecraftforge/eventbus/api/SubscribeEvent.java':'''package net.minecraftforge.eventbus.api;public @interface SubscribeEvent{}''',
'net/minecraftforge/fml/common/Mod.java':'''package net.minecraftforge.fml.common;public @interface Mod{public @interface EventBusSubscriber{String modid();Bus bus();public enum Bus{FORGE}}}'''
}
HARNESS=r'''package com.yourname.radaraddon.flight;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.nbt.CompoundTag;
public class TuningProbe {
 static int n;static void check(boolean b,String m){if(!b)throw new AssertionError(m);n++;}
 static void near(double a,double b,double tol,String m){check(Double.isFinite(a)&&Math.abs(a-b)<=tol,m+" "+a+" vs "+b);}
 static FlightSample sample(){var s=new FlightSample();s.aero=true;s.powered=true;s.py=63;s.bodyX=s.desiredX=1;s.vx=1;
  s.turnScale=1;s.maxAoADeg=20;s.overshootRad=Math.PI;s.maxSpeed=8;s.minSpeed=.1;s.thrustPerTick=.2;s.burnTicks=100000;s.boostThrustMultiplier=1;s.poweredDrag=.998;s.coastDrag=.99;s.dragCoeff=.00625;s.structG=200;s.minControlSpeed=1;s.maxTurnDegPerTick=8;s.distAim=1e9;return s;}
 static double fly(MissileFlightScale t){double vx=1,vy=0,vz=0;for(int i=0;i<4000;i++){
  var s=sample();s.vx=vx;s.vy=vy;s.vz=vz;t.apply(s);var w=FlightKernelWork.integrate(s,1);vx=w.vx;vy=w.vy;vz=w.vz;
  check(Double.isFinite(vx+vy+vz),"finite aero");check(Math.sqrt(vx*vx+vy*vy+vz*vz)<=s.maxSpeed+1e-8,"aero cap");}
  return Math.sqrt(vx*vx+vy*vy+vz*vz);}
 static double rigid(MunitionProfile p,int ticks){var s=p.initialState();var e=new EnvironmentSnapshot();e.gravityY=0;
  var cmd=new FlightCommand();var r=new FlightStepResult();var scratch=new FlightScratch();
  for(int i=0;i<ticks;i++){FlightKernelWork.step(p,s,cmd,e,r,scratch);check(r.valid,"rigid valid");s.copyFrom(r.nextState);}return s.velocityZ;}
 public static void main(String[] args)throws Exception{
  var dispatcher=new com.mojang.brigadier.CommandDispatcher<CommandSourceStack>();
  MissileTuningCommands.register(new net.minecraftforge.event.RegisterCommandsEvent(dispatcher));
  var world=new ServerLevel();var nether=new ServerLevel();nether.root=world;var other=new ServerLevel();var source=new CommandSourceStack(world);
  check(dispatcher.execute("radarmissile",source)==1,"status");
  check(source.feedback.contains("×2.5")&&source.feedback.contains("×2.0"),"default feedback");
  near(MissileTuningData.get(world).scale().speed(),2.5,0,"new world speed");
  near(MissileTuningData.get(world).scale().acceleration(),2,0,"new world acceleration");
  dispatcher.execute("radarmissile speed 4",source);dispatcher.execute("radarmissile acceleration 0.5",source);
  check(MissileTuningData.get(nether)==MissileTuningData.get(world),"shared dimensions");
  check(MissileTuningData.get(other).scale().equals(MissileFlightScale.WORLD_DEFAULT),"world isolation");
  var d=MissileTuningData.get(world);check(d.dirty,"save dirty");
  check(MissileTuningData.load(d.save(new CompoundTag())).scale().equals(new MissileFlightScale(4,.5)),"save roundtrip");
  for(String invalid:new String[]{"0","-1","16.1","NaN","Infinity","1e309"}){
   try{dispatcher.execute("radarmissile speed "+invalid,source);}catch(com.mojang.brigadier.exceptions.CommandSyntaxException expected){}
   check(d.scale().speed()==4,"reject "+invalid);
  }
  source.permission=0;try{dispatcher.execute("radarmissile reset",source);throw new AssertionError("permission");}catch(com.mojang.brigadier.exceptions.CommandSyntaxException expected){}source.permission=2;
  dispatcher.execute("radarmissile reset",source);check(d.scale().equals(MissileFlightScale.WORLD_DEFAULT),"reset both");
  dispatcher.execute("radarmissile reset",source);check(d.scale().equals(MissileFlightScale.WORLD_DEFAULT),"reset never compounds");
  var legacy=new CompoundTag();legacy.putDouble("Speed",1);legacy.putDouble("Acceleration",1);
  check(MissileTuningData.load(legacy).scale().isDefault(),"explicit legacy settings preserved");
  check(MissileTuningData.load(new CompoundTag()).scale().equals(MissileFlightScale.WORLD_DEFAULT),"missing fields use preset");
  var corrupt=new CompoundTag();corrupt.putDouble("Speed",Double.NaN);corrupt.putDouble("Acceleration",-9);
  check(MissileTuningData.load(corrupt).scale().equals(MissileFlightScale.WORLD_DEFAULT),"corrupt save fallback");
  corrupt.putDouble("Speed",3);
  check(MissileTuningData.load(corrupt).scale().equals(new MissileFlightScale(3,2)),"valid field preserved on partial corruption");
  var a=sample();var b=sample();MissileFlightScale.DEFAULT.apply(b);
  for(var f:FlightSample.class.getFields())check(java.util.Objects.equals(f.get(a),f.get(b)),"default bit identity "+f.getName());
  var tuned=new MissileFlightScale(4,2);tuned.apply(b);near(b.maxSpeed,32,0,"4x cap");near(b.thrustPerTick,.4,0,"2x thrust");
  near(b.vx,1,0,"no instant speed jump");near(b.structG,200,0,"turn G unchanged");
  b=sample();b.speedStack=3;b.coastCap=7;tuned.apply(b);near(b.speedStack,3,0,"platform unchanged");near(b.coastCap,7,0,"measured coast unchanged");
  b=sample();MissileFlightScale.WORLD_DEFAULT.apply(b);near(b.maxSpeed,20,0,"preset cap");near(b.thrustPerTick,.4,0,"preset acceleration");
  double v1=fly(MissileFlightScale.DEFAULT),v4=fly(new MissileFlightScale(4,1)),vHalf=fly(new MissileFlightScale(.5,1));
  check(v4>v1*3.9,"quad speed physically increases");near(vHalf/v1,.5,.02,"half speed");
  near(fly(new MissileFlightScale(1,4))/v1,1,.03,"accel keeps equilibrium");
  near(fly(MissileFlightScale.WORLD_DEFAULT)/v1,2.5,.03,"preset aero equilibrium");
  var p=new MunitionProfile("test:tuning",1,10000,10,100,1,1,1,0,0,0,.1,.2,0,0,0,0,0,0,0,0,1,new double[]{9000},new double[]{100},new double[]{.00001});
  check(p.withFlightScale(1,1)==p,"baseline profile identity");
  var q=p.withFlightScale(4,2);near(q.stageThrustNewtons(0),200,0,"rigid thrust");near(q.stageMassFlowKgPerSecond(0),p.stageMassFlowKgPerSecond(0),0,"fuel flow unchanged");
  double r1=rigid(p,10000),r4=rigid(p.withFlightScale(4,1),40000);near(r4/r1,4,.03,"rigid equilibrium4");
  check(rigid(p.withFlightScale(1,4),10)>rigid(p,10)*3.9,"rigid acceleration4");
  check(MunitionProfile.prototypeBomb().withFlightScale(4,4).stageCount()==0,"unpowered excluded");
  for(double speed:new double[]{.1,.5,1,4,16})for(double accel:new double[]{.1,1,4,16}){
   var profile=p.withFlightScale(speed,accel);var state=profile.initialState();state.velocityZ=2000;
   var env=new EnvironmentSnapshot();env.gravityY=0;var result=new FlightStepResult();var scratch=new FlightScratch();var cmd=new FlightCommand();
   for(int tick=0;tick<120;tick++){
    FlightKernelWork.step(profile,state,cmd,env,result,scratch);check(result.valid,"live retune finite "+speed+"/"+accel);
    check(result.nextState.velocityZ>=0,"passive drag never reverses flight");state.copyFrom(result.nextState);
   }
  }
  System.out.println("PASS "+n+" checks: real commands/permissions/persistence and aero+rigid tuning; game NOT_RUN; speeds="+v1+","+v4+","+vHalf);
 }
}'''
with tempfile.TemporaryDirectory(prefix='missile-tuning-') as folder:
 folder=Path(folder);files=[SRC/n for n in names]
 for name,source in STUBS.items():
  f=folder/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(source,encoding='utf8');files.append(f)
 f=folder/'TuningProbe.java';f.write_text(HARNESS,encoding='utf8');files.append(f)
 javac=shutil.which('javac');assert javac,'JDK required'
 jars=Path(os.environ.get('GRADLE_USER_HOME',str(Path.home()/'.gradle')))/'caches/modules-2/files-2.1/com.mojang/brigadier/1.1.8'
 jar=next(jars.rglob('*.jar'));cp=str(jar)+os.pathsep+str(folder)
 subprocess.run([javac,'-encoding','UTF-8','-cp',cp,'-d',str(folder),*map(str,files)],check=True)
 subprocess.run([str(Path(javac).with_name('java.exe' if os.name=='nt' else 'java')),'-cp',cp,'com.yourname.radaraddon.flight.TuningProbe'],check=True)
