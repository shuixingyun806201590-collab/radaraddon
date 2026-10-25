/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.cimulink.game.circuit;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.circuit.Circuit;
import com.verr1.controlcraft.foundation.cimulink.core.components.circuit.CircuitConstructor;
import com.verr1.controlcraft.foundation.cimulink.core.registry.CimulinkFactory;
import com.verr1.controlcraft.foundation.cimulink.game.circuit.ComponentNbt;
import com.verr1.controlcraft.foundation.cimulink.game.circuit.ConnectionNbt;
import com.verr1.controlcraft.foundation.cimulink.game.circuit.IoNbt;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.io.IOException;
import java.util.List;
import net.minecraft.nbt.CompoundTag;

public class CircuitNbt {
    private static final Serializer<List<ComponentNbt>> SUMMARY_SERIALIZER = SerializeUtils.ofList(SerializeUtils.of(ComponentNbt::serialize, ComponentNbt::deserialize));
    private static final Serializer<List<ConnectionNbt>> CONNECTION_SERIALIZER = SerializeUtils.ofList(SerializeUtils.of(ConnectionNbt::serialize, ConnectionNbt::deserialize));
    private static final Serializer<List<IoNbt>> IO_SERIALIZER = SerializeUtils.ofList(SerializeUtils.of(IoNbt::serialize, IoNbt::deserialize));
    public static final CircuitNbt EMPTY_CONTEXT = new CircuitNbt(List.of(), List.of(), List.of());
    public static final Circuit EMPTY_CIRCUIT = EMPTY_CONTEXT.buildCircuit();
    List<ComponentNbt> componentSummaries;
    List<ConnectionNbt> connectionNbts;
    List<IoNbt> inOuts;

    public CircuitNbt(List<ComponentNbt> componentSummaries, List<ConnectionNbt> connectionNbts, List<IoNbt> inOuts) {
        this.componentSummaries = componentSummaries;
        this.connectionNbts = connectionNbts;
        this.inOuts = inOuts;
    }

    public Circuit buildCircuit() {
        List<NamedComponent> components = this.componentSummaries.stream().map(s -> {
            String name = s.componentName();
            NamedComponent component = CimulinkFactory.restore(s.componentTag(), NamedComponent.class);
            component.withName(name);
            return component;
        }).toList();
        CircuitConstructor constructor = new CircuitConstructor();
        constructor.addComponent(components.toArray(new NamedComponent[0]));
        for (ConnectionNbt connectionNbt : this.connectionNbts) {
            constructor.connect(connectionNbt.outputName(), connectionNbt.outputPortName(), connectionNbt.inputName(), connectionNbt.inputPortName());
        }
        for (IoNbt io : this.inOuts) {
            if (io.isInput()) {
                constructor.defineInput(io.ioName(), io.componentName(), io.portName());
                continue;
            }
            constructor.defineOutput(io.ioName(), io.componentName(), io.portName());
        }
        return constructor.build().withBuildContext(this);
    }

    public CompoundTag serialize() {
        return CompoundTagBuilder.create().withCompound("summary", SUMMARY_SERIALIZER.serialize(this.componentSummaries)).withCompound("connections", CONNECTION_SERIALIZER.serialize(this.connectionNbts)).withCompound("inOuts", IO_SERIALIZER.serialize(this.inOuts)).build();
    }

    public static CircuitNbt deserialize(CompoundTag tag) {
        return new CircuitNbt(SUMMARY_SERIALIZER.deserialize(tag.m_128469_("summary")), CONNECTION_SERIALIZER.deserialize(tag.m_128469_("connections")), IO_SERIALIZER.deserialize(tag.m_128469_("inOuts")));
    }

    public CompoundTag serializeCompressed() throws IOException {
        return CompoundTagBuilder.create().withByteArray("compressed", SerializeUtils.compress(this.serialize())).build();
    }

    public static CircuitNbt deserializeCompressed(CompoundTag tag) throws IOException {
        return CircuitNbt.deserialize(SerializeUtils.decompress(tag.m_128463_("compressed")));
    }

    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append("CircuitNbt {\n");
        sb.append("  Components:\n");
        for (ComponentNbt component : this.componentSummaries) {
            sb.append("    ").append(component).append("\n");
        }
        sb.append("  Connections:\n");
        for (ConnectionNbt connection : this.connectionNbts) {
            sb.append("    ").append(connection).append("\n");
        }
        sb.append("  IOs:\n");
        for (IoNbt io : this.inOuts) {
            sb.append("    ").append(io).append("\n");
        }
        sb.append("}");
        return sb.toString();
    }
}

