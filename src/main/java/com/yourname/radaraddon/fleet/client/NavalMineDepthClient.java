package com.yourname.radaraddon.fleet.client;

import com.yourname.radaraddon.fleet.*;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.FORGE)
public final class NavalMineDepthClient {
 private static Player viewer;
 private static NavalMineEntity target;
 private static long sampled=Long.MIN_VALUE,lastInput=Long.MIN_VALUE;
 private NavalMineDepthClient(){}
 private static boolean ready(Minecraft mc){return mc.player!=null&&mc.level!=null&&mc.screen==null&&mc.getCameraEntity()==mc.player&&!mc.player.isSpectator();}
 private static NavalMineEntity target(Minecraft mc,boolean fresh){
  if(!ready(mc)){viewer=null;target=null;sampled=lastInput=Long.MIN_VALUE;return null;}
  long now=mc.level.getGameTime();
  if(viewer!=mc.player){viewer=mc.player;sampled=lastInput=Long.MIN_VALUE;target=null;}
  if(fresh||sampled!=now){target=NavalMineTargeting.find(mc.player);sampled=now;}
  return target!=null&&target.level()==mc.level&&target.isAlive()?target:null;
 }
 @SubscribeEvent(priority=EventPriority.LOW)
 public static void scroll(InputEvent.MouseScrollingEvent event){
  if(event.isCanceled()||event.getScrollDelta()==0)return;
  var mc=Minecraft.getInstance();var mine=target(mc,true);if(mine==null)return;
  event.setCanceled(true);long now=mc.level.getGameTime();
  if(lastInput!=Long.MIN_VALUE&&now>=lastInput&&now-lastInput<2)return;
  lastInput=now;
  // Wheel up raises the mine; wheel down increases its depth.
  FleetNetwork.CHANNEL.sendToServer(new NavalMineDepthPacket(mine.getId(),event.getScrollDelta()>0?-1:1));
 }
 @SubscribeEvent
 public static void hud(RenderGuiEvent.Post event){
  var mc=Minecraft.getInstance();var mine=target(mc,false);
  if(mine==null||mc.options.hideGui)return;
  var g=event.getGuiGraphics();int x=g.guiWidth()/2,y=g.guiHeight()/2+19;
  g.drawCenteredString(mc.font,Component.translatable(mine.targetDepth()==0?"fleet.radaraddon.mine_depth_surface":"fleet.radaraddon.mine_depth",mine.targetDepth()),x,y,0xFFFFFF);
  g.drawCenteredString(mc.font,Component.translatable(mine.depthLimited()?"fleet.radaraddon.mine_depth_limited":"fleet.radaraddon.mine_depth_scroll"),x,y+11,mine.depthLimited()?0xFFCE73:0xB8DDE8);
 }
}
