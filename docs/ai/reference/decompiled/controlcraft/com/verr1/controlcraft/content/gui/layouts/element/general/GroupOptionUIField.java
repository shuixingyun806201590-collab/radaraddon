/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.widget.Label
 *  net.minecraft.client.gui.layouts.GridLayout
 *  net.minecraft.client.gui.layouts.LayoutElement
 *  net.minecraft.core.BlockPos
 *  net.minecraft.network.chat.Component
 */
package com.verr1.controlcraft.content.gui.layouts.element.general;

import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.gui.factory.Converter;
import com.verr1.controlcraft.content.gui.layouts.api.ComponentLike;
import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.content.gui.layouts.api.LabelProvider;
import com.verr1.controlcraft.content.gui.layouts.api.SizedScreenElement;
import com.verr1.controlcraft.content.gui.layouts.api.TitleLabelProvider;
import com.verr1.controlcraft.content.gui.layouts.element.general.TypedUIPort;
import com.verr1.controlcraft.content.gui.widgets.DescriptiveScrollInput;
import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.EnumGroup;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.GroupEnum;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.registry.ControlCraftGuiTextures;
import com.verr1.controlcraft.utils.MinecraftUtils;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public class GroupOptionUIField<G extends Enum<?> & Descriptive<?>, V extends Enum<?> & Descriptive<?>>
extends TypedUIPort<V>
implements TitleLabelProvider {
    FormattedLabel valueTitle;
    FormattedLabel groupTitle;
    FormattedLabel group = new FormattedLabel(0, 0, (Component)Component.m_237113_((String)"LLLLL"));
    FormattedLabel value = new FormattedLabel(0, 0, (Component)Component.m_237113_((String)"LLLLL"));
    DescriptiveScrollInput<G> groups;
    DescriptiveScrollInput<V> values;
    List<SwitchListener<G, V>> onOptionSwitch = new ArrayList<SwitchListener<G, V>>();
    Class<V> valueType;
    Class<G> groupType;

    public GroupOptionUIField(BlockPos boundPos, NetworkKey key, Class<V> valueType, Class<G> groupType, LabelProvider valueTitle, LabelProvider groupTitle, V defaultValue) {
        super(boundPos, key, valueType, defaultValue);
        this.groupType = groupType;
        this.valueType = valueType;
        this.valueTitle = valueTitle.toDescriptiveLabel();
        this.groupTitle = groupTitle.toDescriptiveLabel();
        this.values = new DescriptiveScrollInput((SizedScreenElement)ControlCraftGuiTextures.SMALL_BUTTON_SELECTION, (SizedScreenElement)ControlCraftGuiTextures.SMALL_BUTTON_SELECTION_PRESSED, ((EnumGroup)((GroupEnum)defaultValue).group()).members());
        this.groups = new DescriptiveScrollInput<G>((SizedScreenElement)ControlCraftGuiTextures.SMALL_BUTTON_SELECTION, (SizedScreenElement)ControlCraftGuiTextures.SMALL_BUTTON_SELECTION_PRESSED, groupType);
        this.values.valueCalling(it -> {
            Optional.of(it).map(rec$ -> ((ComponentLike)rec$).asComponent()).map(c -> c.m_6881_().m_130938_(Converter::optionStyle)).ifPresent(this.value::setTextOnly);
            this.onOptionSwitch.forEach(o -> o.onSwitch(this, it, ((GroupEnum)((Object)it)).group()));
        });
        this.groups.valueCalling(it -> {
            Enum itValue;
            Optional.of(it).map(rec$ -> ((ComponentLike)rec$).asComponent()).map(c -> c.m_6881_().m_130938_(Converter::optionStyle)).ifPresent(this.group::setTextOnly);
            Enum enum_ = itValue = ((EnumGroup)((Object)it)).members().length > 0 ? ((EnumGroup)((Object)it)).members()[0] : null;
            if (itValue == null) {
                ControlCraft.LOGGER.warn("Group {} does not have any values, this is illegal", (Object)it.name());
                return;
            }
            this.values.withValues(((EnumGroup)((Object)it)).members()).setToValue(itValue);
            this.onOptionSwitch.forEach(o -> o.onSwitch(this, itValue, it));
        });
        this.setMaxLength();
    }

    public FormattedLabel value() {
        return this.value;
    }

    public DescriptiveScrollInput<V> options() {
        return this.values;
    }

    public DescriptiveScrollInput<G> groups() {
        return this.groups;
    }

    @Override
    public void initLayout(GridLayout layoutToFill) {
        layoutToFill.m_264379_((LayoutElement)this.groupTitle, 0, 0);
        layoutToFill.m_264379_((LayoutElement)this.group, 0, 1);
        layoutToFill.m_264379_(this.groups, 0, 2);
        layoutToFill.m_264379_((LayoutElement)this.valueTitle, 1, 0);
        layoutToFill.m_264379_((LayoutElement)this.value, 1, 1);
        layoutToFill.m_264379_(this.values, 1, 2);
        layoutToFill.m_267749_(3).m_267750_(2);
    }

    @Override
    public V readGUI() {
        return this.values.valueOfOption();
    }

    public void setMaxLength() {
        int max_g = MinecraftUtils.maxLength(Arrays.asList((Enum[])this.groupType.getEnumConstants()));
        int max_v = MinecraftUtils.maxLength(Arrays.asList((Enum[])this.valueType.getEnumConstants()));
        Converter.alignLabel(this.groupTitle, this.valueTitle);
        this.setMaxLength(Math.max(max_g, max_v));
    }

    public void setMaxLength(int length) {
        this.value.m_93674_(length);
        this.group.m_93674_(length);
    }

    @Override
    public void writeGUI(V value) {
        this.groups.setToValue(((GroupEnum)value).group());
        this.values.setToValue(value);
    }

    @Override
    public Label title() {
        return this.groupTitle;
    }

    @Override
    public Label[] titles() {
        return new Label[]{this.groupTitle, this.valueTitle};
    }

    @FunctionalInterface
    public static interface SwitchListener<G extends Enum<?> & Descriptive<?>, V extends Enum<?> & Descriptive<?>> {
        public void onSwitch(GroupOptionUIField<G, V> var1, V var2, G var3);
    }
}

