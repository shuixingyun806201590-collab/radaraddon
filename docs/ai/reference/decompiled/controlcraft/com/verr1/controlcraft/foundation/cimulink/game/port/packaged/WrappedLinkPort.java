/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  kotlin.Pair
 */
package com.verr1.controlcraft.foundation.cimulink.game.port.packaged;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.PlantProxy;
import com.verr1.controlcraft.foundation.cimulink.game.port.BlockLinkPort;
import com.verr1.controlcraft.foundation.cimulink.game.port.ICompilable;
import com.verr1.controlcraft.foundation.data.links.IntegrationPortStatus;
import java.util.AbstractCollection;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import kotlin.Pair;

public abstract class WrappedLinkPort<W extends NamedComponent>
extends BlockLinkPort
implements ICompilable<W> {
    W cached;
    List<String> cachedEnabledInputs = new ArrayList<String>();
    List<String> cachedEnabledOutputs = new ArrayList<String>();

    protected WrappedLinkPort(W initial) {
        super(PlantProxy.of(initial, List.of(), List.of()));
        this.cached = initial;
    }

    public PlantProxy proxy() {
        return (PlantProxy)this.__raw();
    }

    @Override
    public NamedComponent create() {
        return PlantProxy.of(this.cached, this.cachedEnabledInputs.stream().sorted().toList(), this.cachedEnabledOutputs.stream().sorted().toList());
    }

    protected List<String> inputNamesValid() {
        return ((NamedComponent)this.component()).inputsExcludeSignals();
    }

    public List<IntegrationPortStatus> viewInputs() {
        List<String> allInputNames = this.inputNamesValid();
        List<Double> inputValues = allInputNames.stream().map(n -> ((NamedComponent)this.component()).peekInput((String)n)).toList();
        Set<String> enabled = this.enabledInput();
        return allInputNames.stream().map(n -> new IntegrationPortStatus((String)n, (Double)inputValues.get(allInputNames.indexOf(n)), true, enabled.contains(n))).toList();
    }

    public List<IntegrationPortStatus> viewOutputs() {
        List<String> allOutputNames = ((NamedComponent)this.component()).outputs();
        List<Double> outputValues = allOutputNames.stream().map(n -> ((NamedComponent)this.component()).peekOutput((String)n)).toList();
        Set<String> enabled = this.enabledOutput();
        return allOutputNames.stream().map(n -> new IntegrationPortStatus((String)n, (Double)outputValues.get(allOutputNames.indexOf(n)), false, enabled.contains(n))).toList();
    }

    public Pair<List<IntegrationPortStatus>, List<IntegrationPortStatus>> viewStatus() {
        return new Pair(this.viewInputs(), this.viewOutputs());
    }

    public Set<String> enabledInput() {
        return new HashSet<String>(this.proxy().inputs());
    }

    public Set<String> enabledOutput() {
        return new HashSet<String>(this.proxy().outputs());
    }

    public void setStatus(Pair<List<IntegrationPortStatus>, List<IntegrationPortStatus>> statues) {
        List inputStatus = (List)statues.getFirst();
        List outputStatus = (List)statues.getSecond();
        Set<String> currentEnabledInput = this.enabledInput();
        Set<String> currentEnabledOutput = this.enabledOutput();
        Set newEnabledInput = inputStatus.stream().filter(IntegrationPortStatus::enabled).map(IntegrationPortStatus::portName).filter(n -> ((NamedComponent)this.component()).hasInput((String)n)).collect(HashSet::new, HashSet::add, AbstractCollection::addAll);
        Set newEnabledOutput = outputStatus.stream().filter(IntegrationPortStatus::enabled).map(IntegrationPortStatus::portName).filter(n -> ((NamedComponent)this.component()).hasOutput((String)n)).collect(HashSet::new, HashSet::add, AbstractCollection::addAll);
        if (ArrayUtils.isSame(newEnabledInput, currentEnabledInput) && ArrayUtils.isSame(newEnabledOutput, currentEnabledOutput)) {
            this.setValuesOnly(inputStatus);
        } else {
            this.cachedEnabledInputs = new ArrayList<String>(newEnabledInput);
            this.cachedEnabledOutputs = new ArrayList<String>(newEnabledOutput);
            this.recreate();
            this.setValuesOnly(inputStatus);
        }
    }

    public void setToAllOpen() {
        List<IntegrationPortStatus> statusIn = this.viewInputs();
        List<IntegrationPortStatus> statusOut = this.viewOutputs();
        List<IntegrationPortStatus> openedIn = statusIn.stream().map(s -> new IntegrationPortStatus(s.portName(), s.value(), s.isInput(), true)).toList();
        List<IntegrationPortStatus> openedOut = statusOut.stream().map(s -> new IntegrationPortStatus(s.portName(), s.value(), s.isInput(), true)).toList();
        this.setStatus((Pair<List<IntegrationPortStatus>, List<IntegrationPortStatus>>)new Pair(openedIn, openedOut));
    }

    public void setValuesOnly(List<IntegrationPortStatus> inputStatus) {
        try {
            inputStatus.forEach(cps -> ((NamedComponent)this.component()).input(cps.portName(), cps.value()));
            ((NamedComponent)this.component()).onInputChange((String[])inputStatus.stream().map(IntegrationPortStatus::portName).toArray(String[]::new));
        }
        catch (IllegalArgumentException e) {
            ControlCraft.LOGGER.error("Failed to set input values for CircuitLinkPort: {}", (Object)e.getMessage());
        }
    }
}

