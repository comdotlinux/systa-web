// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.comdotlinux.stouch.ui;

import com.vaadin.flow.component.Html;
import com.vaadin.flow.component.html.Div;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The heating as one picture: solar collector, buffer tank, boiler, house and the fresh water station with their
 * values, keyed like {@link io.github.comdotlinux.stouch.HeatingValues}. Phone first: a portrait SVG that scales to the
 * width, beside a landscape one for wide screens (styles.css shows one). A missing value (or NaN) shows "–". The
 * picture is replaced only when its text changes, so a live round with the same values adds nothing to the page.
 */
class Schematic extends Div {

    static final String DASH = "–";
    /** The fault keys of {@code HeatingValues}, 1 for a fault, 0 for none. */
    private static final List<String> FAULTS = List.of("fault.sensor", "fault.boiler", "fault.solar",
            "fault.hot_water", "fault.hot_water_message");
    /** The fills' scale: blue at 0 °C, yellow at 35 °C, red at 70 °C; the ends dark enough for white text. */
    private static final int[] BLUE = { 37, 99, 235 };
    private static final int[] YELLOW = { 250, 204, 21 };
    private static final int[] RED = { 220, 38, 38 };
    private static final double SCALE_MAX = 70;

    private final Html picture = new Html("<div class=\"schematic-picture\"></div>");
    private String shown = "";

    Schematic() {
        addClassNames("card", "schematic");
        add(picture);
    }

    /**
     * Where the parts sit: each part is drawn in the phone's coordinates and moved by its offset; the pipes and their
     * labels have their own coordinates per layout.
     */
    private record Layout(String name, String viewBox, int[] solar, int[] outside, int[] house, int[] tank,
            int[] boiler, int[] hotWater, int[] footer, String solarPipe, String heatingPipe, String flowPipe,
            String returnPipe, String supplyPipe, int[] heatingLabel, int[] flowLabel, int[] returnLabel) {
    }

    private static final int[] ZERO = { 0, 0 };
    /** Phone first: a portrait picture, the parts stacked. */
    private static final Layout TALL = new Layout("tall", "0 0 340 468", ZERO, ZERO, ZERO, ZERO, ZERO, ZERO, ZERO,
            "M34 50H12V318H40", "M90 170V150H206V110H222", "M108 200H196", "M108 268H196", "M206 150H316V300",
            new int[] { 100, 132 }, new int[] { 152, 194 }, new int[] { 152, 262 });
    /**
     * Wide screens: spread out like the Grafana panel, solar left, tank and boiler in the middle, house right. The
     * viewBox starts at y 40, where the roof and the collector begin, and ends under the footer.
     */
    private static final Layout WIDE = new Layout("wide", "0 40 1000 410", new int[] { 40, 40 }, new int[] { 560, 30 },
            new int[] { 560, 30 }, new int[] { 260, 30 }, new int[] { 330, 20 }, new int[] { 560, 0 },
            new int[] { 40, -20 }, "M74 90H52V348H300", "M330 200V140H782", "M368 230H526", "M368 290H526",
            "M760 140V280H876V300", new int[] { 420, 122 }, new int[] { 447, 224 }, new int[] { 447, 284 });

    /** Draws these values, unless the picture already shows exactly them. */
    void show(Map<String, Double> values) {
        // both layouts are sent, styles.css shows the one that fits the screen
        String svg = svg(values, TALL) + svg(values, WIDE);
        if (!svg.equals(shown)) {
            shown = svg;
            picture.setHtmlContent("<div class=\"schematic-picture\">" + svg + "</div>");
        }
    }

    private static void group(StringBuilder s, int[] offset) {
        s.append("<g transform=\"translate(").append(offset[0]).append(' ').append(offset[1]).append(")\">");
    }

