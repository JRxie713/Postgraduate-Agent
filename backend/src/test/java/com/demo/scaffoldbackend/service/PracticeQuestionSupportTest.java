package com.demo.scaffoldbackend.service;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class PracticeQuestionSupportTest {
    final PracticeQuestionSupport support = new PracticeQuestionSupport(new ObjectMapper());
    @Test void parsesJsonObjects() {
        var options = support.parseOptions("[{\"key\":\"a\",\"text\":\"选项一\"},{\"key\":\"B\",\"text\":\"选项二\"}]");
        assertEquals(2, options.size());
        assertEquals("A", options.get(0).getKey());
        assertEquals("选项二", options.get(1).getText());
    }
    @Test void parsesWrappedArrayAndStringOptions() {
        var options = support.parseOptions("{\"options\":[\"A. 苹果\",\"B. 香蕉\"]}");
        assertEquals(2, options.size());
        assertEquals("苹果", options.get(0).getText());
    }
    @Test void parsesTextDelimitersAndChinesePrefixes() {
        var options = support.parseOptions("A、苹果|B：香蕉\nC. 橙子；D. 葡萄");
        assertEquals(4, options.size());
        assertEquals("D", options.get(3).getKey());
    }
    @Test void blankOptionsAreEmpty() {
        assertTrue(support.parseOptions(null).isEmpty());
        assertTrue(support.parseOptions("  ").isEmpty());
    }
    @Test void choiceKeysIgnoreOrderCaseAndSpaces() {
        assertTrue(support.judge(" b a ", "AB", List.of()));
        assertFalse(support.judge("A", "AB", List.of()));
        assertFalse(support.judge("ABC", "AB", List.of()));
    }
    @Test void missingAnswersNeverPass() {
        assertFalse(support.judge(null, "A", List.of()));
        assertFalse(support.judge("A", "", List.of()));
    }
    @Test void englishWordsAreNotTreatedAsChoiceLetters() {
        assertFalse(support.judge("APPLE", "A", List.of()));
        assertTrue(support.judge(" Apple ", "apple", List.of()));
    }
    @Test void chineseOptionTextShouldMatchItsReferenceKey() {
        var options = support.parseOptions("A. 苹果|B. 香蕉");
        assertTrue(support.judge("苹果", "A", options), "Documented option-text submission must work");
        assertFalse(support.judge("香蕉", "A", options));
    }
    @Test void englishOptionTextIgnoresCaseAndSpaces() {
        var options = support.parseOptions("A. Red Apple|B. Yellow Banana");
        assertTrue(support.judge(" red apple ", "a", options));
        assertFalse(support.judge("yellow banana", "A", options));
    }
    @Test void oneOptionTextCannotSatisfyMultipleChoiceAnswer() {
        var options = support.parseOptions("A. 苹果|B. 香蕉|C. 橙子");
        assertFalse(support.judge("苹果", "AB", options));
        assertFalse(support.judge("香蕉", "AB", options));
        assertFalse(support.judge("橙子", "AB", options));
        assertTrue(support.judge("BA", "AB", options));
        assertFalse(support.judge("A", "AB", options));
        assertFalse(support.judge("ABC", "AB", options));
    }
    @Test void textWithoutMatchingOptionsIsRejected() {
        assertFalse(support.judge("苹果", "A", null));
        assertFalse(support.judge("苹果", "A", List.of()));
        assertFalse(support.judge("梨", "A", support.parseOptions("A. 苹果|B. 香蕉")));
    }
}
