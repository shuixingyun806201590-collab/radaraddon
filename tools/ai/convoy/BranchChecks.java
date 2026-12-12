package com.yourname.radaraddon.campaign;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.*;
import net.minecraft.tags.BlockTags;
import java.util.*;
public class BranchChecks {
 public static void main(String[] args){
  SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
  BuiltInRegistries.BLOCK.bindTags(Map.of(BlockTags.LOGS,List.of(Blocks.CHERRY_LOG.builtInRegistryHolder(),Blocks.OAK_LOG.builtInRegistryHolder(),Blocks.STRIPPED_CHERRY_LOG.builtInRegistryHolder()),BlockTags.LEAVES,List.of(Blocks.CHERRY_LEAVES.builtInRegistryHolder())));
  var cherry=Blocks.CHERRY_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS,Direction.Axis.X);
  var air=Blocks.AIR.defaultBlockState();
  assert CampaignRoadGround.hangingLog(cherry,air);
  assert CampaignRoadGround.hangingLog(cherry,Blocks.CHERRY_LEAVES.defaultBlockState());
  assert CampaignRoadGround.hangingLog(Blocks.OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS,Direction.Axis.Z),air);
  assert !CampaignRoadGround.hangingLog(cherry,Blocks.STONE.defaultBlockState());
  assert !CampaignRoadGround.hangingLog(Blocks.CHERRY_LOG.defaultBlockState(),air);
  assert !CampaignRoadGround.hangingLog(Blocks.STRIPPED_CHERRY_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS,Direction.Axis.X),air);
  assert !CampaignRoadGround.hangingLog(Blocks.CHERRY_PLANKS.defaultBlockState(),air);
  System.out.println("PASS 7 road log checks");
 }
}
