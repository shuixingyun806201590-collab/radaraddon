import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Original single-ink operation-map insignia. Units are in a 256 x 256 square. */
public final class AirborneBadge {
    private static final Color INK=new Color(0xe1fded);
    private static void path(Graphics2D g,int... xy){
        Polygon poly=new Polygon();
        for(int i=0;i<xy.length;i+=2)poly.addPoint(xy[i],xy[i+1]);
        g.fillPolygon(poly);
    }
    private static void wing(Graphics2D g){
        path(g,5,123, 76,147, 99,175, 30,152, 16,140);
        path(g,27,159, 89,179, 94,193, 49,179, 38,171);
        path(g,51,186, 94,199, 106,214, 73,205, 62,198);
    }
    private static void draw(Graphics2D g){
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(INK);
        // Five separately arched gores and a scalloped lower edge.
        Path2D.Double cloth=new Path2D.Double();
        cloth.moveTo(37,104);
        cloth.curveTo(40,52,77,16,128,16);
        cloth.curveTo(179,16,216,52,219,104);
        cloth.quadTo(202,87,183,104);
        cloth.quadTo(164,88,146,104);
        cloth.quadTo(128,88,110,104);
        cloth.quadTo(92,88,73,104);
        cloth.quadTo(54,87,37,104);
        g.fill(cloth);
        g.setComposite(AlphaComposite.Clear);
        for(int i=0;i<2;i++){
            Path2D.Double rib=new Path2D.Double();
            rib.moveTo(71,108);rib.quadTo(68,47,116,21);rib.quadTo(78,48,78,108);rib.closePath();
            rib.moveTo(106,108);rib.quadTo(107,36,125,20);rib.quadTo(113,43,113,108);rib.closePath();
            g.fill(rib);
            g.translate(256,0);g.scale(-1,1);
        }
        g.setComposite(AlphaComposite.SrcOver);
        for(int i=0;i<2;i++){
            wing(g);
            g.setStroke(new BasicStroke(6f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            g.drawLine(41,99,111,168);
            g.drawLine(74,97,119,164);
            g.drawLine(110,97,125,162);
            g.translate(256,0);g.scale(-1,1);
        }
        Polygon star=new Polygon(new int[]{128,141,172,149,155,128,101,107,84,115},
                new int[]{148,175,178,200,230,215,230,200,178,175},10);
        g.setComposite(AlphaComposite.Clear);
        g.setStroke(new BasicStroke(9f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.draw(star);
        g.setComposite(AlphaComposite.SrcOver);
        g.fill(star);
    }
    public static void main(String[] args)throws Exception{
        BufferedImage badge=new BufferedImage(1024,1024,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=badge.createGraphics();g.scale(4,4);draw(g);g.dispose();
        ImageIO.write(badge,"png",new File(args[0]));
        BufferedImage preview=new BufferedImage(500,310,BufferedImage.TYPE_INT_RGB);
        g=preview.createGraphics();
        g.setColor(new Color(0x101f22));g.fillRect(0,0,500,310);
        g.setColor(new Color(0x34ec86));g.fillRect(0,0,500,4);
        for(int[] box:new int[][]{{23,17,280},{330,45,134},{344,211,46},{407,220,28},{454,223,22}}){
            Graphics2D b=(Graphics2D)g.create();b.translate(box[0],box[1]);b.scale(box[2]/256.,box[2]/256.);
            b.drawImage(badge.getScaledInstance(box[2],box[2],Image.SCALE_AREA_AVERAGING),0,0,256,256,null);
            b.dispose();
        }
        g.dispose();
        ImageIO.write(preview,"png",new File(args[1]));
    }
}
