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
 * The heating as one picture: solar collector, buffer tank, boiler, house and hot water with their values, keyed like
 * {@link io.github.comdotlinux.stouch.HeatingValues}. Phone first: a portrait SVG that scales to the width. A missing
 * value (or NaN) shows "–". The picture is replaced only when its text changes, so a live round with the same values
 * adds nothing to the page.
 */
class Schematic extends Div {

    static final String DASH = "–";
    /** The fault keys of {@code HeatingValues}, 1 for a fault, 0 for none. */
    private static final List<String> FAULTS = List.of("fault.sensor", "fault.boiler", "fault.solar",
            "fault.hot_water", "fault.hot_water_message");
    /** The temperature scale of the fills: blue at 0 °C, yellow at 35 °C, red at 70 °C. */
    private static final int[] BLUE = { 59, 130, 246 };
    private static final int[] YELLOW = { 250, 204, 21 };
    private static final int[] RED = { 239, 68, 68 };
    private static final double SCALE_MAX = 70;

    private final Html picture = new Html("<div class=\"schematic-picture\"></div>");
    private String shown = "";

    Schematic() {
        addClassNames("card", "schematic");
        add(picture);
    }

    /** Draws these values, unless the picture already shows exactly them. */
    void show(Map<String, Double> values) {
        String svg = svg(values);
        if (!svg.equals(shown)) {
            shown = svg;
            picture.setHtmlContent("<div class=\"schematic-picture\">" + svg + "</div>");
        }
    }

