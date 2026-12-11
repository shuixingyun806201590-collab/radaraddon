#!/usr/bin/env python3
"""Reuse the retained combined compile with new, explicitly listed service boundaries.

All cooperating cloud/weather/audio production classes are compiled together against
real MC1.20.1/LWJGL. Forge's actual 1.20.1 sound event sources are included unchanged;
the Event base, annotations, unchanged project services and VS facade remain fixtures.
"""
import hashlib
import importlib.util
import json
from pathlib import Path
import sys

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[2]
spec=importlib.util.spec_from_file_location('retained_weather_compile',ROOT/'tools/ai/weather_immersion/compile_client.py')
compiler=importlib.util.module_from_spec(spec)
spec.loader.exec_module(compiler)
compiler.FIXTURES.update({
    'net/minecraftforge/common/MinecraftForge.java':'package net.minecraftforge.common;public final class MinecraftForge {}',
    'net/minecraftforge/eventbus/api/Event.java':'package net.minecraftforge.eventbus.api;public class Event {}',
    'net/minecraftforge/eventbus/api/Cancelable.java':'package net.minecraftforge.eventbus.api;public @interface Cancelable {}',
    'net/minecraftforge/fml/LogicalSide.java':'package net.minecraftforge.fml;public enum LogicalSide {CLIENT,SERVER}',
    'org/jetbrains/annotations/ApiStatus.java':'package org.jetbrains.annotations;public final class ApiStatus {public @interface Internal {}}',
    'org/jetbrains/annotations/Nullable.java':'package org.jetbrains.annotations;public @interface Nullable {}',
    'com/yourname/radaraddon/vs2/VsPhysics.java':'''package com.yourname.radaraddon.vs2;
public final class VsPhysics {
 public static net.minecraft.world.phys.Vec3 viewerPosition(net.minecraft.world.entity.player.Player player){return player.position();}
 public static boolean isShipyardBlock(net.minecraft.world.level.Level level,net.minecraft.core.BlockPos pos){return false;}
}''',
})
official=[]
for name in ('PlaySoundEvent.java','SoundEvent.java'):
    path=HERE/'thunder/reference'/name
    compiler.FIXTURES['net/minecraftforge/client/event/sound/'+name]=path.read_text()
    official.append({'path':str(path.relative_to(ROOT)),'sha256':hashlib.sha256(path.read_bytes()).hexdigest()})
try:
    compiler.main()
except SystemExit as result:
    if result.code not in (None,0):raise
output=Path(sys.argv[sys.argv.index('--output')+1])
report=json.loads((output/'results.json').read_text())
report['actual_forge_sound_event_sources']=official
report['actual_forge_sound_event_provenance']=json.loads((HERE/'thunder/reference/forge-api.json').read_text())
report['full_forge_event_bus_runtime']=False
(output/'results.json').write_text(json.dumps(report,indent=2)+'\n')
