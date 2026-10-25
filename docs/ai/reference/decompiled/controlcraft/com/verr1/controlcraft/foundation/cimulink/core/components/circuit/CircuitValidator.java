/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.circuit;

import com.verr1.controlcraft.foundation.cimulink.core.components.circuit.Circuit;
import com.verr1.controlcraft.foundation.cimulink.core.records.ComponentPort;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import java.util.Collection;

public class CircuitValidator {
    public static void Assert(Circuit circuit) {
        CircuitValidator.AssertWireIdConsistency(circuit);
        CircuitValidator.AssertComponentMappings(circuit);
    }

    public static void AssertWireIdConsistency(Circuit circuit) {
        ArrayUtils.AssertSameSize(circuit.wireId2inputComponentPorts, circuit.wireId2outputComponentPort);
    }

    public static void AssertComponentMappings(Circuit circuit) {
        circuit.wireId2inputComponentPorts.stream().flatMap(Collection::stream).forEach(componentPort -> CircuitValidator.AssertValidInput(circuit, componentPort));
        circuit.wireId2outputComponentPort.forEach(componentPort -> CircuitValidator.AssertValidOutput(circuit, componentPort));
    }

    public static void AssertValidInput(Circuit circuit, ComponentPort cp) {
        int cid = cp.componentId();
        int pid = cp.portId();
        int componentSize = circuit.components.size();
        ArrayUtils.AssertRange(cid, componentSize);
        ArrayUtils.AssertRange(pid, circuit.components.get(cid).n());
    }

    public static void AssertValidOutput(Circuit circuit, ComponentPort cp) {
        int cid = cp.componentId();
        int pid = cp.portId();
        int componentSize = circuit.components.size();
        ArrayUtils.AssertRange(cid, componentSize);
        ArrayUtils.AssertRange(pid, circuit.components.get(cid).m());
    }
}

