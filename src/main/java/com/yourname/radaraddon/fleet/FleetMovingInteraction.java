package com.yourname.radaraddon.fleet;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.behaviour.MovingInteractionBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;

/** Same lid/select/reload controls after CBC assembly, including clicks on footprint cells. */
public class FleetMovingInteraction extends MovingInteractionBehaviour {
 @Override public boolean handlePlayerInteraction(Player player,InteractionHand hand,BlockPos local,AbstractContraptionEntity ace){
  if(player==null||ace==null||ace.getContraption()==null)return false;
  if(player.level().isClientSide)return true;
  var c=ace.getContraption();var be=c.presentBlockEntities.get(local);
  if(be instanceof FleetPartBlockEntity part){local=part.root();be=c.presentBlockEntities.get(local);}
  if(!(be instanceof FleetLauncherBlockEntity fleet))return false;
  var info=c.getBlocks().get(local);if(info==null)return false;
  fleet.setBlockState(info.state());fleet.interactMounted(player,hand,ace,local,c.anchor.offset(local));return true;
 }
}
