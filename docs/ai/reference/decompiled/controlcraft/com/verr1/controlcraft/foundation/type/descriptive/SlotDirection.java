/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.Direction
 *  net.minecraft.network.chat.Component
 */
package com.verr1.controlcraft.foundation.type.descriptive;

import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.controlcraft.utils.LangUtils;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;

public enum SlotDirection implements Descriptive<SlotDirection>
{
    UP,
    DOWN,
    NORTH,
    SOUTH,
    EAST,
    WEST,
    NONE(ComponentUtils.literals("This Field Will Not Be Exposed To Redstone")),
    ALL(ComponentUtils.literals("This Field Will Be Exposed To All Directions"));


    public static SlotDirection convert(Direction direction) {
        return switch (direction) {
            default -> throw new IncompatibleClassChangeError();
            case Direction.UP -> UP;
            case Direction.DOWN -> DOWN;
            case Direction.NORTH -> NORTH;
            case Direction.SOUTH -> SOUTH;
            case Direction.EAST -> EAST;
            case Direction.WEST -> WEST;
        };
    }

    public static SlotDirection convert(int ordinal) {
        if (ordinal < 0 || ordinal >= SlotDirection.values().length) {
            return NONE;
        }
        return Arrays.stream(SlotDirection.values()).toList().get(ordinal);
    }

    public boolean test(Direction direction) {
        if (this == ALL) {
            return true;
        }
        if (this == NONE) {
            return false;
        }
        return this == SlotDirection.convert(direction);
    }

    private SlotDirection() {
        LangUtils.registerDefaultName(SlotDirection.class, this, (Component)Component.m_237113_((String)this.name()));
    }

    private SlotDirection(List<Component> description) {
        LangUtils.registerDefaultName(SlotDirection.class, this, (Component)Component.m_237113_((String)this.name()));
        LangUtils.registerDefaultDescription(SlotDirection.class, this, description);
    }

    @Override
    public SlotDirection self() {
        return this;
    }

    @Override
    public Class<SlotDirection> clazz() {
        return SlotDirection.class;
    }

    public static void register() {
    }
}

