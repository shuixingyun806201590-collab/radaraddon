package com.yourname.radaraddon.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * Dust (or spray) thrown up under a low, fast jet (user 10-23: "the ground should kick up dust"). Created directly and
 * handed to the particle engine, so it needs no registered particle type; frames are the white smoke sheet
 * {@code whitetrailsmoke_2_*} that sonic_boom_vapor loads into the particle atlas, tinted by the caller.
 * Dust: quad grows 3 %/tick, alpha 0.65 fading, friction 0.975 (keeps drifting sideways), slight lift.
 * Spray (over water): white, thrown higher and falling back (gravity 0.6), grows 1.5 %/tick, alpha 0.75, life 20-39.
 * Top-level class.
 */
@OnlyIn(Dist.CLIENT)
public final class SonicDustParticle extends TextureSheetParticle {
    static final int FRAMES = 30;
    private static final TextureAtlasSprite[] SPRITES = new TextureAtlasSprite[FRAMES];
    private static TextureAtlas spriteAtlas;
    private final float grow, alpha0;

    private SonicDustParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz,
                              float size, float r, float g, float b, boolean spray) {
        super(level, x, y, z);
        this.lifetime = spray ? 20 + this.random.nextInt(20) : 25 + this.random.nextInt(25);
        this.gravity = spray ? 0.6F : -0.1F;
        this.grow = spray ? 1.015F : 1.03F;
        this.alpha0 = spray ? 0.75F : 0.65F;
        this.friction = 0.975F;
        this.hasPhysics = false;
        this.xd = vx;
        this.yd = vy;
        this.zd = vz;
        this.quadSize = size;
        this.rCol = r;
        this.gCol = g;
        this.bCol = b;
        this.alpha = alpha0;
        this.setSprite(SPRITES[0]);
    }

    /** Spawns one dust puff; false when the particle atlas has no frames yet. */
    static boolean spawn(ClientLevel level, double x, double y, double z, double vx, double vy, double vz,
                         float size, float r, float g, float b) {
        return add(level, x, y, z, vx, vy, vz, size, r, g, b, false);
    }

    /** Spawns one puff of sea spray. */
    static boolean spray(ClientLevel level, double x, double y, double z, double vx, double vy, double vz, float size) {
        return add(level, x, y, z, vx, vy, vz, size, 0.95f, 0.97f, 1.0f, true);
    }

    private static boolean add(ClientLevel level, double x, double y, double z, double vx, double vy, double vz,
                               float size, float r, float g, float b, boolean spray) {
        Minecraft mc = Minecraft.getInstance();
        if (!frames(mc)) return false;
        mc.particleEngine.add(new SonicDustParticle(level, x, y, z, vx, vy, vz, size, r, g, b, spray));
        return true;
    }

    /** Looks the frames up again whenever the particle atlas object changes (resource reload). */
    private static boolean frames(Minecraft mc) {
        // The particle atlas lives in the texture manager (ParticleEngine registers it), not in the model manager.
        if (!(mc.getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES) instanceof TextureAtlas atlas)) return false;
        if (atlas != spriteAtlas) {
            for (int i = 0; i < FRAMES; i++) {
                SPRITES[i] = atlas.getSprite(new ResourceLocation("radaraddon", "whitetrailsmoke_2_" + (i + 1)));
            }
            spriteAtlas = atlas;
        }
        return SPRITES[0] != null;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.removed) return;
        float t = this.age / (float) Math.max(1, this.lifetime);
        this.quadSize *= grow;
        this.alpha = alpha0 * (float) Math.pow(1 - t, 1.2);
        this.setSprite(SPRITES[Math.min(FRAMES - 1, (int) (t * FRAMES))]);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }
}
