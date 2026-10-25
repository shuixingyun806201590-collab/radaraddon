/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.AllGuiTextures
 *  com.simibubi.create.foundation.gui.menu.AbstractSimiContainerScreen
 *  com.simibubi.create.foundation.utility.Components
 *  net.minecraft.ChatFormatting
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.gui.Font
 *  net.minecraft.client.gui.GuiGraphics
 *  net.minecraft.client.gui.components.AbstractWidget
 *  net.minecraft.client.gui.components.EditBox
 *  net.minecraft.client.gui.components.events.GuiEventListener
 *  net.minecraft.client.gui.layouts.GridLayout
 *  net.minecraft.client.gui.layouts.LayoutElement
 *  net.minecraft.core.BlockPos
 *  net.minecraft.network.chat.Component
 *  net.minecraft.world.entity.player.Inventory
 *  net.minecraft.world.inventory.AbstractContainerMenu
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.content.gui.screens;

import com.simibubi.create.foundation.gui.AllGuiTextures;
import com.simibubi.create.foundation.gui.menu.AbstractSimiContainerScreen;
import com.simibubi.create.foundation.utility.Components;
import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import com.verr1.controlcraft.content.gui.widgets.IconSelectionScrollInput;
import com.verr1.controlcraft.content.gui.widgets.SmallCheckbox;
import com.verr1.controlcraft.content.links.integration.IoData;
import com.verr1.controlcraft.content.links.integration.IoSettings;
import com.verr1.controlcraft.content.links.integration.WrappedChannel;
import com.verr1.controlcraft.foundation.cimulink.game.misc.CircuitWirelessMenu;
import com.verr1.controlcraft.foundation.network.packets.specific.CircuitSettingsPacket;
import com.verr1.controlcraft.foundation.type.descriptive.MiscDescription;
import com.verr1.controlcraft.foundation.type.descriptive.UIContents;
import com.verr1.controlcraft.registry.ControlCraftGuiTextures;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import com.verr1.controlcraft.utils.MinecraftUtils;
import com.verr1.controlcraft.utils.ParseUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.jetbrains.annotations.NotNull;

