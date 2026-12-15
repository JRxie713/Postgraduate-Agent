package com.demo.scaffoldbackend.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.isA;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.demo.scaffoldbackend.common.exception.BusinessException;
import com.demo.scaffoldbackend.common.result.PageResult;
import com.demo.scaffoldbackend.entity.ExamQuestion;
import com.demo.scaffoldbackend.entity.PracticeRecord;
import com.demo.scaffoldbackend.entity.QuestionContent;
import com.demo.scaffoldbackend.entity.WrongQuestion;
import com.demo.scaffoldbackend.mapper.ExamQuestionMapper;
import com.demo.scaffoldbackend.mapper.PracticeRecordMapper;
import com.demo.scaffoldbackend.mapper.QuestionContentMapper;
import com.demo.scaffoldbackend.mapper.WrongQuestionMapper;
import com.demo.scaffoldbackend.service.PracticeQuestionSupport;
import com.demo.scaffoldbackend.vo.QuestionOptionVO;
import com.demo.scaffoldbackend.vo.WrongBookQuestionVO;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.JsonSetter.Value;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.UnaryOperator;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.StreamWriteFeature;
import tools.jackson.core.json.JsonReadFeature;
import tools.jackson.core.json.JsonWriteFeature;
import tools.jackson.core.util.DefaultPrettyPrinter;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.InjectableValues;
import tools.jackson.databind.InjectableValues.Std;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.cfg.DatatypeFeature;
import tools.jackson.databind.cfg.DeserializationContexts;
import tools.jackson.databind.cfg.DeserializationContexts.DefaultImpl;
import tools.jackson.databind.cfg.DeserializerFactoryConfig;
import tools.jackson.databind.cfg.SerializationContexts;
import tools.jackson.databind.deser.BeanDeserializerFactory;
import tools.jackson.databind.introspect.BasicClassIntrospector;
import tools.jackson.databind.introspect.DefaultAccessorNamingStrategy;
import tools.jackson.databind.introspect.DefaultAccessorNamingStrategy.Provider;
import tools.jackson.databind.introspect.MixInHandler;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.json.JsonMapper.Builder;
import tools.jackson.databind.jsontype.TypeResolverProvider;
import tools.jackson.databind.jsontype.impl.StdSubtypeResolver;
import tools.jackson.databind.ser.std.SimpleFilterProvider;
import tools.jackson.databind.type.TypeFactory;

@ContextConfiguration(classes = {WrongBookServiceImpl.class})
@ExtendWith(SpringExtension.class)
class WrongBookServiceImplDiffblueTest {
    @MockitoBean
    private ExamQuestionMapper examQuestionMapper;

    @MockitoBean
    private PracticeQuestionSupport practiceQuestionSupport;

    @MockitoBean
    private PracticeRecordMapper practiceRecordMapper;

    @MockitoBean
    private QuestionContentMapper questionContentMapper;

    @Autowired
    private WrongBookServiceImpl wrongBookServiceImpl;

    @MockitoBean
    private WrongQuestionMapper wrongQuestionMapper;

    /**
     * Test {@link WrongBookServiceImpl#pageWrongQuestions(Integer, int, int, String, String,
     * String)}.
     *
     * <p>Method under test: {@link WrongBookServiceImpl#pageWrongQuestions(Integer, int, int, String,
     * String, String)}
     */
    @Test
    @DisplayName("Test pageWrongQuestions(Integer, int, int, String, String, String)")
    @Tag("MaintainedByDiffblue")
    void testPageWrongQuestions() {
        // Arrange
        when(examQuestionMapper.selectList(Mockito.<Wrapper<ExamQuestion>>any()))
                .thenThrow(new BusinessException(1, "An error occurred"));

        // Act and Assert
        assertThrows(
                BusinessException.class,
                () ->
                        wrongBookServiceImpl.pageWrongQuestions(
                                1, 1, 3, "Hello from the Dreaming Spires", "Knowledge Point", "Mastery Level"));
        verify(examQuestionMapper).selectList(isA(Wrapper.class));
    }

    /**
     * Test {@link WrongBookServiceImpl#pageWrongQuestions(Integer, int, int, String, String,
     * String)}.
     *
     * <ul>
     *   <li>Given {@link Page} {@link Page#getRecords()} return {@link ArrayList#ArrayList()}.
     *   <li>Then return Page is three.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#pageWrongQuestions(Integer, int, int, String,
     * String, String)}
     */
    @Test
    @DisplayName(
            "Test pageWrongQuestions(Integer, int, int, String, String, String); given Page getRecords() return ArrayList(); then return Page is three")
    @Tag("MaintainedByDiffblue")
    void testPageWrongQuestions_givenPageGetRecordsReturnArrayList_thenReturnPageIsThree() {
        // Arrange
        Page<WrongQuestion> page = mock(Page.class);
        when(page.getRecords()).thenReturn(new ArrayList<>());
        when(page.getTotal()).thenReturn(1L);

        WrongQuestionMapper wrongQuestionMapper = mock(WrongQuestionMapper.class);
        when(wrongQuestionMapper.selectPage(
                Mockito.<IPage<WrongQuestion>>any(), Mockito.<Wrapper<WrongQuestion>>any()))
                .thenReturn(page);

        ExamQuestion examQuestion = new ExamQuestion();
        examQuestion.setChapter("Chapter");
        examQuestion.setContentId(1);
        examQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        examQuestion.setDifficulty("Difficulty");
        examQuestion.setExamSubject("Hello from the Dreaming Spires");
        examQuestion.setId(1);
        examQuestion.setKnowledgePoint("Knowledge Point");
        examQuestion.setPaperId(1);
        examQuestion.setQType("Q Type");
        examQuestion.setScore(10.0d);
        examQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());

        ArrayList<ExamQuestion> examQuestionList = new ArrayList<>();
        examQuestionList.add(examQuestion);

        ExamQuestionMapper examQuestionMapper = mock(ExamQuestionMapper.class);
        when(examQuestionMapper.selectList(Mockito.<Wrapper<ExamQuestion>>any()))
                .thenReturn(examQuestionList);

        UnaryOperator<Value> handler = mock(UnaryOperator.class);
        when(handler.apply(Mockito.<Value>any())).thenReturn(Value.empty());

        Builder builderResult = JsonMapper.builder();

        Builder accessorNamingResult = builderResult.accessorNaming(new Provider());

        Builder changeDefaultNullHandlingResult =
                accessorNamingResult
                        .classIntrospector(new BasicClassIntrospector())
                        .changeDefaultNullHandling(handler);

        DatatypeFeature feature = mock(DatatypeFeature.class);
        when(feature.getMask()).thenReturn(1);
        when(feature.featureIndex()).thenReturn(1);

        Builder defaultAttributesResult =
                changeDefaultNullHandlingResult.configure(feature, true).defaultAttributes(null);
        Class<Object> view = Object.class;

        Builder defaultDeserializationViewResult =
                defaultAttributesResult.defaultDeserializationView(view);

        Builder defaultPrettyPrinterResult =
                defaultDeserializationViewResult.defaultPrettyPrinter(new DefaultPrettyPrinter());
        Class<Object> view2 = Object.class;

        Builder configureResult =
                defaultPrettyPrinterResult
                        .defaultSerializationView(view2)
                        .configure(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS, true);

        Builder deserializationContextsResult =
                configureResult.deserializationContexts(new DefaultImpl());

        Builder deserializerFactoryResult =
                deserializationContextsResult.deserializerFactory(
                        new BeanDeserializerFactory(new DeserializerFactoryConfig()));

        Builder configureResult2 =
                deserializerFactoryResult
                        .filterProvider(new SimpleFilterProvider())
                        .configure(JsonReadFeature.ALLOW_JAVA_COMMENTS, true)
                        .configure(JsonWriteFeature.QUOTE_PROPERTY_NAMES, true);

        Builder configureResult3 =
                configureResult2.injectableValues(new Std()).configure(MapperFeature.USE_ANNOTATIONS, true);

        Builder mixInHandlerResult = configureResult3.mixInHandler(new MixInHandler(null));

        Builder configureResult4 =
                mixInHandlerResult.configure(SerializationFeature.WRAP_ROOT_VALUE, true);

        Builder configureResult5 =
                configureResult4
                        .serializationContexts(new SerializationContexts.DefaultImpl())
                        .serializerFactory(null)
                        .configure(StreamReadFeature.AUTO_CLOSE_SOURCE, true)
                        .configure(StreamWriteFeature.AUTO_CLOSE_CONTENT, true);

        Builder subtypeResolverResult = configureResult5.subtypeResolver(new StdSubtypeResolver());
        JsonMapper objectMapper =
                subtypeResolverResult.typeFactory(TypeFactory.createDefaultInstance())
                        .build();
        PracticeQuestionSupport questionSupport = new PracticeQuestionSupport(objectMapper);

        WrongBookServiceImpl wrongBookServiceImpl =
                new WrongBookServiceImpl(
                        wrongQuestionMapper,
                        examQuestionMapper,
                        mock(QuestionContentMapper.class),
                        mock(PracticeRecordMapper.class),
                        questionSupport);

        // Act
        PageResult<WrongBookQuestionVO> actualPageWrongQuestionsResult =
                wrongBookServiceImpl.pageWrongQuestions(
                        1, 3, 3, "Hello from the Dreaming Spires", "Knowledge Point", "Mastery Level");

