import com.yourname.radaraddon.weather.WeatherNoise;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

/** Export the actual immutable production weather field; no rewritten noise generator. */
public final class WeatherNoiseExport {
    public static void main(String[] args) throws Exception {
        ByteBuffer data = ByteBuffer.allocate(WeatherNoise.BYTE_COUNT * Float.BYTES)
                .order(ByteOrder.LITTLE_ENDIAN);
        WeatherNoise.upload(data.asFloatBuffer());
        Files.write(Path.of(args[0]), data.array());
    }
}
