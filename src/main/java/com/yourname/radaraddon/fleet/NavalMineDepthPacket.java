package com.yourname.radaraddon.fleet;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.network.NetworkEvent;

/** C2S carries a single notch, never a client-supplied absolute depth or position. */
public record NavalMineDepthPacket(int entityId,int step) {
 public static void encode(NavalMineDepthPacket p,FriendlyByteBuf b){b.writeVarInt(p.entityId);b.writeByte(p.step);}
 public static NavalMineDepthPacket decode(FriendlyByteBuf b){return new NavalMineDepthPacket(b.readVarInt(),b.readByte());}
 public static void handle(NavalMineDepthPacket p,Supplier<NetworkEvent.Context> supplier){
  var context=supplier.get();context.enqueueWork(()->{
   var player=context.getSender();if(player==null||Math.abs(p.step)!=1)return;
   if(!(player.level().getEntity(p.entityId) instanceof NavalMineEntity mine)||!mine.isAlive())return;
   if(player.distanceToSqr(mine)>(NavalMineTargeting.RANGE+2)*(NavalMineTargeting.RANGE+2))return;
   long now=player.level().getGameTime();var data=player.getPersistentData();
   long last=data.getLong("radaraddon_mine_depth_input");
   if(data.contains("radaraddon_mine_depth_input")&&now>=last&&now-last<2)return;
   data.putLong("radaraddon_mine_depth_input",now);
   if(NavalMineTargeting.find(player)!=mine)return;
   if(!mine.mayTuneDepth(player)){
    player.displayClientMessage(Component.translatable("fleet.radaraddon.mine_depth_denied"),true);return;
   }
   mine.adjustDepth(p.step);
   player.displayClientMessage(Component.translatable(mine.targetDepth()==0?"fleet.radaraddon.mine_depth_surface":"fleet.radaraddon.mine_depth",mine.targetDepth()),true);
  });context.setPacketHandled(true);
 }
}
