package com.yourname.radaraddon.sfx.hit;

/**
 * VFX-HIT-1 what one hit event draws (pure Java; card 3.4). The client turns the counts into particles
 * ({@code client/HitVfxClient}); everything that decides "how much" lives here so it can be tested offline.
 * <p>
 * Layers (research doc 1.0 / 1.0b): flash (1-3 ticks) -> glow (fake light) -> radial streak sparks -> round embers and dark
 * chips -> deflected tracer (ricochet) -> hot spot on the face -> fire tongue (penetration) -> smoke; earth / stone / wood get
 * block debris and dust tinted with the block's colour instead of sparks.
 */
public final class HitVfxPlan {
	public static final int MAX_PER_EVENT = 160;
	/** Particle setting: vanilla ALL / DECREASED / MINIMAL. */
	public static final int SETTING_ALL = 0, SETTING_DECREASED = 1, SETTING_MINIMAL = 2;
	public static final double NEAR = 48.0, MID = 96.0, FAR = 192.0, LIMIT = 320.0;

	public static final HitVfxPlan EMPTY = new HitVfxPlan();

	/** Style: which colour set the client uses. */
	public static final int STYLE_RICOCHET = 0, STYLE_NONPEN = 1, STYLE_PENETRATE = 2, STYLE_SURFACE = 3;

	public final boolean empty;
	public final int style;
	public final HitSfxMaterial material;
	/** Calibre size scale. */
	public final double k;
	/** Unit vectors: face normal (towards the shooter), incoming direction, CBC bounce direction. */
	public final double[] n, d, r;
	/** Billboard half sizes in blocks (the quad is twice as wide), glow alpha. */
	public final float flashSize, glowSize, glowAlpha, hotSize;
	public final int flashLife, hotLife;
	public final int sparks, embers, chips, tracer, fire, smoke, debris, dust;
	/** Share of the sparks that go on along the shell's path (penetration); the rest come back off the face. */
	public final double sparkForward;
	/** How far the sparks lean from the hemisphere towards the bounce direction (ricochet). */
	public final double sparkBias;
	public final double sparkSpeed;

	private HitVfxPlan() {
		empty = true;
		style = STYLE_SURFACE;
		material = HitSfxMaterial.CONCRETE;
		k = 0;
		n = new double[]{0, 1, 0};
		d = new double[]{0, -1, 0};
		r = new double[]{0, 1, 0};
		flashSize = glowSize = glowAlpha = hotSize = 0f;
		flashLife = hotLife = 0;
		sparks = embers = chips = tracer = fire = smoke = debris = dust = 0;
		sparkForward = sparkBias = sparkSpeed = 0;
	}

	private HitVfxPlan(int style, HitSfxMaterial material, double k, double[] n, double[] d, double[] r, float flashSize, int flashLife,
	                   float glowSize, float glowAlpha, int[] c, int hotLife, float hotSize, double sparkForward, double sparkBias,
	                   double sparkSpeed) {
		this.empty = false;
		this.style = style;
		this.material = material;
		this.k = k;
		this.n = n;
		this.d = d;
		this.r = r;
		this.flashSize = flashSize;
		this.flashLife = flashLife;
		this.glowSize = glowSize;
		this.glowAlpha = glowAlpha;
		this.sparks = c[0];
		this.embers = c[1];
		this.chips = c[2];
		this.tracer = c[3];
		this.fire = c[4];
		this.smoke = c[5];
		this.debris = c[6];
		this.dust = c[7];
		this.hotLife = hotLife;
		this.hotSize = hotSize;
		this.sparkForward = sparkForward;
		this.sparkBias = sparkBias;
		this.sparkSpeed = sparkSpeed;
	}

	/** Particles this plan spawns (flash and glow count one each, the hot spot one). */
	public int total() {
		if (empty) return 0;
		return sparks + embers + chips + tracer + fire + smoke + debris + dust + (flashSize > 0 ? 1 : 0) + (glowSize > 0 ? 1 : 0)
				+ (hotLife > 0 ? 1 : 0);
	}

