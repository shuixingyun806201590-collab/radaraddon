package com.yourname.radaraddon.audio;

import java.io.*;
import java.nio.*;
import javax.sound.sampled.*;
import org.lwjgl.stb.STBVorbisInfo;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import static org.lwjgl.stb.STBVorbis.*;
import static com.yourname.radaraddon.audio.RadarPcmMixer.RATE;

/** Loader thread only. Bound compressed input and decoded frames before allocating sample storage. */
public final class OggPcmDecoder {
    private static final int MAX_BYTES = 16 << 20, MAX_FRAMES = RATE * 120;
    private OggPcmDecoder() {}

    static short[] decode(InputStream in, boolean wav) throws IOException {
        if (wav) return wave(in);
        byte[] bytes = in.readNBytes(MAX_BYTES + 1);
        if (bytes.length == 0 || bytes.length > MAX_BYTES) throw new IOException("Invalid OGG size");
        ByteBuffer input = MemoryUtil.memAlloc(bytes.length);
        long decoder = 0;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer error = stack.mallocInt(1);
            decoder = stb_vorbis_open_memory(input.put(bytes).flip(), error, null);
            if (decoder == 0) throw new IOException("Vorbis error " + error.get(0));
            STBVorbisInfo info = stb_vorbis_get_info(decoder, STBVorbisInfo.malloc(stack));
            int n = stb_vorbis_stream_length_in_samples(decoder);
            int rate = info.sample_rate();
            check(n, rate);
            int channels = info.channels();
            if (channels < 1 || channels > 8) throw new IOException("Invalid Vorbis channels");
            // Decode the native channel layout in bounded chunks. Do the downmix here,
            // avoiding the native interleaved-short channel conversion path.
            FloatBuffer chunk = MemoryUtil.memAllocFloat(4096 * channels);
            try {
                short[] samples = new short[n];
                int actual = 0;
                while (actual < n) {
                    int frames = stb_vorbis_get_samples_float_interleaved(decoder, channels, chunk);
                    if (frames <= 0) break;
                    int count = Math.min(n-actual, frames);
                    for (int i = 0, k = 0; i < count; i++) {
                        double sum = 0;
                        for (int c = 0; c < channels; c++) sum += chunk.get(k++);
                        samples[actual++] = (short)Math.round(Math.max(-32768, Math.min(32767, sum * 32768 / channels)));
                    }
                }
                check(actual, rate);
                return resample(actual == n ? samples : java.util.Arrays.copyOf(samples, actual), rate);
            } finally { MemoryUtil.memFree(chunk); }
        } finally {
            if (decoder != 0) stb_vorbis_close(decoder);
            MemoryUtil.memFree(input);
        }
    }

    private static void check(long n, int rate) throws IOException {
        if (rate < 8000 || rate > 192000 || n <= 0 || n > MAX_FRAMES * 2 || n * RATE > (long)MAX_FRAMES * rate)
            throw new IOException("Invalid or oversized clip " + n + " frames at " + rate);
    }

    public static short[] wave(InputStream input) throws IOException {
        try (AudioInputStream source = AudioSystem.getAudioInputStream(new BufferedInputStream(input))) {
            AudioFormat fmt = source.getFormat();
            int rate = (int)fmt.getSampleRate(), channels = fmt.getChannels();
            check(source.getFrameLength(), rate);
            if (channels < 1 || channels > 8) throw new IOException("Invalid WAV channels");
            AudioFormat pcm = new AudioFormat(rate, 16, channels, true, false);
            try (AudioInputStream stream = AudioSystem.getAudioInputStream(pcm, source)) {
                short[] data = new short[(int)source.getFrameLength()];
                byte[] buf = new byte[channels * 2048];
                for (int i = 0; i < data.length;) {
                    int count = Math.min(1024, data.length-i);
                    int bytes = count * channels * 2;
                    if (stream.readNBytes(buf, 0, bytes) != bytes) throw new EOFException("Truncated WAV");
                    for (int k = 0; k < bytes;) {
                        int sum = 0;
                        for (int c = 0; c < channels; c++, k += 2) sum += (buf[k] & 255) | (buf[k+1] << 8);
                        data[i++] = (short)(sum / channels);
                    }
                }
                return resample(data, rate);
            }
        } catch (UnsupportedAudioFileException | IllegalArgumentException e) { throw new IOException(e); }
    }

    static short[] resample(short[] input, int rate) {
        if (rate == RATE) return input;
        short[] out = new short[Math.max(1, (int)Math.round(input.length * (double)RATE / rate))];
        for (int i = 0; i < out.length; i++) {
            double p = i * (double)rate / RATE;
            int a = (int)p, b = Math.min(a+1, input.length-1);
            out[i] = (short)Math.round(input[a] + (input[b]-input[a]) * (p-a));
        }
        return out;
    }
}
