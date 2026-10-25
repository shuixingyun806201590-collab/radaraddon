/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.nbt.Tag
 *  net.minecraft.network.chat.Component
 *  net.minecraft.world.InteractionResult
 *  net.minecraft.world.entity.player.Player
 *  net.minecraft.world.item.Item
 *  net.minecraft.world.item.Item$Properties
 *  net.minecraft.world.item.ItemStack
 *  net.minecraft.world.item.context.UseOnContext
 *  net.minecraft.world.level.Level
 *  org.jetbrains.annotations.NotNull
 *  org.valkyrienskies.core.api.ships.ServerShip
 */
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
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import org.valkyrienskies.core.api.ships.ServerShip;

public class CimulinkRecordItem
extends Item {
    public static final Serializer<Map<ComponentPortName, ComponentPortName>> MAP_SER = SerializeUtils.ofMap(ComponentPortName.SER, ComponentPortName.SER);

    public CimulinkRecordItem(Item.Properties properties) {
        super(properties);
    }

    @NotNull
    public InteractionResult m_6225_(@NotNull UseOnContext context) {
        Level world = context.m_43725_();
        BlockPos blockPos = context.m_8083_();
        Player player = context.m_43723_();
        ItemStack stack = context.m_43722_();
        if (world.m_5776_() || player == null) {
            return InteractionResult.SUCCESS;
        }
        boolean store = !player.m_6144_();
        ServerShip ship = VSAccessUtils.getShipAt(WorldBlockPos.of(world, blockPos)).orElse(null);
        if (ship == null) {
            return InteractionResult.PASS;
        }
        List<ServerShip> allShips = ConstraintClusterUtil.clusterOf(ship.getId()).stream().map(VSAccessUtils::getShipOf).filter(Optional::isPresent).map(Optional::get).toList();
        Map<WorldBlockPos, BlockLinkPort> blps = allShips.stream().map(CimulinkPorts::getOrCreate).flatMap(b -> b.getAll().stream()).map(BlockLinkPort::of).filter(Optional::isPresent).map(Optional::get).collect(Collectors.toMap(BlockLinkPort::pos, b -> b, (a, b) -> a));
        if (store) {
            AtomicBoolean hasError = new AtomicBoolean(false);
            HashMap<String, Integer> duplicateCount = new HashMap<String, Integer>();
            for (BlockLinkPort blp : blps.values()) {
                duplicateCount.put(blp.name(), duplicateCount.getOrDefault(blp.name(), 0) + 1);
            }
            duplicateCount.entrySet().stream().filter(e -> (Integer)e.getValue() > 1).forEach(e -> {
                hasError.set(true);
                player.m_213846_((Component)Component.m_237113_((String)("Duplicate name: " + (String)e.getKey() + " Count: " + String.valueOf(e.getValue()))));
            });
            if (hasError.get()) {
                return InteractionResult.FAIL;
            }
            HashMap in2out = new HashMap();
            HashSet<String> existInNames = new HashSet<String>();
            for (BlockLinkPort blp : blps.values()) {
                if (existInNames.contains(blp.name())) {
                    player.m_213846_((Component)Component.m_237113_((String)("Duplicate component name detected: " + blp.name())));
                    return InteractionResult.FAIL;
                }
                existInNames.add(blp.name());
                blp.backwardLinks().forEach((link, blockPort) -> {
                    ComponentPortName in = new ComponentPortName(blp.name(), (String)link);
                    BlockLinkPort outPort = (BlockLinkPort)blps.get(blockPort.pos());
                    if (outPort == null) {
                        player.m_213846_((Component)Component.m_237113_((String)("Missing: " + String.valueOf(blockPort.pos()))));
                        return;
                    }
                    ComponentPortName out = new ComponentPortName(outPort.name(), blockPort.portName());
                    in2out.put(in, out);
                });
            }
            stack.m_41784_().m_128365_("in2out", (Tag)MAP_SER.serialize(in2out));
            player.m_213846_((Component)Component.m_237113_((String)("Stored " + in2out.size() + " Links.")));
        } else {
            HashMap<String, BlockLinkPort> name2Port = new HashMap<String, BlockLinkPort>();
            for (BlockLinkPort blp : blps.values()) {
                if (name2Port.containsKey(blp.name())) {
                    player.m_213846_((Component)Component.m_237113_((String)("Duplicate component name detected: " + blp.name())));
                    return InteractionResult.FAIL;
                }
                name2Port.put(blp.name(), blp);
            }
            CompoundTag tag = stack.m_41783_();
            if (tag == null || !tag.m_128441_("in2out")) {
                player.m_213846_((Component)Component.m_237113_((String)"No stored links found."));
                return InteractionResult.FAIL;
            }
            Map<ComponentPortName, ComponentPortName> in2out = MAP_SER.deserialize(tag.m_128469_("in2out"));
            int appliedCount = 0;
            for (Map.Entry<ComponentPortName, ComponentPortName> entry : in2out.entrySet()) {
                ComponentPortName in = entry.getKey();
                ComponentPortName out = entry.getValue();
                BlockLinkPort inPort = (BlockLinkPort)name2Port.get(in.componentName());
                BlockLinkPort outPort = (BlockLinkPort)name2Port.get(out.componentName());
                if (inPort == null) {
                    player.m_213846_((Component)Component.m_237113_((String)("Missing input component: " + in.componentName())));
                    continue;
                }
                if (outPort == null) {
                    player.m_213846_((Component)Component.m_237113_((String)("Missing output component: " + out.componentName())));
                    continue;
                }
                try {
                    outPort.connectTo(out.portName(), inPort.pos(), in.portName());
                    ++appliedCount;
                }
                catch (Exception e2) {
                    player.m_213846_((Component)Component.m_237113_((String)(String.valueOf(out) + " -> " + String.valueOf(in) + " Failed With: " + e2.getMessage())));
                }
            }
            player.m_213846_((Component)Component.m_237113_((String)("Applied " + appliedCount + " Links.")));
        }
        return InteractionResult.SUCCESS;
    }
}

