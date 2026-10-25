/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.utility.Couple
 *  net.minecraft.core.Direction
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.data.field;

import com.simibubi.create.foundation.utility.Couple;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.foundation.data.NumericField;
import com.verr1.controlcraft.foundation.type.descriptive.SlotDirection;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;

public class ExposedFieldWrapper {
    public static ExposedFieldWrapper EMPTY = new ExposedFieldWrapper(NumericField.EMPTY, SlotType.NONE);
    public NumericField field;
    public Couple<Double> min_max = Couple.create((Object)0.0, (Object)1.0);
    public Couple<Double> suggestedMinMax = Couple.create((Object)0.0, (Object)1.0);
    public SlotType type;
    public SlotDirection directionOptional = SlotDirection.NONE;

    public ExposedFieldWrapper(Supplier<Double> value, Consumer<Double> callback, String name, SlotType type) {
        this.field = new NumericField(value, callback, name);
        this.type = type;
    }

    public void withMcDirection(Direction direction) {
        this.directionOptional = SlotDirection.convert(direction);
    }

    public void withDirection(SlotDirection direction) {
        this.directionOptional = direction;
    }

    public ExposedFieldWrapper(NumericField field, SlotType type) {
        this.field = field;
        this.type = type;
    }

    public ExposedFieldWrapper withSuggestedRange(double min, double max) {
        if (this.type.isBoolean()) {
            return this;
        }
        this.min_max = Couple.create((Object)min, (Object)max);
        this.suggestedMinMax = Couple.create((Object)min, (Object)max);
        return this;
    }

    public CompoundTag serialize() {
        CompoundTag tag = new CompoundTag();
        tag.m_128347_("min", ((Double)this.min_max.get(true)).doubleValue());
        tag.m_128347_("max", ((Double)this.min_max.get(false)).doubleValue());
        tag.m_128359_("type", this.type.name());
        tag.m_128359_("direction", this.directionOptional.name());
        return tag;
    }

    public void deserialize(CompoundTag tag) {
        try {
            this.min_max = Couple.create((Object)tag.m_128459_("min"), (Object)tag.m_128459_("max"));
            this.type = SlotType.valueOf(tag.m_128461_("type"));
            this.directionOptional = SlotDirection.valueOf(tag.m_128461_("direction"));
        }
        catch (Exception e) {
            ControlCraft.LOGGER.info("Some Field didn't get properly deserialized");
        }
    }

    public void apply(double ratio) {
        double min = (Double)this.min_max.get(true);
        double max = (Double)this.min_max.get(false);
        this.field.apply(min + (max - min) * ratio);
    }

    public void reset() {
        this.min_max = Couple.create((Object)((Double)this.suggestedMinMax.get(true)), (Object)((Double)this.suggestedMinMax.get(false)));
        this.directionOptional = SlotDirection.NONE;
    }
}