public class CircuitWirelessScreen
extends AbstractSimiContainerScreen<CircuitWirelessMenu> {
    public static final int LINE_BLOCK = 6;
    private final List<IoData> immutableData;
    private final ControlCraftGuiTextures background = ControlCraftGuiTextures.SIMPLE_BACKGROUND_LARGE;
    private final AllGuiTextures slot = AllGuiTextures.JEI_SLOT;
    private final BlockPos pos;
    private final List<MutableBlock> data = new ArrayList<MutableBlock>();
    private final BlockUI block;
    private final GridLayout layout = new GridLayout();
    private int currentIndex = 0;
    private final IconSelectionScrollInput blockSelector = (IconSelectionScrollInput)new IconSelectionScrollInput(ControlCraftGuiTextures.SMALL_BUTTON_SELECTION, ControlCraftGuiTextures.SMALL_BUTTON_SELECTION_PRESSED).calling(this::setBlock);

    public CircuitWirelessScreen(CircuitWirelessMenu container, Inventory inv, Component title) {
        super((AbstractContainerMenu)container, inv, title);
        this.pos = ((WrappedChannel)((CircuitWirelessMenu)this.f_97732_).contentHolder).pos;
        this.immutableData = ((WrappedChannel)((CircuitWirelessMenu)this.f_97732_).contentHolder).ioDatas;
        int initialSize = this.immutableData.size();
        int labelMaxLen = MinecraftUtils.maxTitleLength(this.immutableData.stream().map(IoData::ioName).toList());
        this.block = new BlockUI(Minecraft.m_91087_().f_91062_, labelMaxLen);
        int pages = (initialSize - 1) / 6 + 1;
        for (int i2 = 0; i2 < pages; ++i2) {
            int start = i2 * 6;
            int end = Math.min(start + 6, initialSize);
            this.data.add(new MutableBlock(this.immutableData.subList(start, end)));
        }
        this.blockSelector.forOptions(IntStream.range(0, pages).mapToObj(i -> Components.literal((String)("Page " + (i + 1)))).toList());
        this.read(0);
        this.currentIndex = 0;
        ((CircuitWirelessMenu)this.f_97732_).setPage(0, this.data.get((int)0).lines.size());
    }

    public void m_7856_() {
        this.setWindowSize(Math.max(this.background.width, AllGuiTextures.PLAYER_INVENTORY.width), this.background.height + 4 + AllGuiTextures.PLAYER_INVENTORY.height);
        super.m_7856_();
        this.layout.m_264379_((LayoutElement)this.block.createLayout(), 0, 0);
        this.layout.m_264379_((LayoutElement)this.blockSelector, 1, 0);
        this.layout.m_252865_(this.f_97735_ + 8 + 40);
        this.layout.m_253211_(this.f_97736_ + 8 + 4);
        this.layout.m_264134_(x$0 -> {
            AbstractWidget cfr_ignored_0 = (AbstractWidget)this.m_142416_((GuiEventListener)x$0);
        });
        this.layout.m_264036_();
    }

    private void setBlock(int index) {
        if (!this.validIndex(index)) {
            return;
        }
        this.writeCurrent();
        this.read(index);
        this.currentIndex = index;
        ((CircuitWirelessMenu)this.f_97732_).setPage(index, this.data.get((int)index).lines.size());
    }

    private boolean validIndex(int index) {
        return index >= 0 && index < this.data.size();
    }

    private void writeCurrent() {
        if (this.validIndex(this.currentIndex)) {
            this.block.write(this.data.get(this.currentIndex));
        }
    }

    private void read(int index) {
        this.block.read(this.data.get(index));
    }

    public void m_7379_() {
        super.m_7379_();
        this.confirm();
    }

    public void confirm() {
        this.writeCurrent();
        ArrayList<IoSettings> newSettings = new ArrayList<IoSettings>();
        for (MutableBlock block : this.data) {
            for (int j = 0; j < block.lines.size(); ++j) {
                MutableLine line = block.lines.get(j);
                newSettings.add(line.immutable());
            }
        }
        CircuitSettingsPacket packet = new CircuitSettingsPacket(this.pos, newSettings);
        ControlCraftPackets.getChannel().sendToServer((Object)packet);
    }

    protected void m_7286_(@NotNull GuiGraphics graphics, float p_97788_, int p_97789_, int p_97790_) {
        int invX = this.getLeftOfCentered(AllGuiTextures.PLAYER_INVENTORY.width);
        int invY = this.f_97736_ + this.background.height + 4;
        this.renderPlayerInventory(graphics, invX, invY);
        int x = this.f_97735_;
        int y = this.f_97736_;
        this.background.render(graphics, x, y);
        this.renderFrequencySlot(graphics);
    }

    private void renderFrequencySlot(GuiGraphics graphics) {
        int x = this.f_97735_ + 12;
        int y = this.f_97736_ + 4;
        for (int row = 0; row < this.block.size(); ++row) {
            for (int column = 0; column < 2; ++column) {
                this.slot.render(graphics, x + column * 18, y + row * 18);
            }
        }
    }

    static class BlockUI {
        private final List<LineUI> lines = new ArrayList<LineUI>();
        private int currentValidSize = 0;

        BlockUI(@NotNull Font font, int labelMaxLen) {
            for (int i = 0; i < 6; ++i) {
                this.lines.add(new LineUI(font, labelMaxLen));
            }
        }

        public void read(MutableBlock data) {
            int i;
            int lineCount = Math.min(this.lines.size(), data.lines.size());
            for (i = 0; i < lineCount; ++i) {
                this.lines.get(i).read(data.lines.get(i));
            }
            this.currentValidSize = lineCount;
            for (i = lineCount; i < this.lines.size(); ++i) {
                this.lines.get(i).setVisible(false, false, false);
            }
        }

        public int size() {
            return this.currentValidSize;
        }

        public void write(MutableBlock data) {
            int lineCount = Math.min(this.lines.size(), data.lines.size());
            for (int i = 0; i < lineCount; ++i) {
                this.lines.get(i).write(data.lines.get(i));
            }
        }

        public GridLayout createLayout() {
            GridLayout blockLayout = new GridLayout();
            for (int i = 0; i < this.lines.size(); ++i) {
                blockLayout.m_264379_((LayoutElement)this.lines.get(i).createUI(), i, 0);
            }
            blockLayout.m_267750_(8);
            return blockLayout;
        }
    }

    static class MutableBlock {
        List<MutableLine> lines = new ArrayList<MutableLine>();

        public MutableBlock(List<IoData> blockData) {
            for (IoData line : blockData) {
                this.lines.add(new MutableLine(line));
            }
        }
    }

    static class MutableLine {
        double min;
        double max;
        boolean enabled;
        boolean isInput;
        final String name;

        MutableLine(IoData immutableData) {
            this.min = immutableData.min();
            this.max = immutableData.max();
            this.enabled = immutableData.enabled();
            this.isInput = immutableData.isInput();
            this.name = immutableData.ioName();
        }

        public IoSettings immutable() {
            return new IoSettings(this.min, this.max, this.enabled);
        }
    }

    static class LineUI {
        FormattedLabel name;
        FormattedLabel minTitle;
        FormattedLabel maxTitle;
        EditBox minField;
        EditBox maxField;
        SmallCheckbox toggleField;
        final int labelMaxLen;

        public LineUI(@NotNull Font font, int labelMaxLen) {
            this.labelMaxLen = labelMaxLen;
            int input_len_x = 30;
            int len_y = 10;
            this.name = UIContents.NAME.toUILabel();
            this.minTitle = UIContents.MIN.toDescriptiveLabel();
            this.minField = new EditBox(font, 0, 0, input_len_x, len_y, (Component)Components.literal((String)""));
            this.maxTitle = UIContents.MAX.toDescriptiveLabel();
            this.maxField = new EditBox(font, 0, 0, input_len_x, len_y, (Component)Components.literal((String)""));
            this.toggleField = new SmallCheckbox(0, 0, 10, 10, MiscDescription.TURN_ON.specific().get(0), false);
            this.minField.m_94153_(ParseUtils::tryParseDoubleFilter);
            this.maxField.m_94153_(ParseUtils::tryParseDoubleFilter);
            this.name.m_93674_(labelMaxLen);
        }

        public void read(MutableLine data) {
            this.name.setTextOnly((Component)Component.m_237113_((String)data.name).m_130938_(s -> data.isInput ? s.m_131140_(ChatFormatting.DARK_AQUA) : s.m_131140_(ChatFormatting.DARK_BLUE)));
            this.minField.m_94144_(String.format("%.2f", data.min));
            this.maxField.m_94144_(String.format("%.2f", data.max));
            this.toggleField.setSelected(data.enabled);
            this.setVisible(false, true, true);
        }

        public void write(MutableLine data) {
            data.min = ParseUtils.tryParseDouble(this.minField.m_94155_());
            data.max = ParseUtils.tryParseDouble(this.maxField.m_94155_());
            data.enabled = this.toggleField.selected();
        }

        public void setVisible(boolean field, boolean nameF, boolean toggle) {
            this.minField.f_93624_ = field;
            this.maxField.f_93624_ = field;
            this.minTitle.f_93624_ = field;
            this.maxTitle.f_93624_ = field;
            this.toggleField.f_93624_ = toggle;
            this.name.f_93624_ = nameF;
        }

        public GridLayout createUI() {
            GridLayout lineLayout = new GridLayout();
            lineLayout.m_264379_((LayoutElement)this.name, 0, 0);
            lineLayout.m_264379_((LayoutElement)this.minTitle, 0, 1);
            lineLayout.m_264379_((LayoutElement)this.minField, 0, 2);
            lineLayout.m_264379_((LayoutElement)this.maxTitle, 0, 3);
            lineLayout.m_264379_((LayoutElement)this.maxField, 0, 4);
            lineLayout.m_264379_((LayoutElement)this.toggleField, 0, 5);
            lineLayout.m_267749_(6);
            return lineLayout;
        }
    }
}

