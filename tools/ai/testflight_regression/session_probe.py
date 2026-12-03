#!/usr/bin/env python3
"""Execute real test-flight commands/events/sessions against explicit MC/Forge/VS boundary fixtures.

This is a lifecycle and registration harness, not a Forge build, Mixin transformation, or game run.
Production Java is compiled unchanged with the installed JDK module at Java 17 language/bytecode level.
"""
import argparse
import json
from pathlib import Path
import subprocess
import tempfile


SOURCES = {
    "javax/annotation/Nullable.java": "package javax.annotation; public @interface Nullable {}",
    "org/joml/Quaterniondc.java": "package org.joml; public interface Quaterniondc { double x(); double y(); double z(); double w(); }",
    "org/joml/Quaterniond.java": """package org.joml; public final class Quaterniond implements Quaterniondc {
      public double x,y,z,w=1; public Quaterniond(){} public Quaterniond(Quaterniondc q){x=q.x();y=q.y();z=q.z();w=q.w();}
      public double x(){return x;} public double y(){return y;} public double z(){return z;} public double w(){return w;}}
    """,
    "net/minecraft/resources/ResourceKey.java": """package net.minecraft.resources; public record ResourceKey<T>(String name) {}""",
    "net/minecraft/world/level/Level.java": """package net.minecraft.world.level;
      import net.minecraft.resources.ResourceKey;
      public class Level { public boolean live=true; private final ResourceKey<Level> key;
      public Level(String name){key=new ResourceKey<>(name);} public ResourceKey<Level> dimension(){return key;} }
    """,
    "net/minecraft/server/level/ServerLevel.java": """package net.minecraft.server.level;
      public class ServerLevel extends net.minecraft.world.level.Level {public ServerLevel(String name){super(name);}}""",
    "net/minecraft/world/phys/Vec3.java": """package net.minecraft.world.phys; public final class Vec3 {
      public final double x,y,z; public static final Vec3 ZERO=new Vec3(0,0,0);
      public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;} }
    """,
    "net/minecraft/world/entity/Entity.java": """package net.minecraft.world.entity;
      import java.util.UUID; import net.minecraft.world.level.Level;
      public class Entity { public final UUID uuid=UUID.randomUUID(); public Level world; public Entity vehicle;
      public boolean removed; public Entity(Level level){world=level;} public UUID getUUID(){return uuid;}
      public Level level(){return world;} public Entity getVehicle(){return vehicle;} public boolean isRemoved(){return removed;} }
    """,
    "net/minecraft/world/entity/LivingEntity.java": """package net.minecraft.world.entity;
      public class LivingEntity extends Entity { public boolean alive=true;
      public LivingEntity(net.minecraft.world.level.Level world){super(world);} public boolean isAlive(){return alive;} }
    """,
    "net/minecraft/network/chat/Component.java": """package net.minecraft.network.chat;
      public record Component(String text){public static Component literal(String text){return new Component(text);}}""",
    "net/minecraft/server/players/PlayerList.java": """package net.minecraft.server.players;
      import java.util.*; import net.minecraft.server.level.ServerPlayer;
      public class PlayerList { public final Map<UUID,ServerPlayer> players=new HashMap<>();
      public ServerPlayer getPlayer(UUID id){return players.get(id);} }
    """,
    "net/minecraft/server/MinecraftServer.java": """package net.minecraft.server;
      public class MinecraftServer {public final net.minecraft.server.players.PlayerList list=new net.minecraft.server.players.PlayerList();
      public net.minecraft.server.players.PlayerList getPlayerList(){return list;} }
    """,
    "net/minecraft/server/level/ServerPlayer.java": """package net.minecraft.server.level;
      import java.util.*; import net.minecraft.server.MinecraftServer; import net.minecraft.world.entity.LivingEntity;
      import net.minecraft.world.phys.Vec3; import net.minecraft.commands.CommandSourceStack; import net.minecraft.network.chat.Component;
      public class ServerPlayer extends LivingEntity {public MinecraftServer server; public int permission=2; public boolean spectator;
      public Vec3 look=new Vec3(0,0,1); public final List<String> messages=new ArrayList<>();
      public ServerPlayer(MinecraftServer server,ServerLevel world){super(world);this.server=server;server.list.players.put(getUUID(),this);}
      public MinecraftServer getServer(){return server;} public ServerLevel serverLevel(){return (ServerLevel)world;}
      public boolean isSpectator(){return spectator;} public Vec3 getLookAngle(){return look;}
      public CommandSourceStack createCommandSourceStack(){return new CommandSourceStack(this);}
      public void sendSystemMessage(Component c){messages.add(c.text());} }
    """,
    "net/minecraft/commands/CommandSourceStack.java": """package net.minecraft.commands;
      import java.util.*; import java.util.function.Supplier; import net.minecraft.server.level.ServerPlayer; import net.minecraft.network.chat.Component;
      public class CommandSourceStack {public final ServerPlayer player; public final List<String> messages=new ArrayList<>();
      public CommandSourceStack(ServerPlayer p){player=p;} public ServerPlayer getPlayer(){return player;}
      public boolean hasPermission(int level){return player==null || player.permission>=level;}
      public void sendSuccess(Supplier<Component> message,boolean broadcast){messages.add(message.get().text());}
      public void sendFailure(Component message){messages.add(message.text());} }
    """,
    "com/mojang/brigadier/Command.java": """package com.mojang.brigadier;
      public interface Command<S>{int run(com.mojang.brigadier.context.CommandContext<S> context);}""",
    "com/mojang/brigadier/context/CommandContext.java": """package com.mojang.brigadier.context;
      import java.util.*; public class CommandContext<S>{private final S source;public final Map<String,Double> values=new HashMap<>();
      public CommandContext(S source){this.source=source;}public S getSource(){return source;}}
    """,
    "com/mojang/brigadier/arguments/DoubleArgumentType.java": """package com.mojang.brigadier.arguments;
      public record DoubleArgumentType(double minimum,double maximum){public static DoubleArgumentType doubleArg(double min,double max){return new DoubleArgumentType(min,max);}
      public static double getDouble(com.mojang.brigadier.context.CommandContext<?> c,String name){return c.values.get(name);}}
    """,
    "com/mojang/brigadier/builder/ArgumentBuilder.java": """package com.mojang.brigadier.builder;
      import java.util.*;import java.util.function.Predicate;import com.mojang.brigadier.Command;
      public class ArgumentBuilder<S,T extends ArgumentBuilder<S,T>> {public final String name; public final boolean literal;
      public Command<S> command; public Predicate<S> requirement=s->true;
      public final Map<String,ArgumentBuilder<S,?>> children=new LinkedHashMap<>();
      protected ArgumentBuilder(String n,boolean l){name=n;literal=l;}
      @SuppressWarnings("unchecked") private T self(){return (T)this;}
      public T requires(Predicate<S> p){requirement=p;return self();} public T executes(Command<S> c){command=c;return self();}
      public T then(ArgumentBuilder<S,?> child){
        // Brigadier children are keyed by node name. Catch accidental literal/argument name collisions.
        if(children.containsKey(child.name))throw new IllegalArgumentException("duplicate node: "+child.name);
        children.put(child.name,child);return self();} }
    """,
    "com/mojang/brigadier/builder/LiteralArgumentBuilder.java": """package com.mojang.brigadier.builder;
      public final class LiteralArgumentBuilder<S> extends ArgumentBuilder<S,LiteralArgumentBuilder<S>>{
      public LiteralArgumentBuilder(String name){super(name,true);}}""",
    "com/mojang/brigadier/builder/RequiredArgumentBuilder.java": """package com.mojang.brigadier.builder;
      public final class RequiredArgumentBuilder<S,T> extends ArgumentBuilder<S,RequiredArgumentBuilder<S,T>>{
      public final com.mojang.brigadier.arguments.DoubleArgumentType type;
      public RequiredArgumentBuilder(String name,com.mojang.brigadier.arguments.DoubleArgumentType type){super(name,false);this.type=type;}}""",
    "com/mojang/brigadier/CommandDispatcher.java": """package com.mojang.brigadier;
      public final class CommandDispatcher<S>{public com.mojang.brigadier.builder.LiteralArgumentBuilder<S> root;
      public void register(com.mojang.brigadier.builder.LiteralArgumentBuilder<S> root){this.root=root;}}""",
    "net/minecraft/commands/Commands.java": """package net.minecraft.commands;
      import com.mojang.brigadier.builder.*;import com.mojang.brigadier.arguments.DoubleArgumentType;
      public final class Commands {public static LiteralArgumentBuilder<CommandSourceStack> literal(String name){return new LiteralArgumentBuilder<>(name);}
      public static RequiredArgumentBuilder<CommandSourceStack,Double> argument(String name,DoubleArgumentType type){return new RequiredArgumentBuilder<>(name,type);}}
    """,
    "net/minecraftforge/eventbus/api/SubscribeEvent.java": """package net.minecraftforge.eventbus.api;
      @java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME) public @interface SubscribeEvent {}""",
    "net/minecraftforge/fml/common/Mod.java": """package net.minecraftforge.fml.common;
      public @interface Mod { @java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME)
      @interface EventBusSubscriber {String modid(); Bus bus(); enum Bus {FORGE,MOD}} }
    """,
    "net/minecraftforge/event/RegisterCommandsEvent.java": """package net.minecraftforge.event;
      public record RegisterCommandsEvent(com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack> dispatcher){
      public com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack> getDispatcher(){return dispatcher;}}""",
    "net/minecraftforge/event/TickEvent.java": """package net.minecraftforge.event;
      public class TickEvent {public enum Phase{START,END} public static class ServerTickEvent {
      public final Phase phase; private final net.minecraft.server.MinecraftServer server;
      public ServerTickEvent(Phase p,net.minecraft.server.MinecraftServer s){phase=p;server=s;}
      public net.minecraft.server.MinecraftServer getServer(){return server;}} }
    """,
    "net/minecraftforge/event/entity/player/PlayerEvent.java": """package net.minecraftforge.event.entity.player;
      import net.minecraft.world.entity.LivingEntity;
      public class PlayerEvent {private final LivingEntity entity; public PlayerEvent(LivingEntity e){entity=e;}
      public LivingEntity getEntity(){return entity;} public static class PlayerLoggedOutEvent extends PlayerEvent {public PlayerLoggedOutEvent(LivingEntity e){super(e);}}
      public static class PlayerChangedDimensionEvent extends PlayerEvent {public PlayerChangedDimensionEvent(LivingEntity e){super(e);}} }
    """,
    "net/minecraftforge/event/entity/living/LivingDeathEvent.java": """package net.minecraftforge.event.entity.living;
      public record LivingDeathEvent(net.minecraft.world.entity.LivingEntity entity){public net.minecraft.world.entity.LivingEntity getEntity(){return entity;}}""",
    "net/minecraftforge/event/server/ServerStoppingEvent.java": """package net.minecraftforge.event.server;
      public record ServerStoppingEvent(net.minecraft.server.MinecraftServer server){public net.minecraft.server.MinecraftServer getServer(){return server;}}""",
    "com/yourname/radaraddon/RadarAddonMod.java": """package com.yourname.radaraddon;
      public final class RadarAddonMod {public static final Log LOGGER=new Log();public static final class Log {public int warnings;
      public void warn(String message,Object...args){warnings++;}}} """,
    "com/yourname/radaraddon/vs2/VsPhysics.java": """package com.yourname.radaraddon.vs2;
      import java.util.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.Level;
      import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;import org.joml.*;
      public final class VsPhysics {
        public static final Map<Long,Hull> loaded=new HashMap<>();public static final Map<Entity,Hull> aboard=new HashMap<>(),deckOnly=new HashMap<>();
        public static final Map<Long,Lease> leases=new HashMap<>();public static int publishes,stops,clears;
        public static boolean reject,throwPublish;public static String error="";
        public static final class Hull {public final long id;public final Level level;public boolean held,cruise;
          public Vec3 velocity=Vec3.ZERO,position=new Vec3(100,200,300);public Quaterniond rotation=new Quaterniond();
          public Hull(long id,Level level){this.id=id;this.level=level;loaded.put(id,this);} }
        public static final class Lease {public long token;public Object ship;public Vec3 velocity,hold;public Quaterniond attitude;public boolean active=true;}
        public static Object entityShip(Entity e){return aboard.containsKey(e)?aboard.get(e):deckOnly.get(e);}
        public static Object seatedShip(Entity e){return e.getVehicle()==null?null:aboard.get(e);} public static long shipId(Object s){return s instanceof Hull h?h.id:0;}
        public static Object loadedShipById(Level l,long id){Hull h=loaded.get(id);return h!=null&&h.level==l?h:null;}
        public static boolean isShipInDimension(Level l,Object s){return s instanceof Hull h&&h.level==l;}
        public static boolean isLiveLevel(Level l){return l!=null&&l.live;}public static boolean isStaticHeld(long id){Hull h=loaded.get(id);return h!=null&&h.held;}
        public static int cruiseStepsPerSecond(Object s){return s instanceof Hull h&&h.cruise?60:-1;}
        public static Vec3 linearVelocity(Object s){return ((Hull)s).velocity;}public static Vec3 worldPos(Object s){return ((Hull)s).position;}
        public static Quaterniond rotation(Object s){return new Quaterniond(((Hull)s).rotation);}
        public static Quaterniond testFlightRotation(Object s){Quaterniond q=((Hull)s).rotation;
          if(q==null||!Double.isFinite(q.x)||!Double.isFinite(q.y)||!Double.isFinite(q.z)||!Double.isFinite(q.w)
            ||q.x*q.x+q.y*q.y+q.z*q.z+q.w*q.w<1e-16)return null;return new Quaterniond(q);}
        public static boolean testFlight(Object ship,long token,Vec3 v,Quaterniondc q,Vec3 hold){publishes++;
          if(throwPublish){throwPublish=false;throw new IllegalStateException("fixture backend error");} if(reject)return false;
          long id=shipId(ship);Lease previous=leases.get(id);if(previous!=null&&previous.active&&previous.token!=token)return false;
          Lease lease=new Lease();lease.ship=ship;lease.token=token;lease.velocity=v;lease.attitude=new Quaterniond(q);lease.hold=hold;
          leases.put(id,lease);return true;}
        public static boolean testFlightStop(Object ship,long token){stops++;long id=shipId(ship);Lease lease=leases.get(id);
          if(lease!=null&&lease.ship==ship&&lease.token==token){leases.remove(id);return true;}return false;}
        public static boolean testFlightActive(long id){Lease lease=leases.get(id);return lease!=null&&lease.active;}
        public static String testFlightError(Object ship,long token){return error;}
        public static void clearTestFlights(){leases.clear();clears++;}
      }
    """,
}


