/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.AllGuiTextures
 *  com.simibubi.create.foundation.gui.menu.AbstractSimiContainerScreen
 *  com.simibubi.create.foundation.utility.Components
 *  com.simibubi.create.foundation.utility.Couple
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
import com.simibubi.create.foundation.utility.Couple;
import com.verr1.controlcraft.content.blocks.terminal.WrappedChannel;
import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import com.verr1.controlcraft.content.gui.widgets.IconSelectionScrollInput;
import com.verr1.controlcraft.content.gui.widgets.SmallCheckbox;
import com.verr1.controlcraft.foundation.data.terminal.TerminalRowData;
import com.verr1.controlcraft.foundation.data.terminal.TerminalRowSetting;
import com.verr1.controlcraft.foundation.network.packets.specific.TerminalSettingsPacket;
import com.verr1.controlcraft.foundation.redstone.TerminalMenu;
import com.verr1.controlcraft.foundation.type.descriptive.MiscDescription;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import com.verr1.controlcraft.foundation.type.descriptive.UIContents;
import com.verr1.controlcraft.registry.ControlCraftGuiTextures;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import com.verr1.controlcraft.utils.MinecraftUtils;
import com.verr1.controlcraft.utils.ParseUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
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

public class TerminalScreen
extends AbstractSimiContainerScreen<TerminalMenu> {
    public static final int LINE_BLOCK = 6;
    private final List<TerminalRowData> immutableData;
    private final ControlCraftGuiTextures background = ControlCraftGuiTextures.SIMPLE_BACKGROUND_LARGE;
    private final AllGuiTextures slot = AllGuiTextures.JEI_SLOT;
    private final BlockPos pos;
    private final List<MutableBlock> data = new ArrayList<MutableBlock>();
    private final BlockUI block;
    private final GridLayout layout = new GridLayout();
    private int currentIndex = 0;
    private final IconSelectionScrollInput blockSelector = (IconSelectionScrollInput)new IconSelectionScrollInput(ControlCraftGuiTextures.SMALL_BUTTON_SELECTION, ControlCraftGuiTextures.SMALL_BUTTON_SELECTION_PRESSED).calling(this::setBlock);

    public TerminalScreen(TerminalMenu menu, Inventory inv, Component title) {
        super((AbstractContainerMenu)menu, inv, title);
        this.pos = ((WrappedChannel)menu.contentHolder).getPos();
        this.immutableData = ((WrappedChannel)menu.contentHolder).data().subList(0, ((WrappedChannel)menu.contentHolder).validSize());
        int initialSize = this.immutableData.size();
        int labelMaxLen = MinecraftUtils.maxLength(this.immutableData.stream().map(TerminalRowData::type).toList());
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
        menu.setPage(0);
    }

    private boolean validIndex(int index) {
        return index >= 0 && index < this.data.size();
    }

    private void setBlock(int index) {
        if (!this.validIndex(index)) {
            return;
        }
        this.writeCurrent();
        this.read(index);
        this.currentIndex = index;
        ((TerminalMenu)this.f_97732_).setPage(index);
    }

    private void writeCurrent() {
        if (this.validIndex(this.currentIndex)) {
            this.block.write(this.data.get(this.currentIndex));
        }
    }

    private void read(int index) {
        this.block.read(this.data.get(index));
    }

    public void m_7856_() {
        this.setWindowSize(Math.max(this.background.width, AllGuiTextures.PLAYER_INVENTORY.width), this.background.height + 4 + AllGuiTextures.PLAYER_INVENTORY.height);
        super.m_7856_();
        this.layout.m_264379_((LayoutElement)this.block.createLayout(), 0, 0);
        this.layout.m_264379_((LayoutElement)this.blockSelector, 1, 0);
        this.layout.m_252865_(this.f_97735_ + 12 + 40);
        this.layout.m_253211_(this.f_97736_ + 4 + 4);
        this.layout.m_264134_(x$0 -> {
            AbstractWidget cfr_ignored_0 = (AbstractWidget)this.m_142416_((GuiEventListener)x$0);
        });
        this.layout.m_264036_();
    }

    public void m_7379_() {
        super.m_7379_();
        this.confirm();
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

    public void confirm() {
        this.writeCurrent();
        ArrayList<TerminalRowSetting> newSettings = new ArrayList<TerminalRowSetting>();
        for (MutableBlock block : this.data) {
            for (int j = 0; j < block.lines.size(); ++j) {
                MutableLine line = block.lines.get(j);
                newSettings.add(line.immutable());
            }
        }
        TerminalSettingsPacket packet = new TerminalSettingsPacket(newSettings, this.pos);
        ControlCraftPackets.getChannel().sendToServer((Object)packet);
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
                this.lines.get(i).setVisible(false, false, false, false);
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

        public MutableBlock(List<TerminalRowData> blockData) {
            for (TerminalRowData line : blockData) {
                this.lines.add(new MutableLine(line));
            }
        }
    }

    static class MutableLine {
        Couple<Double> minMax;
        final boolean isBoolean;
        boolean isOn;
        boolean isReversed;
        final SlotType type;

        MutableLine(TerminalRowData immutableData) {
            this.type = immutableData.type();
            this.minMax = immutableData.min_max();
            this.isBoolean = immutableData.isBoolean();
            this.isReversed = immutableData.isReversed();
            this.isOn = immutableData.enabled();
        }

        public TerminalRowSetting immutable() {
            return new TerminalRowSetting(this.minMax, this.isOn, this.isReversed);
        }
    }

    static class LineUI {
        FormattedLabel name;
        FormattedLabel minTitle;
        FormattedLabel maxTitle;
        EditBox minField;
        EditBox maxField;
        SmallCheckbox toggleField;
        SmallCheckbox toggleReverse;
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
            this.toggleReverse = new SmallCheckbox(0, 0, 10, 10, MiscDescription.REVERSE_INPUT.specific().get(0), false);
            this.minField.m_94153_(ParseUtils::tryParseDoubleFilter);
            this.maxField.m_94153_(ParseUtils::tryParseDoubleFilter);
            this.name.m_93674_(labelMaxLen);
        }

        public void read(MutableLine data) {
            this.name.setTextOnly(data.type.asComponent());
            this.minField.m_94144_(String.format("%.2f", data.minMax.get(true)));
            this.maxField.m_94144_(String.format("%.2f", data.minMax.get(false)));
            this.toggleField.setSelected(data.isOn);
            this.toggleReverse.setSelected(data.isReversed);
            this.setVisible(!data.type.isBoolean(), data.type.isBoolean(), true, true);
        }

        public void write(MutableLine data) {
            data.minMax = Couple.create((Object)ParseUtils.tryParseDouble(this.minField.m_94155_()), (Object)ParseUtils.tryParseDouble(this.maxField.m_94155_()));
            data.isOn = this.toggleField.selected();
            data.isReversed = this.toggleReverse.selected();
        }

        public void setVisible(boolean field, boolean reverse, boolean nameF, boolean toggle) {
            this.minField.f_93624_ = field;
            this.maxField.f_93624_ = field;
            this.minTitle.f_93624_ = field;
            this.maxTitle.f_93624_ = field;
            this.toggleField.f_93624_ = toggle;
            this.toggleReverse.f_93624_ = reverse;
            this.name.f_93624_ = nameF;
        }

        public GridLayout createUI() {
            GridLayout lineLayout = new GridLayout();
            lineLayout.m_264379_((LayoutElement)this.name, 0, 0);
            lineLayout.m_264379_((LayoutElement)this.minTitle, 0, 1);
            lineLayout.m_264379_((LayoutElement)this.minField, 0, 2);
            lineLayout.m_264379_((LayoutElement)this.maxTitle, 0, 3);
            lineLayout.m_264379_((LayoutElement)this.maxField, 0, 4);
            lineLayout.m_264379_((LayoutElement)this.toggleReverse, 0, 5);
            lineLayout.m_264379_((LayoutElement)this.toggleField, 0, 6);
            lineLayout.m_267749_(5);
            return lineLayout;
        }
    }
}

