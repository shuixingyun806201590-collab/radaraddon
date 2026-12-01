package com.yourname.radaraddon.fleet;

import net.minecraft.world.item.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import java.util.List;
public class FleetAmmoItem extends Item {
 public final FleetRound round;
 public FleetAmmoItem(FleetRound round){super(new Properties().stacksTo(16));this.round=round;}
 @Override public void appendHoverText(ItemStack s,Level l,List<Component> text,TooltipFlag f){if(round==FleetRound.MK62){text.add(Component.translatable("fleet.radaraddon.mk62_help"));return;}if(round.antiRadiation())text.add(Component.translatable("fleet.radaraddon.arm_help"));if(round.airToAir())text.add(Component.translatable("fleet.radaraddon.aam_help"));if(round==FleetRound.KH38MT)text.add(Component.translatable("fleet.radaraddon.kh38mt_help"));if(round==FleetRound.AIR_MEDIUM_ANTISHIP||round==FleetRound.KH35U||round==FleetRound.KH32||round==FleetRound.VIKHR||round==FleetRound.S25O)text.add(Component.translatable("fleet.radaraddon."+round.id+"_help"));text.add(Component.translatable("fleet.radaraddon.round_stats",(int)round.range,Math.round(round.speed*20),round.power));}
 @Override public void initializeClient(java.util.function.Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> c){c.accept(new com.yourname.radaraddon.fleet.client.FleetItemExtension());}
}
