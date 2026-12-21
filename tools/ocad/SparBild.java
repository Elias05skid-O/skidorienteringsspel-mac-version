import java.awt.*; import java.awt.geom.*; import java.awt.image.*; import java.io.*; import java.nio.file.*; import java.util.*; import javax.imageio.*;
public class SparBild {
    // java SparBild.java <linjer.txt> <karta.png eller -> <ut.png> <bredd> <höjd> overlay|mask
        // mask: the trail picture the game reads (green on white, wide trails 6 px, narrow 3 px);
        // overlay: every symbol in its own colour over the map, to check that the lines lie right.
    public static void main(String[] a) throws Exception {
        int w = Integer.parseInt(a[3]), h = Integer.parseInt(a[4]);
        boolean mask = a[5].equals("mask");
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, mask ? RenderingHints.VALUE_ANTIALIAS_OFF : RenderingHints.VALUE_ANTIALIAS_ON);
        if (a[1].equals("-")) { g.setColor(Color.WHITE); g.fillRect(0, 0, w, h); } else g.drawImage(ImageIO.read(new File(a[1])), 0, 0, null);
        Map<String, Color> colors = Map.of("801100", Color.RED, "802100", Color.MAGENTA, "803100", Color.BLUE, "804100", Color.ORANGE, "808000", Color.BLACK, "813100", Color.CYAN);
        Map<String, Float> widths = Map.of("801100", 6f, "802100", 6f, "803100", 3f, "804100", 3f, "813100", 3f);
        Color green = new Color(0, 166, 81);
        for (String line : Files.readAllLines(Path.of(a[0]))) {
            String[] p = line.trim().split(" ");
            if (p.length < 5) continue;
            if (mask && !widths.containsKey(p[0])) continue;
            Path2D.Double path = new Path2D.Double();
            for (int i = 1; i + 1 < p.length; i += 2) {
                double x = Double.parseDouble(p[i]), y = Double.parseDouble(p[i + 1]);
                if (i == 1) path.moveTo(x, y); else path.lineTo(x, y);
            }
            g.setColor(mask ? green : colors.get(p[0]));
            g.setStroke(new BasicStroke(mask ? widths.get(p[0]) : 2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(path);
        }
        ImageIO.write(img, "png", new File(a[2]));
    }
}
