package pl.marcinmilkowski.word_sketch.viz;

import org.junit.jupiter.api.Test;
import pl.marcinmilkowski.word_sketch.viz.RadialPlot;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class RadialPlotTest {

    @Test
    void renderFromItems_returnsNonEmptyStringContainingSvgTag() {
        List<RadialPlot.Item> items = List.of(
                new RadialPlot.Item("good", 8.5),
                new RadialPlot.Item("bad", 3.2));
        String svg = RadialPlot.renderFromItems("theory", items, 800, 600, null);
        assertNotNull(svg);
        assertFalse(svg.isEmpty(), "SVG output must not be empty");
        assertTrue(svg.contains("<svg"), "Output must contain <svg element");
    }

    @Test
    void renderFromItems_containsCenterWordInOutput() {
        List<RadialPlot.Item> items = List.of(new RadialPlot.Item("relevant", 7.0));
        String svg = RadialPlot.renderFromItems("concept", items, 400, 400, null);
        assertTrue(svg.contains("concept"), "SVG must mention the center word");
    }

    @Test
    void renderFromItems_emptyItemsStillProducesSvg() {
        String svg = RadialPlot.renderFromItems("word", List.of(), 800, 600, null);
        assertTrue(svg.contains("<svg"), "Empty-item radial must still produce an SVG");
    }

    @Test
    void renderFromItems_signedModeProducesLegend() {
        List<RadialPlot.Item> items = List.of(
                new RadialPlot.Item("positive", 5.0),
                new RadialPlot.Item("negative", -3.0));
        String svg = RadialPlot.renderFromItems("word", items, 800, 600, "signed");
        assertTrue(svg.contains("<svg"), "Signed mode must produce SVG");
        assertTrue(svg.contains("legend"), "Signed mode must include a legend group");
    }

    @Test
    void renderFromItems_closingTagPresent() {
        List<RadialPlot.Item> items = List.of(new RadialPlot.Item("test", 5.0));
        String svg = RadialPlot.renderFromItems("word", items, 800, 600, null);
        assertTrue(svg.trim().endsWith("</svg>"), "SVG must end with </svg>");
    }

    private static final Pattern CIRCLE = Pattern.compile(
            "<circle class=\"collocate-circle\" cx=\"([\\d.-]+)\" cy=\"([\\d.-]+)\" r=\"([\\d.]+)\"");

    /** cx, cy and r of every collocate circle, strongest first. */
    private static List<double[]> circles(String svg) {
        List<double[]> out = new ArrayList<>();
        Matcher m = CIRCLE.matcher(svg);
        while (m.find()) {
            out.add(new double[]{Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)), Double.parseDouble(m.group(3))});
        }
        return out;
    }

    private static List<RadialPlot.Item> descending(int n) {
        List<RadialPlot.Item> items = new ArrayList<>();
        for (int i = 0; i < n; i++) items.add(new RadialPlot.Item("w" + i, 10.0 - i * 0.2));
        return items;
    }

    @Test
    void circleSizeFollowsTheScoreRangeSoThatStrongerCollocatesAreLarger() {
        List<RadialPlot.Item> items = List.of(new RadialPlot.Item("significant", 5.2),
                new RadialPlot.Item("able", 3.9), new RadialPlot.Item("valid", 2.1));
        List<double[]> c = circles(RadialPlot.renderFromItems("model", items, 840, 560, null));
        assertEquals(3, c.size());
        assertTrue(c.get(0)[2] > c.get(1)[2] && c.get(1)[2] > c.get(2)[2], "radii must fall with the score");
        assertTrue(c.get(0)[2] >= 1.5 * c.get(2)[2], "the range of sizes must be visible");
    }

    @Test
    void unsignedPlotHasAScoreLegendAndNoComparisonLegend() {
        RadialPlot.Labels labels = RadialPlot.Labels.none().withScoreLabel("logDice");
        String svg = new RadialPlot("model", List.of(new RadialPlot.Item("significant", 5.2),
                new RadialPlot.Item("valid", 2.1)), 840, 560, null, labels).toSVG();
        assertFalse(svg.contains("A&gt;B") || svg.contains("Positive") || svg.contains("Negative"));
        assertTrue(svg.contains("logDice"));
        assertTrue(svg.contains("2.10") && svg.contains("5.20"), "legend shows the score range");
    }

    @Test
    void signedLegendUsesTheGivenLabels() {
        RadialPlot.Labels labels = RadialPlot.Labels.none()
                .withSignLabels("more with theory", "more with model");
        String svg = new RadialPlot("theory − model", List.of(new RadialPlot.Item("true", 2.0),
                new RadialPlot.Item("fit", -3.0)), 840, 560, "signed", labels).toSVG();
        assertTrue(svg.contains("more with theory") && svg.contains("more with model"));
        assertFalse(svg.contains("A&gt;B"));
        assertTrue(svg.contains("rgb(215,25,28)"), "negative items stay red");
    }

    @Test
    void signedLegendDefaultsToPlainWording() {
        String svg = RadialPlot.renderFromItems("w", List.of(new RadialPlot.Item("a", 1.0),
                new RadialPlot.Item("b", -1.0)), 840, 560, "signed");
        assertTrue(svg.contains("positive") && svg.contains("negative"));
        assertFalse(svg.contains("A&gt;B"));
    }

    @Test
    void titleAndSubtitleAreDrawnAndEscaped() {
        RadialPlot.Labels labels = RadialPlot.Labels.none().withTitle("model • Adjectives <predicative>")
                .withSubtitle("Frontiers in Psychology");
        String svg = new RadialPlot("model", descending(3), 840, 560, null, labels).toSVG();
        assertTrue(svg.contains("model • Adjectives &lt;predicative&gt;"));
        assertTrue(svg.contains("Frontiers in Psychology"));
    }

    @Test
    void fortyItemsAreKeptAndAllFitOnTheCanvas() {
        String svg = new RadialPlot("model", descending(40), 840, 560, null,
                RadialPlot.Labels.none().withTitle("t").withSubtitle("s")).toSVG();
        List<double[]> c = circles(svg);
        assertEquals(40, c.size());
        for (double[] k : c) {
            assertTrue(k[0] - k[2] >= 0 && k[0] + k[2] <= 840, "x inside canvas");
            assertTrue(k[1] - k[2] >= 60 && k[1] + k[2] <= 560 - 40, "y clear of the title and legend bands");
        }
    }

    @Test
    void longCentreLabelIsWrappedAndShrunkToFitTheCentreCircle() {
        String svg = RadialPlot.renderFromItems("theory − model", descending(5), 840, 560, "signed");
        Matcher m = Pattern.compile("class=\"center-label\"[^>]*font-size=\"([\\d.]+)\"").matcher(svg);
        assertTrue(m.find(), "centre label has an explicit font size");
        double size = Double.parseDouble(m.group(1));
        assertTrue(svg.contains(">theory</tspan>") && svg.contains(">− model</tspan>"), "wrapped at the middle space");
        assertTrue(7 * 0.6 * size <= 2 * 52 * 0.85, "longest line fits inside the circle");
    }

    @Test
    void shortCentreLabelStaysOnOneLineAtFullSize() {
        String svg = RadialPlot.renderFromItems("model", descending(5), 840, 560, null);
        assertFalse(svg.contains("<tspan"));
        assertTrue(svg.contains("font-size=\"16.00\""));
    }
}
