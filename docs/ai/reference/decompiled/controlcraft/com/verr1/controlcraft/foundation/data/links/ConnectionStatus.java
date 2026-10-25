/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.world.level.Level
 */
package com.verr1.controlcraft.foundation.data.links;

import com.verr1.controlcraft.content.links.CimulinkBlockEntity;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.cimulink.game.port.BlockLinkPort;
import com.verr1.controlcraft.foundation.data.links.BlockPort;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;

public class ConnectionStatus {
    public static final ConnectionStatus EMPTY = new ConnectionStatus();
    public static final Serializer<List<String>> NAMES = SerializeUtils.ofList(SerializeUtils.STRING);
    public final Map<String, Set<BlockPort>> outputPorts = new HashMap<String, Set<BlockPort>>();
    public final Map<String, BlockPort> inputPorts = new HashMap<String, BlockPort>();
    public final List<String> inputs = new ArrayList<String>();
    public final List<String> outputs = new ArrayList<String>();
    public String clazzName;

    public ConnectionStatus() {
    }

    public ConnectionStatus(Map<String, Set<BlockPort>> outputPorts, Map<String, BlockPort> inputPorts, List<String> inputs, List<String> outputs, String identifier) {
        this.outputPorts.putAll(outputPorts);
        this.inputPorts.putAll(inputPorts);
        this.inputs.addAll(inputs);
        this.outputs.addAll(outputs);
        this.clazzName = identifier;
    }

    public String in(int index) {
        if (index >= this.inputs.size() || index < 0) {
            return "out of bound";
        }
        return this.inputs.get(index);
    }

    public String out(int index) {
        if (index >= this.outputs.size() || index < 0) {
            return "out of bound";
        }
        return this.outputs.get(index);
    }

    public static String mapToName(BlockPos pos, Level level) {
        return BlockEntityGetter.getLevelBlockEntityAt(level, pos, CimulinkBlockEntity.class).map(CimulinkBlockEntity::readClientComponentName).orElse("not found");
    }

    public static CompoundTag summarize(BlockLinkPort blp) {
        return CompoundTagBuilder.create().withCompound("forward", blp.serializeForward()).withCompound("backward", blp.serializeBackward()).withCompound("inputs", NAMES.serialize(blp.inputsNamesExcludeSignals())).withCompound("outputs", NAMES.serialize(blp.outputsNames())).withCompound("clazz", SerializeUtils.STRING.serialize(blp.getClass().getSimpleName())).build();
    }

    public static ConnectionStatus deserialize(CompoundTag tag) {
        return new ConnectionStatus(BlockLinkPort.deserializeForward(tag.m_128469_("forward")), BlockLinkPort.deserializeBackward(tag.m_128469_("backward")), NAMES.deserialize(tag.m_128469_("inputs")), NAMES.deserialize(tag.m_128469_("outputs")), SerializeUtils.STRING.deserialize(tag.m_128469_("clazz")));
    }
}

