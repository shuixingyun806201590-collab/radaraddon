import com.yourname.radaraddon.weather.*;
import java.io.*;
import java.nio.*;
import java.nio.file.*;

/** Samples the production field; the Python driver compares independent baseline/candidate binaries. */
public final class StormFrequencyChecks {
    private static int checks;
    private static void check(boolean value, String message) {
        checks++;
        if (!value) throw new AssertionError(message);
    }
    public static void main(String[] args) throws Exception {
        Path output = Path.of(args[0]);
        Files.createDirectories(output);
        WeatherSample value = new WeatherSample();
        long samples=0, storm=0, thunder=0, visible=0, full=0;
        double stormSum=0;
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(output.resolve("field.bin"))))) {
            for (long time=0; time<72000; time+=9000) for (int iz=0; iz<128; iz++) for (int ix=0; ix<128; ix++) {
                double x=-192000+(ix+.37)*3000, z=-192000+(iz+.61)*3000;
                RegionalWeatherField.sample(time,0,x,z,value);
                for (double n : new double[]{value.coverage,value.humidity,value.variation,value.storm,value.rain,value.lowMist,value.cloudBase})
                    out.writeDouble(n);
                samples++;
                if (value.storm>=.65) storm++;
                if (value.storm>=.65 && value.rain>=.25) thunder++;
                if (value.storm>.15) visible++;
                if (value.storm>=.999) full++;
                stormSum+=value.storm;
                check(Double.isFinite(value.rain) && value.rain>=0 && value.rain<=1, "finite rain");
                check(Double.isFinite(value.storm) && value.storm>=0 && value.storm<=1, "finite storm");
            }
        }
        check(full>0 && visible<samples, "retain mature storm cores and clear areas");
        check(RegionalWeatherField.STORM_HORIZONTAL_SCALE==4 && RegionalWeatherField.STORM_PERIOD==384000,
                "preserve enlarged storm horizontal scale");

        StringBuilder csv = new StringBuilder("ox,oz,storm_x,storm_z,offset_x,offset_z,evolve,r,g,b,storm,variation,rain\n");
        long[] times={0,1,239,240,71999,72000,16777219,Long.MIN_VALUE+1,Long.MAX_VALUE-1};
        double[] coords={0,63.25,-63.25,192000.125,-192000.125,29999999.875,-29999999.875};
        for (long tick:times) for (double partial:new double[]{0,.625}) for (double x:coords) for (double z:coords) {
            RegionalWeatherField.sample(tick,partial,x,z,value);
            check(Double.isFinite(value.storm)&&value.storm>=0&&value.storm<=1,"world/time boundary storm");
            check(Double.isFinite(value.rain)&&value.rain>=0&&value.rain<=1,"world/time boundary rain");
            float px=WeatherMotion.phaseX(tick,partial,x,RegionalWeatherField.WEATHER_PERIOD);
            float pz=WeatherMotion.phaseZ(tick,partial,z,RegionalWeatherField.WEATHER_PERIOD);
            float sx=WeatherMotion.phaseX(tick,partial,x,RegionalWeatherField.STORM_PERIOD);
            float sz=WeatherMotion.phaseZ(tick,partial,z,RegionalWeatherField.STORM_PERIOD);
            float evolution=WeatherMotion.evolution(tick,partial);
            double variant=WeatherNoise.channel(sx,sz,(float)(.17f+evolution),2);
            csv.append(px).append(',').append(pz).append(',').append(sx).append(',').append(sz)
                    .append(",0,0,").append(evolution).append(',').append(value.coverage).append(',')
                    .append(value.humidity).append(',').append(value.variation).append(',').append(value.storm)
                    .append(',').append(variant).append(',').append(value.rain).append('\n');
        }
        Files.writeString(output.resolve("weather-oracle.csv"),csv);
        FloatBuffer noise=FloatBuffer.allocate(WeatherNoise.BYTE_COUNT);
        WeatherNoise.upload(noise);
        ByteBuffer bytes=ByteBuffer.allocate(noise.capacity()*4).order(ByteOrder.nativeOrder());
        for(float n:noise.array())bytes.putFloat(n);
        Files.write(output.resolve("weather-noise.f32"),bytes.array());
        String json="{\"samples\":"+samples+",\"storm\":"+storm+",\"thunder_eligible\":"+thunder+
                ",\"visible_storm\":"+visible+",\"full_strength\":"+full+",\"mean_storm\":"+(stormSum/samples)+
                ",\"checks\":"+checks+",\"oracle_rows\":"+(times.length*2*coords.length*coords.length)+"}";
        Files.writeString(output.resolve("stats.json"),json+"\n");
        System.out.println(json);
    }
}
