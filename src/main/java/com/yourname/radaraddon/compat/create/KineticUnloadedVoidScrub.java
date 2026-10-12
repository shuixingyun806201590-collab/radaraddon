package com.yourname.radaraddon.compat.create;

/**
 * Mixin 挂到 {@code KineticNetwork} 上：清虚空 SU，并拆开船上不相连却共用 Id 的网。
 */
public interface KineticUnloadedVoidScrub {

	void radaraddon$scrubUnloadedVoid(long gameTime);
}
