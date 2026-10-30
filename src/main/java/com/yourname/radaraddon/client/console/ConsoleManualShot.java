package com.yourname.radaraddon.client.console;

import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/** 说明书一张渲染图：key = desk / slant / overview；marks = 部件 ID → {x%, y%}（只含本视角编号）。 */
public record ConsoleManualShot(String key, ResourceLocation tex, int w, int h, Map<String, float[]> marks) {}