    private String svg(Map<String, Double> v, Layout l) {
        boolean on = v.getOrDefault("boiler.on", 0.0) == 1.0;
        // ids per layout: the defs of the hidden picture may not render in every browser
        String scale = "schematic-scale-" + l.name();
        String clip = "schematic-buffer-" + l.name();
        var s = new StringBuilder();
        s.append("<svg class=\"").append(l.name()).append("\" viewBox=\"").append(l.viewBox()).append("\" role=\"img\" aria-label=\"").append(escape(say("schematic.label")))
                .append("\"><defs><linearGradient id=\"").append(scale).append("\">")
                .append("<stop offset=\"0\" stop-color=\"").append(rgb(BLUE)).append("\"/>")
                .append("<stop offset=\"0.5\" stop-color=\"").append(rgb(YELLOW)).append("\"/>")
                .append("<stop offset=\"1\" stop-color=\"").append(rgb(RED)).append("\"/>")
                .append("</linearGradient><clipPath id=\"").append(clip).append("\">")
                .append("<rect x=\"40\" y=\"170\" width=\"68\" height=\"160\" rx=\"20\"/></clipPath></defs>");

        // pipes first, so the parts sit on top of their ends
        s.append("<path class=\"pipe solar-pipe\" d=\"").append(l.solarPipe()).append("\"/>");
        s.append("<path class=\"pipe heating-pipe\" d=\"").append(l.heatingPipe()).append("\"/>");
        // the fresh water station takes its heat from the buffer's top, beside the heating
        s.append("<path class=\"pipe heating-pipe supply-pipe\" d=\"").append(l.supplyPipe()).append("\"/>");
        String boilerPipe = on ? "pipe boiler-pipe flowing" : "pipe boiler-pipe";
        s.append("<path class=\"").append(boilerPipe).append(" flow-pipe\" d=\"").append(l.flowPipe()).append("\"/>");
        s.append("<path class=\"").append(boilerPipe).append(" return-pipe\" d=\"").append(l.returnPipe())
                .append("\"/>");

        // solar collector, top left
        group(s, l.solar());
        s.append("<path class=\"outline\" d=\"M34 58H124L110 22H48Z M41 40H117 M79 22V58\"/>");
        text(s, 20, 76, "start", "muted", null, say("schematic.collector"));
        text(s, 20, 94, "start", "value", "temperature.collector", temp(v, "temperature.collector"));
        text(s, 20, 109, "start", "muted", "energy.solar_today",
                say("schematic.today", whole(v, "energy.solar_today", "kWh")));
        s.append("</g>");

        // outside, beside the house
        group(s, l.outside());
        text(s, 172, 30, "middle", "muted", null, say("row.outside"));
        text(s, 172, 46, "middle", "value", "temperature.outside", temp(v, "temperature.outside"));
        s.append("</g>");

        // house, top right
        group(s, l.house());
        s.append("<path class=\"outline\" d=\"M214 62L275 20L334 62 M222 62V134H326V62\"/>");
        text(s, 274, 82, "middle", "muted", null, say("row.room"));
        text(s, 274, 106, "middle", "big", "temperature.room", number(v, "temperature.room", "%.1f°"));
        text(s, 274, 124, "middle", "muted", "temperature.room_target",
                say("gauge.target", temp(v, "temperature.room_target")));
        s.append("</g>");

        // heating water, along its pipe
        int[] h = l.heatingLabel();
        text(s, h[0], h[1], "start", "muted", null, say("schematic.heating-water"));
        text(s, h[0], h[1] + 12, "start", "value small", "flow.heating_water",
                temp(v, "temperature.heating_water") + " · " + number(v, "flow.heating_water", "%.1f l/min"));

        // buffer tank, three zones coloured by temperature; the top is also the hot water sensor (TWO)
        group(s, l.tank());
        String[] zones = { "temperature.buffer_top", "temperature.buffer_middle", "temperature.buffer_bottom" };
        String[] names = { "schematic.top", "schematic.middle", "schematic.bottom" };
        s.append("<g clip-path=\"url(#").append(clip).append(")\">");
        for (int i = 0; i < 3; i++) {
            s.append(String.format(Locale.ROOT, "<rect class=\"zone\" x=\"40\" y=\"%.2f\" width=\"68\" "
                    + "height=\"53.34\" fill=\"%s\"/>", 170 + i * 160 / 3.0, fill(v.get(zones[i]))));
        }
        s.append("</g><rect class=\"outline\" x=\"40\" y=\"170\" width=\"68\" height=\"160\" rx=\"20\"/>");
        for (int i = 0; i < 3; i++) {
            int top = 170 + Math.round(i * 160 / 3f);
            String ink = ink(v.get(zones[i]));
            text(s, 74, top + 20, "middle", "on-fill small", null, say(names[i]), ink);
            text(s, 74, top + 38, "middle", "on-fill", zones[i], temp(v, zones[i]), ink);
        }
        text(s, 74, 348, "middle", "value", null, say("schematic.buffer"));
        text(s, 74, 362, "middle", "muted", "temperature.buffer_target",
                say("gauge.target", temp(v, "temperature.buffer_target")));
        s.append("</g>");

        // the boiler pipes' labels and the boiler, centre right
        text(s, l.flowLabel()[0], l.flowLabel()[1], "middle", "muted", "temperature.boiler_flow",
                say("schematic.flow", temp(v, "temperature.boiler_flow")));
        text(s, l.returnLabel()[0], l.returnLabel()[1], "middle", "muted", "temperature.boiler_return",
                say("schematic.return", temp(v, "temperature.boiler_return")));
        group(s, l.boiler());
        s.append("<rect class=\"outline\" x=\"196\" y=\"186\" width=\"104\" height=\"96\" rx=\"12\"/>");
        text(s, 248, 202, "middle", "muted", null, say("card.boiler"));
        s.append("<g class=\"flame ").append(on ? "burning" : "off").append("\" transform=\"translate(236 206)\">")
                .append("<path d=\"M12 21a6.5 6.5 0 0 1-6.5-6.5c0-2.6 1.3-4.5 2.9-6 .2 1.6 1 2.8 2.2 3.4C10.2 8.4 11.6 5.2")
                .append(" 14.2 3c.3 2.6 1.6 4.4 2.9 6 1.1 1.4 1.4 3.1 1.4 5.5A6.5 6.5 0 0 1 12 21z\"/></g>");
        Double status = v.get("boiler.on");
        text(s, 248, 248, "middle", "value", "boiler.on",
                status == null || status.isNaN() ? DASH : say(on ? "schematic.running" : "schematic.off"));
        text(s, 248, 266, "middle", "muted", "pressure.boiler",
                say("schematic.pressure", number(v, "pressure.boiler", "%.1f bar")));
        s.append("</g>");

        // hot water, bottom right: a fresh water station (heat exchanger) heats drinking water on the way to the tap;
        // there is no hot water tank, its "tank" sensor is the buffer's top
        group(s, l.hotWater());
        s.append("<path class=\"pipe water-pipe\" d=\"M316 346V372H330\"/>")
                .append("<rect class=\"outline station\" x=\"294\" y=\"300\" width=\"44\" height=\"46\" ")
                .append("rx=\"6\"/>")
                .append("<path class=\"exchanger\" d=\"M300 314l5.3 6 5.3-6 5.4 6 5.3-6 5.4 6 5.3-6")
                .append(" M300 330l5.3 6 5.3-6 5.4 6 5.3-6 5.4 6 5.3-6\"/>")
                .append("<path class=\"outline tap\" d=\"M330 366V380 M326 366H334\"/>");
        text(s, 284, 312, "end", "value", null, say("schematic.station"));
        text(s, 284, 328, "end", "muted", "temperature.hot_water_target",
                say("gauge.target", temp(v, "temperature.hot_water_target")));
        text(s, 284, 342, "end", "muted", "temperature.hot_water_outlet",
                say("schematic.outlet", temp(v, "temperature.hot_water_outlet")));
        text(s, 284, 356, "end", "muted", "temperature.drinking_water",
                say("schematic.drinking", temp(v, "temperature.drinking_water")));
        text(s, 284, 370, "end", "muted", "flow.drinking_water",
                say("schematic.draw", number(v, "flow.drinking_water", "%.1f l/min")));
        s.append("</g>");

        // footer: faults, counters, the colour scale
        var faults = new ArrayList<String>();
        boolean anyFaultKnown = false;
        for (String key : FAULTS) {
            Double f = v.get(key);
            anyFaultKnown |= f != null && !f.isNaN();
            if (f != null && f == 1.0) {
                faults.add(say("schematic." + key));
            }
        }
        String faultClass = !anyFaultKnown ? "unknown" : faults.isEmpty() ? "ok" : "warning";
        group(s, l.footer());
        s.append("<circle class=\"fault-dot ").append(faultClass).append("\" cx=\"16\" cy=\"410\" r=\"4\"/>");
        text(s, 26, 414, "start", "value small", "faults", !anyFaultKnown ? say("schematic.faults", DASH)
                : faults.isEmpty() ? say("schematic.no-faults") : say("schematic.faults", String.join(", ", faults)));
        text(s, 12, 432, "start", "muted", "counters", say("schematic.counters", whole(v, "boiler.starts", ""),
                whole(v, "boiler.operating.hours", "h"), whole(v, "energy.solar_total", "kWh")));
        s.append("<rect x=\"12\" y=\"442\" width=\"150\" height=\"6\" rx=\"3\" fill=\"url(#").append(scale)
                .append(")\"/>");
        text(s, 12, 462, "start", "muted small", null, "0 °C");
        text(s, 162, 462, "end", "muted small", null, Math.round(SCALE_MAX) + " °C");
        return s.append("</g></svg>").toString();
    }