        // Assert
        verify(examQuestionMapper).selectList(isA(Wrapper.class));
        verify(wrongQuestionMapper).selectPage(isA(IPage.class), isA(Wrapper.class));
        verify(page).getRecords();
        verify(page).getTotal();
        verify(handler).apply(isA(Value.class));
        verify(feature).getMask();
        verify(feature).featureIndex();
        assertEquals(1L, actualPageWrongQuestionsResult.getTotal());
        assertEquals(3, actualPageWrongQuestionsResult.getPage());
        assertEquals(3, actualPageWrongQuestionsResult.getSize());
        assertTrue(actualPageWrongQuestionsResult.getRecords().isEmpty());
    }

    /**
     * Test {@link WrongBookServiceImpl#pageWrongQuestions(Integer, int, int, String, String,
     * String)}.
     *
     * <ul>
     *   <li>Given {@link Page} {@link Page#getRecords()} return {@link ArrayList#ArrayList()}.
     *   <li>Then return Total is one.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#pageWrongQuestions(Integer, int, int, String,
     * String, String)}
     */
    @Test
    @DisplayName(
            "Test pageWrongQuestions(Integer, int, int, String, String, String); given Page getRecords() return ArrayList(); then return Total is one")
    @Tag("MaintainedByDiffblue")
    void testPageWrongQuestions_givenPageGetRecordsReturnArrayList_thenReturnTotalIsOne() {
        // Arrange
        Page<WrongQuestion> page = mock(Page.class);
        when(page.getRecords()).thenReturn(new ArrayList<>());
        when(page.getTotal()).thenReturn(1L);
        when(wrongQuestionMapper.selectPage(
                Mockito.<IPage<WrongQuestion>>any(), Mockito.<Wrapper<WrongQuestion>>any()))
                .thenReturn(page);

        ExamQuestion examQuestion = new ExamQuestion();
        examQuestion.setChapter("Chapter");
        examQuestion.setContentId(1);
        examQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        examQuestion.setDifficulty("Difficulty");
        examQuestion.setExamSubject("Hello from the Dreaming Spires");
        examQuestion.setId(1);
        examQuestion.setKnowledgePoint("Knowledge Point");
        examQuestion.setPaperId(1);
        examQuestion.setQType("Q Type");
        examQuestion.setScore(10.0d);
        examQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());

        ArrayList<ExamQuestion> examQuestionList = new ArrayList<>();
        examQuestionList.add(examQuestion);
        when(examQuestionMapper.selectList(Mockito.<Wrapper<ExamQuestion>>any()))
                .thenReturn(examQuestionList);

        // Act
        PageResult<WrongBookQuestionVO> actualPageWrongQuestionsResult =
                wrongBookServiceImpl.pageWrongQuestions(
                        1, 1, 3, "Hello from the Dreaming Spires", "Knowledge Point", "Mastery Level");

        // Assert
        verify(examQuestionMapper).selectList(isA(Wrapper.class));
        verify(wrongQuestionMapper).selectPage(isA(IPage.class), isA(Wrapper.class));
        verify(page).getRecords();
        verify(page).getTotal();
        assertEquals(1, actualPageWrongQuestionsResult.getPage());
        assertEquals(1L, actualPageWrongQuestionsResult.getTotal());
        assertEquals(3, actualPageWrongQuestionsResult.getSize());
        assertTrue(actualPageWrongQuestionsResult.getRecords().isEmpty());
    }

    /**
     * Test {@link WrongBookServiceImpl#pageWrongQuestions(Integer, int, int, String, String,
     * String)}.
     *
     * <ul>
     *   <li>Given {@link WrongQuestionMapper} {@link WrongQuestionMapper#selectPage(IPage, Wrapper)}
     *       return {@link Page#Page()}.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#pageWrongQuestions(Integer, int, int, String,
     * String, String)}
     */
    @Test
    @DisplayName(
            "Test pageWrongQuestions(Integer, int, int, String, String, String); given WrongQuestionMapper selectPage(IPage, Wrapper) return Page()")
    @Tag("MaintainedByDiffblue")
    void testPageWrongQuestions_givenWrongQuestionMapperSelectPageReturnPage() {
        // Arrange
        when(wrongQuestionMapper.selectPage(
                Mockito.<IPage<WrongQuestion>>any(), Mockito.<Wrapper<WrongQuestion>>any()))
                .thenReturn(new Page<>());

        ExamQuestion examQuestion = new ExamQuestion();
        examQuestion.setChapter("Chapter");
        examQuestion.setContentId(1);
        examQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        examQuestion.setDifficulty("Difficulty");
        examQuestion.setExamSubject("Hello from the Dreaming Spires");
        examQuestion.setId(1);
        examQuestion.setKnowledgePoint("Knowledge Point");
        examQuestion.setPaperId(1);
        examQuestion.setQType("Q Type");
        examQuestion.setScore(10.0d);
        examQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());

        ArrayList<ExamQuestion> examQuestionList = new ArrayList<>();
        examQuestionList.add(examQuestion);
        when(examQuestionMapper.selectList(Mockito.<Wrapper<ExamQuestion>>any()))
                .thenReturn(examQuestionList);

        // Act
        PageResult<WrongBookQuestionVO> actualPageWrongQuestionsResult =
                wrongBookServiceImpl.pageWrongQuestions(
                        1, 1, 3, "Hello from the Dreaming Spires", "Knowledge Point", "Mastery Level");

        // Assert
        verify(examQuestionMapper).selectList(isA(Wrapper.class));
        verify(wrongQuestionMapper).selectPage(isA(IPage.class), isA(Wrapper.class));
        assertEquals(0L, actualPageWrongQuestionsResult.getTotal());
        assertEquals(1, actualPageWrongQuestionsResult.getPage());
        assertEquals(3, actualPageWrongQuestionsResult.getSize());
        assertTrue(actualPageWrongQuestionsResult.getRecords().isEmpty());
    }

    /**
     * Test {@link WrongBookServiceImpl#pageWrongQuestions(Integer, int, int, String, String,
     * String)}.
     *
     * <ul>
     *   <li>Given {@link WrongQuestionMapper}.
     *   <li>When three.
     *   <li>Then return Total is zero.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#pageWrongQuestions(Integer, int, int, String,
     * String, String)}
     */
    @Test
    @DisplayName(
            "Test pageWrongQuestions(Integer, int, int, String, String, String); given WrongQuestionMapper; when three; then return Total is zero")
    @Tag("MaintainedByDiffblue")
    void testPageWrongQuestions_givenWrongQuestionMapper_whenThree_thenReturnTotalIsZero() {
        // Arrange
        when(examQuestionMapper.selectList(Mockito.<Wrapper<ExamQuestion>>any()))
                .thenReturn(new ArrayList<>());

        // Act
        PageResult<WrongBookQuestionVO> actualPageWrongQuestionsResult =
                wrongBookServiceImpl.pageWrongQuestions(
                        1, 1, 3, "Hello from the Dreaming Spires", "Knowledge Point", "Mastery Level");

        // Assert
        verify(examQuestionMapper).selectList(isA(Wrapper.class));
        assertEquals(0L, actualPageWrongQuestionsResult.getTotal());
        assertEquals(1, actualPageWrongQuestionsResult.getPage());
        assertEquals(3, actualPageWrongQuestionsResult.getSize());
        assertTrue(actualPageWrongQuestionsResult.getRecords().isEmpty());
    }

    /**
     * Test {@link WrongBookServiceImpl#pageWrongQuestions(Integer, int, int, String, String,
     * String)}.
     *
     * <ul>
     *   <li>When empty string.
     *   <li>Then return Total is one.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#pageWrongQuestions(Integer, int, int, String,
     * String, String)}
     */
    @Test
    @DisplayName(
            "Test pageWrongQuestions(Integer, int, int, String, String, String); when empty string; then return Total is one")
    @Tag("MaintainedByDiffblue")
    void testPageWrongQuestions_whenEmptyString_thenReturnTotalIsOne() {
        // Arrange
        Page<WrongQuestion> page = mock(Page.class);
        when(page.getRecords()).thenReturn(new ArrayList<>());
        when(page.getTotal()).thenReturn(1L);

        WrongQuestionMapper wrongQuestionMapper = mock(WrongQuestionMapper.class);
        when(wrongQuestionMapper.selectPage(
                Mockito.<IPage<WrongQuestion>>any(), Mockito.<Wrapper<WrongQuestion>>any()))
                .thenReturn(page);

        ExamQuestion examQuestion = new ExamQuestion();
        examQuestion.setChapter("Chapter");
        examQuestion.setContentId(1);
        examQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        examQuestion.setDifficulty("Difficulty");
        examQuestion.setExamSubject("Hello from the Dreaming Spires");
        examQuestion.setId(1);
        examQuestion.setKnowledgePoint("Knowledge Point");
        examQuestion.setPaperId(1);
        examQuestion.setQType("Q Type");
        examQuestion.setScore(10.0d);
        examQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());

        ArrayList<ExamQuestion> examQuestionList = new ArrayList<>();
        examQuestionList.add(examQuestion);

        ExamQuestionMapper examQuestionMapper = mock(ExamQuestionMapper.class);
        when(examQuestionMapper.selectList(Mockito.<Wrapper<ExamQuestion>>any()))
                .thenReturn(examQuestionList);

        UnaryOperator<Value> handler = mock(UnaryOperator.class);
        when(handler.apply(Mockito.<Value>any())).thenReturn(Value.empty());

        Builder builderResult = JsonMapper.builder();

        Builder accessorNamingResult = builderResult.accessorNaming(new Provider());

        Builder changeDefaultNullHandlingResult =
                accessorNamingResult
                        .classIntrospector(new BasicClassIntrospector())
                        .changeDefaultNullHandling(handler);

        DatatypeFeature feature = mock(DatatypeFeature.class);
        when(feature.getMask()).thenReturn(1);
        when(feature.featureIndex()).thenReturn(1);

        Builder defaultAttributesResult =
                changeDefaultNullHandlingResult.configure(feature, true).defaultAttributes(null);
        Class<Object> view = Object.class;

        Builder defaultDeserializationViewResult =
                defaultAttributesResult.defaultDeserializationView(view);

        Builder defaultPrettyPrinterResult =
                defaultDeserializationViewResult.defaultPrettyPrinter(new DefaultPrettyPrinter());
        Class<Object> view2 = Object.class;

        Builder configureResult =
                defaultPrettyPrinterResult
                        .defaultSerializationView(view2)
                        .configure(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS, true);

        Builder deserializationContextsResult =
                configureResult.deserializationContexts(new DefaultImpl());

        Builder deserializerFactoryResult =
                deserializationContextsResult.deserializerFactory(
                        new BeanDeserializerFactory(new DeserializerFactoryConfig()));

        Builder configureResult2 =
                deserializerFactoryResult
                        .filterProvider(new SimpleFilterProvider())
                        .configure(JsonReadFeature.ALLOW_JAVA_COMMENTS, true)
                        .configure(JsonWriteFeature.QUOTE_PROPERTY_NAMES, true);

        Builder configureResult3 =
                configureResult2.injectableValues(new Std()).configure(MapperFeature.USE_ANNOTATIONS, true);

        Builder mixInHandlerResult = configureResult3.mixInHandler(new MixInHandler(null));

        Builder configureResult4 =
                mixInHandlerResult.configure(SerializationFeature.WRAP_ROOT_VALUE, true);

        Builder configureResult5 =
                configureResult4
                        .serializationContexts(new SerializationContexts.DefaultImpl())
                        .serializerFactory(null)
                        .configure(StreamReadFeature.AUTO_CLOSE_SOURCE, true)
                        .configure(StreamWriteFeature.AUTO_CLOSE_CONTENT, true);

        Builder subtypeResolverResult = configureResult5.subtypeResolver(new StdSubtypeResolver());
        JsonMapper objectMapper =
                subtypeResolverResult.typeFactory(TypeFactory.createDefaultInstance())
                        .build();
        PracticeQuestionSupport questionSupport = new PracticeQuestionSupport(objectMapper);

        WrongBookServiceImpl wrongBookServiceImpl =
                new WrongBookServiceImpl(
                        wrongQuestionMapper,
                        examQuestionMapper,
                        mock(QuestionContentMapper.class),
                        mock(PracticeRecordMapper.class),
                        questionSupport);

        // Act
        PageResult<WrongBookQuestionVO> actualPageWrongQuestionsResult =
                wrongBookServiceImpl.pageWrongQuestions(1, 1, 3, "", "Knowledge Point", "Mastery Level");

        // Assert
        verify(examQuestionMapper).selectList(isA(Wrapper.class));
        verify(wrongQuestionMapper).selectPage(isA(IPage.class), isA(Wrapper.class));
        verify(page).getRecords();
        verify(page).getTotal();
        verify(handler).apply(isA(Value.class));
        verify(feature).getMask();
        verify(feature).featureIndex();
        assertEquals(1, actualPageWrongQuestionsResult.getPage());
        assertEquals(1L, actualPageWrongQuestionsResult.getTotal());
        assertEquals(3, actualPageWrongQuestionsResult.getSize());
        assertTrue(actualPageWrongQuestionsResult.getRecords().isEmpty());
    }

    /**
     * Test {@link WrongBookServiceImpl#pageWrongQuestions(Integer, int, int, String, String,
     * String)}.
     *
     * <ul>
     *   <li>When {@code null}.
     *   <li>Then return Total is one.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#pageWrongQuestions(Integer, int, int, String,
     * String, String)}
     */
    @Test
    @DisplayName(
            "Test pageWrongQuestions(Integer, int, int, String, String, String); when 'null'; then return Total is one")
    @Tag("MaintainedByDiffblue")
    void testPageWrongQuestions_whenNull_thenReturnTotalIsOne() {
        // Arrange
        Page<WrongQuestion> page = mock(Page.class);
        when(page.getRecords()).thenReturn(new ArrayList<>());
        when(page.getTotal()).thenReturn(1L);

        WrongQuestionMapper wrongQuestionMapper = mock(WrongQuestionMapper.class);
        when(wrongQuestionMapper.selectPage(
                Mockito.<IPage<WrongQuestion>>any(), Mockito.<Wrapper<WrongQuestion>>any()))
                .thenReturn(page);

        ExamQuestion examQuestion = new ExamQuestion();
        examQuestion.setChapter("Chapter");
        examQuestion.setContentId(1);
        examQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        examQuestion.setDifficulty("Difficulty");
        examQuestion.setExamSubject("Hello from the Dreaming Spires");
        examQuestion.setId(1);
        examQuestion.setKnowledgePoint("Knowledge Point");
        examQuestion.setPaperId(1);
        examQuestion.setQType("Q Type");
        examQuestion.setScore(10.0d);
        examQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());

        ArrayList<ExamQuestion> examQuestionList = new ArrayList<>();
        examQuestionList.add(examQuestion);

        ExamQuestionMapper examQuestionMapper = mock(ExamQuestionMapper.class);
        when(examQuestionMapper.selectList(Mockito.<Wrapper<ExamQuestion>>any()))
                .thenReturn(examQuestionList);

        UnaryOperator<Value> handler = mock(UnaryOperator.class);
        when(handler.apply(Mockito.<Value>any())).thenReturn(Value.empty());

        Builder builderResult = JsonMapper.builder();

        Builder accessorNamingResult = builderResult.accessorNaming(new Provider());

        Builder changeDefaultNullHandlingResult =
                accessorNamingResult
                        .classIntrospector(new BasicClassIntrospector())
                        .changeDefaultNullHandling(handler);

        DatatypeFeature feature = mock(DatatypeFeature.class);
        when(feature.getMask()).thenReturn(1);
        when(feature.featureIndex()).thenReturn(1);

        Builder defaultAttributesResult =
                changeDefaultNullHandlingResult.configure(feature, true).defaultAttributes(null);
        Class<Object> view = Object.class;

        Builder defaultDeserializationViewResult =
                defaultAttributesResult.defaultDeserializationView(view);

        Builder defaultPrettyPrinterResult =
                defaultDeserializationViewResult.defaultPrettyPrinter(new DefaultPrettyPrinter());
        Class<Object> view2 = Object.class;

        Builder configureResult =
                defaultPrettyPrinterResult
                        .defaultSerializationView(view2)
                        .configure(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS, true);

        Builder deserializationContextsResult =
                configureResult.deserializationContexts(new DefaultImpl());

        Builder deserializerFactoryResult =
                deserializationContextsResult.deserializerFactory(
                        new BeanDeserializerFactory(new DeserializerFactoryConfig()));

        Builder configureResult2 =
                deserializerFactoryResult
                        .filterProvider(new SimpleFilterProvider())
                        .configure(JsonReadFeature.ALLOW_JAVA_COMMENTS, true)
                        .configure(JsonWriteFeature.QUOTE_PROPERTY_NAMES, true);

        Builder configureResult3 =
                configureResult2.injectableValues(new Std()).configure(MapperFeature.USE_ANNOTATIONS, true);

        Builder mixInHandlerResult = configureResult3.mixInHandler(new MixInHandler(null));

        Builder configureResult4 =
                mixInHandlerResult.configure(SerializationFeature.WRAP_ROOT_VALUE, true);

        Builder configureResult5 =
                configureResult4
                        .serializationContexts(new SerializationContexts.DefaultImpl())
                        .serializerFactory(null)
                        .configure(StreamReadFeature.AUTO_CLOSE_SOURCE, true)
                        .configure(StreamWriteFeature.AUTO_CLOSE_CONTENT, true);

        Builder subtypeResolverResult = configureResult5.subtypeResolver(new StdSubtypeResolver());
        JsonMapper objectMapper =
                subtypeResolverResult.typeFactory(TypeFactory.createDefaultInstance())
                        .build();
        PracticeQuestionSupport questionSupport = new PracticeQuestionSupport(objectMapper);

        WrongBookServiceImpl wrongBookServiceImpl =
                new WrongBookServiceImpl(
                        wrongQuestionMapper,
                        examQuestionMapper,
                        mock(QuestionContentMapper.class),
                        mock(PracticeRecordMapper.class),
                        questionSupport);

        // Act
        PageResult<WrongBookQuestionVO> actualPageWrongQuestionsResult =
                wrongBookServiceImpl.pageWrongQuestions(
                        1, 1, 3, "Hello from the Dreaming Spires", "Knowledge Point", null);

        // Assert
        verify(examQuestionMapper).selectList(isA(Wrapper.class));
        verify(wrongQuestionMapper).selectPage(isA(IPage.class), isA(Wrapper.class));
        verify(page).getRecords();
        verify(page).getTotal();
        verify(handler).apply(isA(Value.class));
        verify(feature).getMask();
        verify(feature).featureIndex();
        assertEquals(1, actualPageWrongQuestionsResult.getPage());
        assertEquals(1L, actualPageWrongQuestionsResult.getTotal());
        assertEquals(3, actualPageWrongQuestionsResult.getSize());
        assertTrue(actualPageWrongQuestionsResult.getRecords().isEmpty());
    }

    /**
     * Test {@link WrongBookServiceImpl#pageWrongQuestions(Integer, int, int, String, String,
     * String)}.
     *
     * <ul>
     *   <li>When zero.
     *   <li>Then throw {@link BusinessException}.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#pageWrongQuestions(Integer, int, int, String,
     * String, String)}
     */
    @Test
    @DisplayName(
            "Test pageWrongQuestions(Integer, int, int, String, String, String); when zero; then throw BusinessException")
    @Tag("MaintainedByDiffblue")
    void testPageWrongQuestions_whenZero_thenThrowBusinessException() {
        // Arrange
        UnaryOperator<Value> handler = mock(UnaryOperator.class);
        when(handler.apply(Mockito.<Value>any())).thenReturn(Value.empty());

        Builder builderResult = JsonMapper.builder();

        Builder accessorNamingResult = builderResult.accessorNaming(new Provider());

        Builder changeDefaultNullHandlingResult =
                accessorNamingResult
                        .classIntrospector(new BasicClassIntrospector())
                        .changeDefaultNullHandling(handler);

        DatatypeFeature feature = mock(DatatypeFeature.class);
        when(feature.getMask()).thenReturn(1);
        when(feature.featureIndex()).thenReturn(1);

        Builder defaultAttributesResult =
                changeDefaultNullHandlingResult.configure(feature, true).defaultAttributes(null);
        Class<Object> view = Object.class;

        Builder defaultDeserializationViewResult =
                defaultAttributesResult.defaultDeserializationView(view);

        Builder defaultPrettyPrinterResult =
                defaultDeserializationViewResult.defaultPrettyPrinter(new DefaultPrettyPrinter());
        Class<Object> view2 = Object.class;

        Builder configureResult =
                defaultPrettyPrinterResult
                        .defaultSerializationView(view2)
                        .configure(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS, true);

        Builder deserializationContextsResult =
                configureResult.deserializationContexts(new DefaultImpl());

        Builder deserializerFactoryResult =
                deserializationContextsResult.deserializerFactory(
                        new BeanDeserializerFactory(new DeserializerFactoryConfig()));

        Builder configureResult2 =
                deserializerFactoryResult
                        .filterProvider(new SimpleFilterProvider())
                        .configure(JsonReadFeature.ALLOW_JAVA_COMMENTS, true)
                        .configure(JsonWriteFeature.QUOTE_PROPERTY_NAMES, true);

        Builder configureResult3 =
                configureResult2.injectableValues(new Std()).configure(MapperFeature.USE_ANNOTATIONS, true);

        Builder mixInHandlerResult = configureResult3.mixInHandler(new MixInHandler(null));

        Builder configureResult4 =
                mixInHandlerResult.configure(SerializationFeature.WRAP_ROOT_VALUE, true);

        Builder configureResult5 =
                configureResult4
                        .serializationContexts(new SerializationContexts.DefaultImpl())
                        .serializerFactory(null)
                        .configure(StreamReadFeature.AUTO_CLOSE_SOURCE, true)
                        .configure(StreamWriteFeature.AUTO_CLOSE_CONTENT, true);

        Builder subtypeResolverResult = configureResult5.subtypeResolver(new StdSubtypeResolver());
        JsonMapper objectMapper =
                subtypeResolverResult.typeFactory(TypeFactory.createDefaultInstance())
                        .build();
        PracticeQuestionSupport questionSupport = new PracticeQuestionSupport(objectMapper);
        WrongBookServiceImpl wrongBookServiceImpl =
                new WrongBookServiceImpl(
                        mock(WrongQuestionMapper.class),
                        mock(ExamQuestionMapper.class),
                        mock(QuestionContentMapper.class),
                        mock(PracticeRecordMapper.class),
                        questionSupport);

        // Act and Assert
        assertThrows(
                BusinessException.class,
                () ->
                        wrongBookServiceImpl.pageWrongQuestions(
                                1, 1, 0, "Hello from the Dreaming Spires", "Knowledge Point", "Mastery Level"));
        verify(handler).apply(isA(Value.class));
        verify(feature).getMask();
        verify(feature).featureIndex();
    }

    /**
     * Test {@link WrongBookServiceImpl#pageWrongQuestions(Integer, int, int, String, String,
     * String)}.
     *
     * <ul>
     *   <li>When zero.
     *   <li>Then throw {@link BusinessException}.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#pageWrongQuestions(Integer, int, int, String,
     * String, String)}
     */
    @Test
    @DisplayName(
            "Test pageWrongQuestions(Integer, int, int, String, String, String); when zero; then throw BusinessException")
    @Tag("MaintainedByDiffblue")
    void testPageWrongQuestions_whenZero_thenThrowBusinessException2() {
        // Arrange
        UnaryOperator<Value> handler = mock(UnaryOperator.class);
        when(handler.apply(Mockito.<Value>any())).thenReturn(Value.empty());

        Builder builderResult = JsonMapper.builder();

        Builder accessorNamingResult = builderResult.accessorNaming(new Provider());

        Builder changeDefaultNullHandlingResult =
                accessorNamingResult
                        .classIntrospector(new BasicClassIntrospector())
                        .changeDefaultNullHandling(handler);

        DatatypeFeature feature = mock(DatatypeFeature.class);
        when(feature.getMask()).thenReturn(1);
        when(feature.featureIndex()).thenReturn(1);

        Builder defaultAttributesResult =
                changeDefaultNullHandlingResult.configure(feature, true).defaultAttributes(null);
        Class<Object> view = Object.class;

        Builder defaultDeserializationViewResult =
                defaultAttributesResult.defaultDeserializationView(view);

        Builder defaultPrettyPrinterResult =
                defaultDeserializationViewResult.defaultPrettyPrinter(new DefaultPrettyPrinter());
        Class<Object> view2 = Object.class;

        Builder configureResult =
                defaultPrettyPrinterResult
                        .defaultSerializationView(view2)
                        .configure(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS, true);

        Builder deserializationContextsResult =
                configureResult.deserializationContexts(new DefaultImpl());

        Builder deserializerFactoryResult =
                deserializationContextsResult.deserializerFactory(
                        new BeanDeserializerFactory(new DeserializerFactoryConfig()));

        Builder configureResult2 =
                deserializerFactoryResult
                        .filterProvider(new SimpleFilterProvider())
                        .configure(JsonReadFeature.ALLOW_JAVA_COMMENTS, true)
                        .configure(JsonWriteFeature.QUOTE_PROPERTY_NAMES, true);

        Builder configureResult3 =
                configureResult2.injectableValues(new Std()).configure(MapperFeature.USE_ANNOTATIONS, true);

        Builder mixInHandlerResult = configureResult3.mixInHandler(new MixInHandler(null));

        Builder configureResult4 =
                mixInHandlerResult.configure(SerializationFeature.WRAP_ROOT_VALUE, true);

        Builder configureResult5 =
                configureResult4
                        .serializationContexts(new SerializationContexts.DefaultImpl())
                        .serializerFactory(null)
                        .configure(StreamReadFeature.AUTO_CLOSE_SOURCE, true)
                        .configure(StreamWriteFeature.AUTO_CLOSE_CONTENT, true);

        Builder subtypeResolverResult = configureResult5.subtypeResolver(new StdSubtypeResolver());
        JsonMapper objectMapper =
                subtypeResolverResult.typeFactory(TypeFactory.createDefaultInstance())
                        .build();
        PracticeQuestionSupport questionSupport = new PracticeQuestionSupport(objectMapper);
        WrongBookServiceImpl wrongBookServiceImpl =
                new WrongBookServiceImpl(
                        mock(WrongQuestionMapper.class),
                        mock(ExamQuestionMapper.class),
                        mock(QuestionContentMapper.class),
                        mock(PracticeRecordMapper.class),
                        questionSupport);

        // Act and Assert
        assertThrows(
                BusinessException.class,
                () ->
                        wrongBookServiceImpl.pageWrongQuestions(
                                1, 0, 3, "Hello from the Dreaming Spires", "Knowledge Point", "Mastery Level"));
        verify(handler).apply(isA(Value.class));
        verify(feature).getMask();
        verify(feature).featureIndex();
    }

    /**
     * Test {@link WrongBookServiceImpl#getWrongQuestion(Integer, Integer)}.
     *
     * <p>Method under test: {@link WrongBookServiceImpl#getWrongQuestion(Integer, Integer)}
     */
    @Test
    @DisplayName("Test getWrongQuestion(Integer, Integer)")
    @Tag("MaintainedByDiffblue")
    void testGetWrongQuestion() {
        // Arrange
        WrongQuestion wrongQuestion = new WrongQuestion();
        wrongQuestion.setAddTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setId(1);
        wrongQuestion.setMasteryLevel("Mastery Level");
        wrongQuestion.setQuestionId(1);
        wrongQuestion.setReviewCount(3);
        wrongQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setUserId(1);
        wrongQuestion.setWrongCount(3);
        wrongQuestion.setWrongReason("Just cause");
        when(wrongQuestionMapper.selectById(Mockito.<Serializable>any())).thenReturn(wrongQuestion);

        ExamQuestion examQuestion = new ExamQuestion();
        examQuestion.setChapter("Chapter");
        examQuestion.setContentId(1);
        examQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        examQuestion.setDifficulty("Difficulty");
        examQuestion.setExamSubject("Hello from the Dreaming Spires");
        examQuestion.setId(1);
        examQuestion.setKnowledgePoint("Knowledge Point");
        examQuestion.setPaperId(1);
        examQuestion.setQType("Q Type");
        examQuestion.setScore(10.0d);
        examQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());

        ArrayList<ExamQuestion> examQuestionList = new ArrayList<>();
        examQuestionList.add(examQuestion);
        when(examQuestionMapper.selectBatchIds(Mockito.<Collection<Serializable>>any()))
                .thenReturn(examQuestionList);

        QuestionContent questionContent = new QuestionContent();
        questionContent.setAnalysis("Analysis");
        questionContent.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        questionContent.setId(1);
        questionContent.setOptionInfo("Option Info");
        questionContent.setQuestionText("Question Text");
        questionContent.setRefAnswer("Ref Answer");
        questionContent.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());

        ArrayList<QuestionContent> questionContentList = new ArrayList<>();
        questionContentList.add(questionContent);
        when(questionContentMapper.selectBatchIds(Mockito.<Collection<Serializable>>any()))
                .thenReturn(questionContentList);
        when(practiceRecordMapper.selectList(Mockito.<Wrapper<PracticeRecord>>any()))
                .thenReturn(new ArrayList<>());
        when(practiceQuestionSupport.parseOptions(Mockito.<String>any()))
                .thenThrow(new BusinessException(1, "An error occurred"));

        // Act and Assert
        assertThrows(BusinessException.class, () -> wrongBookServiceImpl.getWrongQuestion(1, 1));
        verify(examQuestionMapper).selectBatchIds(isA(Collection.class));
        verify(questionContentMapper).selectBatchIds(isA(Collection.class));
        verify(wrongQuestionMapper).selectById(isA(Serializable.class));
        verify(practiceRecordMapper).selectList(isA(Wrapper.class));
        verify(practiceQuestionSupport).parseOptions("Option Info");
    }

    /**
     * Test {@link WrongBookServiceImpl#getWrongQuestion(Integer, Integer)}.
     *
     * <p>Method under test: {@link WrongBookServiceImpl#getWrongQuestion(Integer, Integer)}
     */
    @Test
    @DisplayName("Test getWrongQuestion(Integer, Integer)")
    @Tag("MaintainedByDiffblue")
    void testGetWrongQuestion2() {
        // Arrange
        WrongQuestion wrongQuestion = new WrongQuestion();
        wrongQuestion.setAddTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setId(1);
        wrongQuestion.setMasteryLevel("Mastery Level");
        wrongQuestion.setQuestionId(1);
        wrongQuestion.setReviewCount(3);
        wrongQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setUserId(1);
        wrongQuestion.setWrongCount(3);
        wrongQuestion.setWrongReason("Just cause");
        when(wrongQuestionMapper.selectById(Mockito.<Serializable>any())).thenReturn(wrongQuestion);
        when(examQuestionMapper.selectBatchIds(Mockito.<Collection<Serializable>>any()))
                .thenReturn(new ArrayList<>());
        when(practiceRecordMapper.selectList(Mockito.<Wrapper<PracticeRecord>>any()))
                .thenThrow(new BusinessException(1, "An error occurred"));

        // Act and Assert
        assertThrows(BusinessException.class, () -> wrongBookServiceImpl.getWrongQuestion(1, 1));
        verify(examQuestionMapper).selectBatchIds(isA(Collection.class));
        verify(wrongQuestionMapper).selectById(isA(Serializable.class));
        verify(practiceRecordMapper).selectList(isA(Wrapper.class));
    }

    /**
     * Test {@link WrongBookServiceImpl#getWrongQuestion(Integer, Integer)}.
     *
     * <p>Method under test: {@link WrongBookServiceImpl#getWrongQuestion(Integer, Integer)}
     */
    @Test
    @DisplayName("Test getWrongQuestion(Integer, Integer)")
    @Tag("MaintainedByDiffblue")
    void testGetWrongQuestion3() {
        // Arrange
        when(wrongQuestionMapper.selectById(Mockito.<Serializable>any()))
                .thenThrow(new BusinessException(404, "An error occurred"));

        // Act and Assert
        assertThrows(BusinessException.class, () -> wrongBookServiceImpl.getWrongQuestion(1, 1));
        verify(wrongQuestionMapper).selectById(isA(Serializable.class));
    }

    /**
     * Test {@link WrongBookServiceImpl#getWrongQuestion(Integer, Integer)}.
     *
     * <ul>
     *   <li>Given {@link WrongQuestionMapper}.
     *   <li>When {@code null}.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#getWrongQuestion(Integer, Integer)}
     */
    @Test
    @DisplayName("Test getWrongQuestion(Integer, Integer); given WrongQuestionMapper; when 'null'")
    @Tag("MaintainedByDiffblue")
    void testGetWrongQuestion_givenWrongQuestionMapper_whenNull() {
        // Arrange, Act and Assert
        assertThrows(BusinessException.class, () -> wrongBookServiceImpl.getWrongQuestion(1, null));
    }

    /**
     * Test {@link WrongBookServiceImpl#getWrongQuestion(Integer, Integer)}.
     *
     * <ul>
     *   <li>Given {@link WrongQuestion} (default constructor) UserId is two.
     *   <li>Then throw {@link BusinessException}.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#getWrongQuestion(Integer, Integer)}
     */
    @Test
    @DisplayName(
            "Test getWrongQuestion(Integer, Integer); given WrongQuestion (default constructor) UserId is two; then throw BusinessException")
    @Tag("MaintainedByDiffblue")
    void testGetWrongQuestion_givenWrongQuestionUserIdIsTwo_thenThrowBusinessException() {
        // Arrange
        WrongQuestion wrongQuestion = new WrongQuestion();
        wrongQuestion.setAddTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setId(1);
        wrongQuestion.setMasteryLevel("Mastery Level");
        wrongQuestion.setQuestionId(1);
        wrongQuestion.setReviewCount(3);
        wrongQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setUserId(2);
        wrongQuestion.setWrongCount(3);
        wrongQuestion.setWrongReason("Just cause");
        when(wrongQuestionMapper.selectById(Mockito.<Serializable>any())).thenReturn(wrongQuestion);

        // Act and Assert
        assertThrows(BusinessException.class, () -> wrongBookServiceImpl.getWrongQuestion(1, 1));
        verify(wrongQuestionMapper).selectById(isA(Serializable.class));
    }

    /**
     * Test {@link WrongBookServiceImpl#getWrongQuestion(Integer, Integer)}.
     *
     * <ul>
     *   <li>Then return LastAnswerTime toLocalDate toString is {@code 1970-01-01}.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#getWrongQuestion(Integer, Integer)}
     */
    @Test
    @DisplayName(
            "Test getWrongQuestion(Integer, Integer); then return LastAnswerTime toLocalDate toString is '1970-01-01'")
    @Tag("MaintainedByDiffblue")
    void testGetWrongQuestion_thenReturnLastAnswerTimeToLocalDateToStringIs19700101() {
        // Arrange
        WrongQuestion wrongQuestion = new WrongQuestion();
        wrongQuestion.setAddTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setId(1);
        wrongQuestion.setMasteryLevel("Mastery Level");
        wrongQuestion.setQuestionId(1);
        wrongQuestion.setReviewCount(3);
        wrongQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setUserId(1);
        wrongQuestion.setWrongCount(3);
        wrongQuestion.setWrongReason("Just cause");

        WrongQuestionMapper wrongQuestionMapper = mock(WrongQuestionMapper.class);
        when(wrongQuestionMapper.selectById(Mockito.<Serializable>any())).thenReturn(wrongQuestion);

        ExamQuestion examQuestion = new ExamQuestion();
        examQuestion.setChapter("Chapter");
        examQuestion.setContentId(1);
        examQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        examQuestion.setDifficulty("Difficulty");
        examQuestion.setExamSubject("Hello from the Dreaming Spires");
        examQuestion.setId(1);
        examQuestion.setKnowledgePoint("Knowledge Point");
        examQuestion.setPaperId(1);
        examQuestion.setQType("Q Type");
        examQuestion.setScore(10.0d);
        examQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());

        ArrayList<ExamQuestion> examQuestionList = new ArrayList<>();
        examQuestionList.add(examQuestion);

        ExamQuestionMapper examQuestionMapper = mock(ExamQuestionMapper.class);
        when(examQuestionMapper.selectBatchIds(Mockito.<Collection<Serializable>>any()))
                .thenReturn(examQuestionList);

        QuestionContentMapper questionContentMapper = mock(QuestionContentMapper.class);
        when(questionContentMapper.selectBatchIds(Mockito.<Collection<Serializable>>any()))
                .thenReturn(new ArrayList<>());

        PracticeRecord practiceRecord = new PracticeRecord();

        LocalDate ofResult = LocalDate.of(1970, 1, 1);
        practiceRecord.setAnswerTime(ofResult.atStartOfDay());
        practiceRecord.setChapter("Chapter");
        practiceRecord.setContentId(1);
        practiceRecord.setCorrectAnswer("Correct Answer");
        practiceRecord.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        practiceRecord.setDifficulty("Difficulty");
        practiceRecord.setExamSubject("Hello from the Dreaming Spires");
        practiceRecord.setId(1L);
        practiceRecord.setIsCorrect(true);
        practiceRecord.setKnowledgePoint("Knowledge Point");
        practiceRecord.setQType("Q Type");
        practiceRecord.setQuestionId(1);
        practiceRecord.setUserAnswer("User Answer");
        practiceRecord.setUserId(1);

        ArrayList<PracticeRecord> practiceRecordList = new ArrayList<>();
        practiceRecordList.add(practiceRecord);

        PracticeRecordMapper practiceRecordMapper = mock(PracticeRecordMapper.class);
        when(practiceRecordMapper.selectList(Mockito.<Wrapper<PracticeRecord>>any()))
                .thenReturn(practiceRecordList);

        UnaryOperator<Value> handler = mock(UnaryOperator.class);
        when(handler.apply(Mockito.<Value>any())).thenReturn(Value.empty());

        Builder builderResult = JsonMapper.builder();

        Builder accessorNamingResult = builderResult.accessorNaming(new Provider());

        Builder changeDefaultNullHandlingResult =
                accessorNamingResult
                        .classIntrospector(new BasicClassIntrospector())
                        .changeDefaultNullHandling(handler);

        DatatypeFeature feature = mock(DatatypeFeature.class);
        when(feature.getMask()).thenReturn(1);
        when(feature.featureIndex()).thenReturn(1);

        Builder defaultAttributesResult =
                changeDefaultNullHandlingResult.configure(feature, true).defaultAttributes(null);
        Class<Object> view = Object.class;

        Builder defaultDeserializationViewResult =
                defaultAttributesResult.defaultDeserializationView(view);

        Builder defaultPrettyPrinterResult =
                defaultDeserializationViewResult.defaultPrettyPrinter(new DefaultPrettyPrinter());
        Class<Object> view2 = Object.class;

        Builder configureResult =
                defaultPrettyPrinterResult
                        .defaultSerializationView(view2)
                        .configure(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS, true);

        Builder deserializationContextsResult =
                configureResult.deserializationContexts(new DefaultImpl());

        Builder deserializerFactoryResult =
                deserializationContextsResult.deserializerFactory(
                        new BeanDeserializerFactory(new DeserializerFactoryConfig()));

        Builder configureResult2 =
                deserializerFactoryResult
                        .filterProvider(new SimpleFilterProvider())
                        .configure(JsonReadFeature.ALLOW_JAVA_COMMENTS, true)
                        .configure(JsonWriteFeature.QUOTE_PROPERTY_NAMES, true);

        Builder configureResult3 =
                configureResult2.injectableValues(new Std()).configure(MapperFeature.USE_ANNOTATIONS, true);

        Builder mixInHandlerResult = configureResult3.mixInHandler(new MixInHandler(null));

        Builder configureResult4 =
                mixInHandlerResult.configure(SerializationFeature.WRAP_ROOT_VALUE, true);

        Builder configureResult5 =
                configureResult4
                        .serializationContexts(new SerializationContexts.DefaultImpl())
                        .serializerFactory(null)
                        .configure(StreamReadFeature.AUTO_CLOSE_SOURCE, true)
                        .configure(StreamWriteFeature.AUTO_CLOSE_CONTENT, true);

        Builder subtypeResolverResult = configureResult5.subtypeResolver(new StdSubtypeResolver());
        JsonMapper objectMapper =
                subtypeResolverResult.typeFactory(TypeFactory.createDefaultInstance())
                        .build();
        PracticeQuestionSupport questionSupport = new PracticeQuestionSupport(objectMapper);

        WrongBookServiceImpl wrongBookServiceImpl =
                new WrongBookServiceImpl(
                        wrongQuestionMapper,
                        examQuestionMapper,
                        questionContentMapper,
                        practiceRecordMapper,
                        questionSupport);

        // Act
        WrongBookQuestionVO actualWrongQuestion = wrongBookServiceImpl.getWrongQuestion(1, 1);

        // Assert
        verify(examQuestionMapper).selectBatchIds(isA(Collection.class));
        verify(questionContentMapper).selectBatchIds(isA(Collection.class));
        verify(wrongQuestionMapper).selectById(isA(Serializable.class));
        verify(practiceRecordMapper).selectList(isA(Wrapper.class));
        verify(handler).apply(isA(Value.class));
        verify(feature).getMask();
        verify(feature).featureIndex();
        LocalDate toLocalDateResult = actualWrongQuestion.getLastAnswerTime().toLocalDate();
        assertEquals("1970-01-01", toLocalDateResult.toString());
        assertEquals("User Answer", actualWrongQuestion.getLastUserAnswer());
        assertSame(ofResult, toLocalDateResult);
    }

    /**
     * Test {@link WrongBookServiceImpl#getWrongQuestion(Integer, Integer)}.
     *
     * <ul>
     *   <li>Then return Options Empty.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#getWrongQuestion(Integer, Integer)}
     */
    @Test
    @DisplayName("Test getWrongQuestion(Integer, Integer); then return Options Empty")
    @Tag("MaintainedByDiffblue")
    void testGetWrongQuestion_thenReturnOptionsEmpty() {
        // Arrange
        WrongQuestion wrongQuestion = new WrongQuestion();
        wrongQuestion.setAddTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setId(1);
        wrongQuestion.setMasteryLevel("Mastery Level");
        wrongQuestion.setQuestionId(1);
        wrongQuestion.setReviewCount(3);
        wrongQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setUserId(1);
        wrongQuestion.setWrongCount(3);
        wrongQuestion.setWrongReason("Just cause");
        when(wrongQuestionMapper.selectById(Mockito.<Serializable>any())).thenReturn(wrongQuestion);

        ExamQuestion examQuestion = new ExamQuestion();
        examQuestion.setChapter("Chapter");
        examQuestion.setContentId(1);
        examQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        examQuestion.setDifficulty("Difficulty");
        examQuestion.setExamSubject("Hello from the Dreaming Spires");
        examQuestion.setId(1);
        examQuestion.setKnowledgePoint("Knowledge Point");
        examQuestion.setPaperId(1);
        examQuestion.setQType("Q Type");
        examQuestion.setScore(10.0d);
        examQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());

        ArrayList<ExamQuestion> examQuestionList = new ArrayList<>();
        examQuestionList.add(examQuestion);
        when(examQuestionMapper.selectBatchIds(Mockito.<Collection<Serializable>>any()))
                .thenReturn(examQuestionList);

        QuestionContent questionContent = new QuestionContent();
        questionContent.setAnalysis("Analysis");
        questionContent.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        questionContent.setId(1);
        questionContent.setOptionInfo("Option Info");
        questionContent.setQuestionText("Question Text");
        questionContent.setRefAnswer("Ref Answer");
        questionContent.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());

        ArrayList<QuestionContent> questionContentList = new ArrayList<>();
        questionContentList.add(questionContent);
        when(questionContentMapper.selectBatchIds(Mockito.<Collection<Serializable>>any()))
                .thenReturn(questionContentList);
        when(practiceRecordMapper.selectList(Mockito.<Wrapper<PracticeRecord>>any()))
                .thenReturn(new ArrayList<>());
        when(practiceQuestionSupport.parseOptions(Mockito.<String>any())).thenReturn(new ArrayList<>());

        // Act
        WrongBookQuestionVO actualWrongQuestion = wrongBookServiceImpl.getWrongQuestion(1, 1);

        // Assert
        verify(examQuestionMapper).selectBatchIds(isA(Collection.class));
        verify(questionContentMapper).selectBatchIds(isA(Collection.class));
        verify(wrongQuestionMapper).selectById(isA(Serializable.class));
        verify(practiceRecordMapper).selectList(isA(Wrapper.class));
        verify(practiceQuestionSupport).parseOptions("Option Info");
        assertEquals("Analysis", actualWrongQuestion.getAnalysis());
        assertEquals("Question Text", actualWrongQuestion.getQuestionText());
        assertEquals("Ref Answer", actualWrongQuestion.getRefAnswer());
        assertTrue(actualWrongQuestion.getOptions().isEmpty());
    }

    /**
     * Test {@link WrongBookServiceImpl#getWrongQuestion(Integer, Integer)}.
     *
     * <ul>
     *   <li>Then return Options size is one.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#getWrongQuestion(Integer, Integer)}
     */
    @Test
    @DisplayName("Test getWrongQuestion(Integer, Integer); then return Options size is one")
    @Tag("MaintainedByDiffblue")
    void testGetWrongQuestion_thenReturnOptionsSizeIsOne() {
        // Arrange
        WrongQuestion wrongQuestion = new WrongQuestion();
        wrongQuestion.setAddTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setId(1);
        wrongQuestion.setMasteryLevel("Mastery Level");
        wrongQuestion.setQuestionId(1);
        wrongQuestion.setReviewCount(3);
        wrongQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setUserId(1);
        wrongQuestion.setWrongCount(3);
        wrongQuestion.setWrongReason("Just cause");

        WrongQuestionMapper wrongQuestionMapper = mock(WrongQuestionMapper.class);
        when(wrongQuestionMapper.selectById(Mockito.<Serializable>any())).thenReturn(wrongQuestion);

        ExamQuestion examQuestion = new ExamQuestion();
        examQuestion.setChapter("Chapter");
        examQuestion.setContentId(1);
        examQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        examQuestion.setDifficulty("Difficulty");
        examQuestion.setExamSubject("Hello from the Dreaming Spires");
        examQuestion.setId(1);
        examQuestion.setKnowledgePoint("Knowledge Point");
        examQuestion.setPaperId(1);
        examQuestion.setQType("Q Type");
        examQuestion.setScore(10.0d);
        examQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());

        ArrayList<ExamQuestion> examQuestionList = new ArrayList<>();
        examQuestionList.add(examQuestion);

        ExamQuestionMapper examQuestionMapper = mock(ExamQuestionMapper.class);
        when(examQuestionMapper.selectBatchIds(Mockito.<Collection<Serializable>>any()))
                .thenReturn(examQuestionList);

        QuestionContent questionContent = new QuestionContent();
        questionContent.setAnalysis("Analysis");
        questionContent.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        questionContent.setId(1);
        questionContent.setOptionInfo("Option Info");
        questionContent.setQuestionText("Question Text");
        questionContent.setRefAnswer("Ref Answer");
        questionContent.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());

        ArrayList<QuestionContent> questionContentList = new ArrayList<>();
        questionContentList.add(questionContent);

        QuestionContentMapper questionContentMapper = mock(QuestionContentMapper.class);
        when(questionContentMapper.selectBatchIds(Mockito.<Collection<Serializable>>any()))
                .thenReturn(questionContentList);

        PracticeRecordMapper practiceRecordMapper = mock(PracticeRecordMapper.class);
        when(practiceRecordMapper.selectList(Mockito.<Wrapper<PracticeRecord>>any()))
                .thenReturn(new ArrayList<>());

        UnaryOperator<Value> handler = mock(UnaryOperator.class);
        when(handler.apply(Mockito.<Value>any())).thenReturn(Value.empty());

        Builder builderResult = JsonMapper.builder();

        Builder accessorNamingResult = builderResult.accessorNaming(new Provider());

        Builder changeDefaultNullHandlingResult =
                accessorNamingResult
                        .classIntrospector(new BasicClassIntrospector())
                        .changeDefaultNullHandling(handler);

        DatatypeFeature feature = mock(DatatypeFeature.class);
        when(feature.getMask()).thenReturn(1);
        when(feature.featureIndex()).thenReturn(1);

        Builder defaultAttributesResult =
                changeDefaultNullHandlingResult.configure(feature, true).defaultAttributes(null);
        Class<Object> view = Object.class;

        Builder defaultDeserializationViewResult =
                defaultAttributesResult.defaultDeserializationView(view);

        Builder defaultPrettyPrinterResult =
                defaultDeserializationViewResult.defaultPrettyPrinter(new DefaultPrettyPrinter());
        Class<Object> view2 = Object.class;

        Builder configureResult =
                defaultPrettyPrinterResult
                        .defaultSerializationView(view2)
                        .configure(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS, true);

        Builder deserializationContextsResult =
                configureResult.deserializationContexts(new DefaultImpl());

        Builder deserializerFactoryResult =
                deserializationContextsResult.deserializerFactory(
                        new BeanDeserializerFactory(new DeserializerFactoryConfig()));

        Builder configureResult2 =
                deserializerFactoryResult
                        .filterProvider(new SimpleFilterProvider())
                        .configure(JsonReadFeature.ALLOW_JAVA_COMMENTS, true)
                        .configure(JsonWriteFeature.QUOTE_PROPERTY_NAMES, true);

        Builder configureResult3 =
                configureResult2.injectableValues(new Std()).configure(MapperFeature.USE_ANNOTATIONS, true);

        Builder mixInHandlerResult = configureResult3.mixInHandler(new MixInHandler(null));

        Builder configureResult4 =
                mixInHandlerResult.configure(SerializationFeature.WRAP_ROOT_VALUE, true);

        Builder configureResult5 =
                configureResult4
                        .serializationContexts(new SerializationContexts.DefaultImpl())
                        .serializerFactory(null)
                        .configure(StreamReadFeature.AUTO_CLOSE_SOURCE, true)
                        .configure(StreamWriteFeature.AUTO_CLOSE_CONTENT, true);

        Builder subtypeResolverResult = configureResult5.subtypeResolver(new StdSubtypeResolver());
        JsonMapper objectMapper =
                subtypeResolverResult.typeFactory(TypeFactory.createDefaultInstance())
                        .build();
        PracticeQuestionSupport questionSupport = new PracticeQuestionSupport(objectMapper);

        WrongBookServiceImpl wrongBookServiceImpl =
                new WrongBookServiceImpl(
                        wrongQuestionMapper,
                        examQuestionMapper,
                        questionContentMapper,
                        practiceRecordMapper,
                        questionSupport);

        // Act
        WrongBookQuestionVO actualWrongQuestion = wrongBookServiceImpl.getWrongQuestion(1, 1);

        // Assert
        verify(examQuestionMapper).selectBatchIds(isA(Collection.class));
        verify(questionContentMapper).selectBatchIds(isA(Collection.class));
        verify(wrongQuestionMapper).selectById(isA(Serializable.class));
        verify(practiceRecordMapper).selectList(isA(Wrapper.class));
        verify(handler).apply(isA(Value.class));
        verify(feature).getMask();
        verify(feature).featureIndex();
        List<QuestionOptionVO> options = actualWrongQuestion.getOptions();
        assertEquals(1, options.size());
        QuestionOptionVO getResult = options.get(0);
        assertEquals("A", getResult.getKey());
        assertEquals("Analysis", actualWrongQuestion.getAnalysis());
        assertEquals("Option Info", getResult.getText());
        assertEquals("Question Text", actualWrongQuestion.getQuestionText());
        assertEquals("Ref Answer", actualWrongQuestion.getRefAnswer());
    }

    /**
     * Test {@link WrongBookServiceImpl#getWrongQuestion(Integer, Integer)}.
     *
     * <ul>
     *   <li>Then return ReviewCount intValue is three.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#getWrongQuestion(Integer, Integer)}
     */
    @Test
    @DisplayName("Test getWrongQuestion(Integer, Integer); then return ReviewCount intValue is three")
    @Tag("MaintainedByDiffblue")
    void testGetWrongQuestion_thenReturnReviewCountIntValueIsThree() {
        // Arrange
        WrongQuestion wrongQuestion = new WrongQuestion();
        wrongQuestion.setAddTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setId(1);
        wrongQuestion.setMasteryLevel("Mastery Level");
        wrongQuestion.setQuestionId(1);
        wrongQuestion.setReviewCount(3);
        wrongQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setUserId(1);
        wrongQuestion.setWrongCount(3);
        wrongQuestion.setWrongReason("Just cause");
        when(wrongQuestionMapper.selectById(Mockito.<Serializable>any())).thenReturn(wrongQuestion);

        ExamQuestion examQuestion = new ExamQuestion();
        examQuestion.setChapter("Chapter");
        examQuestion.setContentId(1);
        examQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        examQuestion.setDifficulty("Difficulty");
        examQuestion.setExamSubject("Hello from the Dreaming Spires");
        examQuestion.setId(1);
        examQuestion.setKnowledgePoint("Knowledge Point");
        examQuestion.setPaperId(1);
        examQuestion.setQType("Q Type");
        examQuestion.setScore(10.0d);
        examQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());

        ArrayList<ExamQuestion> examQuestionList = new ArrayList<>();
        examQuestionList.add(examQuestion);
        when(examQuestionMapper.selectBatchIds(Mockito.<Collection<Serializable>>any()))
                .thenReturn(examQuestionList);
        when(questionContentMapper.selectBatchIds(Mockito.<Collection<Serializable>>any()))
                .thenReturn(new ArrayList<>());
        when(practiceRecordMapper.selectList(Mockito.<Wrapper<PracticeRecord>>any()))
                .thenReturn(new ArrayList<>());

        // Act
        WrongBookQuestionVO actualWrongQuestion = wrongBookServiceImpl.getWrongQuestion(1, 1);

        // Assert
        verify(examQuestionMapper).selectBatchIds(isA(Collection.class));
        verify(questionContentMapper).selectBatchIds(isA(Collection.class));
        verify(wrongQuestionMapper).selectById(isA(Serializable.class));
        verify(practiceRecordMapper).selectList(isA(Wrapper.class));
        assertNull(actualWrongQuestion.getAnalysis());
        assertNull(actualWrongQuestion.getQuestionText());
        assertNull(actualWrongQuestion.getRefAnswer());
        assertNull(actualWrongQuestion.getOptions());
        assertEquals(3, actualWrongQuestion.getReviewCount().intValue());
        assertEquals(3, actualWrongQuestion.getWrongCount().intValue());
    }

    /**
     * Test {@link WrongBookServiceImpl#getWrongQuestion(Integer, Integer)}.
     *
     * <ul>
     *   <li>Then return ReviewCount intValue is zero.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#getWrongQuestion(Integer, Integer)}
     */
    @Test
    @DisplayName("Test getWrongQuestion(Integer, Integer); then return ReviewCount intValue is zero")
    @Tag("MaintainedByDiffblue")
    void testGetWrongQuestion_thenReturnReviewCountIntValueIsZero() {
        // Arrange
        WrongQuestion wrongQuestion = new WrongQuestion();
        wrongQuestion.setAddTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setId(1);
        wrongQuestion.setMasteryLevel("Mastery Level");
        wrongQuestion.setQuestionId(1);
        wrongQuestion.setReviewCount(null);
        wrongQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setUserId(1);
        wrongQuestion.setWrongCount(3);
        wrongQuestion.setWrongReason("Just cause");
        when(wrongQuestionMapper.selectById(Mockito.<Serializable>any())).thenReturn(wrongQuestion);

        ExamQuestion examQuestion = new ExamQuestion();
        examQuestion.setChapter("Chapter");
        examQuestion.setContentId(1);
        examQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        examQuestion.setDifficulty("Difficulty");
        examQuestion.setExamSubject("Hello from the Dreaming Spires");
        examQuestion.setId(1);
        examQuestion.setKnowledgePoint("Knowledge Point");
        examQuestion.setPaperId(1);
        examQuestion.setQType("Q Type");
        examQuestion.setScore(10.0d);
        examQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());

        ArrayList<ExamQuestion> examQuestionList = new ArrayList<>();
        examQuestionList.add(examQuestion);
        when(examQuestionMapper.selectBatchIds(Mockito.<Collection<Serializable>>any()))
                .thenReturn(examQuestionList);
        when(questionContentMapper.selectBatchIds(Mockito.<Collection<Serializable>>any()))
                .thenReturn(new ArrayList<>());
        when(practiceRecordMapper.selectList(Mockito.<Wrapper<PracticeRecord>>any()))
                .thenReturn(new ArrayList<>());

        // Act
        WrongBookQuestionVO actualWrongQuestion = wrongBookServiceImpl.getWrongQuestion(1, 1);

        // Assert
        verify(examQuestionMapper).selectBatchIds(isA(Collection.class));
        verify(questionContentMapper).selectBatchIds(isA(Collection.class));
        verify(wrongQuestionMapper).selectById(isA(Serializable.class));
        verify(practiceRecordMapper).selectList(isA(Wrapper.class));
        assertNull(actualWrongQuestion.getAnalysis());
        assertNull(actualWrongQuestion.getQuestionText());
        assertNull(actualWrongQuestion.getRefAnswer());
        assertNull(actualWrongQuestion.getOptions());
        assertEquals(0, actualWrongQuestion.getReviewCount().intValue());
        assertEquals(3, actualWrongQuestion.getWrongCount().intValue());
    }

    /**
     * Test {@link WrongBookServiceImpl#getWrongQuestion(Integer, Integer)}.
     *
     * <ul>
     *   <li>Then return WrongCount intValue is one.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#getWrongQuestion(Integer, Integer)}
     */
    @Test
    @DisplayName("Test getWrongQuestion(Integer, Integer); then return WrongCount intValue is one")
    @Tag("MaintainedByDiffblue")
    void testGetWrongQuestion_thenReturnWrongCountIntValueIsOne() {
        // Arrange
        WrongQuestion wrongQuestion = new WrongQuestion();
        wrongQuestion.setAddTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setId(1);
        wrongQuestion.setMasteryLevel("Mastery Level");
        wrongQuestion.setQuestionId(1);
        wrongQuestion.setReviewCount(3);
        wrongQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setUserId(1);
        wrongQuestion.setWrongCount(null);
        wrongQuestion.setWrongReason("Just cause");
        when(wrongQuestionMapper.selectById(Mockito.<Serializable>any())).thenReturn(wrongQuestion);

        ExamQuestion examQuestion = new ExamQuestion();
        examQuestion.setChapter("Chapter");
        examQuestion.setContentId(1);
        examQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        examQuestion.setDifficulty("Difficulty");
        examQuestion.setExamSubject("Hello from the Dreaming Spires");
        examQuestion.setId(1);
        examQuestion.setKnowledgePoint("Knowledge Point");
        examQuestion.setPaperId(1);
        examQuestion.setQType("Q Type");
        examQuestion.setScore(10.0d);
        examQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());

        ArrayList<ExamQuestion> examQuestionList = new ArrayList<>();
        examQuestionList.add(examQuestion);
        when(examQuestionMapper.selectBatchIds(Mockito.<Collection<Serializable>>any()))
                .thenReturn(examQuestionList);
        when(questionContentMapper.selectBatchIds(Mockito.<Collection<Serializable>>any()))
                .thenReturn(new ArrayList<>());
        when(practiceRecordMapper.selectList(Mockito.<Wrapper<PracticeRecord>>any()))
                .thenReturn(new ArrayList<>());

        // Act
        WrongBookQuestionVO actualWrongQuestion = wrongBookServiceImpl.getWrongQuestion(1, 1);

        // Assert
        verify(examQuestionMapper).selectBatchIds(isA(Collection.class));
        verify(questionContentMapper).selectBatchIds(isA(Collection.class));
        verify(wrongQuestionMapper).selectById(isA(Serializable.class));
        verify(practiceRecordMapper).selectList(isA(Wrapper.class));
        assertNull(actualWrongQuestion.getAnalysis());
        assertNull(actualWrongQuestion.getQuestionText());
        assertNull(actualWrongQuestion.getRefAnswer());
        assertNull(actualWrongQuestion.getOptions());
        assertEquals(1, actualWrongQuestion.getWrongCount().intValue());
        assertEquals(3, actualWrongQuestion.getReviewCount().intValue());
    }

    /**
     * Test {@link WrongBookServiceImpl#updateMastery(Integer, Integer, String)}.
     *
     * <p>Method under test: {@link WrongBookServiceImpl#updateMastery(Integer, Integer, String)}
     */
    @Test
    @DisplayName("Test updateMastery(Integer, Integer, String)")
    @Tag("MaintainedByDiffblue")
    void testUpdateMastery() {
        // Arrange
        WrongQuestion wrongQuestion = new WrongQuestion();
        wrongQuestion.setAddTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setId(1);
        wrongQuestion.setMasteryLevel("Mastery Level");
        wrongQuestion.setQuestionId(1);
        wrongQuestion.setReviewCount(3);
        wrongQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setUserId(1);
        wrongQuestion.setWrongCount(3);
        wrongQuestion.setWrongReason("Just cause");
        when(wrongQuestionMapper.updateById(Mockito.<WrongQuestion>any())).thenReturn(1);
        when(wrongQuestionMapper.selectById(Mockito.<Serializable>any())).thenReturn(wrongQuestion);
        when(examQuestionMapper.selectBatchIds(Mockito.<Collection<Serializable>>any()))
                .thenReturn(new ArrayList<>());
        when(practiceRecordMapper.selectList(Mockito.<Wrapper<PracticeRecord>>any()))
                .thenThrow(new BusinessException(1, "An error occurred"));

        // Act and Assert
        assertThrows(
                BusinessException.class, () -> wrongBookServiceImpl.updateMastery(1, 1, "MASTERED"));
        verify(examQuestionMapper).selectBatchIds(isA(Collection.class));
        verify(wrongQuestionMapper, atLeast(1)).selectById(isA(Serializable.class));
        verify(practiceRecordMapper).selectList(isA(Wrapper.class));
        verify(wrongQuestionMapper).updateById(isA(WrongQuestion.class));
    }

    /**
     * Test {@link WrongBookServiceImpl#updateMastery(Integer, Integer, String)}.
     *
     * <p>Method under test: {@link WrongBookServiceImpl#updateMastery(Integer, Integer, String)}
     */
    @Test
    @DisplayName("Test updateMastery(Integer, Integer, String)")
    @Tag("MaintainedByDiffblue")
    void testUpdateMastery2() {
        // Arrange
        when(wrongQuestionMapper.selectById(Mockito.<Serializable>any()))
                .thenThrow(new BusinessException(1, "An error occurred"));

        // Act and Assert
        assertThrows(
                BusinessException.class, () -> wrongBookServiceImpl.updateMastery(1, 1, "MASTERED"));
        verify(wrongQuestionMapper).selectById(isA(Serializable.class));
    }

    /**
     * Test {@link WrongBookServiceImpl#updateMastery(Integer, Integer, String)}.
     *
     * <p>Method under test: {@link WrongBookServiceImpl#updateMastery(Integer, Integer, String)}
     */
    @Test
    @DisplayName("Test updateMastery(Integer, Integer, String)")
    @Tag("MaintainedByDiffblue")
    void testUpdateMastery3() {
        // Arrange
        WrongQuestion wrongQuestion = new WrongQuestion();
        wrongQuestion.setAddTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setId(1);
        wrongQuestion.setMasteryLevel("Mastery Level");
        wrongQuestion.setQuestionId(1);
        wrongQuestion.setReviewCount(3);
        wrongQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setUserId(1);
        wrongQuestion.setWrongCount(3);
        wrongQuestion.setWrongReason("Just cause");
        when(wrongQuestionMapper.updateById(Mockito.<WrongQuestion>any()))
                .thenThrow(new BusinessException(1, "An error occurred"));
        when(wrongQuestionMapper.selectById(Mockito.<Serializable>any())).thenReturn(wrongQuestion);

        // Act and Assert
        assertThrows(
                BusinessException.class, () -> wrongBookServiceImpl.updateMastery(1, 1, "MASTERED"));
        verify(wrongQuestionMapper).selectById(isA(Serializable.class));
        verify(wrongQuestionMapper).updateById(isA(WrongQuestion.class));
    }

    /**
     * Test {@link WrongBookServiceImpl#updateMastery(Integer, Integer, String)}.
     *
     * <p>Method under test: {@link WrongBookServiceImpl#updateMastery(Integer, Integer, String)}
     */
    @Test
    @DisplayName("Test updateMastery(Integer, Integer, String)")
    @Tag("MaintainedByDiffblue")
    void testUpdateMastery4() {
        // Arrange
        WrongQuestion wrongQuestion = new WrongQuestion();
        wrongQuestion.setAddTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setId(1);
        wrongQuestion.setMasteryLevel("Mastery Level");
        wrongQuestion.setQuestionId(1);
        wrongQuestion.setReviewCount(3);
        wrongQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setUserId(1);
        wrongQuestion.setWrongCount(3);
        wrongQuestion.setWrongReason("Just cause");
        when(wrongQuestionMapper.updateById(Mockito.<WrongQuestion>any())).thenReturn(1);
        when(wrongQuestionMapper.selectById(Mockito.<Serializable>any())).thenReturn(wrongQuestion);

        ExamQuestion examQuestion = new ExamQuestion();
        examQuestion.setChapter("Chapter");
        examQuestion.setContentId(1);
        examQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        examQuestion.setDifficulty("Difficulty");
        examQuestion.setExamSubject("Hello from the Dreaming Spires");
        examQuestion.setId(1);
        examQuestion.setKnowledgePoint("Knowledge Point");
        examQuestion.setPaperId(1);
        examQuestion.setQType("Q Type");
        examQuestion.setScore(10.0d);
        examQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());

        ArrayList<ExamQuestion> examQuestionList = new ArrayList<>();
        examQuestionList.add(examQuestion);
        when(examQuestionMapper.selectBatchIds(Mockito.<Collection<Serializable>>any()))
                .thenReturn(examQuestionList);

        QuestionContent questionContent = new QuestionContent();
        questionContent.setAnalysis("Analysis");
        questionContent.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        questionContent.setId(1);
        questionContent.setOptionInfo("Option Info");
        questionContent.setQuestionText("Question Text");
        questionContent.setRefAnswer("Ref Answer");
        questionContent.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());

        ArrayList<QuestionContent> questionContentList = new ArrayList<>();
        questionContentList.add(questionContent);
        when(questionContentMapper.selectBatchIds(Mockito.<Collection<Serializable>>any()))
                .thenReturn(questionContentList);
        when(practiceRecordMapper.selectList(Mockito.<Wrapper<PracticeRecord>>any()))
                .thenReturn(new ArrayList<>());
        when(practiceQuestionSupport.parseOptions(Mockito.<String>any()))
                .thenThrow(new BusinessException(1, "An error occurred"));

        // Act and Assert
        assertThrows(
                BusinessException.class, () -> wrongBookServiceImpl.updateMastery(1, 1, "MASTERED"));
        verify(examQuestionMapper).selectBatchIds(isA(Collection.class));
        verify(questionContentMapper).selectBatchIds(isA(Collection.class));
        verify(wrongQuestionMapper, atLeast(1)).selectById(isA(Serializable.class));
        verify(practiceRecordMapper).selectList(isA(Wrapper.class));
        verify(wrongQuestionMapper).updateById(isA(WrongQuestion.class));
        verify(practiceQuestionSupport).parseOptions("Option Info");
    }

    /**
     * Test {@link WrongBookServiceImpl#updateMastery(Integer, Integer, String)}.
     *
     * <ul>
     *   <li>Given {@link WrongQuestionMapper}.
     *   <li>When {@code Mastery Level}.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#updateMastery(Integer, Integer, String)}
     */
    @Test
    @DisplayName(
            "Test updateMastery(Integer, Integer, String); given WrongQuestionMapper; when 'Mastery Level'")
    @Tag("MaintainedByDiffblue")
    void testUpdateMastery_givenWrongQuestionMapper_whenMasteryLevel() {
        // Arrange, Act and Assert
        assertThrows(
                BusinessException.class, () -> wrongBookServiceImpl.updateMastery(1, 1, "Mastery Level"));
    }

    /**
     * Test {@link WrongBookServiceImpl#updateMastery(Integer, Integer, String)}.
     *
     * <ul>
     *   <li>Given {@link WrongQuestionMapper}.
     *   <li>When {@code null}.
     *   <li>Then throw {@link BusinessException}.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#updateMastery(Integer, Integer, String)}
     */
    @Test
    @DisplayName(
            "Test updateMastery(Integer, Integer, String); given WrongQuestionMapper; when 'null'; then throw BusinessException")
    @Tag("MaintainedByDiffblue")
    void testUpdateMastery_givenWrongQuestionMapper_whenNull_thenThrowBusinessException() {
        // Arrange, Act and Assert
        assertThrows(BusinessException.class, () -> wrongBookServiceImpl.updateMastery(1, 1, null));
    }

    /**
     * Test {@link WrongBookServiceImpl#updateMastery(Integer, Integer, String)}.
     *
     * <ul>
     *   <li>Given {@link WrongQuestion} (default constructor) UserId is two.
     *   <li>Then throw {@link BusinessException}.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#updateMastery(Integer, Integer, String)}
     */
    @Test
    @DisplayName(
            "Test updateMastery(Integer, Integer, String); given WrongQuestion (default constructor) UserId is two; then throw BusinessException")
    @Tag("MaintainedByDiffblue")
    void testUpdateMastery_givenWrongQuestionUserIdIsTwo_thenThrowBusinessException() {
        // Arrange
        WrongQuestion wrongQuestion = new WrongQuestion();
        wrongQuestion.setAddTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setId(1);
        wrongQuestion.setMasteryLevel("Mastery Level");
        wrongQuestion.setQuestionId(1);
        wrongQuestion.setReviewCount(3);
        wrongQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setUserId(2);
        wrongQuestion.setWrongCount(3);
        wrongQuestion.setWrongReason("Just cause");
        when(wrongQuestionMapper.selectById(Mockito.<Serializable>any())).thenReturn(wrongQuestion);

        // Act and Assert
        assertThrows(
                BusinessException.class, () -> wrongBookServiceImpl.updateMastery(1, 1, "MASTERED"));
        verify(wrongQuestionMapper).selectById(isA(Serializable.class));
    }

    /**
     * Test {@link WrongBookServiceImpl#updateMastery(Integer, Integer, String)}.
     *
     * <ul>
     *   <li>Then return {@code Analysis}.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#updateMastery(Integer, Integer, String)}
     */
    @Test
    @DisplayName("Test updateMastery(Integer, Integer, String); then return 'Analysis'")
    @Tag("MaintainedByDiffblue")
    void testUpdateMastery_thenReturnAnalysis() {
        // Arrange
        WrongQuestion wrongQuestion = new WrongQuestion();
        wrongQuestion.setAddTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setId(1);
        wrongQuestion.setMasteryLevel("Mastery Level");
        wrongQuestion.setQuestionId(1);
        wrongQuestion.setReviewCount(3);
        wrongQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setUserId(1);
        wrongQuestion.setWrongCount(3);
        wrongQuestion.setWrongReason("Just cause");
        when(wrongQuestionMapper.updateById(Mockito.<WrongQuestion>any())).thenReturn(1);
        when(wrongQuestionMapper.selectById(Mockito.<Serializable>any())).thenReturn(wrongQuestion);

        ExamQuestion examQuestion = new ExamQuestion();
        examQuestion.setChapter("Chapter");
        examQuestion.setContentId(1);
        examQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        examQuestion.setDifficulty("Difficulty");
        examQuestion.setExamSubject("Hello from the Dreaming Spires");
        examQuestion.setId(1);
        examQuestion.setKnowledgePoint("Knowledge Point");
        examQuestion.setPaperId(1);
        examQuestion.setQType("Q Type");
        examQuestion.setScore(10.0d);
        examQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());

        ArrayList<ExamQuestion> examQuestionList = new ArrayList<>();
        examQuestionList.add(examQuestion);
        when(examQuestionMapper.selectBatchIds(Mockito.<Collection<Serializable>>any()))
                .thenReturn(examQuestionList);

        QuestionContent questionContent = new QuestionContent();
        questionContent.setAnalysis("Analysis");
        questionContent.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        questionContent.setId(1);
        questionContent.setOptionInfo("Option Info");
        questionContent.setQuestionText("Question Text");
        questionContent.setRefAnswer("Ref Answer");
        questionContent.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());

        ArrayList<QuestionContent> questionContentList = new ArrayList<>();
        questionContentList.add(questionContent);
        when(questionContentMapper.selectBatchIds(Mockito.<Collection<Serializable>>any()))
                .thenReturn(questionContentList);
        when(practiceRecordMapper.selectList(Mockito.<Wrapper<PracticeRecord>>any()))
                .thenReturn(new ArrayList<>());
        when(practiceQuestionSupport.parseOptions(Mockito.<String>any())).thenReturn(new ArrayList<>());

        // Act
        WrongBookQuestionVO actualUpdateMasteryResult =
                wrongBookServiceImpl.updateMastery(1, 1, "MASTERED");

        // Assert
        verify(examQuestionMapper).selectBatchIds(isA(Collection.class));
        verify(questionContentMapper).selectBatchIds(isA(Collection.class));
        verify(wrongQuestionMapper, atLeast(1)).selectById(isA(Serializable.class));
        verify(practiceRecordMapper).selectList(isA(Wrapper.class));
        verify(wrongQuestionMapper).updateById(isA(WrongQuestion.class));
        verify(practiceQuestionSupport).parseOptions("Option Info");
        assertEquals("Analysis", actualUpdateMasteryResult.getAnalysis());
        assertEquals("Question Text", actualUpdateMasteryResult.getQuestionText());
        assertEquals("Ref Answer", actualUpdateMasteryResult.getRefAnswer());
        assertTrue(actualUpdateMasteryResult.getOptions().isEmpty());
    }

    /**
     * Test {@link WrongBookServiceImpl#updateMastery(Integer, Integer, String)}.
     *
     * <ul>
     *   <li>Then return ReviewCount intValue is three.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#updateMastery(Integer, Integer, String)}
     */
    @Test
    @DisplayName(
            "Test updateMastery(Integer, Integer, String); then return ReviewCount intValue is three")
    @Tag("MaintainedByDiffblue")
    void testUpdateMastery_thenReturnReviewCountIntValueIsThree() {
        // Arrange
        WrongQuestion wrongQuestion = new WrongQuestion();
        wrongQuestion.setAddTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setId(1);
        wrongQuestion.setMasteryLevel("Mastery Level");
        wrongQuestion.setQuestionId(1);
        wrongQuestion.setReviewCount(3);
        wrongQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setUserId(1);
        wrongQuestion.setWrongCount(3);
        wrongQuestion.setWrongReason("Just cause");
        when(wrongQuestionMapper.updateById(Mockito.<WrongQuestion>any())).thenReturn(1);
        when(wrongQuestionMapper.selectById(Mockito.<Serializable>any())).thenReturn(wrongQuestion);

        ExamQuestion examQuestion = new ExamQuestion();
        examQuestion.setChapter("Chapter");
        examQuestion.setContentId(1);
        examQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        examQuestion.setDifficulty("Difficulty");
        examQuestion.setExamSubject("Hello from the Dreaming Spires");
        examQuestion.setId(1);
        examQuestion.setKnowledgePoint("Knowledge Point");
        examQuestion.setPaperId(1);
        examQuestion.setQType("Q Type");
        examQuestion.setScore(10.0d);
        examQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());

        ArrayList<ExamQuestion> examQuestionList = new ArrayList<>();
        examQuestionList.add(examQuestion);
        when(examQuestionMapper.selectBatchIds(Mockito.<Collection<Serializable>>any()))
                .thenReturn(examQuestionList);
        when(questionContentMapper.selectBatchIds(Mockito.<Collection<Serializable>>any()))
                .thenReturn(new ArrayList<>());
        when(practiceRecordMapper.selectList(Mockito.<Wrapper<PracticeRecord>>any()))
                .thenReturn(new ArrayList<>());

        // Act
        WrongBookQuestionVO actualUpdateMasteryResult =
                wrongBookServiceImpl.updateMastery(1, 1, "MASTERED");

        // Assert
        verify(examQuestionMapper).selectBatchIds(isA(Collection.class));
        verify(questionContentMapper).selectBatchIds(isA(Collection.class));
        verify(wrongQuestionMapper, atLeast(1)).selectById(isA(Serializable.class));
        verify(practiceRecordMapper).selectList(isA(Wrapper.class));
        verify(wrongQuestionMapper).updateById(isA(WrongQuestion.class));
        assertNull(actualUpdateMasteryResult.getAnalysis());
        assertNull(actualUpdateMasteryResult.getQuestionText());
        assertNull(actualUpdateMasteryResult.getRefAnswer());
        assertNull(actualUpdateMasteryResult.getOptions());
        assertEquals(3, actualUpdateMasteryResult.getReviewCount().intValue());
        assertEquals(3, actualUpdateMasteryResult.getWrongCount().intValue());
    }

    /**
     * Test {@link WrongBookServiceImpl#updateMastery(Integer, Integer, String)}.
     *
     * <ul>
     *   <li>Then return ReviewCount intValue is zero.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#updateMastery(Integer, Integer, String)}
     */
    @Test
    @DisplayName(
            "Test updateMastery(Integer, Integer, String); then return ReviewCount intValue is zero")
    @Tag("MaintainedByDiffblue")
    void testUpdateMastery_thenReturnReviewCountIntValueIsZero() {
        // Arrange
        WrongQuestion wrongQuestion = new WrongQuestion();
        wrongQuestion.setAddTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setId(1);
        wrongQuestion.setMasteryLevel("Mastery Level");
        wrongQuestion.setQuestionId(1);
        wrongQuestion.setReviewCount(null);
        wrongQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setUserId(1);
        wrongQuestion.setWrongCount(3);
        wrongQuestion.setWrongReason("Just cause");
        when(wrongQuestionMapper.updateById(Mockito.<WrongQuestion>any())).thenReturn(1);
        when(wrongQuestionMapper.selectById(Mockito.<Serializable>any())).thenReturn(wrongQuestion);

        ExamQuestion examQuestion = new ExamQuestion();
        examQuestion.setChapter("Chapter");
        examQuestion.setContentId(1);
        examQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        examQuestion.setDifficulty("Difficulty");
        examQuestion.setExamSubject("Hello from the Dreaming Spires");
        examQuestion.setId(1);
        examQuestion.setKnowledgePoint("Knowledge Point");
        examQuestion.setPaperId(1);
        examQuestion.setQType("Q Type");
        examQuestion.setScore(10.0d);
        examQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());

        ArrayList<ExamQuestion> examQuestionList = new ArrayList<>();
        examQuestionList.add(examQuestion);
        when(examQuestionMapper.selectBatchIds(Mockito.<Collection<Serializable>>any()))
                .thenReturn(examQuestionList);
        when(questionContentMapper.selectBatchIds(Mockito.<Collection<Serializable>>any()))
                .thenReturn(new ArrayList<>());
        when(practiceRecordMapper.selectList(Mockito.<Wrapper<PracticeRecord>>any()))
                .thenReturn(new ArrayList<>());

        // Act
        WrongBookQuestionVO actualUpdateMasteryResult =
                wrongBookServiceImpl.updateMastery(1, 1, "MASTERED");

        // Assert
        verify(examQuestionMapper).selectBatchIds(isA(Collection.class));
        verify(questionContentMapper).selectBatchIds(isA(Collection.class));
        verify(wrongQuestionMapper, atLeast(1)).selectById(isA(Serializable.class));
        verify(practiceRecordMapper).selectList(isA(Wrapper.class));
        verify(wrongQuestionMapper).updateById(isA(WrongQuestion.class));
        assertNull(actualUpdateMasteryResult.getAnalysis());
        assertNull(actualUpdateMasteryResult.getQuestionText());
        assertNull(actualUpdateMasteryResult.getRefAnswer());
        assertNull(actualUpdateMasteryResult.getOptions());
        assertEquals(0, actualUpdateMasteryResult.getReviewCount().intValue());
        assertEquals(3, actualUpdateMasteryResult.getWrongCount().intValue());
    }

    /**
     * Test {@link WrongBookServiceImpl#updateMastery(Integer, Integer, String)}.
     *
     * <ul>
     *   <li>Then return WrongCount intValue is one.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#updateMastery(Integer, Integer, String)}
     */
    @Test
    @DisplayName(
            "Test updateMastery(Integer, Integer, String); then return WrongCount intValue is one")
    @Tag("MaintainedByDiffblue")
    void testUpdateMastery_thenReturnWrongCountIntValueIsOne() {
        // Arrange
        WrongQuestion wrongQuestion = new WrongQuestion();
        wrongQuestion.setAddTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setId(1);
        wrongQuestion.setMasteryLevel("Mastery Level");
        wrongQuestion.setQuestionId(1);
        wrongQuestion.setReviewCount(3);
        wrongQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setUserId(1);
        wrongQuestion.setWrongCount(null);
        wrongQuestion.setWrongReason("Just cause");
        when(wrongQuestionMapper.updateById(Mockito.<WrongQuestion>any())).thenReturn(1);
        when(wrongQuestionMapper.selectById(Mockito.<Serializable>any())).thenReturn(wrongQuestion);

        ExamQuestion examQuestion = new ExamQuestion();
        examQuestion.setChapter("Chapter");
        examQuestion.setContentId(1);
        examQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        examQuestion.setDifficulty("Difficulty");
        examQuestion.setExamSubject("Hello from the Dreaming Spires");
        examQuestion.setId(1);
        examQuestion.setKnowledgePoint("Knowledge Point");
        examQuestion.setPaperId(1);
        examQuestion.setQType("Q Type");
        examQuestion.setScore(10.0d);
        examQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());

        ArrayList<ExamQuestion> examQuestionList = new ArrayList<>();
        examQuestionList.add(examQuestion);
        when(examQuestionMapper.selectBatchIds(Mockito.<Collection<Serializable>>any()))
                .thenReturn(examQuestionList);
        when(questionContentMapper.selectBatchIds(Mockito.<Collection<Serializable>>any()))
                .thenReturn(new ArrayList<>());
        when(practiceRecordMapper.selectList(Mockito.<Wrapper<PracticeRecord>>any()))
                .thenReturn(new ArrayList<>());

        // Act
        WrongBookQuestionVO actualUpdateMasteryResult =
                wrongBookServiceImpl.updateMastery(1, 1, "MASTERED");

        // Assert
        verify(examQuestionMapper).selectBatchIds(isA(Collection.class));
        verify(questionContentMapper).selectBatchIds(isA(Collection.class));
        verify(wrongQuestionMapper, atLeast(1)).selectById(isA(Serializable.class));
        verify(practiceRecordMapper).selectList(isA(Wrapper.class));
        verify(wrongQuestionMapper).updateById(isA(WrongQuestion.class));
        assertNull(actualUpdateMasteryResult.getAnalysis());
        assertNull(actualUpdateMasteryResult.getQuestionText());
        assertNull(actualUpdateMasteryResult.getRefAnswer());
        assertNull(actualUpdateMasteryResult.getOptions());
        assertEquals(1, actualUpdateMasteryResult.getWrongCount().intValue());
        assertEquals(3, actualUpdateMasteryResult.getReviewCount().intValue());
    }

    /**
     * Test {@link WrongBookServiceImpl#deleteWrongQuestion(Integer, Integer)}.
     *
     * <p>Method under test: {@link WrongBookServiceImpl#deleteWrongQuestion(Integer, Integer)}
     */
    @Test
    @DisplayName("Test deleteWrongQuestion(Integer, Integer)")
    @Tag("MaintainedByDiffblue")
    void testDeleteWrongQuestion() {
        // Arrange
        when(wrongQuestionMapper.selectById(Mockito.<Serializable>any()))
                .thenThrow(new BusinessException(404, "An error occurred"));

        // Act and Assert
        assertThrows(BusinessException.class, () -> wrongBookServiceImpl.deleteWrongQuestion(1, 1));
        verify(wrongQuestionMapper).selectById(isA(Serializable.class));
    }

    /**
     * Test {@link WrongBookServiceImpl#deleteWrongQuestion(Integer, Integer)}.
     *
     * <ul>
     *   <li>Given {@link WrongQuestionMapper}.
     *   <li>When {@code null}.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#deleteWrongQuestion(Integer, Integer)}
     */
    @Test
    @DisplayName("Test deleteWrongQuestion(Integer, Integer); given WrongQuestionMapper; when 'null'")
    @Tag("MaintainedByDiffblue")
    void testDeleteWrongQuestion_givenWrongQuestionMapper_whenNull() {
        // Arrange, Act and Assert
        assertThrows(BusinessException.class, () -> wrongBookServiceImpl.deleteWrongQuestion(1, null));
    }

    /**
     * Test {@link WrongBookServiceImpl#deleteWrongQuestion(Integer, Integer)}.
     *
     * <ul>
     *   <li>Given {@link WrongQuestion} (default constructor) UserId is two.
     *   <li>Then throw {@link BusinessException}.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#deleteWrongQuestion(Integer, Integer)}
     */
    @Test
    @DisplayName(
            "Test deleteWrongQuestion(Integer, Integer); given WrongQuestion (default constructor) UserId is two; then throw BusinessException")
    @Tag("MaintainedByDiffblue")
    void testDeleteWrongQuestion_givenWrongQuestionUserIdIsTwo_thenThrowBusinessException() {
        // Arrange
        WrongQuestion wrongQuestion = new WrongQuestion();
        wrongQuestion.setAddTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setId(1);
        wrongQuestion.setMasteryLevel("Mastery Level");
        wrongQuestion.setQuestionId(1);
        wrongQuestion.setReviewCount(3);
        wrongQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setUserId(2);
        wrongQuestion.setWrongCount(3);
        wrongQuestion.setWrongReason("Just cause");
        when(wrongQuestionMapper.selectById(Mockito.<Serializable>any())).thenReturn(wrongQuestion);

        // Act and Assert
        assertThrows(BusinessException.class, () -> wrongBookServiceImpl.deleteWrongQuestion(1, 1));
        verify(wrongQuestionMapper).selectById(isA(Serializable.class));
    }

    /**
     * Test {@link WrongBookServiceImpl#deleteWrongQuestion(Integer, Integer)}.
     *
     * <ul>
     *   <li>Then return {@code false}.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#deleteWrongQuestion(Integer, Integer)}
     */
    @Test
    @DisplayName("Test deleteWrongQuestion(Integer, Integer); then return 'false'")
    @Tag("MaintainedByDiffblue")
    void testDeleteWrongQuestion_thenReturnFalse() {
        // Arrange
        WrongQuestion wrongQuestion = new WrongQuestion();
        wrongQuestion.setAddTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setId(1);
        wrongQuestion.setMasteryLevel("Mastery Level");
        wrongQuestion.setQuestionId(1);
        wrongQuestion.setReviewCount(3);
        wrongQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setUserId(1);
        wrongQuestion.setWrongCount(3);
        wrongQuestion.setWrongReason("Just cause");
        when(wrongQuestionMapper.deleteById(Mockito.<Serializable>any())).thenReturn(0);
        when(wrongQuestionMapper.selectById(Mockito.<Serializable>any())).thenReturn(wrongQuestion);

        // Act
        boolean actualDeleteWrongQuestionResult = wrongBookServiceImpl.deleteWrongQuestion(1, 1);

        // Assert
        verify(wrongQuestionMapper).deleteById(isA(Serializable.class));
        verify(wrongQuestionMapper).selectById(isA(Serializable.class));
        assertFalse(actualDeleteWrongQuestionResult);
    }

    /**
     * Test {@link WrongBookServiceImpl#deleteWrongQuestion(Integer, Integer)}.
     *
     * <ul>
     *   <li>Then return {@code true}.
     * </ul>
     *
     * <p>Method under test: {@link WrongBookServiceImpl#deleteWrongQuestion(Integer, Integer)}
     */
    @Test
    @DisplayName("Test deleteWrongQuestion(Integer, Integer); then return 'true'")
    @Tag("MaintainedByDiffblue")
    void testDeleteWrongQuestion_thenReturnTrue() {
        // Arrange
        WrongQuestion wrongQuestion = new WrongQuestion();
        wrongQuestion.setAddTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setCreateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setId(1);
        wrongQuestion.setMasteryLevel("Mastery Level");
        wrongQuestion.setQuestionId(1);
        wrongQuestion.setReviewCount(3);
        wrongQuestion.setUpdateTime(LocalDate.of(1970, 1, 1).atStartOfDay());
        wrongQuestion.setUserId(1);
        wrongQuestion.setWrongCount(3);
        wrongQuestion.setWrongReason("Just cause");
        when(wrongQuestionMapper.deleteById(Mockito.<Serializable>any())).thenReturn(1);
        when(wrongQuestionMapper.selectById(Mockito.<Serializable>any())).thenReturn(wrongQuestion);

        // Act
        boolean actualDeleteWrongQuestionResult = wrongBookServiceImpl.deleteWrongQuestion(1, 1);

        // Assert
        verify(wrongQuestionMapper).deleteById(isA(Serializable.class));
        verify(wrongQuestionMapper).selectById(isA(Serializable.class));
        assertTrue(actualDeleteWrongQuestionResult);
    }
}
