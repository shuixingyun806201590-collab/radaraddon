package com.yourname.radaraddon.crew.client;

import net.minecraft.network.chat.Component;

/** One bounded HUD row; a negative meter means no measured signal bar. */
public record CrewCombatLine(Component text,int color,float meter) {
    public CrewCombatLine(Component text,int color) { this(text,color,-1); }
}
