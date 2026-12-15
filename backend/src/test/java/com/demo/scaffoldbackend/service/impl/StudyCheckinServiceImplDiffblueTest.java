package com.demo.scaffoldbackend.service.impl;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.isA;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.demo.scaffoldbackend.common.exception.BusinessException;
import com.demo.scaffoldbackend.dto.StudyCheckinDTO;
import com.demo.scaffoldbackend.kafka.StudyCheckinKafkaProducer;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.JsonSetter.Value;
import com.fasterxml.jackson.annotation.Nulls;

import java.util.function.UnaryOperator;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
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

@ExtendWith(MockitoExtension.class)
class StudyCheckinServiceImplDiffblueTest {
    @Mock
    private StringRedisTemplate stringRedisTemplate;

    @InjectMocks
    private StudyCheckinServiceImpl studyCheckinServiceImpl;

    /**
     * Test {@link StudyCheckinServiceImpl#checkIn(StudyCheckinDTO)}.
     *
     * <ul>
     *   <li>Then throw {@link BusinessException}.
     * </ul>
     *
     * <p>Method under test: {@link StudyCheckinServiceImpl#checkIn(StudyCheckinDTO)}
     */
    @Test
    @DisplayName("Test checkIn(StudyCheckinDTO); then throw BusinessException")
    @Tag("MaintainedByDiffblue")
    void testCheckIn_thenThrowBusinessException() {
        // Arrange
        when(stringRedisTemplate.opsForValue())
                .thenThrow(new BusinessException(5, "An error occurred"));

        StudyCheckinDTO dto = new StudyCheckinDTO();
        dto.setMinutes(1);
        dto.setSubject("Hello from the Dreaming Spires");
        dto.setUserId(1);

        // Act and Assert
        assertThrows(BusinessException.class, () -> studyCheckinServiceImpl.checkIn(dto));
        verify(stringRedisTemplate).opsForValue();
    }

    /**
     * Test {@link StudyCheckinServiceImpl#overview(Integer)}.
     *
     * <ul>
     *   <li>Then throw {@link BusinessException}.
     * </ul>
     *
     * <p>Method under test: {@link StudyCheckinServiceImpl#overview(Integer)}
     */
    @Test
    @DisplayName("Test overview(Integer); then throw BusinessException")
    @Tag("MaintainedByDiffblue")
    void testOverview_thenThrowBusinessException() {
        // Arrange
        when(stringRedisTemplate.opsForHash()).thenThrow(new BusinessException(1, "An error occurred"));

        // Act and Assert
        assertThrows(BusinessException.class, () -> studyCheckinServiceImpl.overview(1));
        verify(stringRedisTemplate).opsForHash();
    }

    /**
     * Test {@link StudyCheckinServiceImpl#streakRank(int)}.
     *
     * <ul>
     *   <li>Then throw {@link BusinessException}.
     * </ul>
     *
     * <p>Method under test: {@link StudyCheckinServiceImpl#streakRank(int)}
     */
    @Test
    @DisplayName("Test streakRank(int); then throw BusinessException")
    @Tag("MaintainedByDiffblue")
    void testStreakRank_thenThrowBusinessException() {
        // Arrange
        when(stringRedisTemplate.opsForZSet()).thenThrow(new BusinessException(1, "An error occurred"));

        // Act and Assert
        assertThrows(BusinessException.class, () -> studyCheckinServiceImpl.streakRank(1));
        verify(stringRedisTemplate).opsForZSet();
    }

