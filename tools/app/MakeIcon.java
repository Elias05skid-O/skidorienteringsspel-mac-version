import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.GeneralPath;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Draws the game's icon, 1024 × 1024 pixels: an orienteering control flag on snow, with two ski tracks.
 * Run: java tools/app/MakeIcon.java icon.png (or icon.ico, for Windows)
 */
public class MakeIcon {
    public static void main(String[] args) throws Exception {
        int s = 1024;
        BufferedImage image = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

        // The rounded square of a Mac icon, with a margin around it, in winter blue.
        double m = 100;
        RoundRectangle2D tile = new RoundRectangle2D.Double(m, m, s - 2 * m, s - 2 * m, 185, 185);
        g.setPaint(new GradientPaint(0, (float) m, new Color(120, 190, 240), 0, (float) (s - m),
                new Color(40, 110, 190)));
        g.fill(tile);
        g.setClip(tile);

        // Snow: a white hill across the lower part.
        Path2D snow = new Path2D.Double();
        snow.moveTo(0, 690);
        snow.curveTo(300, 600, 650, 640, s, 560);
        snow.lineTo(s, s);
        snow.lineTo(0, s);
        snow.closePath();
        g.setColor(new Color(248, 251, 255));
        g.fill(snow);

        // Two ski tracks curving across the snow.
        g.setColor(new Color(170, 195, 225));
        g.setStroke(new BasicStroke(14, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int offset : new int[] {0, 42}) {
            GeneralPath track = new GeneralPath();
            track.moveTo(170, 930 + offset);
            track.curveTo(380, 820 + offset, 520, 860 + offset, 900, 700 + offset);
            g.draw(track);
        }

        // The control flag: a square split corner to corner, white above and orange below, on a pole.
        int x = 380;
        int y = 250;
        int f = 300;
        g.setColor(new Color(70, 70, 80));
        g.setStroke(new BasicStroke(22, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawLine(x - 18, y - 30, x - 18, 790);
        g.setColor(Color.WHITE);
        g.fillPolygon(new int[] {x, x + f, x}, new int[] {y, y, y + f}, 3);
        g.setColor(new Color(238, 108, 20));
        g.fillPolygon(new int[] {x + f, x + f, x}, new int[] {y, y + f, y + f}, 3);
        g.setColor(new Color(60, 60, 70, 90));
        g.setStroke(new BasicStroke(6));
        g.drawRect(x, y, f, f);

        g.dispose();
        File out = new File(args[0]);
        if (out.getName().toLowerCase().endsWith(".ico")) {
            writeIco(image, out);
        } else {
            ImageIO.write(image, "png", out);
        }
    }

    /** A Windows icon file holding the icon as one 256 × 256 PNG picture. */
    private static void writeIco(BufferedImage big, File out) throws Exception {
        BufferedImage small = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = small.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(big, 0, 0, 256, 256, null);
        g.dispose();
        java.io.ByteArrayOutputStream png = new java.io.ByteArrayOutputStream();
        ImageIO.write(small, "png", png);
        byte[] data = png.toByteArray();
        java.nio.ByteBuffer ico = java.nio.ByteBuffer.allocate(22 + data.length)
                .order(java.nio.ByteOrder.LITTLE_ENDIAN);
        ico.putShort((short) 0).putShort((short) 1).putShort((short) 1);
        ico.put((byte) 0).put((byte) 0).put((byte) 0).put((byte) 0);
        ico.putShort((short) 1).putShort((short) 32).putInt(data.length).putInt(22);
        ico.put(data);
        java.nio.file.Files.write(out.toPath(), ico.array());
    }
}
