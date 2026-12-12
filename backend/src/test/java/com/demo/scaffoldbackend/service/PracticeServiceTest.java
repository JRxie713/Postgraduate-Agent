package com.demo.scaffoldbackend.service;

import com.demo.scaffoldbackend.common.exception.BusinessException;
import com.demo.scaffoldbackend.dto.PracticeAnswerDTO;
import com.demo.scaffoldbackend.entity.*;
import com.demo.scaffoldbackend.mapper.*;
import com.demo.scaffoldbackend.service.impl.PracticeServiceImpl;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.ObjectMapper;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PracticeServiceTest {
    ExamQuestionMapper questions = mock(ExamQuestionMapper.class);
    QuestionContentMapper contents = mock(QuestionContentMapper.class);
    WrongQuestionMapper wrongs = mock(WrongQuestionMapper.class);
    PracticeRecordMapper records = mock(PracticeRecordMapper.class);
    StringRedisTemplate redis = mock(StringRedisTemplate.class, RETURNS_DEEP_STUBS);
    PracticeServiceImpl service = new PracticeServiceImpl(questions, contents, wrongs, records,
        new PracticeQuestionSupport(new ObjectMapper()), redis, new ObjectMapper());

    void question() {
        var q = new ExamQuestion(); q.setId(10); q.setContentId(20); q.setExamSubject("数学");
        var c = new QuestionContent(); c.setId(20); c.setRefAnswer("A"); c.setOptionInfo("A. 1|B. 2");
        when(questions.selectById(10)).thenReturn(q);
        when(contents.selectById(20)).thenReturn(c);
    }
    PracticeAnswerDTO answer(String text) {
        var dto = new PracticeAnswerDTO(); dto.setQuestionId(10); dto.setUserAnswer(text); return dto;
    }
    @Test void correctAnswerPersistsRecordWithoutAddingWrongQuestion() {
        question();
        var result = service.submitAnswer(7, answer(" A "));
        assertTrue(result.getCorrect()); assertFalse(result.getNewlyAdded());
        var captured = ArgumentCaptor.forClass(PracticeRecord.class);
        verify(records).insert(captured.capture());
        assertEquals(7, captured.getValue().getUserId());
        assertEquals("A", captured.getValue().getUserAnswer());
        assertTrue(captured.getValue().getIsCorrect());
        verify(wrongs, never()).insert(any(WrongQuestion.class));
    }
    @Test void correctOptionTextDoesNotCreateWrongQuestion() {
        question();
        when(contents.selectById(20)).thenReturn(new QuestionContent());
        var content = contents.selectById(20);
        content.setId(20); content.setRefAnswer("A"); content.setOptionInfo("A. 苹果|B. 香蕉");
        var result = service.submitAnswer(7, answer("苹果"));
        assertTrue(result.getCorrect()); assertFalse(result.getNewlyAdded());
        var captured = ArgumentCaptor.forClass(PracticeRecord.class);
        verify(records).insert(captured.capture());
        assertEquals("苹果", captured.getValue().getUserAnswer());
        assertTrue(captured.getValue().getIsCorrect());
        verify(wrongs, never()).insert(any(WrongQuestion.class));
    }
    @Test void wrongAnswerCreatesUnmasteredEntry() {
        question();
        var result = service.submitAnswer(7, answer("B"));
        assertFalse(result.getCorrect()); assertTrue(result.getNewlyAdded());
        var captured = ArgumentCaptor.forClass(WrongQuestion.class);
        verify(wrongs).insert(captured.capture());
        assertEquals(1, captured.getValue().getWrongCount());
        assertEquals("UNMASTERED", captured.getValue().getMasteryLevel());
        assertEquals(7, captured.getValue().getUserId());
    }
    @Test void repeatedMistakeUpdatesExistingEntry() {
        question();
        var wrong = new WrongQuestion(); wrong.setId(30); wrong.setWrongCount(2);
        wrong.setReviewCount(1); wrong.setMasteryLevel("MASTERED");
        when(wrongs.selectList(any())).thenReturn(List.of(wrong));
        service.submitAnswer(7, answer("B"));
        assertEquals(3, wrong.getWrongCount()); assertEquals(2, wrong.getReviewCount());
        assertEquals("UNMASTERED", wrong.getMasteryLevel());
        verify(wrongs).updateById(wrong);
        verify(wrongs, never()).insert(any(WrongQuestion.class));
    }
    @Test void emptyAnswerIsRejectedWithoutWrites() {
        assertEquals(400, assertThrows(BusinessException.class,
            () -> service.submitAnswer(7, answer(" "))).getCode());
        verifyNoInteractions(records, wrongs, questions);
    }
    @Test void missingQuestionIsRejectedWithoutWrites() {
        assertEquals(404, assertThrows(BusinessException.class,
            () -> service.submitAnswer(7, answer("A"))).getCode());
        verifyNoInteractions(records, wrongs);
    }
    @Test void anotherUsersRecordIsForbiddenEvenWhenCacheIsUnavailable() {
        var record = new PracticeRecord(); record.setUserId(8);
        when(records.selectById(1L)).thenReturn(record);
        when(redis.opsForValue()).thenThrow(new IllegalStateException("offline"));
        assertEquals(403, assertThrows(BusinessException.class,
            () -> service.recordDetail(7, 1L)).getCode());
        verifyNoInteractions(contents);
    }
    @Test void invalidPaginationIsRejected() {
        for (int[] p : new int[][]{{0,10},{1,0},{1,101}}) {
            assertEquals(400, assertThrows(BusinessException.class, () -> service.pageQuestions(
                7,p[0],p[1],null,null,null,null,null)).getCode());
        }
        verifyNoInteractions(questions);
    }
}
