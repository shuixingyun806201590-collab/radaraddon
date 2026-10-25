/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.cimulink.game.port.bus;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.port.BlockLinkPort;
import com.verr1.controlcraft.foundation.cimulink.game.port.bus.BusPort;
import com.verr1.controlcraft.foundation.cimulink.game.port.bus.IBusContext;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;

public class BusLinkPort
extends BlockLinkPort {
    public static final Serializer<Map<String, Set<String>>> SER0 = SerializeUtils.ofMap(SerializeUtils.STRING, SerializeUtils.ofSet(SerializeUtils.STRING));
    public static final Serializer<List<String>> SER1 = SerializeUtils.ofList(SerializeUtils.STRING);
    public static final Serializer<Status> SER = SerializeUtils.of(Status::serialize, Status::deserialize);
    private final List<String> definedInputs = new ArrayList<String>();
    private final List<String> definedOutputs = new ArrayList<String>();
    private final IBusContext context;

    public BusLinkPort(IBusContext context) {
        super(new BusPort(List.of(), List.of(), context));
        this.context = context;
    }

    private BusPort bus() {
        return (BusPort)this.__raw();
    }

    @Override
    public boolean isCombinational() {
        return false;
    }

    public void updateCache() {
        this.bus().updateCache();
    }

    public void updateStatus(Status status) {
        if (status.availableIn.isEmpty() || !status.availableOut.isEmpty()) {
            // empty if block
        }
        this.definedInputs.clear();
        this.definedOutputs.clear();
        this.definedInputs.addAll(status.definedInputs);
        this.definedOutputs.addAll(status.definedOutputs);
        this.recreate();
    }

    public Status getStatus() {
        return new Status(this.context.allInputPorts(), this.context.allOutputPorts(), List.copyOf(this.definedInputs), List.copyOf(this.definedOutputs));
    }

    @Override
    public NamedComponent create() {
        return new BusPort(List.copyOf(this.definedInputs), List.copyOf(this.definedOutputs), this.context);
    }

    @Override
    public CompoundTag serialize() {
        return CompoundTagBuilder.create().withCompound("blp", super.serialize()).withCompound("definedIn", SER1.serialize(this.definedInputs)).withCompound("definedOut", SER1.serialize(this.definedOutputs)).build();
    }

    @Override
    public void deserialize(CompoundTag tag) {
        this.definedInputs.clear();
        this.definedInputs.addAll((Collection<String>)SER1.deserialize(tag.m_128469_("definedIn")));
        this.definedOutputs.clear();
        this.definedOutputs.addAll((Collection<String>)SER1.deserialize(tag.m_128469_("definedOut")));
        this.recreate();
        super.deserialize(tag.m_128469_("blp"));
    }

    public record Status(Map<String, Set<String>> availableIn, Map<String, Set<String>> availableOut, List<String> definedInputs, List<String> definedOutputs) {
        public static final Status EMPTY = new Status(Map.of(), Map.of(), List.of(), List.of());

        public CompoundTag serialize() {
            return new CompoundTagBuilder().withCompound("availableIn", SER0.serialize(this.availableIn)).withCompound("availableOut", SER0.serialize(this.availableOut)).withCompound("definedInputs", SER1.serialize(this.definedInputs)).withCompound("definedOutputs", SER1.serialize(this.definedOutputs)).build();
        }

        public static Status deserialize(CompoundTag tag) {
            return new Status(SER0.deserialize(tag.m_128469_("availableIn")), SER0.deserialize(tag.m_128469_("availableOut")), SER1.deserialize(tag.m_128469_("definedInputs")), SER1.deserialize(tag.m_128469_("definedOutputs")));
        }
    }
}

