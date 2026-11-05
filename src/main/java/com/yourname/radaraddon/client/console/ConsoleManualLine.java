package com.yourname.radaraddon.client.console;

import net.minecraft.util.FormattedCharSequence;

/** 说明书排好版的一行字（颜色、缩进 px）。 */
public record ConsoleManualLine(FormattedCharSequence text, int color, int indent) {}
