package com.skidorientering.views;

import com.skidorientering.models.CompetitionCategory;
import com.skidorientering.models.CompetitionEvent;
import com.skidorientering.models.CourseCatalog;
import com.skidorientering.models.CourseInfo;
import com.skidorientering.models.RaceSetup;
import com.skidorientering.models.SkiingMode;
import com.skidorientering.models.erg.ErgBluetooth;
import com.skidorientering.models.erg.ErgReading;
import com.skidorientering.models.erg.ErgSettings;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JToggleButton;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.GridLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Hashtable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * The screen where the player chooses competition type, competition, class and course.
 * Every choice is shown as a button, so the player never has to type anything.
 */
public class CourseSelectView {
    private static final int WIDTH = 1080;
    private static final int HEIGHT = 800;
    private static final int CHOICES_WIDTH = 470;
    private static final DateTimeFormatter DAY_MONTH_YEAR =
            DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("sv-SE"));

    private final CourseCatalog catalog;
    /** Called when the player starts on the keyboard, or null on the SkiErg screen. */
    private final BiConsumer<CourseInfo, SkiingMode> onStart;
    /** Called when the player starts with the SkiErg, or null on the keyboard screen. */
    private final BiConsumer<CourseInfo, ErgSettings> onErgStart;
    /** Called when the players choose to ski with game controllers, or null when that is not offered. */
    private final Consumer<CourseInfo> onMultiplayer;
    private final Runnable onBack;
    private final JFrame frame;

    private final Map<CompetitionCategory, JToggleButton> categoryButtons = new EnumMap<>(CompetitionCategory.class);
    private final Map<String, JToggleButton> classButtons = new LinkedHashMap<>();
    private final JPanel yearRow = new JPanel(new GridLayout(1, 0, 10, 0));
    private final JPanel eventList = verticalList();
    private final JPanel courseList = verticalList();
    private final JLabel previewTitle = new JLabel(" ");
    private final JLabel previewSubtitle = new JLabel(" ");
    private final MapPreview preview = new MapPreview();
    private final List<JButton> startButtons = new ArrayList<>();
    private ErgSettings ergSettings = ErgSettings.STANDARD;
    private final Map<String, BufferedImage> imageCache = new HashMap<>();

    private CompetitionCategory selectedCategory = CompetitionCategory.NATIONAL;
    private Integer selectedYear;
    private CompetitionEvent selectedEvent;
    private String selectedClass;
    private CourseInfo selectedCourse;

    /**
     * Creates the course selection screen.
     * @param catalog the courses to choose from
     * @param onStart called with the chosen course and way of skiing when the player presses start
     * @param onBack called when the player wants to go back to the welcome screen
     */
    public CourseSelectView(CourseCatalog catalog, BiConsumer<CourseInfo, SkiingMode> onStart, Runnable onBack) {
        this(catalog, onStart, null, null, onBack);
    }

    /**
     * Creates the course selection screen for several players with game controllers: the same choice of
     * course, and one button that goes on to connecting the controllers.
     * @param catalog the courses to choose from
     * @param onChosen called with the chosen course when the players go on
     * @param onBack called when the players want to go back
     * @return the screen
     */
    public static CourseSelectView forControllers(CourseCatalog catalog, Consumer<CourseInfo> onChosen,
                                                  Runnable onBack) {
        return new CourseSelectView(catalog, null, null, onChosen, onBack);
    }

    /**
     * Creates the course selection screen for skiing with the SkiErg: the same choice of course, and below the
     * map the SkiErg settings instead of the ways of skiing on the keyboard.
     * @param catalog the courses to choose from
     * @param onStart called with the chosen course and SkiErg settings when the player presses start
     * @param onBack called when the player wants to go back to the welcome screen
     * @return the screen
     */
    public static CourseSelectView forSkiErg(CourseCatalog catalog, BiConsumer<CourseInfo, ErgSettings> onStart,
                                             Runnable onBack) {
        return new CourseSelectView(catalog, null, onStart, null, onBack);
    }

    private CourseSelectView(CourseCatalog catalog, BiConsumer<CourseInfo, SkiingMode> onStart,
                             BiConsumer<CourseInfo, ErgSettings> onErgStart, Consumer<CourseInfo> onMultiplayer,
                             Runnable onBack) {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("CourseSelectView must be created on the event dispatch thread");
        }
        this.catalog = catalog;
        this.onStart = onStart;
        this.onErgStart = onErgStart;
        this.onMultiplayer = onMultiplayer;
        this.onBack = onBack;
        frame = new JFrame("Elias skidorienteringsspel – välj bana");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setContentPane(createContent());
        frame.setSize(WIDTH, HEIGHT);
        frame.setMinimumSize(new Dimension(900, 640));
        Theme.fillScreen(frame);

        CompetitionCategory first = catalog.events(CompetitionCategory.NATIONAL).isEmpty()
                && !catalog.events(CompetitionCategory.INTERNATIONAL).isEmpty()
                ? CompetitionCategory.INTERNATIONAL : CompetitionCategory.NATIONAL;
        selectCategory(first);
    }

    /**
     * Shows the screen.
     */
    public void show() {
        Theme.showFullScreen(frame);
    }

    // ---------------------------------------------------------------- layout

    private JPanel createContent() {
        JPanel content = new JPanel(new BorderLayout(28, 20));
        content.setBackground(Theme.BACKGROUND);
        content.setBorder(BorderFactory.createEmptyBorder(22, 28, 24, 28));
        content.add(createHeader(), BorderLayout.NORTH);
        content.add(createChoices(), BorderLayout.WEST);
        content.add(createPreviewCard(), BorderLayout.CENTER);
        return content;
    }

    private JPanel createHeader() {
        JLabel title = new JLabel(onErgStart != null ? "Välj bana – SkiErg" : "Välj bana");
        title.setFont(Theme.font(Font.BOLD, 30));
        title.setForeground(Theme.TITLE);
        JLabel subtitle = new JLabel(onErgStart != null
                ? "Välj tävlingstyp, år, tävling, klass och bana, och hur fort det ska gå. Sedan drar du i SkiErgen."
                : "Välj tävlingstyp, år, tävling, klass och bana. Kartan visas till höger.");
        subtitle.setFont(Theme.font(Font.PLAIN, 15));
        subtitle.setForeground(Theme.MUTED);

        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
        texts.add(title);
        texts.add(Box.createVerticalStrut(4));
        texts.add(subtitle);

        JButton back = OptionButton.action("← Tillbaka", false);
        back.addActionListener(e -> {
            onBack.run();
            frame.dispose();
        });
        // The game fills the screen and has no close button, so it can be closed here too.
        JButton quit = OptionButton.action("Avsluta", false);
        quit.addActionListener(e -> System.exit(0));
        JButton random = OptionButton.action("Slumpa bana", false);
        random.setToolTipText("Väljer en bana på måfå bland alla");
        random.addActionListener(e -> selectRandomCourse());
        JPanel buttons = new JPanel(new GridLayout(1, 3, 10, 0));
        buttons.setOpaque(false);
        buttons.add(random);
        buttons.add(back);
        buttons.add(quit);
        JPanel backWrapper = new JPanel(new BorderLayout());
        backWrapper.setOpaque(false);
        backWrapper.add(buttons, BorderLayout.NORTH);

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.add(texts, BorderLayout.CENTER);
        header.add(backWrapper, BorderLayout.EAST);
        return header;
    }

    private JComponent createChoices() {
        ButtonGroup categoryGroup = new ButtonGroup();
        JPanel categoryRow = new JPanel(new GridLayout(1, 0, 10, 0));
        categoryRow.setOpaque(false);
        for (CompetitionCategory category : CompetitionCategory.values()) {
            JToggleButton button = OptionButton.option(category.getDisplayName());
            button.setFont(Theme.font(Font.BOLD, 15));
            button.addActionListener(e -> selectCategory(category));
            categoryGroup.add(button);
            categoryButtons.put(category, button);
            categoryRow.add(button);
        }

        JPanel classRow = new JPanel(new GridLayout(1, 0, 10, 0));
        classRow.setOpaque(false);
        for (String className : catalog.allClasses()) {
            JToggleButton button = OptionButton.option(className);
            button.setFont(Theme.font(Font.BOLD, 16));
            button.addActionListener(e -> selectClass(className));
            classButtons.put(className, button);
            classRow.add(button);
        }

        JPanel choices = new JPanel();
        choices.setOpaque(false);
        choices.setLayout(new BoxLayout(choices, BoxLayout.Y_AXIS));
        choices.setPreferredSize(new Dimension(CHOICES_WIDTH, 0));
        yearRow.setOpaque(false);
        yearRow.setPreferredSize(new Dimension(CHOICES_WIDTH, 42));
        // The two lists get the room left over, so a large screen shows more competitions and courses.
        addSection(choices, "1. Tävlingstyp", categoryRow, false);
        addSection(choices, "2. År", yearRow, false);
        addSection(choices, "3. Tävling", scroll(eventList, 140), true);
        addSection(choices, "4. Klass", classRow, false);
        addSection(choices, "5. Bana", scroll(courseList, 170), true);
        return choices;
    }

    private JPanel createPreviewCard() {
        JPanel card = new JPanel(new BorderLayout(0, 14)) {
            @Override
            protected void paintComponent(Graphics g) {
                Theme.paintRounded(g, this, Theme.CARD, Theme.BORDER);
            }
        };
        card.setOpaque(false);
        card.setBorder(BorderFactory.createEmptyBorder(18, 20, 20, 20));

        previewTitle.setFont(Theme.font(Font.BOLD, 20));
        previewTitle.setForeground(Theme.TITLE);
        previewSubtitle.setFont(Theme.font(Font.PLAIN, 14));
        previewSubtitle.setForeground(Theme.MUTED);
        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
        texts.add(previewTitle);
        texts.add(Box.createVerticalStrut(2));
        texts.add(previewSubtitle);

        card.add(texts, BorderLayout.NORTH);
        card.add(preview, BorderLayout.CENTER);
        card.add(onErgStart != null ? createErgSettings() : createModeButtons(), BorderLayout.SOUTH);
        return card;
    }

    /** How wide the description on a start button may be before it wraps, in pixels. */
    private static final int MODE_TEXT_WIDTH = 210;

    /** One start button for each way of skiing on the keyboard. */
    private JPanel createModeButtons() {
        JPanel buttons = new JPanel(new GridLayout(1, 0, 12, 0));
        buttons.setOpaque(false);
        for (SkiingMode mode : onStart == null ? new SkiingMode[0] : SkiingMode.values()) {
            // The name in bold and what it means in smaller letters below, so the text fits.
            // A long description wraps (the width makes Swing break the lines), and all buttons grow with it.
            // A mode still being worked on gets a small BETA tag after its name, the reason in the tooltip.
            String beta = mode.getBetaNote() == null ? ""
                    : " <font size='2' color='#c98a00'>BETA</font>";
            String label = "<html><center><b>" + mode.getShortName() + "</b>" + beta + "<div style='width:"
                    + MODE_TEXT_WIDTH + "px;font-size:85%;font-weight:normal'>" + mode.getDescription()
                    + "</div></center></html>";
            JButton button = OptionButton.action(label, mode == SkiingMode.FREE);
            button.setToolTipText(mode.getBetaNote() == null ? mode.getDisplayName()
                    : mode.getDisplayName() + ". Beta: " + mode.getBetaNote());
            button.setPreferredSize(new Dimension(0, Math.max(62, button.getPreferredSize().height + 12)));
            button.addActionListener(e -> {
                if (selectedCourse != null) {
                    // The screen stays while the map loads, so the desktop does not flash up in between.
                    onStart.accept(selectedCourse, mode);
                    frame.dispose();
                }
            });
            startButtons.add(button);
            buttons.add(button);
        }
        if (onMultiplayer != null) {
            JButton button = OptionButton.action("<html><center><b>Anslut kontroller →</b><br><span style='font-size:85%;"
                    + "font-weight:normal'>fri åkning, 1–8 Xbox-kontroller</span></center></html>", true);
            button.setToolTipText("Flera spelare med Xbox-kontroller, skärmen delas");
            button.setPreferredSize(new Dimension(0, 62));
            button.addActionListener(e -> {
                if (selectedCourse != null) {
                    onMultiplayer.accept(selectedCourse);
                    frame.dispose();
                }
            });
            startButtons.add(button);
            buttons.add(button);
        }
        return buttons;
    }

    /**
     * The SkiErg settings and the start button. Only the speed for now; more settings can be added to the
     * panel above the start button.
     */
    private JPanel createErgSettings() {
        JLabel heading = new JLabel("Fart på kartan");
        heading.setFont(Theme.font(Font.BOLD, 16));
        heading.setForeground(Theme.TITLE);
        JLabel value = new JLabel(ergSettings.describe());
        value.setFont(Theme.font(Font.PLAIN, 14));
        value.setForeground(Theme.MUTED);

        List<Integer> steps = ErgSettings.BOOST_STEPS;
        JSlider slider = new JSlider(0, steps.size() - 1, steps.indexOf(ergSettings.boostPercent()));
        slider.setOpaque(false);
        slider.setSnapToTicks(true);
        // A tick every 25 % and a longer one every 100 %.
        slider.setMinorTickSpacing(25 / ErgSettings.BOOST_STEP);
        slider.setMajorTickSpacing(100 / ErgSettings.BOOST_STEP);
        slider.setPaintTicks(true);
        Hashtable<Integer, JLabel> labels = new Hashtable<>();
        for (int i = 0; i < steps.size(); i++) {
            int percent = steps.get(i);
            if (percent % 100 == 0) {
                JLabel label = new JLabel(percent == 0 ? "Verklig" : "+" + percent + " %");
                label.setFont(Theme.font(Font.PLAIN, 12));
                labels.put(i, label);
            }
        }
        slider.setLabelTable(labels);
        slider.setPaintLabels(true);
        slider.addChangeListener(e -> {
            ergSettings = new ErgSettings(steps.get(slider.getValue()));
            value.setText(ergSettings.describe());
        });

        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
        texts.add(heading);
        texts.add(Box.createVerticalStrut(2));
        texts.add(value);

        JButton start = OptionButton.action("Starta med SkiErg", true);
        start.setPreferredSize(new Dimension(0, 50));
        start.addActionListener(e -> {
            if (selectedCourse != null) {
                onErgStart.accept(selectedCourse, ergSettings);
                frame.dispose();
            }
        });
        startButtons.add(start);

        JPanel settings = new JPanel(new BorderLayout(0, 4));
        settings.setOpaque(false);
        settings.add(texts, BorderLayout.NORTH);
        settings.add(slider, BorderLayout.CENTER);

        JPanel panel = new JPanel(new BorderLayout(0, 10));
        panel.setOpaque(false);
        panel.add(createErgConnection(start), BorderLayout.NORTH);
        panel.add(settings, BorderLayout.CENTER);
        panel.add(start, BorderLayout.SOUTH);
        return panel;
    }

    /**
     * Whether the SkiErg is connected, with its speed right now, and the button to connect it over Bluetooth.
     * The SkiErg of last time is connected to by itself.
     */
    private JPanel createErgConnection(JButton start) {
        ErgBluetooth bluetooth = ErgBluetooth.get();
        JLabel status = new JLabel(" ");
        status.setFont(Theme.font(Font.BOLD, 15));
        JLabel detail = new JLabel(" ");
        detail.setFont(Theme.font(Font.PLAIN, 13));
        detail.setForeground(Theme.MUTED);
        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
        texts.add(status);
        texts.add(Box.createVerticalStrut(2));
        texts.add(detail);

        JButton connect = OptionButton.action("Anslut SkiErg", false);
        connect.setPreferredSize(new Dimension(190, 44));
        connect.addActionListener(e -> {
            if (bluetooth.state() == ErgBluetooth.State.DISCONNECTED) {
                new ErgConnectView(frame).show();
            } else {
                bluetooth.disconnectLater();
            }
        });
        JPanel buttonHolder = new JPanel(new BorderLayout());
        buttonHolder.setOpaque(false);
        buttonHolder.add(connect, BorderLayout.NORTH);

        Runnable refresh = () -> {
            String name = bluetooth.device().map(ErgBluetooth.Device::name).orElse("SkiErg");
            ErgReading reading = bluetooth.reading();
            switch (bluetooth.state()) {
                case CONNECTED -> {
                    status.setText("● SkiErg ansluten");
                    status.setForeground(new Color(30, 140, 70));
                    detail.setText(name + (reading.metersPerSecond() > 0
                            ? " · " + reading.paceText() + " /500 m" : " · dra för att se farten"));
                }
                case CONNECTING, NOT_FOUND -> {
                    status.setText("○ Ansluter till SkiErgen …");
                    status.setForeground(Theme.TITLE);
                    detail.setText(bluetooth.state() == ErgBluetooth.State.NOT_FOUND
                            ? name + " hittas inte – tryck på en knapp på mätaren" : name);
                }
                default -> {
                    status.setText("○ Ingen SkiErg ansluten – du åker med mellanslag");
                    status.setForeground(new Color(190, 110, 0));
                    detail.setText(bluetooth.problem().orElse("Varje tryck på mellanslag är ett drag. "
                            + "Anslut en SkiErg för att åka med den i stället."));
                }
            }
            start.setText(bluetooth.state() == ErgBluetooth.State.CONNECTED
                    ? "Starta med SkiErg" : "Starta utan SkiErg (mellanslag)");
            connect.setText(bluetooth.state() == ErgBluetooth.State.DISCONNECTED ? "Anslut SkiErg" : "Koppla från");
        };
        Runnable listener = () -> SwingUtilities.invokeLater(refresh);
        bluetooth.addListener(listener);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                bluetooth.removeListener(listener);
            }
        });
        refresh.run();
        // The SkiErg of last time, without asking: as headphones and other Bluetooth devices do.
        Thread reconnect = new Thread(bluetooth::reconnect, "SkiErg");
        reconnect.setDaemon(true);
        reconnect.start();

        JPanel row = new JPanel(new BorderLayout(12, 0));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(0, 0, 10, 0)));
        row.add(texts, BorderLayout.CENTER);
        row.add(buttonHolder, BorderLayout.EAST);
        return row;
    }

    private static void addSection(JPanel parent, String title, JComponent body, boolean grows) {
        JLabel label = new JLabel(title);
        label.setFont(Theme.font(Font.BOLD, 16));
        label.setForeground(Theme.TITLE);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        body.setAlignmentX(Component.LEFT_ALIGNMENT);
        body.setMaximumSize(new Dimension(Integer.MAX_VALUE,
                grows ? Integer.MAX_VALUE : body.getPreferredSize().height));
        if (parent.getComponentCount() > 0) {
            parent.add(Box.createVerticalStrut(18));
        }
        parent.add(label);
        parent.add(Box.createVerticalStrut(8));
        parent.add(body);
    }

    private static JPanel verticalList() {
        JPanel list = new JPanel();
        list.setOpaque(false);
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        return list;
    }

    private static JScrollPane scroll(JPanel list, int height) {
        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.add(list, BorderLayout.NORTH);
        JScrollPane pane = new JScrollPane(holder,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        pane.setBorder(BorderFactory.createEmptyBorder());
        pane.setOpaque(false);
        pane.getViewport().setOpaque(false);
        pane.getVerticalScrollBar().setUnitIncrement(16);
        pane.setPreferredSize(new Dimension(CHOICES_WIDTH, height));
        return pane;
    }

    private static void fillList(JPanel list, List<? extends JComponent> items, String emptyText) {
        list.removeAll();
        if (items.isEmpty()) {
            JLabel empty = new JLabel("<html><div style='width:" + (CHOICES_WIDTH - 40) + "px'>"
                    + emptyText + "</div></html>");
            empty.setFont(Theme.font(Font.ITALIC, 14));
            empty.setForeground(Theme.MUTED);
            empty.setBorder(BorderFactory.createEmptyBorder(6, 4, 6, 4));
            empty.setAlignmentX(Component.LEFT_ALIGNMENT);
            list.add(empty);
        }
        for (int i = 0; i < items.size(); i++) {
            JComponent item = items.get(i);
            item.setAlignmentX(Component.LEFT_ALIGNMENT);
            item.setMaximumSize(new Dimension(Integer.MAX_VALUE, item.getPreferredSize().height));
            if (i > 0) {
                list.add(Box.createVerticalStrut(8));
            }
            list.add(item);
        }
        list.revalidate();
        list.repaint();
    }

    private static JToggleButton twoLineOption(String title, String subtitle) {
        JToggleButton button = OptionButton.option("<html><b style='font-size:13px'>" + title
                + "</b><br><span style='font-size:11px'>" + subtitle + "</span></html>");
        button.setHorizontalAlignment(JToggleButton.LEFT);
        return button;
    }

    // ---------------------------------------------------------------- selection

    /** Slumpa bana: any course of all, chosen as if clicked through the lists. */
    private void selectRandomCourse() {
        record Choice(CompetitionCategory category, int year, CompetitionEvent event, String className,
                      CourseInfo course) {
        }
        List<Choice> all = new ArrayList<>();
        for (CompetitionCategory category : CompetitionCategory.values()) {
            for (int year : catalog.years(category)) {
                for (CompetitionEvent event : catalog.events(category, year)) {
                    for (String className : catalog.classes(event)) {
                        for (CourseInfo course : catalog.courses(event, className)) {
                            all.add(new Choice(category, year, event, className, course));
                        }
                    }
                }
            }
        }
        if (all.isEmpty()) {
            return;
        }
        Choice pick = all.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(all.size()));
        selectedYear = pick.year();
        selectedEvent = pick.event();
        selectedClass = pick.className();
        selectedCourse = pick.course();
        selectCategory(pick.category());
    }

    private void selectCategory(CompetitionCategory category) {
        selectedCategory = category;
        categoryButtons.get(category).setSelected(true);

        List<Integer> years = catalog.years(category);
        if (!years.contains(selectedYear)) {
            selectedYear = years.isEmpty() ? null : years.getFirst();
        }
        yearRow.removeAll();
        ButtonGroup yearGroup = new ButtonGroup();
        for (int year : years) {
            JToggleButton button = OptionButton.option(String.valueOf(year));
            button.setFont(Theme.font(Font.BOLD, 16));
            button.setSelected(selectedYear != null && year == selectedYear);
            button.addActionListener(e -> selectYear(year));
            yearGroup.add(button);
            yearRow.add(button);
        }
        if (years.isEmpty()) {
            JLabel none = new JLabel("Inga tävlingar inlagda än");
            none.setFont(Theme.font(Font.ITALIC, 14));
            none.setForeground(Theme.MUTED);
            yearRow.add(none);
        }
        yearRow.revalidate();
        yearRow.repaint();
        selectYear(selectedYear);
    }

    private void selectYear(Integer year) {
        selectedYear = year;
        List<CompetitionEvent> events = year == null ? List.of() : catalog.events(selectedCategory, year);
        if (!events.contains(selectedEvent)) {
            selectedEvent = events.isEmpty() ? null : events.getFirst();
        }

        ButtonGroup group = new ButtonGroup();
        List<JToggleButton> buttons = events.stream().map(event -> {
            JToggleButton button = twoLineOption(event.title(), describe(event));
            button.setSelected(event.equals(selectedEvent));
            button.addActionListener(e -> selectEvent(event));
            group.add(button);
            return button;
        }).toList();
        fillList(eventList, buttons, "Inga tävlingar inlagda än. Lägg kartbilder i mappen courses/"
                + selectedCategory.getFolderName() + "/&lt;år&gt;/&lt;klass&gt;/.");
        selectEvent(selectedEvent);
    }

    private void selectEvent(CompetitionEvent event) {
        selectedEvent = event;
        List<String> available = event == null ? List.of() : catalog.classes(event);
        if (!available.contains(selectedClass)) {
            selectedClass = available.isEmpty() ? null : available.get(0);
        }
        classButtons.forEach((name, button) -> button.setEnabled(available.contains(name)));
        selectClass(selectedClass);
    }

    private void selectClass(String className) {
        selectedClass = className;
        classButtons.forEach((name, button) -> button.setSelected(name.equals(className)));

        List<CourseInfo> courses = selectedEvent == null || className == null
                ? List.of() : catalog.courses(selectedEvent, className);
        CourseInfo keep = selectedCourse == null ? null : courses.stream()
                .filter(c -> c.distance().equals(selectedCourse.distance())).findFirst().orElse(null);
        selectedCourse = keep != null ? keep : courses.isEmpty() ? null : courses.get(0);

        ButtonGroup group = new ButtonGroup();
        List<JToggleButton> buttons = courses.stream().map(course -> {
            JToggleButton button = twoLineOption(course.distanceDisplayName(), course.roundAndDateDisplayName());
            button.setSelected(course.equals(selectedCourse));
            button.addActionListener(e -> selectCourse(course));
            group.add(button);
            return button;
        }).toList();
        fillList(courseList, buttons, selectedEvent == null ? "Välj en tävling först." : "Inga banor för klassen.");
        selectCourse(selectedCourse);
    }

    private void selectCourse(CourseInfo course) {
        selectedCourse = course;
        startButtons.forEach(b -> b.setEnabled(course != null));
        if (course == null) {
            previewTitle.setText("Ingen bana vald");
            previewSubtitle.setText(" ");
            preview.showMessage(selectedEvent == null
                    ? "Det finns inga banor här än" : "Välj en bana till vänster");
            return;
        }
        // Start loading the course now, so it is ready, or nearly, when the player presses start.
        RaceSetup.loadAhead(course);
        previewTitle.setText(course.displayName());
        previewSubtitle.setText(selectedCategory.getDisplayName() + " · " + course.dateDisplayName());
        BufferedImage image = imageCache.computeIfAbsent(course.imageResource(), key -> {
            try {
                return CourseCatalog.loadImage(course);
            } catch (IOException e) {
                System.err.println(e.getMessage());
                return null;
            }
        });
        if (image == null) {
            preview.showMessage("Kunde inte läsa kartbilden");
        } else {
            preview.showImage(image);
        }
    }

    /** For example "H21, D21 · 28–29 november 2026". */
    private String describe(CompetitionEvent event) {
        List<CourseInfo> courses = catalog.courses(event);
        LocalDate first = courses.stream().map(CourseInfo::date).min(Comparator.naturalOrder()).orElseThrow();
        LocalDate last = courses.stream().map(CourseInfo::date).max(Comparator.naturalOrder()).orElseThrow();
        String dates;
        if (first.equals(last)) {
            dates = DAY_MONTH_YEAR.format(first);
        } else if (first.getMonth() == last.getMonth() && first.getYear() == last.getYear()) {
            dates = first.getDayOfMonth() + "–" + DAY_MONTH_YEAR.format(last);
        } else {
            dates = DAY_MONTH_YEAR.format(first) + " – " + DAY_MONTH_YEAR.format(last);
        }
        return String.join(", ", catalog.classes(event)) + " · " + dates;
    }
}
