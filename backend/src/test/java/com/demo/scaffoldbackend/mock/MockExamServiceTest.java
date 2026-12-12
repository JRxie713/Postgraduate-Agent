package com.demo.scaffoldbackend.mock;

import com.demo.scaffoldbackend.common.exception.BusinessException;
import com.demo.scaffoldbackend.mapper.*;
import com.demo.scaffoldbackend.mock.dto.*;
import com.demo.scaffoldbackend.mock.entity.*;
import com.demo.scaffoldbackend.mock.service.*;
import org.junit.jupiter.api.*;
import tools.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MockExamServiceTest {
    MockPaperMapper papers = mock(MockPaperMapper.class);
    MockQuestionSnapshotMapper questions = mock(MockQuestionSnapshotMapper.class);
    MockSubjectiveGradeMapper grades = mock(MockSubjectiveGradeMapper.class);
    MockExamRecordMapper exams = mock(MockExamRecordMapper.class);
    MockAnswerRecordMapper answers = mock(MockAnswerRecordMapper.class);
    AiGradingService ai = mock(AiGradingService.class);
    MockExamService service = new MockExamService(papers, questions, grades, exams, answers,
        mock(MockFileService.class), ai, new ObjectMapper());
    MockExamRecord exam;
    MockPaper paper;
    @BeforeEach void setup() {
        exam = new MockExamRecord(); exam.setId(1); exam.setUserId(7); exam.setPaperId(2);
        exam.setExamStatus("ONGOING"); exam.setStartTime(LocalDateTime.now().minusMinutes(1));
        paper = new MockPaper(); paper.setId(2); paper.setStatus("ENABLED");
        paper.setDurationMinutes(60); paper.setTotalScore(5.0);
        when(exams.selectById(1)).thenReturn(exam);
        when(papers.selectById(2)).thenReturn(paper);
    }
    MockStartDTO startDto() { var d = new MockStartDTO(); d.setPaperId(2); return d; }
    @Test void missingPaperSelectionIsRejected() {
        assertEquals(400, assertThrows(BusinessException.class, () -> service.start(null,7)).getCode());
    }
    @Test void disabledPaperCannotStart() {
        paper.setStatus("DISABLED");
        assertEquals(409, assertThrows(BusinessException.class, () -> service.start(startDto(),7)).getCode());
        verify(exams, never()).insert(any(MockExamRecord.class));
    }
    @Test void emptyPaperCannotStart() {
        assertEquals(409, assertThrows(BusinessException.class, () -> service.start(startDto(),7)).getCode());
    }
    @Test void anotherUserCannotReadReport() {
        assertEquals(403, assertThrows(BusinessException.class, () -> service.report(1,8)).getCode());
    }
    @Test void ongoingExamHasNoReport() {
        assertEquals(409, assertThrows(BusinessException.class, () -> service.report(1,7)).getCode());
    }
    @Test void submittedExamCannotSaveMoreAnswers() {
        exam.setExamStatus("SUBMITTED");
        assertEquals(409, assertThrows(BusinessException.class, () -> service.saveAnswer(1,new MockAnswerDTO(),7)).getCode());
        verifyNoInteractions(answers);
    }
    @Test void questionFromDifferentPaperCannotBeSaved() {
        var q = new MockQuestionSnapshot(); q.setId(3); q.setPaperId(99);
        when(questions.selectById(3)).thenReturn(q);
        var dto = new MockAnswerDTO(); dto.setQuestionId(3); dto.setUserAnswer("A");
        assertEquals(404, assertThrows(BusinessException.class, () -> service.saveAnswer(1,dto,7)).getCode());
        verifyNoInteractions(answers);
    }
    @Test void objectiveSubmissionScoresAndRepeatedSubmissionDoesNotRegrade() {
        var q = new MockQuestionSnapshot(); q.setId(3); q.setPaperId(2); q.setQType("SINGLE");
        q.setScore(5.0); q.setReferenceAnswer("A"); q.setQuestionNo(1);
        var a = new MockAnswerRecord(); a.setId(4); a.setMockExamId(1); a.setQuestionId(3); a.setUserAnswer("a");
        when(questions.selectList(any())).thenReturn(List.of(q));
        when(answers.selectList(any())).thenReturn(List.of(a));
        var report = service.submit(1,7);
        assertEquals(5.0, report.getScore()); assertEquals(100.0, report.getObjectiveAccuracy());
        assertEquals("SUBMITTED", exam.getExamStatus()); assertTrue(a.getIsCorrect());
        assertEquals(5.0, service.submit(1,7).getScore());
        verify(exams, times(1)).updateById(exam);
        verify(answers, times(1)).updateById(a);
        verifyNoInteractions(ai);
    }
}
