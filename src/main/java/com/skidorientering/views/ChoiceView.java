package com.skidorientering.views;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.KeyEvent;
import java.util.List;

/**
 * A screen with a question and a few big buttons to choose between, in the style of the welcome screen, such as
 * "Spela själv" or "Spela mot andra".
 */
public final class ChoiceView {
    private static final Dimension BUTTON_SIZE = new Dimension(520, 100);

    /**
     * One button.
     * @param title the big text, such as "Spela själv"
     * @param description a line below it, such as "1–4 Xbox-kontroller", or an empty string
     * @param action what the button does, or null for a button that cannot be pressed yet
     */
    public record Choice(String title, String description, Runnable action) {
    }

    private final JFrame frame;
    private boolean chosen;

    /**
     * Creates the screen.
     * @param title the heading, such as "Spela som spel"
     * @param question the question below it, such as "Vill du spela själv eller mot andra?"
     * @param choices the buttons, from the top
     * @param onBack called when the player goes back
     */
    public ChoiceView(String title, String question, List<Choice> choices, Runnable onBack) {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("ChoiceView must be created on the event dispatch thread");
        }
        frame = new JFrame("Elias skidorienteringsspel – " + title);
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBackground(Theme.BACKGROUND);
        panel.setBorder(BorderFactory.createEmptyBorder(40, 40, 40, 40));

        JLabel heading = new JLabel(title);
        heading.setFont(Theme.font(Font.BOLD, 52));
        heading.setForeground(Theme.TITLE);
        JLabel ask = new JLabel(question);
        ask.setFont(Theme.font(Font.PLAIN, 24));
        ask.setForeground(Theme.TITLE);

        panel.add(Box.createVerticalGlue());
        add(panel, heading, 0);
        add(panel, ask, 14);
        int gap = 50;
        for (Choice choice : choices) {
            add(panel, createButton(choice), gap);
            gap = 20;
        }

        JButton back = OptionButton.action("← Tillbaka", false);
        back.setFont(Theme.font(Font.BOLD, 18));
        Dimension backSize = new Dimension(200, 50);
        back.setPreferredSize(backSize);
        back.setMaximumSize(backSize);
        back.addActionListener(e -> choose(onBack));
        add(panel, back, 50);
        panel.add(Box.createVerticalGlue());
        panel.registerKeyboardAction(e -> choose(onBack), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);

        frame.setContentPane(panel);
        frame.setSize(900, 700);
        Theme.fillScreen(frame);
    }

    /**
     * Shows the screen.
     */
    public void show() {
        Theme.showFullScreen(frame);
    }

    private static void add(JPanel panel, JComponent component, int gapAbove) {
        component.setAlignmentX(Component.CENTER_ALIGNMENT);
        if (gapAbove > 0) {
            panel.add(Box.createVerticalStrut(gapAbove));
        }
        panel.add(component);
    }

    private JButton createButton(Choice choice) {
        boolean ready = choice.action() != null;
        String below = choice.description().isEmpty() ? ""
                : "<br><span style='font-size:58%;font-weight:normal'>" + choice.description() + "</span>";
        JButton button = OptionButton.action("<html><center>" + choice.title() + below + "</center></html>", ready);
        button.setFont(Theme.font(Font.BOLD, 26));
        button.setPreferredSize(BUTTON_SIZE);
        button.setMaximumSize(BUTTON_SIZE);
        button.setEnabled(ready);
        if (ready) {
            button.addActionListener(e -> choose(choice.action()));
        }
        return button;
    }

    /** The next screen is shown before this one closes, so the desktop does not flash up in between. */
    private void choose(Runnable next) {
        if (chosen) {
            return;
        }
        chosen = true;
        next.run();
        frame.dispose();
    }
}
