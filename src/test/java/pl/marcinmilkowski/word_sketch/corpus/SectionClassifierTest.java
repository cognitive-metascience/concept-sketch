package pl.marcinmilkowski.word_sketch.corpus;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("SectionClassifier")
class SectionClassifierTest {

    private static List<String> path(String joined) {
        return Arrays.stream(joined.split(">")).map(String::trim).toList();
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @DisplayName("a section keyword counts only at the start of a heading, after qualifiers such as General or Study 2")
    @CsvSource(delimiter = ';', value = {
            "Introduction ; intro",
            "Introduction > The Drift Model ; intro",
            "Background ; intro",
            "Materials and Methods ; methods",
            "Experiment 1 > Method > Participants ; methods",
            "Experiment 1 > Results ; results",
            "Results and Discussion ; results",
            "General Discussion ; discussion",
            "Discussion > Limitations ; discussion",
            "Conclusions ; conclusion",
            "Concluding Remarks ; conclusion",
            "Experiment 1 ; body",
            "The Free Energy Principle ; body",
            "Conflict of Interest Statement ; backmatter",
            "Author Contributions ; backmatter",
            "Data Availability Statement ; backmatter",
            "Funding ; backmatter",
            "Results of Experiment 1 ; results",
            "Study 2: Method ; methods",
            "Experiment 2 Results ; results",
            "Statistical Analyses ; methods",
            "Limitations and Future Directions ; discussion",
            "Strengths and Limitations ; discussion",
            "Emotion perception: from labeling unimodal stimuli to evaluating facial expressions ; body",
            "Controversial Findings ; body",
            "The Design of Everyday Things ; body",
            "Introduction > Sampling Bias in the Literature ; intro",
    })
    void classifiesByInnermostKnownTitle(String titles, String expected) {
        assertEquals(expected, SectionClassifier.classify(path(titles), ""));
    }

    @Test
    @DisplayName("JATS sec-type of the top-level section decides when no title is recognised")
    void secTypeFallback() {
        assertEquals("methods", SectionClassifier.classify(List.of("Study Design Overview", "Sample"), "methods"));
        assertEquals("methods", SectionClassifier.classify(List.of("What We Did"), "materials|methods"));
        assertEquals("body", SectionClassifier.classify(List.of("What We Did"), ""));
    }

    @Test
    @DisplayName("stand-alone back-matter headings are recognised whatever their wording")
    void backMatterHeadings() {
        for (String h : List.of("Acknowledgments", "Acknowledgements", "Footnotes", "Conflict of Interest",
                "Ethics Statement", "Publisher's Note", "Supplementary Material", "Notes", "Funding.")) {
            assertTrue(SectionClassifier.isBackMatterHeading(h), h);
        }
        assertFalse(SectionClassifier.isBackMatterHeading("Notes on Method"));
        assertTrue(SectionClassifier.isReferencesHeading("References"));
        assertTrue(SectionClassifier.isReferencesHeading("Bibliography"));
    }
}
