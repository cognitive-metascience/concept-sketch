package pl.marcinmilkowski.word_sketch.viz;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Radial collocation plot of one word, rendered as a self-contained SVG.
 *
 * <p>The collocates are ranked by the absolute value of their score and placed along a
 * golden-angle spiral, so the strongest sit nearest the centre. Circle size and, in the
 * default mode, colour depth follow the score within the range of the plotted items, so
 * that differences between collocates stay visible whatever the scale of the measure.
 * In {@code signed} mode (a difference between two words) the sign decides the colour:
 * blue for positive, red for negative.
 *
 * <p>The plot carries its own optional title and subtitle and a legend that names the
 * measure and its range, so a downloaded file can be read on its own. The spiral is fitted
 * between the title band and the legend band for any number of items up to {@link #MAX_ITEMS}.
 */
public class RadialPlot {

    /** Most collocates drawn; the request handler accepts the same number. */
    public static final int MAX_ITEMS = 40;

    /** All pixel sizes below are for a 560 px canvas and scale with min(width, height). */
    private static final double BASELINE_CANVAS_SIZE = 560.0;

    private static final double SPIRAL_START_RADIUS = 110.0;  // preferred orbit of the strongest collocate
    private static final double SPIRAL_MAX_STEP = 9.0;        // largest outward step per item
    private static final double SPIRAL_ANGLE_STEP = 2.3999;   // golden angle (radians), ≈ 137.5°
    private static final double CENTER_CIRCLE_RADIUS = 52.0;
    private static final double MIN_COLLOCATE_RADIUS = 6.0;
    private static final double MAX_COLLOCATE_RADIUS = 16.0;
    private static final double LABEL_CLEARANCE = 18.0;       // room for a label beyond the outermost circle
    private static final double CENTER_CLEARANCE = 8.0;       // gap between the centre circle and the first collocate

    private static final double TITLE_BAND = 26.0;
    private static final double SUBTITLE_BAND = 18.0;
    private static final double HEADER_PADDING = 16.0;
    private static final double LEGEND_BAND = 40.0;

    private static final double GUIDE_STROKE_WIDTH = 0.5;
    private static final double CONNECTOR_STROKE_WIDTH = 0.8;
    private static final double CENTER_STROKE_WIDTH = 2.0;
    private static final double COLLOCATE_STROKE_WIDTH = 1.5;
    private static final double LABEL_FONT_SIZE = 13.0;
    private static final double CENTER_FONT_SIZE = 16.0;
    private static final double TITLE_FONT_SIZE = 17.0;
    private static final double SUBTITLE_FONT_SIZE = 12.0;
    private static final double LABEL_ABOVE_OFFSET = 5.0;
    private static final double LABEL_BELOW_OFFSET = 12.0;
    private static final double LEGEND_CHAR_WIDTH = 7.0;      // rough advance of one legend character
    private static final double CHAR_WIDTH_EM = 0.6;          // rough advance of a bold character, in em
    private static final double CENTER_TEXT_FILL = 0.85;      // share of the centre circle's diameter the text may use
    private static final double MIN_CENTER_FONT_SIZE = 9.0;
    private static final int WRAP_CENTER_AFTER = 10;          // longer centre labels are split onto two lines

    private static final int[] LIGHT_BLUE = {158, 202, 225};
    private static final int[] DARK_BLUE = {8, 81, 156};
    private static final String POSITIVE_COLOR = "rgb(43,131,186)";
    private static final String NEGATIVE_COLOR = "rgb(215,25,28)";
    private static final String NEUTRAL_COLOR = "rgb(150,150,150)";

    /** One collocate and its score. */
    public static class Item {
        public final String word;
        public final double score;

        public Item(String word, double score) {
            this.word = word;
            this.score = score;
        }
    }

    /**
     * Texts drawn on the plot. Empty strings are not drawn; {@code scoreLabel} names the measure
     * in the legend and the sign labels name the two colours of a signed plot.
     */
    public record Labels(String title, String subtitle, String scoreLabel,
                         String positiveLabel, String negativeLabel) {

        public Labels {
            title = title == null ? "" : title;
            subtitle = subtitle == null ? "" : subtitle;
            scoreLabel = scoreLabel == null || scoreLabel.isBlank() ? "score" : scoreLabel;
            positiveLabel = positiveLabel == null || positiveLabel.isBlank() ? "positive" : positiveLabel;
            negativeLabel = negativeLabel == null || negativeLabel.isBlank() ? "negative" : negativeLabel;
        }

        /** No title or subtitle; the measure is called "score". */
        public static Labels none() {
            return new Labels("", "", "score", "positive", "negative");
        }

        public Labels withTitle(String value) {
            return new Labels(value, subtitle, scoreLabel, positiveLabel, negativeLabel);
        }

        public Labels withSubtitle(String value) {
            return new Labels(title, value, scoreLabel, positiveLabel, negativeLabel);
        }

        public Labels withScoreLabel(String value) {
            return new Labels(title, subtitle, value, positiveLabel, negativeLabel);
        }

        public Labels withSignLabels(String positive, String negative) {
            return new Labels(title, subtitle, scoreLabel, positive, negative);
        }
    }

    private static final class Collocate {
        final String word;
        final double score;
        double x;
        double y;
        double radius;
        double strength;   // 0 for the weakest plotted item, 1 for the strongest

        Collocate(String word, double score) {
            this.word = word;
            this.score = score;
        }
    }

    private final String centerWord;
    private final List<Collocate> collocates = new ArrayList<>();
    private final int width;
    private final int height;
    private final boolean signed;
    private final Labels labels;
    private final double scale;
    private final double headerHeight;
    private final double footerHeight;
    private final double centerX;
    private final double centerY;
    private final double minAbs;
    private final double maxAbs;
    private double innerOrbit;
    private double outerOrbit;

    public RadialPlot(String centerWord, List<Item> items, int width, int height) {
        this(centerWord, items, width, height, null);
    }

    public RadialPlot(String centerWord, List<Item> items, int width, int height, String mode) {
        this(centerWord, items, width, height, mode, Labels.none());
    }

    /**
     * @param mode   {@code "signed"} for differences between two words, otherwise null
     * @param labels title, subtitle and legend wording
     */
    public RadialPlot(String centerWord, List<Item> items, int width, int height, String mode, Labels labels) {
        this.centerWord = centerWord;
        this.width = width;
        this.height = height;
        this.signed = "signed".equals(mode);
        this.labels = labels == null ? Labels.none() : labels;
        this.scale = Math.min(width, height) / BASELINE_CANVAS_SIZE;

        for (Item item : items) {
            collocates.add(new Collocate(item.word, signed ? item.score : Math.abs(item.score)));
        }
        collocates.sort((a, b) -> Double.compare(Math.abs(b.score), Math.abs(a.score)));
        if (collocates.size() > MAX_ITEMS) {
            collocates.subList(MAX_ITEMS, collocates.size()).clear();
        }

        boolean hasHeader = !this.labels.title().isEmpty() || !this.labels.subtitle().isEmpty();
        this.headerHeight = hasHeader
                ? (HEADER_PADDING + (this.labels.title().isEmpty() ? 0 : TITLE_BAND)
                   + (this.labels.subtitle().isEmpty() ? 0 : SUBTITLE_BAND)) * scale
                : 0;
        this.footerHeight = collocates.isEmpty() ? 0 : LEGEND_BAND * scale;
        this.centerX = width / 2.0;
        this.centerY = headerHeight + (height - headerHeight - footerHeight) / 2.0;

        this.minAbs = collocates.stream().mapToDouble(c -> Math.abs(c.score)).min().orElse(0);
        this.maxAbs = collocates.stream().mapToDouble(c -> Math.abs(c.score)).max().orElse(0);
        layOut();
    }

    /** Places the collocates on a spiral that fits between the header and the legend. */
    private void layOut() {
        int n = collocates.size();
        if (n == 0) return;
        double halfHeight = (height - headerHeight - footerHeight) / 2.0;
        double maxOrbit = Math.min(width / 2.0, halfHeight) - (MAX_COLLOCATE_RADIUS + LABEL_CLEARANCE) * scale;
        double minOrbit = (CENTER_CIRCLE_RADIUS + MAX_COLLOCATE_RADIUS + CENTER_CLEARANCE) * scale;
        innerOrbit = Math.max(minOrbit, Math.min(SPIRAL_START_RADIUS * scale, maxOrbit));
        double step = n > 1 ? Math.min(SPIRAL_MAX_STEP * scale, Math.max(0, maxOrbit - innerOrbit) / (n - 1)) : 0;
        outerOrbit = innerOrbit + step * (n - 1);

        for (int i = 0; i < n; i++) {
            Collocate c = collocates.get(i);
            double orbit = innerOrbit + i * step;
            double angle = i * SPIRAL_ANGLE_STEP;
            c.x = centerX + orbit * Math.cos(angle);
            c.y = centerY + orbit * Math.sin(angle);
            c.strength = maxAbs > minAbs ? (Math.abs(c.score) - minAbs) / (maxAbs - minAbs) : 0.5;
            c.radius = (MIN_COLLOCATE_RADIUS + c.strength * (MAX_COLLOCATE_RADIUS - MIN_COLLOCATE_RADIUS)) * scale;
        }
    }

    /** Renders a plot without title or subtitle. */
    public static String renderFromItems(String centerWord, List<Item> items, int width, int height, String mode) {
        return new RadialPlot(centerWord, items, width, height, mode).toSVG();
    }

    /** Renders a plot with the given texts. */
    public static String renderFromItems(String centerWord, List<Item> items, int width, int height, String mode,
                                         Labels labels) {
        return new RadialPlot(centerWord, items, width, height, mode, labels).toSVG();
    }

    public String toSVG() {
        StringBuilder svg = new StringBuilder();
        svg.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        svg.append(String.format("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"%d\" height=\"%d\" viewBox=\"0 0 %d %d\">\n",
                width, height, width, height));
        appendStyle(svg);
        svg.append(String.format("  <rect width=\"%d\" height=\"%d\" class=\"background\"/>\n", width, height));
        appendHeader(svg);
        appendGuides(svg);
        appendCollocates(svg);
        appendCenter(svg);
        appendLegend(svg);
        svg.append("</svg>");
        return svg.toString();
    }

    private void appendStyle(StringBuilder svg) {
        svg.append("  <style>\n");
        svg.append("    .background { fill: #fafafa; }\n");
        svg.append(String.format("    .guide-circle { fill: none; stroke: #ddd; stroke-width: %s; }\n", fmt(GUIDE_STROKE_WIDTH * scale)));
        svg.append(String.format("    .connector { stroke: #888; stroke-width: %s; opacity: 0.4; }\n", fmt(CONNECTOR_STROKE_WIDTH * scale)));
        svg.append(String.format("    .center-circle { fill: #2C3E50; stroke: white; stroke-width: %s; }\n", fmt(CENTER_STROKE_WIDTH * scale)));
        svg.append(String.format("    .collocate-circle { stroke: white; stroke-width: %s; opacity: 0.9; }\n", fmt(COLLOCATE_STROKE_WIDTH * scale)));
        svg.append(String.format("    .label { font-family: Arial, sans-serif; font-size: %spx; fill: #333; }\n", fmt(Math.max(12.0, LABEL_FONT_SIZE * scale))));
        // no font-size here: a style rule would override the per-label size set by appendCenter
        svg.append("    .center-label { font-family: Arial, sans-serif; font-weight: bold; fill: white; }\n");
        svg.append(String.format("    .title { font-family: Arial, sans-serif; font-size: %spx; font-weight: bold; fill: #222; }\n", fmt(Math.max(14.0, TITLE_FONT_SIZE * scale))));
        svg.append(String.format("    .subtitle { font-family: Arial, sans-serif; font-size: %spx; fill: #666; }\n", fmt(Math.max(11.0, SUBTITLE_FONT_SIZE * scale))));
        svg.append(String.format("    .legend-text { font-family: Arial, sans-serif; font-size: %spx; fill: #555; }\n", fmt(Math.max(11.0, SUBTITLE_FONT_SIZE * scale))));
        svg.append("  </style>\n");
    }

    private void appendHeader(StringBuilder svg) {
        if (headerHeight == 0) return;
        double x = HEADER_PADDING * scale;
        double y = HEADER_PADDING * scale;
        svg.append("  <g id=\"header\">\n");
        if (!labels.title().isEmpty()) {
            y += TITLE_BAND * scale * 0.75;
            svg.append(String.format("    <text class=\"title\" x=\"%s\" y=\"%s\">%s</text>\n", fmt(x), fmt(y), escapeXml(labels.title())));
            y += TITLE_BAND * scale * 0.25;
        }
        if (!labels.subtitle().isEmpty()) {
            y += SUBTITLE_BAND * scale * 0.75;
            svg.append(String.format("    <text class=\"subtitle\" x=\"%s\" y=\"%s\">%s</text>\n", fmt(x), fmt(y), escapeXml(labels.subtitle())));
        }
        svg.append("  </g>\n");
    }

    /** Guide circles at the innermost and outermost orbits and halfway between. */
    private void appendGuides(StringBuilder svg) {
        if (collocates.isEmpty()) return;
        svg.append("  <g id=\"guides\">\n");
        for (double r : new double[]{innerOrbit, (innerOrbit + outerOrbit) / 2, outerOrbit}) {
            svg.append(String.format("    <circle class=\"guide-circle\" cx=\"%s\" cy=\"%s\" r=\"%s\"/>\n",
                    fmt(centerX), fmt(centerY), fmt(r)));
        }
        svg.append("  </g>\n");
    }

    private void appendCollocates(StringBuilder svg) {
        svg.append("  <g id=\"connectors\">\n");
        for (Collocate c : collocates) {
            svg.append(String.format("    <line class=\"connector\" x1=\"%s\" y1=\"%s\" x2=\"%s\" y2=\"%s\"/>\n",
                    fmt(centerX), fmt(centerY), fmt(c.x), fmt(c.y)));
            svg.append(String.format("    <circle class=\"collocate-circle\" cx=\"%s\" cy=\"%s\" r=\"%s\" fill=\"%s\"/>\n",
                    fmt(c.x), fmt(c.y), fmt(c.radius), color(c)));
            double labelY = c.y < centerY ? c.y - c.radius - LABEL_ABOVE_OFFSET * scale
                                          : c.y + c.radius + LABEL_BELOW_OFFSET * scale;
            svg.append(String.format("    <text class=\"label\" x=\"%s\" y=\"%s\" text-anchor=\"middle\">%s</text>\n",
                    fmt(c.x), fmt(labelY), escapeXml(c.word)));
        }
        svg.append("  </g>\n");
    }

    /**
     * The centre word, wrapped at the middle space when long and shrunk until its longest
     * line fits inside the centre circle.
     */
    private void appendCenter(StringBuilder svg) {
        double radius = CENTER_CIRCLE_RADIUS * scale;
        List<String> lines = centerLines(centerWord == null ? "" : centerWord);
        int longest = lines.stream().mapToInt(String::length).max().orElse(1);
        double fitting = (2 * radius * CENTER_TEXT_FILL) / (Math.max(1, longest) * CHAR_WIDTH_EM);
        double size = Math.max(MIN_CENTER_FONT_SIZE, Math.min(Math.max(15.0, CENTER_FONT_SIZE * scale), fitting));

        svg.append("  <g id=\"center\">\n");
        svg.append(String.format("    <circle class=\"center-circle\" cx=\"%s\" cy=\"%s\" r=\"%s\"/>\n",
                fmt(centerX), fmt(centerY), fmt(radius)));
        if (lines.size() == 1) {
            svg.append(String.format("    <text class=\"center-label\" x=\"%s\" y=\"%s\" font-size=\"%s\" text-anchor=\"middle\" dominant-baseline=\"middle\">%s</text>\n",
                    fmt(centerX), fmt(centerY), fmt(size), escapeXml(lines.get(0))));
        } else {
            svg.append(String.format("    <text class=\"center-label\" x=\"%s\" y=\"%s\" font-size=\"%s\" text-anchor=\"middle\" dominant-baseline=\"middle\">",
                    fmt(centerX), fmt(centerY), fmt(size)));
            double lineHeight = size * 1.15;
            svg.append(String.format("<tspan x=\"%s\" y=\"%s\">%s</tspan>", fmt(centerX), fmt(centerY - lineHeight / 2), escapeXml(lines.get(0))));
            svg.append(String.format("<tspan x=\"%s\" y=\"%s\">%s</tspan>", fmt(centerX), fmt(centerY + lineHeight / 2), escapeXml(lines.get(1))));
            svg.append("</text>\n");
        }
        svg.append("  </g>\n");
    }

    /** One line, or two split at the space nearest the middle when the label is long. */
    private static List<String> centerLines(String label) {
        if (label.length() <= WRAP_CENTER_AFTER || label.indexOf(' ') < 0) return List.of(label);
        int middle = label.length() / 2;
        int best = -1;
        for (int i = label.indexOf(' '); i >= 0; i = label.indexOf(' ', i + 1)) {
            if (best < 0 || Math.abs(i - middle) < Math.abs(best - middle)) best = i;
        }
        return List.of(label.substring(0, best).trim(), label.substring(best + 1).trim());
    }

    /**
     * Default mode: a small and a large circle with the measure and its range. Signed mode: the
     * two colours with their labels, then the measure and the range of its absolute values.
     */
    private void appendLegend(StringBuilder svg) {
        if (collocates.isEmpty()) return;
        double y = height - footerHeight / 2.0;
        double x = HEADER_PADDING * scale;
        double dot = MIN_COLLOCATE_RADIUS * scale;
        String range = fmt(minAbs) + "–" + fmt(maxAbs);
        svg.append(String.format("  <g id=\"legend\" transform=\"translate(0, %s)\">\n", fmt(y)));
        if (signed) {
            x = legendEntry(svg, x, dot, POSITIVE_COLOR, labels.positiveLabel());
            x = legendEntry(svg, x, dot, NEGATIVE_COLOR, labels.negativeLabel());
            svg.append(String.format("    <text class=\"legend-text\" x=\"%s\" y=\"0\" dominant-baseline=\"middle\">%s</text>\n",
                    fmt(x), escapeXml("larger and nearer the centre: greater |" + labels.scoreLabel() + "| (" + range + ")")));
        } else {
            double small = MIN_COLLOCATE_RADIUS * scale;
            double large = MAX_COLLOCATE_RADIUS * scale * 0.75;
            svg.append(String.format("    <circle cx=\"%s\" cy=\"0\" r=\"%s\" fill=\"%s\"/>\n", fmt(x + small), fmt(small), rgb(LIGHT_BLUE)));
            double largeX = x + 2 * small + 6 * scale + large;
            svg.append(String.format("    <circle cx=\"%s\" cy=\"0\" r=\"%s\" fill=\"%s\"/>\n", fmt(largeX), fmt(large), rgb(DARK_BLUE)));
            svg.append(String.format("    <text class=\"legend-text\" x=\"%s\" y=\"0\" dominant-baseline=\"middle\">%s</text>\n",
                    fmt(largeX + large + 8 * scale),
                    escapeXml("larger, darker and nearer the centre: higher " + labels.scoreLabel() + " (" + range + ")")));
        }
        svg.append("  </g>\n");
    }

    /** Draws one coloured dot with its label and returns the x where the next entry starts. */
    private double legendEntry(StringBuilder svg, double x, double dot, String color, String text) {
        svg.append(String.format("    <circle cx=\"%s\" cy=\"0\" r=\"%s\" fill=\"%s\"/>\n", fmt(x + dot), fmt(dot), color));
        double textX = x + 2 * dot + 6 * scale;
        svg.append(String.format("    <text class=\"legend-text\" x=\"%s\" y=\"0\" dominant-baseline=\"middle\">%s</text>\n",
                fmt(textX), escapeXml(text)));
        return textX + (text.length() * LEGEND_CHAR_WIDTH + 24) * scale;
    }

    private String color(Collocate c) {
        if (signed) {
            if (c.score > 0) return POSITIVE_COLOR;
            if (c.score < 0) return NEGATIVE_COLOR;
            return NEUTRAL_COLOR;
        }
        int[] mixed = new int[3];
        for (int i = 0; i < 3; i++) {
            mixed[i] = (int) Math.round(LIGHT_BLUE[i] + c.strength * (DARK_BLUE[i] - LIGHT_BLUE[i]));
        }
        return rgb(mixed);
    }

    private static String rgb(int[] c) {
        return String.format("rgb(%d,%d,%d)", c[0], c[1], c[2]);
    }

    private static String fmt(double value) {
        return String.format(Locale.US, "%.2f", value);
    }

    private static String escapeXml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }
}
