/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.foundation.cimulink.game.port.plant;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.sources.Sink;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.PlantProxy;
import com.verr1.controlcraft.foundation.cimulink.game.port.BlockLinkPort;
import com.verr1.controlcraft.foundation.data.links.StringBoolean;
import com.verr1.controlcraft.foundation.data.links.StringBooleans;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

public class PlantProxyLinkPort
extends BlockLinkPort {
    public static final Serializer<StringBooleans> PROXY_PORT = SerializeUtils.of(StringBooleans::serialize, StringBooleans::deserialize);
    public static final Serializer<Set<Integer>> INT_SET_SER = SerializeUtils.ofSet(SerializeUtils.INT);
    private static final NamedComponent EMPTY = new Sink();
    NamedComponent plant = EMPTY;
    Set<Integer> enabledInput = new HashSet<Integer>();
    Set<Integer> enabledOutput = new HashSet<Integer>();

    public PlantProxyLinkPort() {
        super(new Sink());
    }

    public void setPlant(@Nullable NamedComponent plant, boolean refreshInput) {
        NamedComponent nextPlant;
        NamedComponent namedComponent = nextPlant = plant == null ? EMPTY : plant;
        if (this.plant == nextPlant) {
            return;
        }
        this.plant = nextPlant;
        if (!refreshInput) {
            return;
        }
        this.enabledInput.clear();
        this.enabledOutput.clear();
        int n = this.plant.n();
        for (int i = 0; i < Math.min(n, 8); ++i) {
            this.enabledInput.add(i);
        }
        int m = this.plant.m();
        for (int i = 0; i < Math.min(m, 8); ++i) {
            this.enabledOutput.add(i);
        }
    }

    @Override
    public boolean isCombinational() {
        return false;
    }

    public StringBooleans viewInput() {
        List<StringBoolean> ps = this.plant.inputs().stream().map(inName -> new StringBoolean((String)inName, this.enabledInput.contains(this.plant.in((String)inName)))).toList();
        return new StringBooleans(ps);
    }

    public StringBooleans viewOutput() {
        List<StringBoolean> ps = this.plant.outputs().stream().map(outName -> new StringBoolean((String)outName, this.enabledOutput.contains(this.plant.out((String)outName)))).toList();
        return new StringBooleans(ps);
    }

    public StringBooleans viewAll() {
        return new StringBooleans(ArrayUtils.flatten(this.viewInput().statuses(), this.viewOutput().statuses()));
    }

    public void setAllAndUpdate(StringBooleans status) {
        Set<Integer> outCopy = Set.copyOf(this.enabledOutput);
        Set<Integer> inCopy = Set.copyOf(this.enabledInput);
        this.enabledInput.clear();
        this.enabledOutput.clear();
        status.statuses().stream().filter(StringBoolean::enabled).map(StringBoolean::name).forEach(n -> {
            if (this.plant.namedOutputs().containsKey(n)) {
                this.enabledOutput.add(this.plant.out((String)n));
            }
            if (this.plant.namedInputs().containsKey(n)) {
                this.enabledInput.add(this.plant.in((String)n));
            }
        });
        if (outCopy.size() == this.enabledOutput.size() && this.enabledOutput.containsAll(outCopy) && inCopy.size() == this.enabledInput.size() && this.enabledInput.containsAll(inCopy)) {
            return;
        }
        this.recreate();
    }

    public boolean isEnableSettingsValid() {
        return this.enabledInput.stream().allMatch(i -> i >= 0 && i < this.plant.n()) && this.enabledOutput.stream().allMatch(i -> i >= 0 && i < this.plant.m());
    }

    public boolean isPlantMissing() {
        return this.plant == EMPTY;
    }

    private void trimInvalidEnableSettings() {
        this.enabledInput.removeIf(i -> i < 0 || i >= this.plant.n());
        this.enabledOutput.removeIf(i -> i < 0 || i >= this.plant.m());
    }

    @Override
    public NamedComponent create() {
        if (this.isPlantMissing()) {
            return this.__raw();
        }
        if (!this.isEnableSettingsValid()) {
            this.trimInvalidEnableSettings();
        }
        return new PlantProxy(this.plant, this.enabledInput.stream().sorted().toList(), this.enabledOutput.stream().sorted().toList());
    }

    @Override
    public CompoundTag serialize() {
        return CompoundTagBuilder.create().withCompound("blp", super.serialize()).withCompound("enabledInput", INT_SET_SER.serialize(this.enabledInput)).withCompound("enabledOutput", INT_SET_SER.serialize(this.enabledOutput)).build();
    }

    @Override
    public void deserialize(CompoundTag tag) {
        if (tag.m_128441_("enabledInput")) {
            this.enabledInput.clear();
            this.enabledInput.addAll((Collection<Integer>)INT_SET_SER.deserialize(tag.m_128469_("enabledInput")));
        }
        if (tag.m_128441_("enabledOutput")) {
            this.enabledOutput.clear();
            this.enabledOutput.addAll((Collection<Integer>)INT_SET_SER.deserialize(tag.m_128469_("enabledOutput")));
        }
        super.deserialize(tag.m_128469_("blp"));
    }
}