    /**
     * Test {@link StudyCheckinServiceImpl#streakRank(int)}.
     *
     * <ul>
     *   <li>When one hundred one.
     *   <li>Then throw {@link IllegalArgumentException}.
     * </ul>
     *
     * <p>Method under test: {@link StudyCheckinServiceImpl#streakRank(int)}
     */
    @Test
    @DisplayName("Test streakRank(int); when one hundred one; then throw IllegalArgumentException")
    @Tag("MaintainedByDiffblue")
    void testStreakRank_whenOneHundredOne_thenThrowIllegalArgumentException() {
        // Arrange
        ProducerFactory<String, String> producerFactory = mock(ProducerFactory.class);
        when(producerFactory.transactionCapable()).thenReturn(true);
        KafkaTemplate<String, String> kafkaTemplate = new KafkaTemplate<>(producerFactory);

        UnaryOperator<Value> handler = mock(UnaryOperator.class);
        when(handler.apply(Mockito.<Value>any())).thenReturn(Value.construct(Nulls.SET, Nulls.SET));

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

        StudyCheckinKafkaProducer producer = new StudyCheckinKafkaProducer(kafkaTemplate, objectMapper);
        StudyCheckinServiceImpl studyCheckinServiceImpl =
                new StudyCheckinServiceImpl(new StringRedisTemplate(), producer);

        // Act and Assert
        assertThrows(IllegalArgumentException.class, () -> studyCheckinServiceImpl.streakRank(101));
        verify(handler).apply(isA(Value.class));
        verify(producerFactory).transactionCapable();
        verify(feature).getMask();
        verify(feature).featureIndex();
    }

    /**
     * Test {@link StudyCheckinServiceImpl#streakRank(int)}.
     *
     * <ul>
     *   <li>When zero.
     *   <li>Then throw {@link IllegalArgumentException}.
     * </ul>
     *
     * <p>Method under test: {@link StudyCheckinServiceImpl#streakRank(int)}
     */
    @Test
    @DisplayName("Test streakRank(int); when zero; then throw IllegalArgumentException")
    @Tag("MaintainedByDiffblue")
    void testStreakRank_whenZero_thenThrowIllegalArgumentException() {
        // Arrange
        ProducerFactory<String, String> producerFactory = mock(ProducerFactory.class);
        when(producerFactory.transactionCapable()).thenReturn(true);
        KafkaTemplate<String, String> kafkaTemplate = new KafkaTemplate<>(producerFactory);

        UnaryOperator<Value> handler = mock(UnaryOperator.class);
        when(handler.apply(Mockito.<Value>any())).thenReturn(Value.construct(Nulls.SET, Nulls.SET));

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

        StudyCheckinKafkaProducer producer = new StudyCheckinKafkaProducer(kafkaTemplate, objectMapper);
        StudyCheckinServiceImpl studyCheckinServiceImpl =
                new StudyCheckinServiceImpl(new StringRedisTemplate(), producer);

        // Act and Assert
        assertThrows(IllegalArgumentException.class, () -> studyCheckinServiceImpl.streakRank(0));
        verify(handler).apply(isA(Value.class));
        verify(producerFactory).transactionCapable();
        verify(feature).getMask();
        verify(feature).featureIndex();
    }

    /**
     * Test {@link StudyCheckinServiceImpl#todayMinutesRank(int)}.
     *
     * <ul>
     *   <li>Then throw {@link BusinessException}.
     * </ul>
     *
     * <p>Method under test: {@link StudyCheckinServiceImpl#todayMinutesRank(int)}
     */
    @Test
    @DisplayName("Test todayMinutesRank(int); then throw BusinessException")
    @Tag("MaintainedByDiffblue")
    void testTodayMinutesRank_thenThrowBusinessException() {
        // Arrange
        when(stringRedisTemplate.opsForZSet()).thenThrow(new BusinessException(1, "An error occurred"));

        // Act and Assert
        assertThrows(BusinessException.class, () -> studyCheckinServiceImpl.todayMinutesRank(1));
        verify(stringRedisTemplate).opsForZSet();
    }

    /**
     * Test {@link StudyCheckinServiceImpl#todayMinutesRank(int)}.
     *
     * <ul>
     *   <li>When one hundred one.
     *   <li>Then throw {@link IllegalArgumentException}.
     * </ul>
     *
     * <p>Method under test: {@link StudyCheckinServiceImpl#todayMinutesRank(int)}
     */
    @Test
    @DisplayName(
            "Test todayMinutesRank(int); when one hundred one; then throw IllegalArgumentException")
    @Tag("MaintainedByDiffblue")
    void testTodayMinutesRank_whenOneHundredOne_thenThrowIllegalArgumentException() {
        // Arrange
        ProducerFactory<String, String> producerFactory = mock(ProducerFactory.class);
        when(producerFactory.transactionCapable()).thenReturn(true);
        KafkaTemplate<String, String> kafkaTemplate = new KafkaTemplate<>(producerFactory);

        UnaryOperator<Value> handler = mock(UnaryOperator.class);
        when(handler.apply(Mockito.<Value>any())).thenReturn(Value.construct(Nulls.SET, Nulls.SET));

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

        StudyCheckinKafkaProducer producer = new StudyCheckinKafkaProducer(kafkaTemplate, objectMapper);
        StudyCheckinServiceImpl studyCheckinServiceImpl =
                new StudyCheckinServiceImpl(new StringRedisTemplate(), producer);

        // Act and Assert
        assertThrows(
                IllegalArgumentException.class, () -> studyCheckinServiceImpl.todayMinutesRank(101));
        verify(handler).apply(isA(Value.class));
        verify(producerFactory).transactionCapable();
        verify(feature).getMask();
        verify(feature).featureIndex();
    }

