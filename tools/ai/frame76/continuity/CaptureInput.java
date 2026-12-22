package haihou.frame.continuity;

import io.homo.superresolution.core.graphics.impl.texture.*;

/**
 * Metadata for the two direct compute writes. On the pinned OpenGL path
 * FrameTextureResource.copyFrom only queries type, format and extent before
 * calling flip/flipMotion. SR owns the actual output image and both fences.
 * Do not silently substitute texture 0 if this contract ever changes.
 */
record CaptureInput(TextureDescription description) implements ITexture {
    static CaptureInput of(String label, TextureFormat format, int width, int height) {
        return new CaptureInput(TextureDescription.create().label(label).mipmapsDisabled().format(format)
                .usages(TextureUsages.create().storage().sampler()).type(TextureType.Texture2D)
                .wrapMode(TextureWrapMode.ClampToEdge).size(width, height).build());
    }

    @Override public int getWidth() { return description.getWidth(); }
    @Override public int getHeight() { return description.getHeight(); }
    @Override public TextureFormat getTextureFormat() { return description.getFormat(); }
    @Override public TextureType getTextureType() { return description.getType(); }
    @Override public TextureFilterMode getTextureFilterMode() { return description.getFilterMode(); }
    @Override public TextureWrapMode getTextureWrapMode() { return description.getWrapMode(); }
    @Override public TextureMipmapSettings getMipmapSettings() { return description.getMipmapSettings(); }
    @Override public TextureUsages getTextureUsages() { return description.getUsages(); }
    @Override public TextureDescription getTextureDescription() { return description; }
    @Override public void destroy() {}
    @Override public long handle() {
        throw new IllegalStateException("Direct capture has no intermediate texture");
    }
}
