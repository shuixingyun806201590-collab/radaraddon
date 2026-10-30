package com.yourname.radaraddon.client.console;

/** 说明书部件表的一根线：部件口 {@code port}，{@code out} = 部件 → 核心，{@code core} = 核心端口 ID。 */
public record ConsoleManualWire(String port, boolean out, String core) {}
