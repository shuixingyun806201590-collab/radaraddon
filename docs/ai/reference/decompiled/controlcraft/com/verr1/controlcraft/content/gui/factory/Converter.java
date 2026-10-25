/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.jozufozu.flywheel.util.Color
 *  com.simibubi.create.foundation.gui.widget.Label
 *  net.minecraft.ChatFormatting
 *  net.minecraft.client.gui.components.AbstractWidget
 *  net.minecraft.network.chat.Component
 *  net.minecraft.network.chat.MutableComponent
 *  net.minecraft.network.chat.Style
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.content.gui.factory;

import com.jozufozu.flywheel.util.Color;
import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.controlcraft.content.gui.layouts.api.ComponentLike;
import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.content.gui.layouts.api.LabelProvider;
import com.verr1.controlcraft.content.gui.layouts.api.TitleLabelProvider;
import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import com.verr1.controlcraft.utils.MathUtils;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.NotNull;

public class Converter {
    public static List<MutableComponent> overallOf(Descriptive<?> d) {
        return d.overall().stream().map(Component::m_6881_).toList();
    }

    public static List<MutableComponent> specificOf(Descriptive<?> d) {
        return d.specific().stream().map(Component::m_6881_).toList();
    }

    @SafeVarargs
    public static <T> Function<T, T> combine(Function<T, T> ... functions) {
        return t -> {
            for (Function function : functions) {
                t = function.apply(t);
            }
            return t;
        };
    }

    public static LabelProvider convert(LabelProvider prov, final UnaryOperator<Style> title) {
        final FormattedLabel original = prov.toDescriptiveLabel();
        return new LabelProvider(){

            @Override
            public FormattedLabel toDescriptiveLabel() {
                return original.withTextStyle(title);
            }

            @Override
            public FormattedLabel toUILabel() {
                return this.toDescriptiveLabel();
            }
        };
    }

    public static Component convert(UnaryOperator<Style> s, Component c) {
        return c.m_6879_().m_130938_(s);
    }

    public static Component convert(UnaryOperator<Style> s, Descriptive<?> c) {
        return c.specificFlat().m_6879_().m_130938_(s);
    }

    public static <T extends Enum<?>> Descriptive<T> convert(final Descriptive<T> prov, final UnaryOperator<Style> specific, final UnaryOperator<Style> title, final UnaryOperator<Style> overall) {
        final FormattedLabel original = prov.toDescriptiveLabel();
        return new Descriptive<T>(){
            private final List<Component> converted_specific;
            private final List<Component> converted_overall;
            private final Component comp;
            {
                this.converted_specific = prov.specific().stream().map(Component::m_6881_).map(e -> e.m_130938_(specific)).map(Component.class::cast).toList();
                this.converted_overall = prov.overall().stream().map(Component::m_6881_).map(e -> e.m_130938_(overall)).map(Component.class::cast).toList();
                this.comp = prov.asComponent().m_6881_().m_130938_(title);
            }

            @Override
            public T self() {
                return prov.self();
            }

            @Override
            public Class<T> clazz() {
                return prov.clazz();
            }

            @Override
            public FormattedLabel toDescriptiveLabel() {
                return original.withTextStyle(specific);
            }

            @Override
            public FormattedLabel toUILabel() {
                return this.toDescriptiveLabel();
            }

            @Override
            public List<Component> specific() {
                return this.converted_specific;
            }

            @Override
            public List<Component> overall() {
                return this.converted_overall;
            }

            @Override
            @NotNull
            public Component asComponent() {
                return this.comp;
            }
        };
    }

    public static LabelProvider convert(final Component component) {
        return new ComponentLike(){

            @Override
            @NotNull
            public Component asComponent() {
                return component;
            }
        };
    }

    public static MutableComponent nameOf(Descriptive<?> d) {
        return d.asComponent().m_6881_();
    }

    public static void alignLabel(TitleLabelProvider ... labels) {
        int max_len = MathUtils.max((Integer[])Arrays.stream(labels).map(l -> l.title().m_5711_()).toArray(Integer[]::new));
        for (TitleLabelProvider label : labels) {
            label.title().m_93674_(max_len);
        }
    }

    public static void alignLabel(Label ... labels) {
        int max_len = MathUtils.max((Integer[])Arrays.stream(labels).map(AbstractWidget::m_5711_).toArray(Integer[]::new));
        for (Label label : labels) {
            label.m_93674_(max_len);
        }
    }

    public static void alignLabel(List<Label> labels) {
        int max_len = MathUtils.max((Integer[])labels.stream().map(AbstractWidget::m_5711_).toArray(Integer[]::new));
        for (Label label : labels) {
            label.m_93674_(max_len);
        }
    }

    public static Component lockViewComponent(boolean isLocked) {
        return isLocked ? Component.m_237113_((String)"Locked").m_130938_(s -> s.m_131140_(ChatFormatting.RED)) : Component.m_237113_((String)"Free").m_130938_(s -> s.m_131140_(ChatFormatting.DARK_GREEN));
    }

    public static Style warnStyle(Style s) {
        return s.m_131155_(Boolean.valueOf(true)).m_131140_(ChatFormatting.RED).m_131136_(Boolean.valueOf(true));
    }

    public static Style titleStyle(Style s) {
        return s.m_131155_(Boolean.valueOf(false)).m_131140_(ChatFormatting.WHITE);
    }

    public static Style viewStyle(Style s) {
        return s.m_131136_(Boolean.valueOf(true)).m_131162_(Boolean.valueOf(true)).m_131155_(Boolean.valueOf(false)).m_131140_(ChatFormatting.WHITE);
    }

    public static Style optionStyle(Style s) {
        return s.m_131136_(Boolean.valueOf(false)).m_131155_(Boolean.valueOf(true)).m_131162_(Boolean.valueOf(true)).m_178520_(Color.SPRING_GREEN.getRGB());
    }

    public static Style minMaxStyle(Style s) {
        return s.m_131136_(Boolean.valueOf(false)).m_131162_(Boolean.valueOf(true)).m_131140_(ChatFormatting.UNDERLINE).m_131140_(ChatFormatting.DARK_GRAY);
    }

    public static Style pidStyle(Style s) {
        return Converter.titleStyle(s);
    }

    public static Style directionStyle(Style s) {
        return s.m_131136_(Boolean.valueOf(true)).m_131155_(Boolean.valueOf(true)).m_131140_(ChatFormatting.DARK_GRAY);
    }
}

