package com.yourname.radaraddon.client.console;

import java.util.List;

/** 说明书部件表一行（由 {@code art/radar_console/manual/build_manual.py --game} 从模板导出）。col 从核心起数，kind = desk / slant / wall。 */
public record ConsoleManualRow(int n, String id, String label, String type, int col, String kind, List<ConsoleManualWire> wires) {}
