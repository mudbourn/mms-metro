package info.mudbourn.mmsmetro.client.render;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;

// A wheel spark: moves and cools like the vanilla crit particle, but glows so it shows in dark tunnels.
public class WheelSparkParticle extends SingleQuadParticle {

    // Share of the random starting drift that is kept.
    private static final double DRIFT = 0.1;
    // Share of the given velocity the spark starts with.
    private static final double LAUNCH = 0.4;
    // Green and blue kept each tick, so the spark cools from white to orange.
    private static final float GREEN_FADE = 0.96f;
    private static final float BLUE_FADE = 0.9f;

    public WheelSparkParticle(
        ClientLevel level,
        double x,
        double y,
        double z,
        double velocityX,
        double velocityY,
        double velocityZ,
        TextureAtlasSprite sprite
    ) {
        super(level, x, y, z, 0.0, 0.0, 0.0, sprite);
        this.friction = 0.7f;
        this.gravity = 0.5f;
        this.hasPhysics = false;
        this.xd = this.xd * DRIFT + velocityX * LAUNCH;
        this.yd = this.yd * DRIFT + velocityY * LAUNCH;
        this.zd = this.zd * DRIFT + velocityZ * LAUNCH;
        float shade = this.random.nextFloat() * 0.3f + 0.7f;
        this.setColor(shade, shade, shade);
        this.quadSize *= 0.75f;
        this.lifetime = (int) (6.0 / (this.random.nextFloat() * 0.8 + 0.6));
    }

    @Override
    public void tick() {
        super.tick();
        this.gCol *= GREEN_FADE;
        this.bCol *= BLUE_FADE;
    }

    @Override
    public float getQuadSize(float tickDelta) {
        return this.quadSize * Mth.clamp((this.age + tickDelta) / this.lifetime * 32.0f, 0.0f, 1.0f);
    }

    @Override
    protected int getLightCoords(float tickDelta) {
        return LightCoordsUtil.FULL_BRIGHT;
    }

    @Override
    protected Layer getLayer() {
        return Layer.OPAQUE;
    }
}
