/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.AbstractSimiScreen
 *  com.simibubi.create.foundation.gui.AllIcons
 *  com.simibubi.create.foundation.gui.element.ScreenElement
 *  com.simibubi.create.foundation.gui.widget.IconButton
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.gui.GuiGraphics
 *  net.minecraft.client.gui.components.AbstractWidget
 *  net.minecraft.client.gui.components.events.GuiEventListener
 *  net.minecraft.client.gui.layouts.GridLayout
 *  net.minecraft.client.gui.layouts.LayoutElement
 *  net.minecraft.core.BlockPos
 *  net.minecraft.network.chat.Component
 *  net.minecraft.world.level.Level
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 */
package com.verr1.controlcraft.content.gui.screens;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.element.ScreenElement;
import com.simibubi.create.foundation.gui.widget.IconButton;
import com.verr1.controlcraft.content.blocks.camera.CameraBlockEntity;
import com.verr1.controlcraft.content.gui.layouts.api.SizedScreenElement;
import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import com.verr1.controlcraft.content.gui.widgets.SmallIconButton;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.managers.ClientCameraManager;
import com.verr1.controlcraft.foundation.type.descriptive.UIContents;
import com.verr1.controlcraft.registry.ControlCraftGuiTextures;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(value=Dist.CLIENT)
public class CameraLinkScreen
extends AbstractSimiScreen {
    private static final Map<String, CameraLinkData> SAVED_LINKS = new LinkedHashMap<String, CameraLinkData>();
    private static final int MAX_SLOTS = 10;
    private static final int MAX_SLOTS_PER_COLUMN = 5;
    private final List<LabelWithButtons> selections = new ArrayList<LabelWithButtons>();
    private final GridLayout selectionLayout = new GridLayout();
    private final GridLayout buttonLayout = new GridLayout();
    SizedScreenElement background = ControlCraftGuiTextures.SIMPLE_BACKGROUND_QUARTER;
    SizedScreenElement tabBar = ControlCraftGuiTextures.TAB_BAR;
    IconButton resetButton = (IconButton)new IconButton(0, 0, (ScreenElement)AllIcons.I_TRASH).withCallback(this::reset);
    IconButton validateButton = (IconButton)new IconButton(0, 0, (ScreenElement)AllIcons.I_REFRESH).withCallback(this::validate);

    public CameraLinkScreen(Component title) {
        super(title);
    }

    private void createListButton() {
        IntStream.range(0, 10).forEach($ -> {
            LabelWithButtons lwc = new LabelWithButtons(new FormattedLabel(0, 0, (Component)Component.m_237113_((String)"")), new SmallIconButton(0, 0, ControlCraftGuiTextures.SMALL_BUTTON_YES, ControlCraftGuiTextures.SMALL_BUTTON_YES_PRESSED).withToolTips(UIContents.CAMERA_LINK_ACCEPT.specific()), new SmallIconButton(0, 0, ControlCraftGuiTextures.SMALL_BUTTON_NO, ControlCraftGuiTextures.SMALL_BUTTON_NO_PRESSED).withToolTips(UIContents.CAMERA_LINK_DUMP.specific()));
            this.selections.add(lwc);
        });
        AtomicInteger i = new AtomicInteger(0);
        this.selections.forEach(s -> {
            int index = i.getAndIncrement();
            int cell_y = index % 5;
            int cell_x = index / 5;
            this.selectionLayout.m_264379_((LayoutElement)s.createLayout(), cell_y, cell_x);
        });
        this.resetButton.getToolTip().addAll(UIContents.CAMERA_LINK_RESET.specific());
        this.validateButton.getToolTip().addAll(UIContents.CAMERA_LINK_VALIDATE.specific());
        this.selectionLayout.m_264134_(x$0 -> {
            AbstractWidget cfr_ignored_0 = (AbstractWidget)this.m_142416_((GuiEventListener)x$0);
        });
        this.selectionLayout.m_267749_(4);
        this.selectionLayout.m_267750_(2);
        this.selectionLayout.m_252865_(this.guiLeft + 13);
        this.selectionLayout.m_253211_(this.guiTop + 5);
    }

    private void resetSelectionButtons() {
        this.selections.forEach(LabelWithButtons::reset);
        AtomicInteger i = new AtomicInteger(0);
        SAVED_LINKS.values().stream().limit(this.selections.size()).forEach(d -> {
            int index = i.getAndIncrement();
            this.selections.get(index).setTo(d.name).setVisible(true).setLinkCallBack(() -> this.link(d.name)).setDumpCallBack(() -> this.dump(d.name));
        });
        this.selectionLayout.m_264036_();
    }

    private void setControlButton() {
        this.buttonLayout.m_264379_((LayoutElement)this.resetButton, 0, 0);
        this.buttonLayout.m_264379_((LayoutElement)this.validateButton, 0, 1);
        this.buttonLayout.m_267749_(4);
        this.buttonLayout.m_264036_();
        this.buttonLayout.m_252865_(this.guiLeft + 28);
        this.buttonLayout.m_253211_(this.guiTop - this.buttonLayout.m_93694_() - 8);
        this.addRenderableWidgets((GuiEventListener[])new IconButton[]{this.resetButton, this.validateButton});
    }

    protected void m_7856_() {
        this.setWindowSize(this.background.width(), this.background.height());
        super.m_7856_();
        this.createListButton();
        this.resetSelectionButtons();
        this.setControlButton();
    }

    private void link(String name) {
        Optional.ofNullable(SAVED_LINKS.get(name)).map(CameraLinkData::pos).ifPresent(ClientCameraManager::linkWithAck);
        this.m_7379_();
    }

    private void dump(String name) {
        SAVED_LINKS.remove(name);
        this.resetSelectionButtons();
    }

    private void validate() {
        SAVED_LINKS.values().removeIf(d -> BlockEntityGetter.getLevelBlockEntityAt((Level)Minecraft.m_91087_().f_91073_, d.pos(), CameraBlockEntity.class).isEmpty());
        this.resetSelectionButtons();
    }

    private void reset() {
        SAVED_LINKS.clear();
        this.resetSelectionButtons();
    }

    protected void renderWindow(GuiGraphics graphics, int i, int i1, float v) {
        this.background.render(graphics, this.guiLeft, this.guiTop);
        this.tabBar.render(graphics, this.guiLeft, this.guiTop - 30);
    }

    public static void AddLink(BlockPos pos, String name) {
        if (Objects.equals(name, "")) {
            return;
        }
        SAVED_LINKS.values().stream().filter(d -> d.pos.equals((Object)pos)).findFirst().ifPresent(d -> SAVED_LINKS.remove(d.name));
        SAVED_LINKS.put(name, new CameraLinkData(pos, name));
    }

    record CameraLinkData(BlockPos pos, String name) {
    }

    record LabelWithButtons(FormattedLabel label, SmallIconButton link, SmallIconButton dump) {
        public LabelWithButtons setTo(String id) {
            this.label.setTextOnly((Component)Component.m_237113_((String)id));
            this.label.m_93674_(50);
            return this;
        }

        public LabelWithButtons setVisible(boolean bl) {
            this.label.f_93624_ = bl;
            this.link.f_93624_ = bl;
            this.dump.f_93624_ = bl;
            return this;
        }

        public LabelWithButtons reset() {
            this.setVisible(false);
            this.setTo("EMPTY");
            this.setDumpCallBack(() -> {});
            this.setLinkCallBack(() -> {});
            return this;
        }

        public LabelWithButtons setLinkCallBack(Runnable task) {
            this.link.withCallback(task);
            return this;
        }

        public LabelWithButtons setDumpCallBack(Runnable task) {
            this.dump.withCallback(task);
            return this;
        }

        public GridLayout createLayout() {
            GridLayout layout = new GridLayout();
            GridLayout buttonLayout = new GridLayout();
            buttonLayout.m_264379_((LayoutElement)this.link, 0, 0);
            buttonLayout.m_264379_((LayoutElement)this.dump, 0, 1);
            buttonLayout.m_267749_(1);
            buttonLayout.m_267750_(1);
            layout.m_264379_((LayoutElement)this.label, 0, 0);
            layout.m_264379_((LayoutElement)buttonLayout, 0, 1);
            layout.m_267749_(4);
            layout.m_264626_().m_264623_();
            return layout;
        }
    }
}

