/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.standalone.eval;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.records.ComponentPortName;
import com.verr1.controlcraft.foundation.cimulink.standalone.eval.Evaluator;
import com.verr1.controlcraft.foundation.cimulink.standalone.eval.ValTransit;
import java.util.Optional;

public class Val {
    private final ValTransit parent;
    private final Evaluator evaluator;
    private final String actualPortName;

    Val(ValTransit parent, String actualPortName) {
        this.parent = parent;
        this.evaluator = null;
        this.actualPortName = actualPortName;
    }

    Val(Evaluator parent, String inputName) {
        this.parent = null;
        this.evaluator = parent;
        this.actualPortName = inputName;
    }

    public ValTransit parent() {
        return this.parent;
    }

    public String portName() {
        return this.actualPortName;
    }

    public String componentName() {
        return Optional.ofNullable(this.parent()).map(ValTransit::component).map(NamedComponent::name).orElse("@null");
    }

    public ComponentPortName port() {
        return new ComponentPortName(this.componentName(), this.portName());
    }

    private Evaluator eval() {
        return Optional.ofNullable(this.evaluator).orElseGet(() -> this.parent().evaluator());
    }

    public Val[] join(Val ... other) {
        Val[] joined = new Val[other.length + 1];
        joined[0] = this;
        System.arraycopy(other, 0, joined, 1, other.length);
        return joined;
    }

    public Val add(Val ... other) {
        return this.eval().add(this.join(other));
    }

    public Val sub(Val other) {
        return this.add(1.0, -1.0, other);
    }

    public Val add(double coeffSelf, double coeffOther, Val other) {
        return this.eval().add(coeffSelf, this, coeffOther, other);
    }

    public Val mul(double constant) {
        return this.eval().mul(constant, this);
    }

    public Val mul(Val ... other) {
        return this.eval().mul(this.join(other));
    }

    public Val sqrt() {
        return this.eval().sqrt(this);
    }

    public Val div(Val other) {
        return this.eval().div(this, other);
    }

    public Val power(Val exponent) {
        return this.eval().power(this, exponent);
    }

    public Val abs() {
        return this.eval().abs(this);
    }

    public Val sin() {
        return this.eval().sin(this);
    }

    public Val cos() {
        return this.eval().cos(this);
    }

    public Val tan() {
        return this.eval().tan(this);
    }

    public Val asin() {
        return this.eval().asin(this);
    }

    public Val acos() {
        return this.eval().acos(this);
    }

    public Val max(Val ... other) {
        return this.eval().max(this.join(other));
    }

    public Val min(Val ... other) {
        return this.eval().min(this.join(other));
    }

    public Val and(Val ... other) {
        return this.eval().and(this.join(other));
    }

    public Val or(Val ... other) {
        return this.eval().or(this.join(other));
    }

    public Val not() {
        return this.eval().not(this);
    }

    public Val xor(Val ... other) {
        return this.eval().xor(this.join(other));
    }

    public Val nand(Val ... other) {
        return this.eval().nand(this.join(other));
    }

    public Val greaterThan(Val other) {
        return this.eval().greaterThan(this, other);
    }

    public Val lessThan(Val other) {
        return this.eval().lessThan(this, other);
    }

    public Val equal(Val other) {
        return this.eval().equal(this, other);
    }

    public Val greaterThan(double other) {
        return this.eval().greaterThan(this, this.eval().newVal(other));
    }

    public Val lessThan(double other) {
        return this.eval().lessThan(this, this.eval().newVal(other));
    }

    public Val equal(double other) {
        return this.eval().equal(this, this.eval().newVal(other));
    }

    public Val neg() {
        return this.eval().neg(this);
    }

    public Val orElse(Val trueVal, Val falseVal) {
        return this.eval().orElse(this, trueVal, falseVal);
    }
}

