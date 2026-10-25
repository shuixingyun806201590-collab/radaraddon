/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.AbstractSimiScreen
 *  com.simibubi.create.foundation.gui.widget.AbstractSimiWidget
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.gui.GuiGraphics
 *  net.minecraft.client.gui.components.events.GuiEventListener
 *  net.minecraft.client.gui.layouts.GridLayout
 *  net.minecraft.client.gui.layouts.LayoutElement
 *  net.minecraft.core.BlockPos
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 */
package com.verr1.controlcraft.content.gui.screens;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.simibubi.create.foundation.gui.widget.AbstractSimiWidget;
import com.verr1.controlcraft.content.gui.factory.Converter;
import com.verr1.controlcraft.content.gui.factory.GenericUIFactory;
import com.verr1.controlcraft.content.gui.layouts.api.SizedScreenElement;
import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import com.verr1.controlcraft.content.gui.widgets.MultiPlotWidget;
import com.verr1.controlcraft.content.gui.widgets.SmallIconButton;
import com.verr1.controlcraft.content.links.scope.OscilloscopeBlockEntity;
import com.verr1.controlcraft.foundation.type.descriptive.UIContents;
import com.verr1.controlcraft.registry.ControlCraftGuiTextures;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.core.BlockPos;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(value=Dist.CLIENT)
public class OscilloscopeScreen
extends AbstractSimiScreen {
    private final SmallIconButton addChannelButton;
    private final SmallIconButton removeChannelButton;
    private final FormattedLabel addChannelLabel = Converter.convert(UIContents.FMA_INC, Converter::titleStyle).toUILabel();
    private final FormattedLabel removeChannelLabel = Converter.convert(UIContents.FMA_DEC, Converter::titleStyle).toUILabel();
    private final MultiPlotWidget plotWidget;
    private final BlockPos boundPos;
    private final SizedScreenElement background = ControlCraftGuiTextures.SIMPLE_BACKGROUND_LARGE;
    private final SizedScreenElement scopeBackground = ControlCraftGuiTextures.SIMPLE_BACKGROUND_QUARTER;
    private final SmallIconButton autoFit = (SmallIconButton)new SmallIconButton(0, 0, ControlCraftGuiTextures.SMALL_BUTTON_YES, ControlCraftGuiTextures.SMALL_BUTTON_YES_PRESSED).withCallback(this::fit);

    public OscilloscopeScreen(BlockPos boundPos) {
        this.addChannelButton = (SmallIconButton)new SmallIconButton(0, 0, ControlCraftGuiTextures.SMALL_BUTTON_YES, ControlCraftGuiTextures.SMALL_BUTTON_YES_PRESSED).withCallback(this::addChannel);
        this.removeChannelButton = (SmallIconButton)new SmallIconButton(0, 0, ControlCraftGuiTextures.SMALL_BUTTON_YES, ControlCraftGuiTextures.SMALL_BUTTON_YES_PRESSED).withCallback(this::removeChannel);
        this.boundPos = boundPos;
        this.plotWidget = new MultiPlotWidget(Minecraft.m_91087_().f_91062_, 0, 0, 180, 75, new MultiPlotWidget.ChannelDataSupplier(){

            @Override
            public int size() {
                return OscilloscopeScreen.this.channelSize();
            }

            @Override
            public double span() {
                return OscilloscopeScreen.this.span();
            }

            @Override
            public Stream<Double> fetch(int channel) {
                return OscilloscopeScreen.this.boundBlockEntity().map(be -> be.clientReceivedData.plots.get(channel).stream()).orElse(Stream.empty());
            }
        });
    }

    public void fit() {
        this.plotWidget.fit();
    }

    public double span() {
        return 1.6;
    }

    public int channelSize() {
        return this.boundBlockEntity().map(be -> be.clientReceivedData.plots.size()).orElse(0);
    }

    private Optional<OscilloscopeBlockEntity> boundBlockEntity() {
        return GenericUIFactory.boundBlockEntity(this.boundPos, OscilloscopeBlockEntity.class);
    }

    public void addChannel() {
        this.boundBlockEntity().ifPresent(blockEntity -> blockEntity.panel().request(0.0, this.boundPos, OscilloscopeBlockEntity.ADD_CHANNEL));
    }

    public void removeChannel() {
        this.boundBlockEntity().ifPresent(blockEntity -> blockEntity.panel().request(0.0, this.boundPos, OscilloscopeBlockEntity.REMOVE_CHANNEL));
    }

    protected void m_7856_() {
        this.setWindowSize(this.background.width(), this.background.height());
        super.m_7856_();
        GridLayout addRet = new GridLayout();
        addRet.m_264379_((LayoutElement)this.addChannelLabel, 0, 0);
        addRet.m_264379_((LayoutElement)this.addChannelButton, 0, 1);
        addRet.m_264379_((LayoutElement)this.removeChannelLabel, 0, 2);
        addRet.m_264379_((LayoutElement)this.removeChannelButton, 0, 3);
        addRet.m_267749_(2);
        GridLayout total = new GridLayout();
        GridLayout controlButtonLayout = new GridLayout();
        controlButtonLayout.m_264379_((LayoutElement)this.autoFit, 0, 0);
        controlButtonLayout.m_264188_((LayoutElement)this.plotWidget, 1, 1, 1, 10);
        controlButtonLayout.m_267750_(6).m_267749_(2);
        total.m_264379_((LayoutElement)addRet, 0, 0);
        total.m_264379_((LayoutElement)controlButtonLayout, 1, 0);
        total.m_267750_(0);
        total.m_264152_(this.guiLeft + 24, this.guiTop + 6);
        total.m_264036_();
        this.addRenderableWidgets((GuiEventListener[])new AbstractSimiWidget[]{this.addChannelButton, this.removeChannelButton, this.addChannelLabel, this.removeChannelLabel, this.plotWidget, this.autoFit});
        this.plotWidget.fit();
    }

    protected void renderWindow(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        this.background.render(graphics, this.guiLeft, this.guiTop);
    }
}

