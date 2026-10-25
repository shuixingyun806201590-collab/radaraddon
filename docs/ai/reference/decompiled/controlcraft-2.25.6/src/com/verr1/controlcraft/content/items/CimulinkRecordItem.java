package com.verr1.controlcraft.content.items;

import com.verr1.controlcraft.content.valkyrienskies.attachments.CimulinkPorts;
import com.verr1.controlcraft.foundation.cimulink.core.records.ComponentPortName;
import com.verr1.controlcraft.foundation.cimulink.game.port.BlockLinkPort;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.utils.ConstraintClusterUtil;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.controlcraft.utils.VSAccessUtils;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.Map.Entry;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import org.valkyrienskies.core.api.ships.ServerShip;

public class CimulinkRecordItem extends Item {
   public static final Serializer<Map<ComponentPortName, ComponentPortName>> MAP_SER = SerializeUtils.ofMap(ComponentPortName.SER, ComponentPortName.SER);

   public CimulinkRecordItem(Properties properties) {
      super(properties);
   }

   @NotNull
   public InteractionResult m_6225_(@NotNull UseOnContext context) {
      Level world = context.m_43725_();
      BlockPos blockPos = context.m_8083_();
      Player player = context.m_43723_();
      ItemStack stack = context.m_43722_();
      if (!world.m_5776_() && player != null) {
         boolean store = !player.m_6144_();
         ServerShip ship = VSAccessUtils.getShipAt(WorldBlockPos.of(world, blockPos)).orElse(null);
         if (ship == null) {
            return InteractionResult.PASS;
         } else {
            List<ServerShip> allShips = ConstraintClusterUtil.clusterOf(ship.getId())
               .stream()
               .map(VSAccessUtils::getShipOf)
               .filter(Optional::isPresent)
               .map(Optional::get)
               .toList();
            Map<WorldBlockPos, BlockLinkPort> blps = allShips.stream()
               .map(CimulinkPorts::getOrCreate)
               .flatMap(b -> b.getAll().stream())
               .map(BlockLinkPort::of)
               .filter(Optional::isPresent)
               .map(Optional::get)
               .collect(Collectors.toMap(BlockLinkPort::pos, b -> (BlockLinkPort)b, (a, b) -> a));
            if (store) {
               AtomicBoolean hasError = new AtomicBoolean(false);
               Map<String, Integer> duplicateCount = new HashMap<>();

               for (BlockLinkPort blp : blps.values()) {
                  duplicateCount.put(blp.name(), duplicateCount.getOrDefault(blp.name(), 0) + 1);
               }

               duplicateCount.entrySet().stream().filter(e -> e.getValue() > 1).forEach(e -> {
                  hasError.set(true);
                  player.m_213846_(Component.m_237113_("Duplicate name: " + e.getKey() + " Count: " + e.getValue()));
               });
               if (hasError.get()) {
                  return InteractionResult.FAIL;
               }

               Map<ComponentPortName, ComponentPortName> in2out = new HashMap<>();
               Set<String> existInNames = new HashSet<>();

               for (BlockLinkPort blp : blps.values()) {
                  if (existInNames.contains(blp.name())) {
                     player.m_213846_(Component.m_237113_("Duplicate component name detected: " + blp.name()));
                     return InteractionResult.FAIL;
                  }

                  existInNames.add(blp.name());
                  blp.backwardLinks().forEach((link, blockPort) -> {
                     ComponentPortName inx = new ComponentPortName(blp.name(), link);
                     BlockLinkPort outPortx = blps.get(blockPort.pos());
                     if (outPortx == null) {
                        player.m_213846_(Component.m_237113_("Missing: " + blockPort.pos()));
                     } else {
                        ComponentPortName outx = new ComponentPortName(outPortx.name(), blockPort.portName());
                        in2out.put(inx, outx);
                     }
                  });
               }

               stack.m_41784_().m_128365_("in2out", MAP_SER.serialize(in2out));
               player.m_213846_(Component.m_237113_("Stored " + in2out.size() + " Links."));
            } else {
               Map<String, BlockLinkPort> name2Port = new HashMap<>();

               for (BlockLinkPort blp : blps.values()) {
                  if (name2Port.containsKey(blp.name())) {
                     player.m_213846_(Component.m_237113_("Duplicate component name detected: " + blp.name()));
                     return InteractionResult.FAIL;
                  }

                  name2Port.put(blp.name(), blp);
               }

               CompoundTag tag = stack.m_41783_();
               if (tag == null || !tag.m_128441_("in2out")) {
                  player.m_213846_(Component.m_237113_("No stored links found."));
                  return InteractionResult.FAIL;
               }

               Map<ComponentPortName, ComponentPortName> in2out = MAP_SER.deserialize(tag.m_128469_("in2out"));
               int appliedCount = 0;

               for (Entry<ComponentPortName, ComponentPortName> entry : in2out.entrySet()) {
                  ComponentPortName in = entry.getKey();
                  ComponentPortName out = entry.getValue();
                  BlockLinkPort inPort = name2Port.get(in.componentName());
                  BlockLinkPort outPort = name2Port.get(out.componentName());
                  if (inPort == null) {
                     player.m_213846_(Component.m_237113_("Missing input component: " + in.componentName()));
                  } else if (outPort == null) {
                     player.m_213846_(Component.m_237113_("Missing output component: " + out.componentName()));
                  } else {
                     try {
                        outPort.connectTo(out.portName(), inPort.pos(), in.portName());
                        appliedCount++;
                     } catch (Exception var21) {
                        player.m_213846_(Component.m_237113_(out + " -> " + in + " Failed With: " + var21.getMessage()));
                     }
                  }
               }

               player.m_213846_(Component.m_237113_("Applied " + appliedCount + " Links."));
            }

            return InteractionResult.SUCCESS;
         }
      } else {
         return InteractionResult.SUCCESS;
      }
   }
}
