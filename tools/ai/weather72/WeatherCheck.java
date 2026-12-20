import com.yourname.radaraddon.weather.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Run headlessly with the common weather classes. No save, world or renderer required. */
public final class WeatherCheck {
    static int checks;
    static void check(boolean ok){checks++;if(!ok)throw new AssertionError("check "+checks);}
    static void bounds(double n){check(n>=0&&n<=1);}
    public static void main(String[] args)throws Exception {
        WeatherSample s=new WeatherSample(),p=new WeatherSample();
        StormCell cell=new StormCell();
        int wet=0,storms=0;
        for(int k=-36000;k<72000;k+=300){
            double e=.001;
            double dx=(WeatherMotion.bendX(k,e)-WeatherMotion.bendX(k,-e))*10/e+6;
            double dz=(WeatherMotion.bendZ(k,e)-WeatherMotion.bendZ(k,-e))*10/e+1.8;
            check(Math.abs(dx-WeatherMotion.driftX(k,0))<1e-5);
            check(Math.abs(dz-WeatherMotion.driftZ(k,0))<1e-5);
            for(int i=-48;i<48;i++){
                double x=i*911,z=i*577;
                RegionalWeatherField.sample(k,0,x,z,s);
                RegionalWeatherField.sample(k,0,x,z,p);
                check(s.storm==p.storm && s.rain==p.rain);
                if(s.rain>.01)wet++;
                if(s.storm>.65)storms++;
                bounds(s.rain);bounds(s.storm);
                for(int layer=0;layer<6;layer++)bounds(WeatherChart.intensity(layer,s,k,x,z,65,63));
                check(Atmosphere.extinction(s,3500,63)==0);
                check(Atmosphere.memory(k,x,z,s,false,p)>=s.rain);
                check(Atmosphere.memory(k,x,z,s,true,p)>=Atmosphere.swell(k,x,z,s));
                cell.locate(k,0,x,z);bounds(cell.power);
                check(Math.abs(x-cell.x)<=6001 && Math.abs(z-cell.z)<=6001);
            }
        }
        check(wet>1000 && storms>0);
        cell.locate(0,0,30000,-5570);check(cell.power>.9);
        RegionalWeatherField.sample(36000,0,-5500,10000,s);check(s.rain<.01);
        RegionalWeatherField.sample(36000,0,-1500,10000,s);check(s.rain<.01);
        double depth=0;
        for(int i=0;i<12;i++){
            RegionalWeatherField.sample(36000,0,-5500+(i+.5)*4000/12,10000,s);
            depth+=Atmosphere.extinction(s,65,63)*4000/12;
        }
        check(Math.exp(-depth)<.6 && Math.exp(-depth*.65)>Math.exp(-depth));
        System.out.println("PASS checks="+checks+" wet="+wet+" storms="+storms+" TV="+Math.exp(-depth)+" IR="+Math.exp(-depth*.65));
        if(args.length>0)preview(args[0]);
    }
    private static void preview(String root)throws Exception{
        var s=new WeatherSample();
        var img=new BufferedImage(1196,878,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(0x0b1721));g.fillRect(0,0,1196,878);
        g.setFont(new Font("Microsoft YaHei",Font.BOLD,32));g.setColor(new Color(0xd6ede9));
        g.drawString("海猴    /    区域气象",35,54);
        g.setFont(new Font("Microsoft YaHei",Font.PLAIN,18));
        g.drawString("北 ↑     48 km     ·     X 30000    Z −6000     ·     Y 65     ·     t = 0",650,50);
        String[] labels={"降水","雷暴","风速","低云","低能见度","风浪潜势"};
        for(int layer=0;layer<6;layer++){
            int a=34+layer%3*384,b=114+layer/3*361;
            g.setColor(new Color(0x80d9c1));g.drawString("0"+(1+layer)+"     "+labels[layer],a,b-12);
            for(int r=0;r<96;r++)for(int c=0;c<96;c++){
                double x=30000+(c-47.5)*500,z=-6000+(r-47.5)*500;
                RegionalWeatherField.sample(0,0,x,z,s);
                g.setColor(new Color(WeatherChart.color(WeatherChart.intensity(layer,s,0,x,z,65,63))));
                g.fillRect(a+c*3,b+r*3,3,3);
            }
            if(layer==2){
                g.setColor(Color.WHITE);
                for(int row=6;row<96;row+=12)for(int col=6;col<96;col+=12){
                    double x=30000+(col-47.5)*500,z=-6000+(row-47.5)*500;
                    RegionalWeatherField.sample(0,0,x,z,s);
                    double u=Atmosphere.meanX(0,65,s),v=Atmosphere.meanZ(0,65,s);
                    double len=Math.hypot(u,v);if(len<1)continue;
                    u/=len;v/=len;
                    for(int i=-3;i<=3;i++)g.fillRect(a+3*(int)Math.round(col+i*u),b+3*(int)Math.round(row+i*v),3,3);
                    for(int j:new int[]{-1,1})for(int i=1;i<=2;i++)
                        g.fillRect(a+3*(int)Math.round(col+(3-i)*u-j*i*v),b+3*(int)Math.round(row+(3-i)*v+j*i*u),3,3);
                }
            }
            g.setColor(new Color(255,255,255,53));
            for(int i=1;i<6;i++){g.drawLine(a+48*i,b,a+48*i,b+287);g.drawLine(a,b+48*i,a+287,b+48*i);}
            g.setColor(Color.white);g.drawLine(a+138,b+144,a+150,b+144);g.drawLine(a+144,b+138,a+144,b+150);
            for(int i=0;i<288;i++){
                g.setColor(new Color(WeatherChart.color(i/287.)));g.drawLine(a+303,b+287-i,a+314,b+287-i);
            }
            g.setColor(new Color(0xa8bdc8));g.drawString("强",a+322,b+16);g.drawString("弱",a+322,b+287);
        }
        g.drawString("离线图层采样    ·    每格 500 m    ·    同一地点与时刻    ·    风浪仅表示开阔水面的潜势",34,835);
        g.dispose();ImageIO.write(img,"png",new File(root,"chart.png"));
    }
}
