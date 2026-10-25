/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.network.chat.Component
 */
package com.verr1.controlcraft.foundation.type.descriptive;

import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.controlcraft.utils.LangUtils;
import java.util.Collection;
import java.util.List;
import java.util.function.BiFunction;
import net.minecraft.network.chat.Component;

public enum GroupPolicy implements Descriptive<GroupPolicy>
{
    SUM((allValues, $) -> allValues.stream().reduce(0.0, Double::sum), ComponentUtils.literals("Sum All Values", "Sum Up Values of All Activated Channels")),
    EXCLUSIVE(($, thisValue) -> thisValue, ComponentUtils.literals("Exclusive Input", "Only Apply Latest Activated Channel"));

    public final BiFunction<Collection<Double>, Double, Double> mapping;

    private GroupPolicy(BiFunction<Collection<Double>, Double, Double> mapping, List<Component> description) {
        this.mapping = mapping;
        LangUtils.registerDefaultName(GroupPolicy.class, this, (Component)Component.m_237113_((String)this.name().toUpperCase()));
        LangUtils.registerDefaultDescription(GroupPolicy.class, this, description);
    }

    @Override
    public GroupPolicy self() {
        return this;
    }

    @Override
    public Class<GroupPolicy> clazz() {
        return GroupPolicy.class;
    }

    public static void register() {
        LangUtils.registerDefaultDescription(GroupPolicy.class, ComponentUtils.literals("Decides How To Do With Multiple Channels"));
    }
}

