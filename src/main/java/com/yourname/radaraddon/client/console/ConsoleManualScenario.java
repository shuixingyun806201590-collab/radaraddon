package com.yourname.radaraddon.client.console;

/**
 * 说明书动画的一段（操作台被一步步操作）：帧贴图 {@code textures/gui/console_manual/anim/<id>_NN.png} 共 {@code frames} 张，
 * {@code phases} = 各步起始秒；第 i 步的标题 / 说明为语言键 {@code console.manual.anim.<id>.<i>(.d)}。
 */
public record ConsoleManualScenario(String id, int frames, float[] phases) {}