	/** Distance factor (card 3.4): 1 / 0.6 / 0.3 / large only 0.15 / nothing. */
	public static double lod(double distance, HitSfxCaliber c) {
		if (!(distance >= 0)) return 0;
		if (distance <= NEAR) return 1.0;
		if (distance <= MID) return 0.6;
		if (distance <= FAR) return 0.3;
		if (distance <= LIMIT && c == HitSfxCaliber.LARGE) return 0.15;
		return 0;
	}

	public static double settingFactor(int setting) {
		return setting == SETTING_ALL ? 1.0 : setting == SETTING_DECREASED ? 0.5 : 0.0;
	}

	static int n(int base, double f) {
		if (base <= 0 || !(f > 0)) return 0;
		return Math.max(1, (int) Math.round(base * f));
	}

	static int pick(HitSfxCaliber c, int s, int m, int l) {
		return c == HitSfxCaliber.SMALL ? s : c == HitSfxCaliber.MEDIUM ? m : l;
	}

	static float pick(HitSfxCaliber c, double s, double m, double l) {
		return (float) (c == HitSfxCaliber.SMALL ? s : c == HitSfxCaliber.MEDIUM ? m : l);
	}

	/**
	 * @param dir       incoming direction (any length; zero = unknown)
	 * @param normal    face normal in world space (zero = unknown)
	 * @param distance  camera distance in blocks
	 * @param setting   {@link #SETTING_ALL} / {@link #SETTING_DECREASED} / {@link #SETTING_MINIMAL}
	 * @param intensity client multiplier, clamped to 0.25..2
	 */
	public static HitVfxPlan of(HitSfxKind kind, HitSfxMaterial material, HitSfxCaliber caliber, int count, double[] dir, double[] normal,
	                            double distance, int setting, double intensity) {
		if (kind == null || material == null || caliber == null || kind.flyby() || material == HitSfxMaterial.WATER) return EMPTY;
		double lod = lod(distance, caliber);
		if (!(lod > 0)) return EMPTY;
		boolean far = distance > FAR;
		double inten = Math.max(0.25, Math.min(2.0, Double.isFinite(intensity) ? intensity : 1.0));
		double f = lod * settingFactor(setting) * inten * Math.sqrt(Math.max(1, Math.min(9, count)));
		if (far) f = 0;   // beyond 192 blocks: the flash and its glow only
		double[] nn = HitVfxMath.fixNormal(dir, normal);
		double[] dd = HitVfxMath.fixDir(dir, nn);
		double[] rr = HitVfxMath.reflect(dd, nn);
		double k = pick(caliber, 0.45, 0.75, 1.2);
		double speed = pick(caliber, 0.35, 0.45, 0.55);
		float farScale = far ? 1.5f : 1f;
		boolean minimal = setting == SETTING_MINIMAL;
		// steel landings (a round skipping on a deck) look like a weak non-penetration
		boolean steel = material == HitSfxMaterial.STEEL;
		HitSfxKind kk = steel && kind == HitSfxKind.SURFACE ? HitSfxKind.NONPEN : kind;
		double weak = steel && kind == HitSfxKind.SURFACE ? 0.6 : 1.0;
		int[] c = new int[8];
		if (steel) {
			switch (kk) {
				case RICOCHET: {
					c[0] = n(pick(caliber, 12, 25, 45), f);
					c[1] = n(pick(caliber, 3, 5, 8), f);
					c[2] = n(pick(caliber, 0, 4, 10), f);
					c[3] = far || minimal || lod < 0.3 ? 0 : 1;
					c[5] = n(pick(caliber, 0, 1, 2), f);
					return cap(new HitVfxPlan(STYLE_RICOCHET, material, k, nn, dd, rr, pick(caliber, 0.25, 0.45, 0.8) * farScale, 2,
							pick(caliber, 0.45, 0.8, 1.4) * farScale, 0.35f, c, hot(far, minimal, pick(caliber, 6, 10, 16)),
							pick(caliber, 0.12, 0.18, 0.26), 0.0, 0.45, speed));
				}
				case PENETRATE: {
					c[0] = n(pick(caliber, 10, 24, 40), f);
					c[1] = n(pick(caliber, 6, 12, 24), f);
					c[2] = n(pick(caliber, 0, 2, 5), f);
					c[4] = n(pick(caliber, 1, 3, 5), f);
					c[5] = n(pick(caliber, 1, 2, 4), f);
					return cap(new HitVfxPlan(STYLE_PENETRATE, material, k, nn, dd, rr, pick(caliber, 0.25, 0.55, 1.0) * farScale, 3,
							pick(caliber, 0.5, 1.0, 1.8) * farScale, 0.4f, c, hot(far, minimal, pick(caliber, 12, 20, 30)),
							pick(caliber, 0.14, 0.22, 0.32), 0.4, 0.0, speed));
				}
				default: {   // NONPEN (and steel landings)
					c[0] = n(pick(caliber, 8, 18, 32), f * weak);
					c[1] = n(pick(caliber, 2, 4, 8), f * weak);
					c[2] = n(pick(caliber, 0, 3, 6), f * weak);
					c[5] = n(pick(caliber, 0, 1, 2), f * weak);
					return cap(new HitVfxPlan(STYLE_NONPEN, material, k, nn, dd, rr, (float) (pick(caliber, 0.2, 0.38, 0.65) * farScale * weak), 2,
							(float) (pick(caliber, 0.36, 0.68, 1.2) * farScale * weak), 0.3f, c, hot(far, minimal, pick(caliber, 4, 8, 12)),
							pick(caliber, 0.1, 0.15, 0.22), 0.0, 0.0, speed * (0.8 + 0.2 * weak)));
				}
			}
		}
		// earth / stone / wood: block debris thrown up in a crown, dust in the block's colour (research doc 1, rows 7, 8, 11)
		switch (material) {
			case EARTH:
				c[6] = n(pick(caliber, 6, 16, 36), f);
				c[7] = n(pick(caliber, 1, 3, 6), f);
				break;
			case WOOD:
				c[6] = n(pick(caliber, 6, 14, 28), f);
				c[7] = n(pick(caliber, 0, 1, 2), f);
				break;
			default:   // CONCRETE
				c[0] = n(pick(caliber, 2, 4, 8), f);
				c[6] = n(pick(caliber, 5, 12, 24), f);
				c[7] = n(pick(caliber, 1, 3, 5), f);
				break;
		}
		float flash = material == HitSfxMaterial.CONCRETE ? pick(caliber, 0.0, 0.18, 0.35) : pick(caliber, 0.0, 0.0, 0.3);
		if (!(flash > 0) && far) return EMPTY;   // nothing left to show that far
		return cap(new HitVfxPlan(STYLE_SURFACE, material, k, nn, dd, rr, flash * farScale, 2, flash * 1.8f * farScale, 0.25f, c, 0, 0f,
				0.0, 0.0, speed * 0.6));
	}

	static int hot(boolean far, boolean minimal, int life) {
		return far || minimal ? 0 : life;
	}

	/** At most {@link #MAX_PER_EVENT} particles: scale every count down together. */
	static HitVfxPlan cap(HitVfxPlan p) {
		int t = p.total();
		if (t <= MAX_PER_EVENT) return p;
		int fixed = t - (p.sparks + p.embers + p.chips + p.fire + p.smoke + p.debris + p.dust);
		double s = (MAX_PER_EVENT - fixed) / (double) (t - fixed);
		int[] c = {(int) (p.sparks * s), (int) (p.embers * s), (int) (p.chips * s), p.tracer, (int) (p.fire * s), (int) (p.smoke * s),
				(int) (p.debris * s), (int) (p.dust * s)};
		return new HitVfxPlan(p.style, p.material, p.k, p.n, p.d, p.r, p.flashSize, p.flashLife, p.glowSize, p.glowAlpha, c, p.hotLife,
				p.hotSize, p.sparkForward, p.sparkBias, p.sparkSpeed);
	}
}
