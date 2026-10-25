/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  kotlin.Pair
 *  net.minecraft.ChatFormatting
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.gui.Font
 *  net.minecraft.client.gui.components.EditBox
 *  net.minecraft.client.gui.layouts.GridLayout
 *  net.minecraft.client.gui.layouts.LayoutElement
 *  net.minecraft.core.BlockPos
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.network.chat.Component
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.content.gui.layouts.element;

import com.verr1.controlcraft.content.gui.layouts.api.TabListener;
import com.verr1.controlcraft.content.gui.layouts.element.general.TypedUIPort;
import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import com.verr1.controlcraft.content.gui.widgets.IconSelectionScrollInput;
import com.verr1.controlcraft.content.gui.widgets.SmallCheckbox;
import com.verr1.controlcraft.content.links.integration.CircuitBlockEntity;
import com.verr1.controlcraft.content.links.integration.WirelessIntegrationBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import com.verr1.controlcraft.foundation.data.links.IntegrationPortStatus;
import com.verr1.controlcraft.registry.ControlCraftGuiTextures;
import com.verr1.controlcraft.utils.MinecraftUtils;
import com.verr1.controlcraft.utils.ParseUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;
import kotlin.Pair;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

public class CircuitUIPort
extends TypedUIPort<CompoundTag> {
    private final List<MutableBlock> data = new ArrayList<MutableBlock>();
    private final List<IntegrationPortStatus> immutableData = new ArrayList<IntegrationPortStatus>();
    private final BlockUI block;
    private int currentIndex;
    private final IconSelectionScrollInput blockSelector;
    private GridLayout blockLayout;
    public static final int MAX_LINE_PER_PAGE = 6;

    public CircuitUIPort(BlockPos boundPos) {
        super(boundPos, WirelessIntegrationBlockEntity.CIRCUIT, CompoundTag.class, new CompoundTag());
        this.block = new BlockUI(Minecraft.m_91087_().f_91062_);
        this.currentIndex = 0;
        this.blockSelector = (IconSelectionScrollInput)new IconSelectionScrollInput(ControlCraftGuiTextures.SMALL_BUTTON_SELECTION, ControlCraftGuiTextures.SMALL_BUTTON_SELECTION_PRESSED).calling(this::setBlock);
        this.blockLayout = new GridLayout();
    }

    @Override
    public void initLayout(GridLayout layoutToFill) {
        this.blockLayout = this.block.createLayout();
        layoutToFill.m_264379_((LayoutElement)this.blockLayout, 0, 0);
        layoutToFill.m_264379_((LayoutElement)this.blockSelector, 1, 0);
        layoutToFill.m_267750_(8);
    }

    private void setBlock(int index) {
        if (!this.validIndex(index)) {
            return;
        }
        this.writeCurrent();
        this.read(index);
        this.currentIndex = index;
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
        if (!this.validIndex(index)) {
            return;
        }
        this.block.read(this.data.get(index));
    }

    @Override
    public CompoundTag readGUI() {
        this.writeCurrent();
        List<IntegrationPortStatus> input = this.data.stream().flatMap(d -> d.lines.stream().filter(l -> l.isInput)).map(MutableLine::immutable).toList();
        List<IntegrationPortStatus> output = this.data.stream().flatMap(d -> d.lines.stream().filter(l -> !l.isInput)).map(MutableLine::immutable).toList();
        return CircuitBlockEntity.PAIR_SER.serialize(new Pair(input, output));
    }

    static List<IntegrationPortStatus> sort(List<IntegrationPortStatus> statuses) {
        return statuses.stream().sorted((a, b) -> {
            int cmp = a.portName().compareTo(b.portName());
            if (cmp != 0) {
                return cmp;
            }
            return Boolean.compare(a.isInput(), b.isInput());
        }).toList();
    }

    @Override
    public void writeGUI(CompoundTag value) {
        Pair inputStatus = (Pair)CircuitBlockEntity.PAIR_SER.deserialize(value);
        List newData = ArrayUtils.flatten(CircuitUIPort.sort((List)inputStatus.getFirst()), CircuitUIPort.sort((List)inputStatus.getSecond()));
        this.immutableData.clear();
        this.immutableData.addAll(newData);
        this.data.clear();
        int pages = (this.immutableData.size() - 1) / 6 + 1;
        for (int i2 = 0; i2 < pages; ++i2) {
            int start = i2 * 6;
            int end = Math.min(start + 6, this.immutableData.size());
            this.data.add(new MutableBlock(this.immutableData.subList(start, end)));
        }
        int labelMaxLen = MinecraftUtils.maxTitleLength(this.immutableData.stream().map(IntegrationPortStatus::portName).toList());
        this.block.setLabelWidth(labelMaxLen);
        this.blockLayout.m_264036_();
        this.blockSelector.forOptions(IntStream.range(0, pages).mapToObj(i -> Component.m_237113_((String)("Page " + (i + 1)))).toList());
        this.read(0);
        this.currentIndex = 0;
        this.blockSelector.setState(0);
    }

    private void setVisibility() {
    }

    @Override
    public void onMessage(TabListener.Message msg) {
        if (msg != TabListener.Message.POST_READ) {
            return;
        }
        this.setVisibility();
    }

    @Override
    public void onActivatedTab() {
        super.onActivatedTab();
        this.setVisibility();
    }

    static class BlockUI {
        private final List<LineUI> lines = new ArrayList<LineUI>();
        private int currentValidSize = 0;

        public BlockUI(@NotNull Font font) {
            for (int i = 0; i < 6; ++i) {
                this.lines.add(new LineUI(font));
            }
        }

        public void setLabelWidth(int maxLen) {
            this.lines.forEach(l -> l.setLabelWidth(maxLen));
        }

        public void read(MutableBlock data) {
            int i;
            int lineCount = Math.min(this.lines.size(), data.lines.size());
            for (i = 0; i < lineCount; ++i) {
                this.lines.get(i).read(data.lines.get(i));
                this.lines.get(i).setVisible(true, true, true);
            }
            this.currentValidSize = lineCount;
            for (i = lineCount; i < this.lines.size(); ++i) {
                this.lines.get(i).setVisible(false, false, false);
            }
        }

        public void write(MutableBlock data) {
            int lineCount = Math.min(this.lines.size(), data.lines.size());
            for (int i = 0; i < lineCount; ++i) {
                this.lines.get(i).write(data.lines.get(i));
            }
        }

        public int size() {
            return this.currentValidSize;
        }

        public GridLayout createLayout() {
            GridLayout blockLayout = new GridLayout();
            for (int i = 0; i < this.lines.size(); ++i) {
                blockLayout.m_264379_((LayoutElement)this.lines.get(i).createLayout(), i, 0);
            }
            blockLayout.m_267750_(1);
            return blockLayout;
        }
    }

    static class MutableBlock {
        List<MutableLine> lines = new ArrayList<MutableLine>();

        public MutableBlock(List<IntegrationPortStatus> blockData) {
            for (IntegrationPortStatus line : blockData) {
                this.lines.add(new MutableLine(line));
            }
        }
    }

    static class MutableLine {
        double value;
        boolean enabled;
        boolean isInput;
        final String name;

        MutableLine(IntegrationPortStatus immutableData) {
            this.value = immutableData.value();
            this.enabled = immutableData.enabled();
            this.isInput = immutableData.isInput();
            this.name = immutableData.portName();
        }

        public IntegrationPortStatus immutable() {
            return new IntegrationPortStatus(this.name, this.value, this.isInput, this.enabled);
        }
    }

    static class LineUI {
        final FormattedLabel label;
        final EditBox value;
        final SmallCheckbox field;
        final AtomicBoolean isInput;

        public LineUI(@NotNull Font font) {
            int input_len_x = 50;
            int len_y = 10;
            this.label = new FormattedLabel(0, 0, (Component)Component.m_237113_((String)""));
            this.value = new EditBox(font, 0, 0, input_len_x, len_y, (Component)Component.m_237113_((String)""));
            this.field = new SmallCheckbox(0, 0, len_y, len_y, (Component)Component.m_237113_((String)""), false);
            this.isInput = new AtomicBoolean(false);
        }

        public void setLabelWidth(int width) {
            this.label.m_93674_(width);
        }

        public void read(MutableLine line) {
            this.label.setTextOnly((Component)Component.m_237113_((String)line.name).m_130938_(s -> line.isInput ? s.m_131140_(ChatFormatting.DARK_AQUA) : s.m_131140_(ChatFormatting.DARK_BLUE)));
            this.field.setSelected(line.enabled);
            this.value.m_94144_(String.format("%.4f", line.value));
            this.value.m_94186_(line.isInput);
            this.isInput.set(line.isInput);
        }

        public void write(MutableLine data) {
            data.value = ParseUtils.tryParseDouble(this.value.m_94155_());
            data.enabled = this.field.selected();
            data.isInput = this.isInput.get();
        }

        public void setVisible(boolean vl, boolean vf, boolean vv) {
            this.label.f_93624_ = vl;
            this.field.f_93624_ = vf;
            this.value.f_93624_ = vv;
        }

        public GridLayout createLayout() {
            GridLayout layout = new GridLayout();
            layout.m_264379_((LayoutElement)this.label, 0, 0);
            layout.m_264379_((LayoutElement)this.value, 0, 1);
            layout.m_264379_((LayoutElement)this.field, 0, 2);
            layout.m_267749_(4).m_267750_(1);
            return layout;
        }
    }
}

