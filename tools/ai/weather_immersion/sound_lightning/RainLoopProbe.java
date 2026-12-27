import com.mojang.blaze3d.audio.OggAudioStream;
import java.nio.*;
import java.nio.file.*;
import java.io.*;
import org.lwjgl.openal.*;
import static org.lwjgl.openal.ALC10.*;
import static org.lwjgl.openal.AL10.*;
import static org.lwjgl.openal.AL11.AL_SAMPLE_OFFSET;
import static org.lwjgl.openal.SOFTLoopback.*;

/** Offline. Use the mapped MC 1.20.1 classpath and the game's LWJGL natives. */
public class RainLoopProbe {
    static final int RATE = 48000, BLOCK = 512;

    public static void main(String[] args) throws Exception {
        Path out = Files.createDirectories(Path.of(args[1]));
        long dev = alcLoopbackOpenDeviceSOFT((ByteBuffer)null);
        if (dev == 0) throw new IllegalStateException("No loopback device");
        var caps = ALC.createCapabilities(dev);
        long ctx = alcCreateContext(dev, new int[]{ALC_FORMAT_CHANNELS_SOFT, ALC_STEREO_SOFT,
                ALC_FORMAT_TYPE_SOFT, ALC_FLOAT_SOFT, ALC_FREQUENCY, RATE, 0});
        if (ctx == 0 || !alcMakeContextCurrent(ctx)) throw new IllegalStateException("No loopback context");
        AL.createCapabilities(caps);
        System.out.println(alGetString(AL_VERSION));
        try (var files = Files.newDirectoryStream(Path.of(args[0]), "*_loop.ogg")) {
            for (Path file : files) play(file, out, dev);
        } finally {
            alcMakeContextCurrent(0);
            alcDestroyContext(ctx);
            alcCloseDevice(dev);
        }
    }

    static void play(Path file, Path out, long dev) throws Exception {
        String name = file.getFileName().toString().replace(".ogg", "");
        ByteBuffer pcm;
        try (var stream = new OggAudioStream(Files.newInputStream(file))) {
            var f = stream.getFormat();
            if (f.getChannels() != 2 || f.getSampleSizeInBits() != 16 || f.getSampleRate() != 32000)
                throw new AssertionError(f);
            pcm = stream.readAll();
        }
        int frames = pcm.remaining()/4;
        try (var raw = Files.newOutputStream(out.resolve(name+".s16"))) {
            byte[] bytes = new byte[pcm.remaining()];
            pcm.duplicate().get(bytes);
            raw.write(bytes);
        }
        int b = alGenBuffers(), s = alGenSources();
        alBufferData(b, AL_FORMAT_STEREO16, pcm, 32000);
        alSourcei(s, AL_BUFFER, b);
        alSourcei(s, AL_SOURCE_RELATIVE, AL_TRUE);
        alSourcei(s, AL_LOOPING, AL_TRUE);
        float pitch = name.contains("muffled") ? .835f : 1f;
        alSourcef(s, AL_PITCH, pitch);
        alSourcePlay(s);
        int offset = 0, count = 0;
        ByteBuffer block = ByteBuffer.allocateDirect(BLOCK * 8).order(ByteOrder.nativeOrder());
        StringBuilder wraps = new StringBuilder();
        try (var audio = Files.newByteChannel(out.resolve(name+".f32"), StandardOpenOption.CREATE,
                StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            for (int i = BLOCK; i <= Math.round(4.25 * frames * RATE / (32000 * pitch)); i += BLOCK) {
                block.clear();
                alcRenderSamplesSOFT(dev, block, BLOCK);
                while (block.hasRemaining()) audio.write(block);
                int now = alGetSourcei(s, AL_SAMPLE_OFFSET);
                if (now < offset) {
                    wraps.append(Math.round(i - now * 1.5 / pitch)).append(' ');
                    count++;
                }
                if (alGetSourcei(s,AL_SOURCE_STATE) != AL_PLAYING || alGetError()!=AL_NO_ERROR
                        || alcGetError(dev)!=ALC_NO_ERROR) throw new AssertionError(name+" stopped at "+i);
                offset = now;
            }
        }
        alDeleteSources(s);
        alDeleteBuffers(b);
        Files.writeString(out.resolve(name+".wraps"),wraps);
        System.out.println(name+" decoded="+frames+" pitch="+pitch+" wraps="+wraps);
        if (count != 4) throw new AssertionError("Expected four wraps");
    }
}
