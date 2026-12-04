package pl.marcinmilkowski.word_sketch.utils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
    })
    void translatesNumericLabels(String input, String expected) {
        assertEquals(expected.trim(), BcqlLabels.toBlackLab(input.trim()));
    }
}