    /**
     * Test {@link StudyCheckinServiceImpl#todayMinutesRank(int)}.
     *
     * <ul>
     *   <li>When zero.
     *   <li>Then throw {@link IllegalArgumentException}.
     * </ul>
     *
     * <p>Method under test: {@link StudyCheckinServiceImpl#todayMinutesRank(int)}
     */
    @Test
    @DisplayName("Test todayMinutesRank(int); when zero; then throw IllegalArgumentException")
    @Tag("MaintainedByDiffblue")
    void testTodayMinutesRank_whenZero_thenThrowIllegalArgumentException() {
        // Arrange
        ProducerFactory<String, String> producerFactory = mock(ProducerFactory.class);
        when(producerFactory.transactionCapable()).thenReturn(true);
        KafkaTemplate<String, String> kafkaTemplate = new KafkaTemplate<>(producerFactory);

        UnaryOperator<Value> handler = mock(UnaryOperator.class);
        when(handler.apply(Mockito.<Value>any())).thenReturn(Value.construct(Nulls.SET, Nulls.SET));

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

        StudyCheckinKafkaProducer producer = new StudyCheckinKafkaProducer(kafkaTemplate, objectMapper);
        StudyCheckinServiceImpl studyCheckinServiceImpl =
                new StudyCheckinServiceImpl(new StringRedisTemplate(), producer);

        // Act and Assert
        assertThrows(IllegalArgumentException.class, () -> studyCheckinServiceImpl.todayMinutesRank(0));
        verify(handler).apply(isA(Value.class));
        verify(producerFactory).transactionCapable();
        verify(feature).getMask();
        verify(feature).featureIndex();
    }

    /**
     * Test {@link StudyCheckinServiceImpl#evictOverviewCache(Integer)}.
     *
     * <ul>
     *   <li>Given {@link StringRedisTemplate} {@link StringRedisTemplate#delete(Object)} return
     *       {@code true}.
     * </ul>
     *
     * <p>Method under test: {@link StudyCheckinServiceImpl#evictOverviewCache(Integer)}
     */
    @Test
    @DisplayName(
            "Test evictOverviewCache(Integer); given StringRedisTemplate delete(Object) return 'true'")
    @Tag("MaintainedByDiffblue")
    void testEvictOverviewCache_givenStringRedisTemplateDeleteReturnTrue() {
        // Arrange
        when(stringRedisTemplate.delete(Mockito.<String>any())).thenReturn(true);

        // Act
        studyCheckinServiceImpl.evictOverviewCache(1);

        // Assert
        verify(stringRedisTemplate).delete("study:overview:1");
    }

    /**
     * Test {@link StudyCheckinServiceImpl#evictOverviewCache(Integer)}.
     *
     * <ul>
     *   <li>Then throw {@link BusinessException}.
     * </ul>
     *
     * <p>Method under test: {@link StudyCheckinServiceImpl#evictOverviewCache(Integer)}
     */
    @Test
    @DisplayName("Test evictOverviewCache(Integer); then throw BusinessException")
    @Tag("MaintainedByDiffblue")
    void testEvictOverviewCache_thenThrowBusinessException() {
        // Arrange
        when(stringRedisTemplate.delete(Mockito.<String>any()))
                .thenThrow(new BusinessException(1, "An error occurred"));

        // Act and Assert
        assertThrows(BusinessException.class, () -> studyCheckinServiceImpl.evictOverviewCache(1));
        verify(stringRedisTemplate).delete("study:overview:1");
    }
}
