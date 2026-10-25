/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.widget.AbstractSimiWidget
 *  net.minecraft.ChatFormatting
 *  net.minecraft.client.gui.Font
 *  net.minecraft.client.gui.GuiGraphics
 *  net.minecraft.network.chat.Component
 *  net.minecraft.network.chat.FormattedText
 *  net.minecraft.network.chat.MutableComponent
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.content.gui.widgets;

import com.simibubi.create.foundation.gui.widget.AbstractSimiWidget;
import java.awt.Color;
import java.awt.Point;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import org.jetbrains.annotations.NotNull;

public class MultiPlotWidget
extends AbstractSimiWidget {
    public static final Color[] colors = new Color[]{new Color(0xFF0000).darker().darker(), new Color(65280).darker().darker(), new Color(255).darker().darker(), new Color(0xFFFF00).darker().darker(), new Color(0xFF00FF).darker().darker(), new Color(65535).darker().darker(), new Color(0xFFFFFF).darker().darker()};
    protected final ChannelDataSupplier fetcher;
    protected final Font font;
    protected double minValue = 0.0;
    protected double maxValue = 1.0;
    protected double dataMax = 1.0;
    protected double dataMin = 1.0;

    public MultiPlotWidget(Font font, int x, int y, int width, int height, ChannelDataSupplier fetcher) {
        super(x, y, width, height);
        this.fetcher = fetcher;
        this.font = font;
    }

    protected void doRender(@NotNull GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        int channelSize = this.fetcher.size();
        for (int i = 0; i < channelSize; ++i) {
            this.renderCurve(graphics, this.fetcher.safeFetch(i), i);
        }
    }

    protected void m_7212_(double p_93636_, double p_93637_, double p_93638_, double p_93639_) {
        super.m_7212_(p_93636_, p_93637_, p_93638_, p_93639_);
    }

    public void fit() {
        double len = Math.max(this.dataMax - this.dataMin, 0.1);
        this.maxValue = (this.dataMax + this.dataMin) * 0.5 + 0.8 * len;
        this.minValue = (this.dataMax + this.dataMin) * 0.5 - 0.8 * len;
    }

    public void autoFit() {
        if (this.dataMax > this.maxValue || this.dataMin < this.minValue) {
            this.fit();
        }
    }

    protected void cacheRange() {
        ArrayList<Stream<Double>> allData = new ArrayList<Stream<Double>>();
        for (int i = 0; i < this.fetcher.size(); ++i) {
            allData.add(this.fetcher.safeFetch(i));
        }
        Stream combinedStream = allData.stream().flatMap(s -> s);
        List values = combinedStream.toList();
        if (values.isEmpty()) {
            return;
        }
        this.dataMin = values.stream().min(Double::compareTo).orElse(0.0);
        this.dataMax = values.stream().max(Double::compareTo).orElse(1.0);
    }

    protected void renderAxes(@NotNull GuiGraphics graphics) {
        int i;
        int widgetWidth = this.f_93618_;
        int widgetHeight = this.f_93619_;
        graphics.m_280509_(this.m_252754_(), this.m_252907_() + widgetHeight - 1, this.m_252754_() + widgetWidth, this.m_252907_() + widgetHeight, -16777216);
        graphics.m_280509_(this.m_252754_(), this.m_252907_(), this.m_252754_() + 1, this.m_252907_() + widgetHeight, -16777216);
        MutableComponent Time = Component.m_237113_((String)"Time").m_130938_(s -> s.m_131140_(ChatFormatting.DARK_AQUA));
        MutableComponent Value = Component.m_237113_((String)"Value").m_130938_(s -> s.m_131140_(ChatFormatting.DARK_AQUA));
        graphics.m_280430_(this.font, (Component)Time, this.m_252754_() + widgetWidth, this.m_252907_() + widgetHeight - 12, 3);
        int n = this.m_252754_() + 2;
        int n2 = this.m_252907_();
        Objects.requireNonNull(this.font);
        graphics.m_280430_(this.font, (Component)Value, n, n2 - 9 / 2, 3);
        int slices = 4;
        for (i = 0; i <= slices; ++i) {
            double ratio = (double)i / (double)slices;
            double yValue = this.minValue + (this.maxValue - this.minValue) * ratio;
            int yPos = (int)((1.0 - ratio) * (double)widgetHeight);
            MutableComponent label = Component.m_237113_((String)String.format("%.2f", yValue)).m_130938_(s -> s.m_131140_(ChatFormatting.DARK_AQUA));
            int n3 = this.m_252754_() - this.font.m_92852_((FormattedText)label) - 2;
            int n4 = this.m_252907_() + yPos;
            Objects.requireNonNull(this.font);
            graphics.m_280430_(this.font, (Component)label, n3, n4 - 9 / 2, 3);
            graphics.m_280509_(this.m_252754_() - 2, this.m_252907_() + yPos - 1, this.m_252754_(), this.m_252907_() + yPos, -16777216);
        }
        for (i = 1; i <= slices; ++i) {
            double xValue = (double)i / (double)slices;
            MutableComponent label = Component.m_237113_((String)String.format("%.2f", xValue * this.fetcher.span())).m_130938_(s -> s.m_131140_(ChatFormatting.DARK_AQUA));
            int xPos = (int)(xValue * (double)widgetWidth);
            graphics.m_280430_(this.font, (Component)label, this.m_252754_() + xPos - this.font.m_92852_((FormattedText)label) / 2, this.m_252907_() + widgetHeight, 3);
            graphics.m_280509_(this.m_252754_() + xPos - 1, this.m_252907_() + widgetHeight - 2, this.m_252754_() + xPos, this.m_252907_() + widgetHeight, -16777216);
        }
    }

    protected void renderCurve(@NotNull GuiGraphics graphics, Stream<Double> data, int index) {
        List<Double> dataList = data.toList();
        int dataSize = dataList.size();
        if (dataSize < 1) {
            return;
        }
        this.cacheRange();
        this.autoFit();
        this.renderAxes(graphics);
        double valueRange = this.maxValue - this.minValue;
        if (valueRange <= 0.0) {
            valueRange = 1.0;
        }
        int widgetWidth = this.f_93618_;
        int widgetHeight = this.f_93619_;
        double xStep = (double)widgetWidth / (double)(dataSize - 1);
        ArrayList<Point> points = new ArrayList<Point>();
        for (int i = 0; i < dataSize; ++i) {
            double value = dataList.get(i);
            double normalizedValue = (value - this.minValue) / valueRange;
            int y = (int)((double)widgetHeight - normalizedValue * (double)widgetHeight);
            int x = (int)((double)i * xStep);
            points.add(new Point(x, y));
        }
        for (Point p : points) {
            graphics.m_280509_(p.x + this.m_252754_(), p.y + this.m_252907_(), p.x + this.m_252754_() + 2, p.y + this.m_252907_() + 2, colors[index % colors.length].getRGB());
        }
    }

    public static interface ChannelDataSupplier {
        public int size();

        public double span();

        public Stream<Double> fetch(int var1);

        default public Stream<Double> safeFetch(int channel) {
            if (channel < 0 || channel >= this.size()) {
                return Stream.empty();
            }
            return this.fetch(channel);
        }
    }
}