HARNESS = r"""
package com.yourname.radaraddon.testflight;
import java.util.*;
import com.mojang.brigadier.*;import com.mojang.brigadier.builder.*;import com.mojang.brigadier.context.*;
import com.yourname.radaraddon.vs2.VsPhysics;import com.yourname.radaraddon.vs2.VsPhysics.Hull;
import net.minecraft.commands.*;import net.minecraft.server.*;import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;import net.minecraft.world.phys.*;
import net.minecraftforge.event.*;import net.minecraftforge.event.entity.player.*;
import net.minecraftforge.event.entity.living.*;import net.minecraftforge.event.server.*;

public final class SessionHarness {
  static int assertions;static final List<String> cases=new ArrayList<>();
  static MinecraftServer server;static ServerLevel level;static ServerPlayer player;static Hull hull;
  static void check(boolean condition,String message){assertions++;if(!condition)throw new AssertionError(message);}
  static void close(double actual,double expected,String message){check(Math.abs(actual-expected)<1e-8,message+": "+actual+" != "+expected);}
  static void reset(){if(server!=null)TestFlightSessions.shutdown(server);VsPhysics.loaded.clear();VsPhysics.aboard.clear();VsPhysics.deckOnly.clear();VsPhysics.reject=false;VsPhysics.error="";
    server=new MinecraftServer();level=new ServerLevel("overworld");hull=new Hull(1,level);player=rider(server,level,hull);}
  static ServerPlayer rider(MinecraftServer s,ServerLevel l,Hull h){ServerPlayer p=new ServerPlayer(s,l);p.vehicle=new Entity(l);VsPhysics.aboard.put(p,h);return p;}
  static void enable(){check(TestFlightSessions.enable(player,60)==null,"enable succeeds");check(VsPhysics.testFlightActive(1),"lease starts immediately");}
  static void stopped(String reason){check(!VsPhysics.testFlightActive(1),reason);check(TestFlightSessions.status(player).contains("未启用"),reason+" clears session");}
  static void tick(){TestFlightEvents.serverTick(new TickEvent.ServerTickEvent(TickEvent.Phase.END,server));}
  static void eventCount(){var annotation=TestFlightEvents.class.getAnnotation(net.minecraftforge.fml.common.Mod.EventBusSubscriber.class);
    check(annotation!=null&&annotation.modid().equals("radaraddon")&&annotation.bus()==net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus.FORGE,"FORGE auto registration");
    int n=0;for(var method:TestFlightEvents.class.getDeclaredMethods())if(method.isAnnotationPresent(net.minecraftforge.eventbus.api.SubscribeEvent.class))n++;
    check(n==6,"all six event entry points registered");cases.add("Forge event registration");}
  static void commandTree(){reset();CommandDispatcher<CommandSourceStack> dispatcher=new CommandDispatcher<>();TestFlightEvents.registerCommands(new RegisterCommandsEvent(dispatcher));
    var root=dispatcher.root;check(root.name.equals("radar_fly"),"command name");
    check(root.children.keySet().equals(new LinkedHashSet<>(List.of("on","velocity","speed","hover","stop","off","status"))),"complete unique command nodes");
    check(root.children.get("speed").literal&&!root.children.get("velocity").literal,"literal speed does not collide with bare speed argument");
    var typed=(RequiredArgumentBuilder<CommandSourceStack,?>)root.children.get("velocity");close(typed.type.minimum(),0,"minimum");close(typed.type.maximum(),1000,"maximum");
    CommandSourceStack source=player.createCommandSourceStack();player.permission=1;check(!root.requirement.test(source),"OP gate");player.permission=2;
    check(root.requirement.test(source),"OP2 accepted");var context=new CommandContext<>(source);
    player.look=new Vec3(0,0.6,0.8);hull.rotation.y=Math.sqrt(0.5);hull.rotation.w=Math.sqrt(0.5);
    check(root.children.get("on").command.run(context)==1,"on handler");var lease=VsPhysics.leases.get(1L);
    close(lease.velocity.x,0,"world look x not double rotated");close(lease.velocity.y,36,"world look up");close(lease.velocity.z,48,"world look forward");
    close(lease.attitude.y,hull.rotation.y,"attitude captured");
    context.values.put("speed",100.0);check(root.children.get("speed").children.get("speed").command.run(context)==1,"speed handler");
    close(TestFlightMath.norm(VsPhysics.leases.get(1L).velocity.x,VsPhysics.leases.get(1L).velocity.y,VsPhysics.leases.get(1L).velocity.z),100,"m/s not per-tick");
    check(root.children.get("off").command.run(context)==1,"off handler");stopped("off");
    CommandSourceStack console=new CommandSourceStack(null);check(root.children.get("on").command.run(new CommandContext<>(console))==0,"console refuses");
    cases.add("command structure and actual handlers");}
  static void hover(){reset();enable();hull.velocity=new Vec3(80,0,0);check(TestFlightSessions.hover(player)==null,"hover accepted");
    check(VsPhysics.leases.get(1L).hold==null,"moving hull brakes before position hold");close(VsPhysics.leases.get(1L).velocity.x,0,"hover target zero");
    hull.velocity=new Vec3(0.5,0,0);hull.position=new Vec3(400,500,600);tick();Vec3 anchor=VsPhysics.leases.get(1L).hold;
    check(anchor!=null,"slow hull anchors");close(anchor.x,400,"anchor at stopped position");
    hull.position=new Vec3(450,500,600);player.look=new Vec3(Double.NaN,0,0);tick();check(VsPhysics.leases.get(1L).hold==anchor,"hover ignores look and holds original anchor");
    player.look=new Vec3(-1,0,0);check(TestFlightSessions.changeSpeed(player,10)==null,"resume");check(VsPhysics.leases.get(1L).hold==null,"resume releases anchor");
    close(VsPhysics.leases.get(1L).velocity.x,-10,"aim reversal");cases.add("brake then hover, stable anchor, resume");}
  static void rejects(){reset();player.vehicle=null;check(TestFlightSessions.enable(player,60)!=null,"unseated rejected");
    player.vehicle=new Entity(level);VsPhysics.aboard.remove(player);VsPhysics.deckOnly.put(player,hull);
    check(TestFlightSessions.enable(player,60)!=null,"riding an unrelated entity on deck is not a seat association");
    VsPhysics.aboard.put(player,hull);VsPhysics.deckOnly.clear();player.alive=false;check(TestFlightSessions.enable(player,60)!=null,"dead rejected");player.alive=true;
    player.spectator=true;check(TestFlightSessions.enable(player,60)!=null,"spectator rejected");player.spectator=false;
    player.permission=1;check(TestFlightSessions.enable(player,60)!=null,"permission rejected");player.permission=2;
    level.live=false;check(TestFlightSessions.enable(player,60)!=null,"fake level rejected");level.live=true;
    hull.held=true;check(TestFlightSessions.enable(player,60)!=null,"held rejected");hull.held=false;
    hull.cruise=true;check(TestFlightSessions.enable(player,60)!=null,"cruise conflict rejected");hull.cruise=false;
    check(TestFlightSessions.enable(player,Double.NaN)!=null,"NaN speed");check(TestFlightSessions.enable(player,Double.POSITIVE_INFINITY)!=null,"infinite speed");
    check(TestFlightSessions.enable(player,-1)!=null,"negative speed");check(TestFlightSessions.enable(player,1000.1)!=null,"too fast");
    check(TestFlightSessions.enable(player,1000)==null,"upper boundary allowed");long token=VsPhysics.leases.get(1L).token;
    check(TestFlightSessions.changeSpeed(player,Double.NaN)!=null,"invalid update rejected");check(VsPhysics.leases.get(1L).token==token,"invalid update preserves owner");
    org.joml.Quaterniond good=hull.rotation;hull.rotation=null;
    check(TestFlightSessions.enable(player,50)!=null,"unknown attitude rejected");check(VsPhysics.leases.get(1L).token==token,"unknown attitude preserves prior lease");
    hull.rotation=new org.joml.Quaterniond();hull.rotation.w=0;
    check(TestFlightSessions.enable(player,50)!=null,"zero quaternion rejected");check(VsPhysics.leases.get(1L).token==token,"zero quaternion preserves prior lease");
    hull.rotation.w=Double.NaN;check(TestFlightSessions.enable(player,50)!=null,"NaN quaternion rejected");
    check(VsPhysics.leases.get(1L).token==token,"NaN quaternion preserves prior lease");hull.rotation=good;
    cases.add("eligibility, finite speed and command bounds; strict attitude capture preserves prior lease");}
  static void ownership(){reset();enable();ServerPlayer rival=rider(server,level,hull);long token=VsPhysics.leases.get(1L).token;
    check(TestFlightSessions.enable(rival,100)!=null,"same hull second rider rejected");check(VsPhysics.leases.get(1L).token==token,"no owner overwrite");
    Hull other=new Hull(2,level);ServerPlayer independent=rider(server,level,other);check(TestFlightSessions.enable(independent,50)==null,"independent hull allowed");
    TestFlightSessions.disable(player,"",false);check(VsPhysics.testFlightActive(2),"other hull remains active");
    check(TestFlightSessions.enable(rival,100)==null,"released hull can be claimed");
    check(VsPhysics.leases.get(1L).token!=token,"new lease has new token");cases.add("one rider per hull and independent hulls");}
  static void lifecycle(){reset();enable();player.vehicle=null;tick();stopped("dismount");
    reset();enable();player.vehicle=new Entity(level);tick();stopped("seat switch");
    reset();enable();player.permission=1;tick();stopped("permission revoked");
    reset();enable();player.alive=false;TestFlightEvents.died(new LivingDeathEvent(player));stopped("death event");
    reset();enable();TestFlightEvents.loggedOut(new PlayerEvent.PlayerLoggedOutEvent(player));stopped("logout event");
    reset();enable();server.list.players.remove(player.getUUID());tick();stopped("missing player fallback");
    reset();enable();player.world=new ServerLevel("nether");TestFlightEvents.changedDimension(new PlayerEvent.PlayerChangedDimensionEvent(player));stopped("dimension event");
    reset();enable();player.world=new ServerLevel("nether");player.vehicle.world=player.world;tick();stopped("dimension tick fallback");
    reset();enable();VsPhysics.loaded.remove(1L);tick();stopped("hull unload");
    reset();enable();Hull replacement=new Hull(1,level);VsPhysics.aboard.put(player,replacement);tick();stopped("reused id with different loaded hull");
    reset();enable();VsPhysics.aboard.put(player,new Hull(2,level));tick();stopped("seat association moved to another hull");
    reset();enable();hull.held=true;tick();stopped("static hold appears");
    reset();enable();player.spectator=true;tick();stopped("spectator transition");
    cases.add("dismount/seat/permission/death/logout/dimension/unload/identity cleanup");}
  static void expiry(){reset();enable();VsPhysics.leases.get(1L).active=false;int before=VsPhysics.publishes;tick();
    stopped("expired TTL");check(VsPhysics.publishes==before,"expired command is not renewed by tick");
    enable();VsPhysics.leases.get(1L).active=false;before=VsPhysics.publishes;
    check(TestFlightSessions.changeSpeed(player,30)!=null,"speed command cannot revive expired lease");check(VsPhysics.publishes==before,"speed does not republish expired lease");
    enable();VsPhysics.leases.get(1L).active=false;check(TestFlightSessions.status(player).contains("已解除"),"status reports expired lease");stopped("status cleanup");
    cases.add("expired heartbeat never silently restarts");}
  static void failures(){reset();VsPhysics.reject=true;VsPhysics.error="测试接口拒绝";
    check(TestFlightSessions.enable(player,60).equals("测试接口拒绝"),"backend reason preserved");stopped("start failure");
    VsPhysics.reject=false;enable();VsPhysics.reject=true;tick();stopped("update failure");
    reset();enable();VsPhysics.throwPublish=true;tick();stopped("runtime exception");
    check(com.yourname.radaraddon.RadarAddonMod.LOGGER.warnings>0,"exception is logged");
    reset();enable();VsPhysics.throwPublish=true;check(TestFlightSessions.changeSpeed(player,30)!=null,"speed command catches backend exception");stopped("speed error releases immediately");
    reset();enable();player.look=new Vec3(Double.NaN,0,0);tick();stopped("invalid look stops");
    reset();enable();player.look=Vec3.ZERO;tick();stopped("zero look stops");cases.add("invalid samples and backend errors fail closed");}
  static void servers(){reset();enable();int before=VsPhysics.publishes;
    TestFlightEvents.serverTick(new TickEvent.ServerTickEvent(TickEvent.Phase.START,server));check(VsPhysics.publishes==before,"tick START ignored");
    TestFlightEvents.stopping(new ServerStoppingEvent(server));stopped("server stop");check(VsPhysics.leases.isEmpty(),"server stop clears backend");
    reset();enable();MinecraftServer newer=new MinecraftServer();TestFlightSessions.tick(newer);stopped("server replacement");
    TestFlightSessions.shutdown(newer);cases.add("tick phase and server lifetime isolation");}
  public static void main(String[] args){eventCount();commandTree();hover();rejects();ownership();lifecycle();expiry();failures();servers();
    System.out.println("ASSERTIONS="+assertions);for(String c:cases)System.out.println("PASS "+c);}
}
"""


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", type=Path, default=Path(__file__).resolve().parents[3])
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()
    repo = args.repo.resolve()
    names = ["TestFlightCommands", "TestFlightEvents", "TestFlightSession", "TestFlightSessions", "TestFlightMath"]
    with tempfile.TemporaryDirectory(prefix="testflight-session-") as temporary:
        root = Path(temporary)
        src, classes = root / "src", root / "classes"
        classes.mkdir()
        for name, body in SOURCES.items():
            path = src / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(body, encoding="utf-8")
        harness = src / "com/yourname/radaraddon/testflight/SessionHarness.java"
        harness.parent.mkdir(parents=True, exist_ok=True)
        harness.write_text(HARNESS, encoding="utf-8")
        files = list(src.rglob("*.java")) + [repo / "src/main/java/com/yourname/radaraddon/testflight" / f"{name}.java" for name in names]
        argfile = root / "sources.txt"
        argfile.write_text("\n".join(str(path) for path in files), encoding="utf-8")
        compile_result = subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                                         "-encoding", "UTF-8", "-d", str(classes), "@" + str(argfile)], capture_output=True, text=True)
        if compile_result.returncode:
            raise SystemExit(compile_result.stderr)
        run = subprocess.run(["java", "-cp", str(classes), "com.yourname.radaraddon.testflight.SessionHarness"], capture_output=True, text=True)
        if run.returncode:
            raise SystemExit(run.stdout + run.stderr)
        lines = run.stdout.strip().splitlines()
        result = {
            "status": "PASS", "assertions": int(lines[0].split("=", 1)[1]), "cases": [line[5:] for line in lines[1:]],
            "production_classes": names,
            "scope": "Actual production command/session/event Java on explicit boundary fixtures; no real Forge/VS runtime or Mixin application",
            "compiler": "Java 21 compiler module; Java 17 source/target; this does not verify Java 17 standard-library ABI",
            "fixtures": sorted(SOURCES),
        }
        if args.output:
            args.output.parent.mkdir(parents=True, exist_ok=True)
            args.output.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
