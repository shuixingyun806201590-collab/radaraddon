import com.yourname.radaraddon.weather.*;import java.nio.file.*;import java.util.*;
public final class RouteWeatherField {
 public static void main(String[] args)throws Exception{WeatherSample w=new WeatherSample();
 for(String arg:args){var lines=Files.readAllLines(Path.of(arg));var h=Arrays.asList(lines.get(0).split(","));Map<String,double[]> stats=new LinkedHashMap<>();
  for(int i=1;i<lines.size();i++){var r=lines.get(i).split(",");String phase=r[h.indexOf("phase")];if(phase.equals("approach")||phase.equals("landing"))continue;
   long t=Long.parseLong(r[h.indexOf("worldTick")]);double x=Double.parseDouble(r[h.indexOf("x")]),y=Double.parseDouble(r[h.indexOf("y")]),z=Double.parseDouble(r[h.indexOf("z")]);
   RegionalWeatherField.sample(t,0,x,z,w);double[] a=stats.computeIfAbsent(phase,k->new double[]{0,0,1,0,0,0});a[0]++;a[1]+=w.rain;a[2]=Math.min(a[2],w.rain);a[3]=Math.max(a[3],w.rain);if(w.rain>.01&&y<=RegionalWeatherField.precipitationTop(w))a[4]++;if(y-48>RegionalWeatherField.precipitationTop(w))a[5]++;
  }
  System.out.println(arg);stats.forEach((k,a)->System.out.printf(Locale.ROOT,"%s ticks=%.0f meanRain=%.5f min=%.5f max=%.5f belowRainTop=%.0f entirelyAboveTop=%.0f%n",k,a[0],a[1]/a[0],a[2],a[3],a[4],a[5]));
 }
 System.out.println("Scope: deterministic field reconstructed from server route samples; not proof of GPU draw, local biome or exact client camera.");
 }
}