    /** A text in the page's ink. */
    private static void text(StringBuilder s, int x, int y, String anchor, String className, String key,
            String content) {
        text(s, x, y, anchor, className, key, content, null);
    }

    /** A text; {@code key} names the value it shows, for the tests; {@code fill} its colour, null for the CSS one. */
    private static void text(StringBuilder s, int x, int y, String anchor, String className, String key,
            String content, String fill) {
        s.append("<text x=\"").append(x).append("\" y=\"").append(y).append("\" text-anchor=\"").append(anchor)
                .append("\" class=\"").append(className).append('"');
        if (key != null) {
            s.append(" data-key=\"").append(key).append('"');
        }
        if (fill != null) {
            // inline: a fill attribute loses to any CSS rule, such as styles.css's text fill
            s.append(" style=\"fill:").append(fill).append('"');
        }
        s.append('>').append(escape(content)).append("</text>");
    }

    private String temp(Map<String, Double> v, String key) {
        return number(v, key, "%.1f °C");
    }

    private String number(Map<String, Double> v, String key, String pattern) {
        Double d = v.get(key);
        return d == null || d.isNaN() ? DASH : String.format(getLocale(), pattern, d);
    }

    /** A counter or energy as a whole number, grouped for the language. */
    private String whole(Map<String, Double> v, String key, String unit) {
        Double d = v.get(key);
        if (d == null || d.isNaN()) {
            return DASH;
        }
        String n = NumberFormat.getIntegerInstance(getLocale()).format(Math.round(d));
        return unit.isEmpty() ? n : n + " " + unit;
    }

