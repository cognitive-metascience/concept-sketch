package pl.marcinmilkowski.word_sketch.utils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("BcqlLabels")
class BcqlLabelsTest {

    @ParameterizedTest(name = "{0}  ->  {1}")
    @CsvSource(delimiter = '|', value = {
            // grammar convention: 1 = headword, 2 = collocate
            "1:[xpos=\"NN.*\"] 2:[xpos=\"JJ.*\"]          | head:[xpos=\"NN.*\"] coll:[xpos=\"JJ.*\"]",
            "1:[lemma=\"serve\"] -obl-> 2:[]              | head:[lemma=\"serve\"] -obl-> coll:[]",
            "2:[] -nsubj-> 1:[] ; -cop-> []                | coll:[] -nsubj-> head:[] ; -cop-> []",
            "1:\"theory\" 2:_                              | head:\"theory\" coll:_",
            "(1:[lemma=\"a\"] 2:[])                        | (head:[lemma=\"a\"] coll:[])",
            // digits elsewhere are left alone
            "[word=\"1:[\"] 2:[]                           | [word=\"1:[\"] coll:[]",
            "[word=\"12:[x\"]                              | [word=\"12:[x\"]",
            "[lemma=\"x\"]{1,2} 2:[]                       | [lemma=\"x\"]{1,2} coll:[]",
            "A:[lemma=\"x\"] -obl-> B:[]                   | A:[lemma=\"x\"] -obl-> B:[]",
            "3:[]                                          | 3:[]",
            "12:[]                                         | 12:[]",
    })
    void translatesNumericLabels(String input, String expected) {
        assertEquals(expected.trim(), BcqlLabels.toBlackLab(input.trim()));
    }

    @ParameterizedTest(name = "hasCollocate({0}) = {1}")
    @CsvSource(delimiter = '|', value = {
            "1:[lemma=\"x\"] 2:[]                | true",
            "1:[lemma=\"x\"] -obl-> 2:[]         | true",
            "1:\"x\" 2:\"y\"                     | true",
            "1:[] 2:_                            | true",
            "1:[] (2:[] [])                      | true",
            "1:[lemma=\"x\"]                     | false",
            "12:[]                               | false",
            "[word=\"2:[\"]                      | false",
            "1:[word=\"a 2:[b\"]                 | false",
            "A:[] 3:[]                           | false",
    })
    void detectsCollocateLabel(String input, boolean expected) {
        assertEquals(expected, BcqlLabels.hasCollocate(input.trim()));
    }

    @org.junit.jupiter.api.Test
    void hasCollocateNullAndEmpty() {
        assertFalse(BcqlLabels.hasCollocate(null));
        assertFalse(BcqlLabels.hasCollocate(""));
        assertTrue(BcqlLabels.hasCollocate("2:[]"));
    }
}
