// SPDX-License-Identifier: GPL-3.0-or-later
// Written for systa-web, not part of upstream SystaPi.
package de.freaklamarsch.systarest;

import de.freaklamarsch.systarest.FakeSTouchDisplay.DisplayButton;
import de.freaklamarsch.systarest.FakeSTouchDisplay.DisplayText;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** The texts on the controller screen in reading order. In SystaPi's package because the object tree is package-private. */
public final class ScreenTexts {

    /** A touch area in screen pixels, corners inclusive. */
    public record Area(int xMin, int yMin, int xMax, int yMax) {
    }

    /** A text on the screen; {@code y} is its bottom row. */
    public record Text(int x, int y, String text) {
    }

    private ScreenTexts() {
    }

    /** The non-blank texts with their positions, top to bottom, left to right. */
    public static List<Text> positioned(FakeSTouchDisplay display) {
        synchronized (display) {
            return display.getTexts().stream().map(t -> t.textXY).filter(t -> !t.text.isBlank())
                    .map(t -> new Text(t.x, t.y, t.text))
                    .sorted(Comparator.comparingInt(Text::y).thenComparingInt(Text::x)).toList();
        }
    }

    /** The touch areas on the screen by button id. */
    public static Map<Integer, Area> buttons(FakeSTouchDisplay display) {
        var buttons = new HashMap<Integer, Area>();
        synchronized (display) {
            collect(display.getObjectTree().getRoot(), buttons);
        }
        return buttons;
    }

    private static void collect(RTreeNode node, Map<Integer, Area> buttons) {
        if (node.object instanceof DisplayButton b) {
            buttons.put(b.button.id, new Area(Math.min(b.button.xMin, b.button.xMax),
                    Math.min(b.button.yMin, b.button.yMax), Math.max(b.button.xMin, b.button.xMax),
                    Math.max(b.button.yMin, b.button.yMax)));
        }
        for (RTreeNode child : node.children) {
            collect(child, buttons);
        }
    }

    /** One line per text, top to bottom, left to right. */
    public static String of(FakeSTouchDisplay display) {
        synchronized (display) {
            return display.getTexts().stream()
                    .map(t -> t.textXY)
                    .sorted(Comparator.<STouchProtocol.TextXY>comparingInt(t -> t.y).thenComparingInt(t -> t.x))
                    .map(t -> t.text)
                    .filter(t -> !t.isBlank())
                    .collect(Collectors.joining("\n"));
        }
    }

    /** Every text with position and style, and every touch area, for mapping the controller's menus. */
    public static String describe(FakeSTouchDisplay display) {
        var out = new StringBuilder();
        synchronized (display) {
            describe(display.getObjectTree().getRoot(), out);
        }
        return out.toString();
    }

    private static void describe(RTreeNode node, StringBuilder out) {
        switch (node.object) {
        case DisplayText t -> out.append("text ").append(t.textXY.x).append(' ').append(t.textXY.y).append(" style ")
                .append(t.style).append(" '").append(t.textXY.text).append("'\n");
        case DisplayButton b -> out.append("button ").append(b.button.id).append(' ').append(b.button.xMin).append(' ')
                .append(b.button.yMin).append(' ').append(b.button.xMax).append(' ').append(b.button.yMax).append('\n');
        case null, default -> {
        }
        }
        for (RTreeNode child : node.children) {
            describe(child, out);
        }
    }
}
