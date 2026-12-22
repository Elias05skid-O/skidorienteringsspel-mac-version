package com.skidorientering.views;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.AffineTransform;
import java.awt.geom.NoninvertibleTransformException;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Shows the race on a real course map. The skier is drawn as an arrow with a 30 second tail behind it, like
 * in Livelox. The mouse wheel zooms.
 *
 * <p>When the course is known, the map shows one leg at a time and is turned so the leg points straight
 * up: the control the skier comes from at the bottom in the middle, the next one at the top in the middle,
 * with room around it for the route choices. When a control is taken, the map turns to the next leg. The
 * map follows the skier if they go far outside the leg. Without a course, the map follows the skier with
 * north up.</p>
 *
 * <p>When the course is known, the next control is marked with a red ring, the controls already taken are
 * green, and a panel shows the split times. At the finish the result is shown.</p>
 */
public final class RaceView {
    private static final Color TAIL = new Color(225, 30, 45);
    private static final Color PANEL = new Color(255, 255, 255, 225);
    private static final double MIN_ZOOM = 0.3;
    /** How see-through the other players are: 1 is solid. */
    private static final float OTHERS_ALPHA = 0.45f;
    /** How see-through the other players' numbers are. */
    private static final float OTHERS_LABEL_ALPHA = 0.8f;
    /** The colour of the boost. */
    private static final Color BOOST = new Color(120, 40, 200);
    private static final double MAX_ZOOM = 4;
    /** The zoom when following the skier without a course. */
    private static final double FOLLOW_ZOOM = 1.5;
    /** The skier and the next control fill at most this share of the window's width and height … */
    private static final double FRAME_WIDTH = 0.8;
    private static final double FRAME_HEIGHT = 0.55;
    /** … with this much room round them, in control radiuses … */
    private static final double FRAME_PAD = 2.5;
    /** … and never closer in than this many control radiuses across, so there is always some map round them. */
    private static final double FRAME_MIN = 12;
    /**
     * With a SkiErg the leg being skied is shown as large as it can be: the skier, the control and a way there
     * along the trails fill this share of the window, with this much room round them (control radiuses). The next
     * leg comes in only when no junction is left before the control (see setLegRoute).
     */
    private static final double LEG_FOCUS_WIDTH = 0.9;
    private static final double LEG_FOCUS_HEIGHT = 0.72;
    private static final double LEG_FOCUS_PAD = 1.6;
    private static final double LEG_FOCUS_MIN = 8;
    /** With a SkiErg the camera zooms out as far as needed to show the way to the control (long legs too). */
    private static final double LEG_FOCUS_MIN_ZOOM = 0.02;
    /** How slowly the next leg comes in (and goes) when no junction is left before the control. */
    private static final double LEG_AHEAD_SECONDS = 0.6;
    /** The frame sits this share of the window's height above the middle: the help is at the bottom. */
    private static final double FRAME_LIFT = 0.05;
    /** The camera stays still while the skier is within this share of the window from the middle. */
    private static final double FREE_SHARE_X = 0.38;
    private static final double FREE_SHARE_Y = 0.36;
    /** The map starts zooming out to show the next control at this share of the leg before the control. */
    private static final double READ_AHEAD_SHARE = 0.35;
    /** When reading ahead, the skier and the two controls fill at most this share of the window. */
    private static final double READ_AHEAD_WIDTH = 0.7;
    private static final double READ_AHEAD_HEIGHT = 0.7;
    /** How quickly the camera turns and moves to a new place, and zooms, in seconds (the player's own zoom with
     * the scroll wheel is at once). */
    private static final double CAMERA_SECONDS = 0.25;
    private static final double ZOOM_SECONDS = 0.15;
    private static final Color NEXT = new Color(230, 40, 40);
    private static final Color DONE = new Color(20, 160, 70);
    private static final Color COURSE = new Color(177, 97, 254);
    private static final double TOAST_SECONDS = 3;

    /** The window, or null when the view is one player's part of a shared screen. */
    private final JFrame frame;
    /** Everything the view shows: the header and the map. */
    private final JPanel content;
    private final MapPanel mapPanel;
    /** True for one player's part of a shared screen: less text, so the map is seen. */
    private final boolean compact;
    /** The colour of the skier's arrow and tail. */
    private final Color skierColor;
    /** The other players on the same map, drawn as small dots; empty with one player. */
    private List<OtherSkier> others = List.of();
    private String resultHint = "R = åk igen   ·   Esc = välj en annan bana";
    /** The text next to the player's name in a shared screen, such as the controller's name. */
    private JLabel playerDetail;
    private final BufferedImage map;
    /** A sharper copy of the map for zooming in, once it has been made; else null. Only on the Swing thread. */
    private BufferedImage detail;
    /** How many pixels of {@link #detail} there are on each pixel of {@link #map}. */
    private double detailScale = 1;
    private final String speedSource;
    private RaceStatus status;
    /** The zoom chosen with the mouse wheel, on top of the zoom that fits the leg. */
    private double userZoom = 1;
    /** The player's zoom the camera last showed, so a new one shows at once. */
    private double shownUserZoom;
    /**
     * How much the player has turned the map. On a shared screen this is the whole turn (north up at the
     * start, only the player turns it); else it comes on top of the turn that puts the leg up, and is 0 at
     * each new leg.
     */
    private double userTurn;
    /** Where the camera is: the map point in the middle of the window, its turn and its zoom. */
    private double cameraX;
    private double cameraY;
    private double cameraTurn;
    private double cameraZoom;
    private boolean cameraPlaced;
    /** True with a SkiErg: the camera shows the leg being skied as large as it can, see setLegFocus. */
    private volatile boolean legFocus;
    /** With a SkiErg: a way along the trails to the control, and on to the next one, see setLegRoute. */
    private volatile List<Point2D> legWay = List.of();
    private volatile List<Point2D> nextWay = List.of();
    private volatile boolean legClear;
    /** How far the next leg has come in, from 0 to 1. */
    private double legAhead;
    private long legAheadNanos;
    private long cameraNanos;
    private Point2D courseStart;
    private List<Point2D> controls = List.of();
    private Point2D finish;
    private double controlRadius;
    private double finishRadius;
    private Set<Integer> joinedLegs = Set.of();
    private String courseProblem;
    private double punchShare = 1;
    private String helpBeforeStart = "Tryck på en piltangent eller W A S D för att starta";
    private String helpWhileSkiing =
            "Styr: piltangenterna eller W A S D  ·  + / − tempo  ·  R börja om  ·  scrolla för zoom";
    private int shownPunches;
    /** Where the player clicked to ski to, or null. */
    private Point2D moveTarget;
    /** The camera of the last drawn frame, from map pixels to the panel; null before the first frame. */
    private AffineTransform lastOnMap;
    private RaceInputListener inputListener;
    private String toast;
    private long toastUntil;