    private String svg(Map<String, Double> v) {
        boolean on = v.getOrDefault("boiler.on", 0.0) == 1.0;
        var s = new StringBuilder();
        s.append("<svg viewBox=\"0 0 340 468\" role=\"img\" aria-label=\"").append(escape(say("schematic.label")))
                .append("\"><defs><linearGradient id=\"schematic-scale\">")
                .append("<stop offset=\"0\" stop-color=\"").append(rgb(BLUE)).append("\"/>")
                .append("<stop offset=\"0.5\" stop-color=\"").append(rgb(YELLOW)).append("\"/>")
                .append("<stop offset=\"1\" stop-color=\"").append(rgb(RED)).append("\"/>")
                .append("</linearGradient><clipPath id=\"schematic-buffer\">")
                .append("<rect x=\"40\" y=\"170\" width=\"68\" height=\"160\" rx=\"20\"/></clipPath></defs>");

        // pipes first, so the parts sit on top of their ends
        s.append("<path class=\"pipe solar-pipe\" d=\"M34 50H12V318H40\"/>");
        s.append("<path class=\"pipe heating-pipe\" d=\"M90 170V150H206V110H222\"/>");
        String boilerPipe = on ? "pipe boiler-pipe flowing" : "pipe boiler-pipe";
        s.append("<path class=\"").append(boilerPipe).append(" flow-pipe\" d=\"M108 200H196\"/>");
        s.append("<path class=\"").append(boilerPipe).append(" return-pipe\" d=\"M108 268H196\"/>");
        s.append("<path class=\"pipe water-pipe\" d=\"M108 300H140V392H308V382\"/>");

        // solar collector, top left
        s.append("<path class=\"outline\" d=\"M34 58H124L110 22H48Z M41 40H117 M79 22V58\"/>");
        text(s, 20, 76, "start", "muted", null, say("schematic.collector"));
        text(s, 20, 94, "start", "value", "temperature.collector", temp(v, "temperature.collector"));
        text(s, 20, 109, "start", "muted", "energy.solar_today",
                say("schematic.today", whole(v, "energy.solar_today", "kWh")));

        // outside, between the collector and the house
        text(s, 172, 30, "middle", "muted", null, say("row.outside"));
        text(s, 172, 46, "middle", "value", "temperature.outside", temp(v, "temperature.outside"));

        // house, top right
        s.append("<path class=\"outline\" d=\"M214 62L275 20L334 62 M222 62V134H326V62\"/>");
        text(s, 274, 82, "middle", "muted", null, say("row.room"));
        text(s, 274, 106, "middle", "big", "temperature.room", number(v, "temperature.room", "%.1f°"));
        text(s, 274, 124, "middle", "muted", "temperature.room_target",
                say("gauge.target", temp(v, "temperature.room_target")));

        // heating water, along its pipe
        text(s, 100, 132, "start", "muted", null, say("schematic.heating-water"));
        text(s, 100, 144, "start", "value small", "flow.heating_water", temp(v, "temperature.heating_water") + " · "
                + number(v, "flow.heating_water", "%.1f l/min"));

        // buffer tank, three zones coloured by temperature
        String[] zones = { "temperature.buffer_top", "temperature.buffer_middle", "temperature.buffer_bottom" };
        String[] names = { "schematic.top", "schematic.middle", "schematic.bottom" };
        s.append("<g clip-path=\"url(#schematic-buffer)\">");
        for (int i = 0; i < 3; i++) {
            s.append(String.format(Locale.ROOT, "<rect class=\"zone\" x=\"40\" y=\"%.2f\" width=\"68\" height=\"53.34\" "
                    + "fill=\"%s\"/>", 170 + i * 160 / 3.0, fill(v.get(zones[i]))));
        }
        s.append("</g><rect class=\"outline\" x=\"40\" y=\"170\" width=\"68\" height=\"160\" rx=\"20\"/>");
        for (int i = 0; i < 3; i++) {
            int top = 170 + Math.round(i * 160 / 3f);
            text(s, 74, top + 20, "middle", "on-fill small", null, say(names[i]));
            text(s, 74, top + 38, "middle", "on-fill", zones[i], temp(v, zones[i]));
        }
        text(s, 74, 348, "middle", "value", null, say("schematic.buffer"));
        text(s, 74, 362, "middle", "muted", "temperature.buffer_target",
                say("gauge.target", temp(v, "temperature.buffer_target")));

        // boiler pipes' labels and the boiler, centre right
        text(s, 152, 194, "middle", "muted", "temperature.boiler_flow",
                say("schematic.flow", temp(v, "temperature.boiler_flow")));
        text(s, 152, 262, "middle", "muted", "temperature.boiler_return",
                say("schematic.return", temp(v, "temperature.boiler_return")));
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

        // hot water, bottom right: the tank's temperature is the hot water sensor (TWO)
        s.append("<rect class=\"zone\" x=\"286\" y=\"306\" width=\"44\" height=\"76\" rx=\"14\" fill=\"")
                .append(fill(v.get("temperature.hot_water"))).append("\"/>")
                .append("<rect class=\"outline\" x=\"286\" y=\"306\" width=\"44\" height=\"76\" rx=\"14\"/>");
        text(s, 308, 349, "middle", "on-fill", "temperature.hot_water", number(v, "temperature.hot_water", "%.1f°"));
        text(s, 278, 312, "end", "value", null, say("card.hot-water"));
        text(s, 278, 328, "end", "muted", "temperature.hot_water_target",
                say("gauge.target", temp(v, "temperature.hot_water_target")));
        text(s, 278, 342, "end", "muted", "temperature.hot_water_outlet",
                say("schematic.outlet", temp(v, "temperature.hot_water_outlet")));
        text(s, 278, 356, "end", "muted", "temperature.drinking_water",
                say("schematic.drinking", temp(v, "temperature.drinking_water")));
        text(s, 278, 370, "end", "muted", "flow.drinking_water",
                say("schematic.draw", number(v, "flow.drinking_water", "%.1f l/min")));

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
        s.append("<circle class=\"fault-dot ").append(faultClass).append("\" cx=\"16\" cy=\"410\" r=\"4\"/>");
        text(s, 26, 414, "start", "value small", "faults", !anyFaultKnown ? say("schematic.faults", DASH)
                : faults.isEmpty() ? say("schematic.no-faults") : say("schematic.faults", String.join(", ", faults)));
        text(s, 12, 432, "start", "muted", "counters", say("schematic.counters", whole(v, "boiler.starts", ""),
                whole(v, "boiler.operating.hours", "h"), whole(v, "energy.solar_total", "kWh")));
        s.append("<rect x=\"12\" y=\"442\" width=\"150\" height=\"6\" rx=\"3\" fill=\"url(#schematic-scale)\"/>");
        text(s, 12, 462, "start", "muted small", null, "0 °C");
        text(s, 162, 462, "end", "muted small", null, Math.round(SCALE_MAX) + " °C");
        return s.append("</svg>").toString();
    }

    /** A text; {@code key} names the value it shows, for the tests. */
    private static void text(StringBuilder s, int x, int y, String anchor, String className, String key,
            String content) {
        s.append("<text x=\"").append(x).append("\" y=\"").append(y).append("\" text-anchor=\"").append(anchor)
                .append("\" class=\"").append(className).append('"');
        if (key != null) {
            s.append(" data-key=\"").append(key).append('"');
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

    private static String rgb(int[] c) {
        return String.format("#%02x%02x%02x", c[0], c[1], c[2]);
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
