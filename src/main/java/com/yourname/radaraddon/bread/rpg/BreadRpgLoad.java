package com.yourname.radaraddon.bread.rpg;

/** What a handheld RPG tube holds; each state is its own item (portable_rpg_item / _2 / _3), as in bread 2.7.0. */
public enum BreadRpgLoad {
	EMPTY,
	HEAT,
	HE;

	public boolean loaded() {
		return this != EMPTY;
	}
}