    /**
     * Shows a sharper copy of the map when zoomed in. Call on the Swing thread.
     * @param image the sharper copy, covering the same area as the map
     * @param scale how many of its pixels there are on each pixel of the map
     */
    public void showDetail(BufferedImage image, double scale) {
        detail = image;
        detailScale = scale;
        mapPanel.repaint();
    }

    /**
     * Creates the race window.
     * @param title the course name shown at the top
     * @param subtitle the date and other details shown under the title
     * @param map the map image
     * @param speedSource a short text about where the speeds come from
     */
    public RaceView(String title, String subtitle, BufferedImage map, String speedSource) {
        this(title, subtitle, map, speedSource, null);
    }

    /**
     * Creates one player's part of a shared screen: no window of its own, a header in the player's colour
     * and less text on the map. Put {@link #getComponent()} in the shared window.
     * @param playerName the player's name, such as "Spelare 1"
     * @param color the player's colour, used for the header and the arrow
     * @param map the map image
     * @param speedSource a short text about where the speeds come from
     * @return the view
     */
    public static RaceView forPlayer(String playerName, Color color, BufferedImage map, String speedSource) {
        return new RaceView(playerName, "", map, speedSource, color);
    }

    private RaceView(String title, String subtitle, BufferedImage map, String speedSource, Color playerColor) {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("RaceView must be created on the event dispatch thread");
        }
        this.map = map;
        this.speedSource = speedSource;
        compact = playerColor != null;
        skierColor = compact ? playerColor : TAIL;
        if (compact) {
            frame = null;
        } else {
            frame = new JFrame("Elias skidorienteringsspel – " + title);
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        }

        JPanel header;
        if (compact) {
            // A thin bar in the player's colour, so everyone sees whose part is whose.
            JLabel name = new JLabel(title);
            name.setFont(Theme.font(Font.BOLD, 18));
            name.setForeground(Color.WHITE);
            playerDetail = new JLabel(subtitle);
            playerDetail.setFont(Theme.font(Font.PLAIN, 13));
            playerDetail.setForeground(new Color(255, 255, 255, 220));
            header = new JPanel(new BorderLayout(14, 0));
            header.setBackground(playerColor);
            header.setBorder(BorderFactory.createEmptyBorder(5, 12, 5, 12));
            header.add(name, BorderLayout.WEST);
            header.add(playerDetail, BorderLayout.CENTER);
        } else {
            JLabel titleLabel = new JLabel(title);
            titleLabel.setFont(Theme.font(Font.BOLD, 20));
            titleLabel.setForeground(Theme.TITLE);
            JLabel subtitleLabel = new JLabel(subtitle);
            subtitleLabel.setFont(Theme.font(Font.PLAIN, 13));
            subtitleLabel.setForeground(Theme.MUTED);
            JPanel texts = new JPanel();
            texts.setOpaque(false);
            texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
            texts.add(titleLabel);
            texts.add(Box.createVerticalStrut(2));
            texts.add(subtitleLabel);

            header = new JPanel(new BorderLayout(20, 0));
            header.setBackground(Theme.BACKGROUND);
            header.setBorder(BorderFactory.createEmptyBorder(12, 20, 12, 20));
            header.add(texts, BorderLayout.CENTER);
        }

