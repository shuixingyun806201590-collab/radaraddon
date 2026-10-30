package com.yourname.radaraddon.client.console;

import java.util.List;

/** 说明书部件表一行排好版后的样子：行内各行字 + 总高（px）。 */
public record ConsoleManualRowBox(ConsoleManualRow row, List<ConsoleManualLine> lines, int height) {}