    private String say(String key, Object... params) {
        return getTranslation(key, params);
    }

    /** The fill of a temperature on the 0 to 70 °C scale; the empty track colour without one. */
    static String fill(Double celsius) {
        if (celsius == null || celsius.isNaN()) {
            return "var(--track)";
        }
        double t = Math.max(0, Math.min(1, celsius / SCALE_MAX));
        int[] from = t < 0.5 ? BLUE : YELLOW;
        int[] to = t < 0.5 ? YELLOW : RED;
        double f = t < 0.5 ? t * 2 : (t - 0.5) * 2;
        int[] mixed = new int[3];
        for (int i = 0; i < 3; i++) {
            mixed[i] = (int) Math.round(from[i] + (to[i] - from[i]) * f);
        }
        return rgb(mixed);
    }

    /**
     * The text colour on a temperature's fill: dark on the light middle of the scale (yellow), white on its dark ends
     * (blue, red); the page's ink on the empty track. The fills are the same in light and dark mode, so this is too.
     */
    static String ink(Double celsius) {
        String fill = fill(celsius);
        if (!fill.startsWith("#")) {
            return "var(--ink)";
        }
        double luminance = 0;
        double[] weights = { 0.2126, 0.7152, 0.0722 };
        for (int i = 0; i < 3; i++) {
            double c = Integer.parseInt(fill.substring(1 + 2 * i, 3 + 2 * i), 16) / 255.0;
            luminance += weights[i] * (c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4));
        }
        // the luminance where black and white text have the same contrast
        return luminance > 0.179 ? DARK_INK : "#ffffff";
    }

    static final String DARK_INK = "#1a1a1a";

    private static String rgb(int[] c) {
        return String.format("#%02x%02x%02x", c[0], c[1], c[2]);
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