        mapPanel = new MapPanel();
        mapPanel.setFocusable(true);
        mapPanel.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                mapPanel.requestFocusInWindow();
                if (SwingUtilities.isLeftMouseButton(e) && inputListener != null && lastOnMap != null) {
                    try {
                        Point2D onMap = lastOnMap.inverseTransform(e.getPoint(), null);
                        inputListener.mapClicked(onMap.getX(), onMap.getY());
                    } catch (NoninvertibleTransformException ex) {
                        // Only when the zoom is 0, which it never is.
                    }
                }
            }
        });
        mapPanel.addMouseWheelListener(e -> {
            userZoom = Math.max(0.3, Math.min(4, userZoom * Math.pow(1.15, -e.getPreciseWheelRotation())));
            mapPanel.repaint();
        });

        content = new JPanel(new BorderLayout());
        content.add(header, BorderLayout.NORTH);
        content.add(mapPanel, BorderLayout.CENTER);
        if (frame != null) {
            frame.setContentPane(content);
            frame.setSize(1200, 850);
            Theme.fillScreen(frame);
        }
    }

    /**
     * @return everything the view shows, to put in a shared window
     */
    public JPanel getComponent() {
        return content;
    }

    /**
     * Sets the text next to the player's name in a shared screen.
     * @param text such as the controller's name
     */
    public void setPlayerDetail(String text) {
        if (playerDetail != null) {
            playerDetail.setText(text);
        }
    }

    /**
     * Sets the last line of the result box after the finish, which says how to go on.
     * @param hint such as "R = åk igen"
     */
    public void setResultHint(String hint) {
        resultHint = hint;
    }

    /**
     * Another player on the same map.
     * @param position where they are, in map pixels
     * @param heading the way they face, in radians clockwise from north
     * @param color their colour
     * @param label a short name drawn next to them, such as "2"
     */
    public record OtherSkier(Point2D position, double heading, Color color, String label) {
    }

    /**
     * Shows the other players on the same map as see-through arrows in their colours, so the player's own
     * arrow stands out. Only those inside the window show: the zoom does not change for them.
     * @param skiers the other players
     */
    public void showOthers(List<OtherSkier> skiers) {
        others = List.copyOf(skiers);
    }

    /**
     * Adds a button at the top right that takes the player back to the course list.
     * @param listener receives the request
     */
    public void setInputListener(RaceInputListener listener) {
        inputListener = listener;
        JButton back = OptionButton.action("← Välj en annan bana", false);
        back.setFocusable(false);
        back.addActionListener(e -> listener.backRequested());
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setOpaque(false);
        wrapper.add(back, BorderLayout.NORTH);
        ((JPanel) content.getComponent(0)).add(wrapper, BorderLayout.EAST);
    }

    /**
     * Sets the course, so the controls can be marked and the split times shown.
     * @param start the middle of the start triangle, in map pixels
     * @param controlPoints the controls in the order they are taken, in map pixels
     * @param finishPoint the middle of the finish, in map pixels
     * @param controlCircle the radius of a control circle, in map pixels
     * @param finishCircle the radius of the outer finish circle, in map pixels
     * @param joined the legs that skip controls outside the map: leg k goes to control k (from 0), and the
     *               last leg to the finish. They are drawn on the map and the controls are numbered anew.
     * @param middleShare how close to the middle of a control the skier must come, as a share of the radius
     */
    public void showCourse(Point2D start, List<Point2D> controlPoints, Point2D finishPoint, double controlCircle,
                           double finishCircle, Set<Integer> joined, double middleShare) {
        punchShare = middleShare;
        courseStart = start;
        controls = List.copyOf(controlPoints);
        finish = finishPoint;
        controlRadius = controlCircle;
        finishRadius = finishCircle;
        joinedLegs = Set.copyOf(joined);
        courseProblem = null;
    }

    /**
     * With a SkiErg: the camera shows the leg being skied as large as it can, without reading in the next one.
     * @param focus true to show the leg large
     */
    public void setLegFocus(boolean focus) {
        legFocus = focus;
    }

    /**
     * With a SkiErg: a way along the trails to the control being skied to, always kept on the screen.
     * @param way the points of the way, from the skier to the control
     * @param next a way on from the control to the next one, shown when clear
     * @param clear true if no junction is left before the control, so the next leg comes in too
     */
    public void setLegRoute(List<Point2D> way, List<Point2D> next, boolean clear) {
        legWay = List.copyOf(way);
        nextWay = List.copyOf(next);
        legClear = clear;
    }

    /**
     * Sets the help text at the bottom of the window.
     * @param beforeStart shown until the skier starts
     * @param whileSkiing shown during the race
     */
    public void setHelp(String beforeStart, String whileSkiing) {
        helpBeforeStart = beforeStart;
        helpWhileSkiing = whileSkiing;
    }

    /**
     * Tells the player that the course could not be read, so they ski without controls.
     * @param problem why, in Swedish
     */
    public void showCourseProblem(String problem) {
        courseProblem = problem;
    }

    /**
     * @return how much the map is turned on the screen right now, in radians: the map direction that points
     *         straight up on the screen, clockwise from north. The steering keys follow the screen.
     */
    public double getMapTurn() {
        return cameraTurn;
    }

    /**
     * Turns the map, as with a game controller's right stick. On a shared screen the map only turns this way;
     * otherwise it turns back at the next control so the new leg points up.
     * @param radians how much more to turn, clockwise
     */
    public void turnMap(double radians) {
        if (radians == 0) {
            return;
        }
        userTurn += radians;
        // At once, so the map follows the stick without lagging behind.
        cameraTurn += radians;
    }

    /**
     * @return the component that receives the keyboard input
     */
    public JPanel getInputComponent() {
        return mapPanel;
    }

    /**
     * Shows the window and gives the map keyboard focus.
     */
    public void show() {
        if (frame != null) {
            Theme.showFullScreen(frame);
        }
        mapPanel.requestFocusInWindow();
    }

    /**
     * Closes the window.
     */
    public void close() {
        if (frame != null) {
            frame.dispose();
        }
    }

    /**
     * Draws a new frame.
     * @param newStatus what to show
     */
    public void update(RaceStatus newStatus) {
        int punches = newStatus.punchTimes().size();
        // On a shared screen the turn stays until a new start, when the map is north up again.
        if (compact ? punches < shownPunches : punches != shownPunches) {
            userTurn = 0;
        }
        if (punches < shownPunches) {
            toast = null;
            cameraPlaced = false;
        } else if (punches > shownPunches && !newStatus.finished()) {
            int index = punches - 1;
            double previous = index == 0 ? 0 : newStatus.punchTimes().get(index - 1);
            double split = newStatus.punchTimes().get(index) - previous;
            toast = "Kontroll " + punches + "   " + formatTime(newStatus.punchTimes().get(index))
                    + "   (sträcka " + formatTime(split) + ")";
            toastUntil = System.nanoTime() + (long) (TOAST_SECONDS * 1e9);
        }
        shownPunches = punches;
        this.status = newStatus;
        mapPanel.repaint();
    }

    /**
     * @param seconds a time in seconds
     * @return the time as "m:ss", or "h:mm:ss" from one hour
     */
    static String formatTime(double seconds) {
        long total = (long) seconds;
        long h = total / 3600;
        long m = total / 60 % 60;
        long s = total % 60;
        return h > 0 ? String.format("%d:%02d:%02d", h, m, s) : String.format("%d:%02d", m, s);
    }

    /** The map with the skier, the tail and the information boxes. */
    /**
     * Shows where the skier is on the way to after a click on the map.
     * @param target the place on the map, or null to show none
     */
    public void setMoveTarget(Point2D target) {
        moveTarget = target;
    }

    private final class MapPanel extends JPanel {
        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setColor(Theme.BACKGROUND);
            g2.fillRect(0, 0, getWidth(), getHeight());
            if (status == null) {
                g2.dispose();
                return;
            }
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);

            moveCamera();
            // From map pixels to this panel. Only the camera: the Graphics may already be moved and scaled
            // (for the panel's place in the window and for Retina screens), and that must not count twice.
            AffineTransform onMap = new AffineTransform();
            onMap.translate(getWidth() / 2.0, getHeight() / 2.0);
            onMap.scale(cameraZoom, cameraZoom);
            onMap.rotate(-cameraTurn);
            onMap.translate(-cameraX, -cameraY);
            lastOnMap = onMap;
            AffineTransform screen = g2.getTransform();
            g2.transform(onMap);
            // Zoomed in (counting Retina screens), the sharper map is drawn over the same area.
            double onScreen = cameraZoom * Math.abs(screen.getScaleX());
            if (detail != null && onScreen > 1.1) {
                g2.drawImage(detail, 0, 0, map.getWidth(), map.getHeight(), null);
            } else {
                g2.drawImage(map, 0, 0, null);
            }
            Point2D at = onMap.transform(status.position(), null);
            List<Point2D> tail = status.tail().stream().map(p -> onMap.transform(p, null)).toList();
            if (finish != null) {
                drawCourse(g2);
            }
            g2.setTransform(screen);
            if (finish != null && !joinedLegs.isEmpty()) {
                drawNumbers(g2, onMap);
            }

            drawOthers(g2, onMap);
            drawTail(g2, tail);
            if (moveTarget != null) {
                drawMoveTarget(g2, onMap.transform(moveTarget, null));
            }
            drawArrow(g2, at, status.heading() - cameraTurn, skierColor, 1);
            drawInfo(g2);
            // In a small shared part the split times would hide the map: the info box tells the next control.
            if (finish != null && !compact) {
                drawSplits(g2);
            }
            drawHelp(g2);
            drawToast(g2);
            if (status.finished()) {
                drawResult(g2);
            }
            g2.dispose();
        }

        /** Marks the controls on the map, in map pixels. */
        private void drawCourse(Graphics2D g2) {
            List<Point2D> stops = new ArrayList<>(controls);
            stops.add(finish);
            g2.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.setColor(COURSE);
            for (int leg : joinedLegs) {
                Point2D from = leg == 0 ? courseStart : stops.get(leg - 1);
                Point2D to = stops.get(leg);
                double fromGap = (leg == 0 ? controlRadius * 1.3 : controlRadius) + 4;
                double toGap = (leg == stops.size() - 1 ? finishRadius : controlRadius) + 4;
                double length = from.distance(to);
                if (length > fromGap + toGap) {
                    double ux = (to.getX() - from.getX()) / length;
                    double uy = (to.getY() - from.getY()) / length;
                    g2.draw(new Line2D.Double(from.getX() + ux * fromGap, from.getY() + uy * fromGap,
                            to.getX() - ux * toGap, to.getY() - uy * toGap));
                }
            }
            int taken = Math.min(status.punchTimes().size(), stops.size());
            g2.setStroke(new BasicStroke(5f));
            for (int i = 0; i < taken; i++) {
                double r = (i == controls.size() ? finishRadius : controlRadius) + 3;
                g2.setColor(new Color(DONE.getRed(), DONE.getGreen(), DONE.getBlue(), 150));
                Point2D p = stops.get(i);
                g2.draw(new Ellipse2D.Double(p.getX() - r, p.getY() - r, 2 * r, 2 * r));
            }
            if (!status.finished()) {
                Point2D p = stops.get(taken);
                double pulse = 0.5 + 0.5 * Math.sin(System.nanoTime() / 1e9 * 2 * Math.PI);
                double r = (taken == controls.size() ? finishRadius : controlRadius) + 5 + 3 * pulse;
                g2.setStroke(new BasicStroke(4f));
                g2.setColor(new Color(NEXT.getRed(), NEXT.getGreen(), NEXT.getBlue(), (int) (140 + 100 * pulse)));
                g2.draw(new Ellipse2D.Double(p.getX() - r, p.getY() - r, 2 * r, 2 * r));
                // The middle, where the skier must pass to take the control.
                double middle = (taken == controls.size() ? finishRadius : controlRadius) * punchShare;
                g2.setStroke(new BasicStroke(1.5f));
                g2.setColor(new Color(NEXT.getRed(), NEXT.getGreen(), NEXT.getBlue(), 200));
                g2.draw(new Ellipse2D.Double(p.getX() - middle, p.getY() - middle, 2 * middle, 2 * middle));
            }
        }

        /**
         * New control numbers, used when controls outside the map were left out. Drawn on the screen, so the
         * numbers stay upright when the map is turned.
         */
        private void drawNumbers(Graphics2D g2, AffineTransform onMap) {
            g2.setFont(Theme.font(Font.BOLD, 15));
            double offset = controlRadius * cameraZoom * 0.75;
            for (int i = 0; i < controls.size(); i++) {
                String text = Integer.toString(i + 1);
                int w = g2.getFontMetrics().stringWidth(text) + 8;
                int h = g2.getFontMetrics().getHeight();
                Point2D on = onMap.transform(controls.get(i), null);
                int x = (int) Math.round(on.getX() + offset);
                int y = (int) Math.round(on.getY() + offset);
                g2.setColor(Color.WHITE);
                g2.fillRoundRect(x, y, w, h, 8, 8);
                g2.setColor(COURSE.darker());
                g2.drawRoundRect(x, y, w, h, 8, 8);
                g2.drawString(text, x + 4, y + g2.getFontMetrics().getAscent());
            }
        }

        /** The split times, at the top right: one row per control and one for the finish. */
        private void drawSplits(Graphics2D g2) {
            List<Double> punches = status.punchTimes();
            int rows = controls.size() + 1;
            int current = status.finished() ? -1 : punches.size();
            int rowHeight = 21;
            int visible = Math.max(3, Math.min(rows, (getHeight() - 140) / rowHeight));
            int first = 0;
            if (rows > visible) {
                int focus = current < 0 ? rows - 1 : current;
                first = Math.max(0, Math.min(rows - visible, focus - visible / 2));
            }
            int w = 250;
            int h = 52 + visible * rowHeight;
            int x = getWidth() - w - 16;
            int y = 16;
            g2.setColor(PANEL);
            g2.fillRoundRect(x, y, w, h, Theme.ARC, Theme.ARC);
            g2.setColor(Theme.BORDER);
            g2.drawRoundRect(x, y, w, h, Theme.ARC, Theme.ARC);
            g2.setColor(Theme.TITLE);
            g2.setFont(Theme.font(Font.BOLD, 16));
            g2.drawString("Sträcktider", x + 14, y + 26);
            g2.setFont(Theme.font(Font.PLAIN, 11));
            g2.setColor(Theme.MUTED);
            g2.drawString("sträcka", x + 128, y + 26);
            g2.drawString("total", x + 196, y + 26);
            for (int row = first; row < first + visible; row++) {
                int ry = y + 50 + (row - first) * rowHeight;
                String name = row < controls.size() ? "Kontroll " + (row + 1) : "Mål";
                String split;
                String total;
                if (row < punches.size()) {
                    double end = punches.get(row);
                    split = formatTime(end - (row == 0 ? 0 : punches.get(row - 1)));
                    total = formatTime(end);
                    g2.setColor(Color.DARK_GRAY);
                    g2.setFont(Theme.font(Font.PLAIN, 14));
                } else if (row == current) {
                    split = formatTime(status.raceSeconds() - (row == 0 ? 0 : punches.get(row - 1)));
                    total = formatTime(status.raceSeconds());
                    g2.setColor(NEXT);
                    g2.setFont(Theme.font(Font.BOLD, 14));
                    name = "→ " + name;
                } else {
                    split = "–";
                    total = "–";
                    g2.setColor(Theme.MUTED);
                    g2.setFont(Theme.font(Font.PLAIN, 14));
                }
                g2.drawString(name, x + 14, ry);
                drawRight(g2, split, x + 170, ry);
                drawRight(g2, total, x + w - 14, ry);
            }
        }

        private void drawRight(Graphics2D g2, String text, int right, int baseline) {
            g2.drawString(text, right - g2.getFontMetrics().stringWidth(text), baseline);
        }

        /** A short message in the middle at the top when a control is taken. */
        private void drawToast(Graphics2D g2) {
            String text = toast;
            if (courseProblem != null) {
                text = "Banan kunde inte läsas från kartan (" + courseProblem + "). Du kan åka fritt.";
            } else if (text == null || System.nanoTime() > toastUntil || status.finished()) {
                return;
            }
            g2.setFont(Theme.font(Font.BOLD, courseProblem != null ? 13 : 18));
            int w = g2.getFontMetrics().stringWidth(text) + 32;
            int h = g2.getFontMetrics().getHeight() + 18;
            int x = (getWidth() - w) / 2;
            int y = 16;
            g2.setColor(courseProblem != null ? PANEL : new Color(DONE.getRed(), DONE.getGreen(), DONE.getBlue(), 235));
            g2.fillRoundRect(x, y, w, h, Theme.ARC, Theme.ARC);
            g2.setColor(courseProblem != null ? Theme.TITLE : Color.WHITE);
            g2.drawString(text, x + 16, y + 9 + g2.getFontMetrics().getAscent());
        }

        /** The result in the middle of the screen after the finish. */
        private void drawResult(Graphics2D g2) {
            List<Double> punches = status.punchTimes();
            double time = punches.getLast();
            String[] lines = {"Mål!", formatTime(time), controls.size() + " kontroller tagna i rätt ordning",
                resultHint};
            int w = 420;
            int h = 200;
            int x = (getWidth() - w) / 2;
            int y = (getHeight() - h) / 2;
            g2.setColor(new Color(255, 255, 255, 240));
            g2.fillRoundRect(x, y, w, h, Theme.ARC, Theme.ARC);
            g2.setColor(DONE);
            g2.setStroke(new BasicStroke(3f));
            g2.drawRoundRect(x, y, w, h, Theme.ARC, Theme.ARC);
            g2.setFont(Theme.font(Font.BOLD, 34));
            centered(g2, lines[0], y + 52);
            g2.setColor(Theme.TITLE);
            g2.setFont(Theme.font(Font.BOLD, 44));
            centered(g2, lines[1], y + 110);
            g2.setColor(Color.DARK_GRAY);
            g2.setFont(Theme.font(Font.PLAIN, 14));
            centered(g2, lines[2], y + 145);
            g2.setColor(Theme.MUTED);
            centered(g2, lines[3], y + 175);
        }

        private void centered(Graphics2D g2, String text, int baseline) {
            g2.drawString(text, (getWidth() - g2.getFontMetrics().stringWidth(text)) / 2, baseline);
        }

        /** Moves the camera a bit closer to where it wants to be, so turns and moves are smooth. */
        private void moveCamera() {
            double[] target = cameraTarget();
            long now = System.nanoTime();
            if (!cameraPlaced) {
                cameraX = target[0];
                cameraY = target[1];
                cameraTurn = target[2];
                cameraZoom = target[3];
                cameraPlaced = true;
            } else {
                // The scroll wheel zooms at once.
                if (shownUserZoom > 0 && userZoom != shownUserZoom) {
                    cameraZoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, cameraZoom * userZoom / shownUserZoom));
                }
                double seconds = Math.min(0.1, (now - cameraNanos) / 1e9);
                double step = 1 - Math.exp(-seconds / CAMERA_SECONDS);
                double zoomStep = 1 - Math.exp(-seconds / ZOOM_SECONDS);
                cameraX += (target[0] - cameraX) * step;
                cameraY += (target[1] - cameraY) * step;
                double turn = target[2] - cameraTurn;
                cameraTurn += Math.atan2(Math.sin(turn), Math.cos(turn)) * step;
                cameraZoom += (target[3] - cameraZoom) * zoomStep;
            }
            shownUserZoom = userZoom;
            cameraNanos = now;
        }

        /**
         * Where the camera wants to be: turned so the leg points up, framing the skier and the next control, so
         * it zooms in slowly as the skier gets near the control and what is skied already goes off the screen,
         * but the control is always on it. Near the control the one after comes in too. As in the web game.
         * @return the map x and y in the middle of the window, the turn and the zoom
         */
        private double[] cameraTarget() {
            Point2D skier = status.position();
            if (finish == null) {
                return new double[]{skier.getX(), skier.getY(), userTurn, FOLLOW_ZOOM * userZoom};
            }
            int leg = Math.min(status.punchTimes().size(), controls.size());
            Point2D from = leg == 0 ? courseStart : controls.get(leg - 1);
            Point2D to = leg < controls.size() ? controls.get(leg) : finish;
            double length = Math.max(from.distance(to), controlRadius * 4);
            double turn = compact ? userTurn
                    : Math.atan2(to.getX() - from.getX(), from.getY() - to.getY()) + userTurn;
            double cos = Math.cos(turn);
            double sin = Math.sin(turn);
            if (legFocus) {
                return legFocusTarget(skier, to, leg, turn);
            }
            // The box round the skier and the control, in screen directions.
            double framePad = controlRadius * (legFocus ? LEG_FOCUS_PAD : FRAME_PAD);
            double frameMin = controlRadius * (legFocus ? LEG_FOCUS_MIN : FRAME_MIN);
            double skierRight = skier.getX() * cos + skier.getY() * sin;
            double skierDown = -skier.getX() * sin + skier.getY() * cos;
            double toRight = to.getX() * cos + to.getY() * sin;
            double toDown = -to.getX() * sin + to.getY() * cos;
            double frameWidth = Math.max(Math.abs(skierRight - toRight) + 2 * framePad, frameMin);
            double frameHeight = Math.max(Math.abs(skierDown - toDown) + 2 * framePad, frameMin);
            double zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM,
                    Math.min(getWidth() * (legFocus ? LEG_FOCUS_WIDTH : FRAME_WIDTH) / frameWidth,
                            getHeight() * (legFocus ? LEG_FOCUS_HEIGHT : FRAME_HEIGHT) / frameHeight) * userZoom));
            double x = (skier.getX() + to.getX()) / 2;
            double y = (skier.getY() + to.getY()) / 2;

            // Close to the control, zoom out bit by bit so the next control shows too, for reading ahead.
            // The map stays turned for this leg until the control is taken.
            Point2D after = leg < controls.size() - 1 ? controls.get(leg + 1)
                    : leg == controls.size() - 1 ? finish : null;
            double readAhead = Math.max(length * READ_AHEAD_SHARE, controlRadius * 4);
            double blend = after == null || legFocus ? 0 : 1 - Math.min(1, skier.distance(to) / readAhead);
            if (blend > 0) {
                // A box around the skier, this control and the next one, in screen directions.
                double minRight = Double.POSITIVE_INFINITY;
                double maxRight = Double.NEGATIVE_INFINITY;
                double minDown = Double.POSITIVE_INFINITY;
                double maxDown = Double.NEGATIVE_INFINITY;
                for (Point2D p : List.of(skier, to, after)) {
                    double r = p.getX() * cos + p.getY() * sin;
                    double d = -p.getX() * sin + p.getY() * cos;
                    minRight = Math.min(minRight, r);
                    maxRight = Math.max(maxRight, r);
                    minDown = Math.min(minDown, d);
                    maxDown = Math.max(maxDown, d);
                }
                double pad = controlRadius * 3;
                double boxWidth = maxRight - minRight + 2 * pad;
                double boxHeight = maxDown - minDown + 2 * pad;
                double boxZoom = Math.min(getWidth() * READ_AHEAD_WIDTH / boxWidth,
                        getHeight() * READ_AHEAD_HEIGHT / boxHeight);
                boxZoom = Math.max(MIN_ZOOM, Math.min(zoom, boxZoom * userZoom));
                double middleRight = (minRight + maxRight) / 2;
                double middleDown = (minDown + maxDown) / 2;
                double boxX = middleRight * cos - middleDown * sin;
                double boxY = middleRight * sin + middleDown * cos;
                double eased = blend * blend * (3 - 2 * blend);
                x += (boxX - x) * eased;
                y += (boxY - y) * eased;
                zoom += (boxZoom - zoom) * eased;
            }

            x -= sin * getHeight() * FRAME_LIFT / zoom;
            y += cos * getHeight() * FRAME_LIFT / zoom;
            // The skier's place on the screen, in map pixels from the middle (right and down).
            double dx = skier.getX() - x;
            double dy = skier.getY() - y;
            double right = dx * cos + dy * sin;
            double down = -dx * sin + dy * cos;
            double freeRight = getWidth() * FREE_SHARE_X / zoom;
            double freeDown = getHeight() * FREE_SHARE_Y / zoom;
            double moveRight = right - Math.max(-freeRight, Math.min(freeRight, right));
            double moveDown = down - Math.max(-freeDown, Math.min(freeDown, down));
            x += moveRight * cos - moveDown * sin;
            y += moveRight * sin + moveDown * cos;
            return new double[]{x, y, turn, zoom};
        }

        /**
         * With a SkiErg: the skier, the control and a way there along the trails, as large as they go, so the way
         * to the control is always seen, however far round it goes. When no junction is left before the control
         * the next leg comes in too, slowly. As in the web game.
         */
        private double[] legFocusTarget(Point2D skier, Point2D to, int leg, double turn) {
            double cos = Math.cos(turn);
            double sin = Math.sin(turn);
            List<Point2D> must = new ArrayList<>(legWay);
            must.add(skier);
            must.add(to);
            double[] close = box(must, cos, sin);
            Point2D after = leg < controls.size() - 1 ? controls.get(leg + 1)
                    : leg == controls.size() - 1 ? finish : null;
            long now = System.nanoTime();
            double seconds = legAheadNanos == 0 ? 0 : Math.min(0.1, (now - legAheadNanos) / 1e9);
            legAheadNanos = now;
            double goal = legClear && after != null ? 1 : 0;
            legAhead += (goal - legAhead) * (1 - Math.exp(-seconds / LEG_AHEAD_SECONDS));
            if (Math.abs(goal - legAhead) < 0.002) {
                legAhead = goal;
            }
            double pad = controlRadius * LEG_FOCUS_PAD;
            double smallest = controlRadius * LEG_FOCUS_MIN;
            double usableWidth = getWidth() * LEG_FOCUS_WIDTH;
            double usableHeight = getHeight() * LEG_FOCUS_HEIGHT;
            double zoom = Math.min(usableWidth / Math.max(close[1] - close[0] + 2 * pad, smallest),
                    usableHeight / Math.max(close[3] - close[2] + 2 * pad, smallest));
            double right = (close[0] + close[1]) / 2;
            double down = (close[2] + close[3]) / 2;
            if (legAhead > 0 && after != null) {
                List<Point2D> more = new ArrayList<>(must);
                more.addAll(nextWay);
                more.add(after);
                double[] far = box(more, cos, sin);
                double farZoom = Math.min(usableWidth / Math.max(far[1] - far[0] + 2 * pad, smallest),
                        usableHeight / Math.max(far[3] - far[2] + 2 * pad, smallest));
                double eased = legAhead * legAhead * (3 - 2 * legAhead);
                zoom += (Math.min(zoom, farZoom) - zoom) * eased;
                right += ((far[0] + far[1]) / 2 - right) * eased;
                down += ((far[2] + far[3]) / 2 - down) * eased;
            }
            zoom = Math.max(LEG_FOCUS_MIN_ZOOM, Math.min(MAX_ZOOM, zoom * userZoom));
            down += getHeight() * FRAME_LIFT / zoom;
            // The control and the way there stay inside the usable part of the window.
            double halfWidth = usableWidth / 2 / zoom;
            double halfHeight = usableHeight / 2 / zoom;
            right = fit(right, close[1] - halfWidth, close[0] + halfWidth);
            down = fit(down, close[3] - halfHeight, close[2] + halfHeight);
            return new double[]{right * cos - down * sin, right * sin + down * cos, turn, zoom};
        }

        /** The box round some points on the turned screen: least and most right, least and most down. */
        private static double[] box(List<Point2D> points, double cos, double sin) {
            double[] b = {Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY,
                    Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
            for (Point2D p : points) {
                double r = p.getX() * cos + p.getY() * sin;
                double d = -p.getX() * sin + p.getY() * cos;
                b[0] = Math.min(b[0], r);
                b[1] = Math.max(b[1], r);
                b[2] = Math.min(b[2], d);
                b[3] = Math.max(b[3], d);
            }
            return b;
        }

        private static double fit(double value, double low, double high) {
            return low <= high ? Math.max(low, Math.min(high, value)) : (low + high) / 2;
        }

        /** A ring with a cross where the skier is going, like when you click to walk in a game. */
        private void drawMoveTarget(Graphics2D g2, Point2D p) {
            double pulse = 1 + 0.15 * Math.sin(System.nanoTime() / 1.5e8);
            double r = 9 * pulse;
            g2.setStroke(new BasicStroke(3f));
            g2.setColor(new Color(255, 255, 255, 200));
            g2.draw(new Ellipse2D.Double(p.getX() - r, p.getY() - r, 2 * r, 2 * r));
            g2.setStroke(new BasicStroke(2f));
            g2.setColor(new Color(20, 170, 90));
            g2.draw(new Ellipse2D.Double(p.getX() - r, p.getY() - r, 2 * r, 2 * r));
            g2.draw(new Line2D.Double(p.getX() - 4, p.getY() - 4, p.getX() + 4, p.getY() + 4));
            g2.draw(new Line2D.Double(p.getX() - 4, p.getY() + 4, p.getX() + 4, p.getY() - 4));
        }

        /** The other players on the same map, as see-through arrows with their number. */
        private void drawOthers(Graphics2D g2, AffineTransform onMap) {
            Composite before = g2.getComposite();
            g2.setFont(Theme.font(Font.BOLD, 14));
            for (OtherSkier other : others) {
                Point2D p = onMap.transform(other.position(), null);
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, OTHERS_ALPHA));
                drawArrow(g2, p, other.heading() - cameraTurn, other.color(), 0.85);
                // The number a bit clearer than the arrow, so it can be read.
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, OTHERS_LABEL_ALPHA));
                g2.setColor(Color.WHITE);
                int labelX = (int) Math.round(p.getX()) + 11;
                int labelY = (int) Math.round(p.getY()) - 9;
                g2.drawString(other.label(), labelX - 1, labelY - 1);
                g2.drawString(other.label(), labelX + 1, labelY + 1);
                g2.setColor(other.color().darker());
                g2.drawString(other.label(), labelX, labelY);
            }
            g2.setComposite(before);
        }

        /** The tail fades out towards its oldest end. */
        private void drawTail(Graphics2D g2, List<Point2D> tail) {
            g2.setStroke(new BasicStroke(4.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            for (int i = 1; i < tail.size(); i++) {
                int alpha = (int) (40 + 200.0 * i / tail.size());
                g2.setColor(new Color(skierColor.getRed(), skierColor.getGreen(), skierColor.getBlue(), alpha));
                Point2D a = tail.get(i - 1);
                Point2D b = tail.get(i);
                g2.drawLine((int) Math.round(a.getX()), (int) Math.round(a.getY()),
                        (int) Math.round(b.getX()), (int) Math.round(b.getY()));
            }
        }

        /** How large the skiers' arrows are drawn, compared with the first size (as in the web game). */
        private static final double SKIER_SIZE = 1.35;

        private void drawArrow(Graphics2D g2, Point2D at, double heading, Color color, double size) {
            Path2D arrow = new Path2D.Double();
            arrow.moveTo(0, -14);
            arrow.lineTo(9, 10);
            arrow.lineTo(0, 5);
            arrow.lineTo(-9, 10);
            arrow.closePath();
            AffineTransform place = AffineTransform.getTranslateInstance(at.getX(), at.getY());
            place.rotate(heading);
            place.scale(size * SKIER_SIZE, size * SKIER_SIZE);
            var shape = place.createTransformedShape(arrow);
            g2.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.setColor(Color.WHITE);
            g2.draw(shape);
            g2.setColor(color);
            g2.fill(shape);
        }

        private void drawInfo(Graphics2D g2) {
            String grade = Double.isNaN(status.grade()) ? "okänd (ingen höjddata)"
                    : String.format(Locale.ROOT, "%+.0f %%", status.grade());
            List<String> lines = new ArrayList<>();
            if (finish != null) {
                int next = status.punchTimes().size();
                lines.add(status.finished() ? "I mål!"
                        : next < controls.size() ? "Nästa: kontroll " + (next + 1) + " av " + controls.size()
                        : "Nästa: mål");
            }
            lines.add(String.format(Locale.ROOT, "Fart: %.1f km/h", status.speedKmh()));
            if (!compact) {
                lines.addAll(List.of(
                    "Underlag: " + status.trail(),
                    "Lutning: " + grade,
                    "Tempo: " + status.tempo() + "× verklig tid",
                    speedSource));
            }
            int x = 16;
            int y = 16;
            int w = 280;
            boolean boost = !Double.isNaN(status.boostCharge());
            int h = 58 + lines.size() * 20 + (status.erg().isEmpty() ? 34 : 4 + 20 * status.erg().split("\n").length)
                    + (boost ? 38 : 0);
            g2.setColor(PANEL);
            g2.fillRoundRect(x, y, w, h, Theme.ARC, Theme.ARC);
            g2.setColor(Theme.BORDER);
            g2.drawRoundRect(x, y, w, h, Theme.ARC, Theme.ARC);
            g2.setColor(Theme.TITLE);
            g2.setFont(Theme.font(Font.BOLD, 30));
            g2.drawString(formatTime(status.raceSeconds()), x + 14, y + 40);
            g2.setFont(Theme.font(Font.PLAIN, 14));
            g2.setColor(Color.DARK_GRAY);
            for (int i = 0; i < lines.size(); i++) {
                g2.setFont(Theme.font(i == 0 && finish != null ? Font.BOLD : Font.PLAIN, 14));
                g2.drawString(lines.get(i), x + 14, y + 66 + i * 20);
            }
            drawEffort(g2, x + 14, y + 66 + lines.size() * 20, w - 28);
            if (boost) {
                drawBoost(g2, x + 14, y + 66 + lines.size() * 20 + 38, w - 28);
            }
        }

        /** How far the boost has charged, as a bar; it shines while the boost is on. */
        private void drawBoost(Graphics2D g2, int x, int y, int w) {
            double charge = status.boostCharge();
            String text = status.boosting() ? "BOOST!" : charge >= 1 ? "Boost redo – tryck A"
                    : "Boost laddas " + (int) Math.floor(charge * 100) + " %";
            g2.setFont(Theme.font(Font.BOLD, 14));
            g2.setColor(status.boosting() || charge >= 1 ? BOOST : Theme.MUTED);
            g2.drawString(text, x, y);
            int barY = y + 7;
            int barH = 10;
            g2.setColor(new Color(225, 232, 240));
            g2.fillRoundRect(x, barY, w, barH, barH, barH);
            g2.setColor(BOOST);
            if (status.boosting()) {
                // Pulses while on.
                int alpha = (int) (170 + 85 * Math.sin(System.nanoTime() / 8e7));
                g2.setColor(new Color(BOOST.getRed(), BOOST.getGreen(), BOOST.getBlue(), alpha));
                g2.fillRoundRect(x, barY, w, barH, barH, barH);
            } else {
                g2.setColor(charge >= 1 ? BOOST : new Color(160, 120, 220));
                g2.fillRoundRect(x, barY, (int) Math.round(w * charge), barH, barH, barH);
            }
        }

        /** How much of the skier's speed is used, as a bar from 0 to 100 %. */
        private void drawEffort(Graphics2D g2, int x, int y, int w) {
            if (!status.erg().isEmpty()) {
                // With the SkiErg the pulling is the speed: show it instead of the effort bar.
                g2.setFont(Theme.font(Font.BOLD, 14));
                g2.setColor(Theme.TITLE);
                String[] ergLines = status.erg().split("\n");
                for (int i = 0; i < ergLines.length; i++) {
                    g2.drawString(ergLines[i], x, y + i * 20);
                }
                return;
            }
            String text = compact ? "Gas: " + status.effort() + " %   (RT gas, LT broms)"
                    : "Kraft: " + status.effort() + " %   (Q / E, 1–0)";
            g2.setFont(Theme.font(Font.BOLD, 14));
            g2.setColor(Theme.TITLE);
            g2.drawString(text, x, y);
            int barY = y + 7;
            int barH = 10;
            g2.setColor(new Color(225, 232, 240));
            g2.fillRoundRect(x, barY, w, barH, barH, barH);
            g2.setColor(status.effort() > 50 ? DONE : status.effort() >= 30 ? new Color(230, 160, 30) : NEXT);
            g2.fillRoundRect(x, barY, (int) Math.round(w * status.effort() / 100.0), barH, barH, barH);
        }

        private void drawHelp(Graphics2D g2) {
            if (!status.notice().isEmpty() && !status.finished()) {
                g2.setFont(Theme.font(Font.BOLD, compact ? 14 : 17));
                int w = g2.getFontMetrics().stringWidth(status.notice()) + 32;
                int h = g2.getFontMetrics().getHeight() + 14;
                int x = (getWidth() - w) / 2;
                int y = getHeight() - h - 70;
                g2.setColor(new Color(255, 244, 214, 240));
                g2.fillRoundRect(x, y, w, h, Theme.ARC, Theme.ARC);
                g2.setColor(new Color(220, 150, 30));
                g2.drawRoundRect(x, y, w, h, Theme.ARC, Theme.ARC);
                g2.setColor(Theme.TITLE);
                g2.drawString(status.notice(), x + 16, y + 7 + g2.getFontMetrics().getAscent());
            }
            String text = status.started() ? helpWhileSkiing : helpBeforeStart;
            int size = compact ? (status.started() ? 12 : 15) : (status.started() ? 13 : 18);
            g2.setFont(Theme.font(status.started() ? Font.PLAIN : Font.BOLD, size));
            int w = g2.getFontMetrics().stringWidth(text) + 28;
            int h = g2.getFontMetrics().getHeight() + 14;
            int x = (getWidth() - w) / 2;
            int y = getHeight() - h - 16;
            g2.setColor(PANEL);
            g2.fillRoundRect(x, y, w, h, Theme.ARC, Theme.ARC);
            g2.setColor(Theme.BORDER);
            g2.drawRoundRect(x, y, w, h, Theme.ARC, Theme.ARC);
            g2.setColor(Theme.TITLE);
            g2.drawString(text, x + 14, y + 7 + g2.getFontMetrics().getAscent());
        }
    }
}
