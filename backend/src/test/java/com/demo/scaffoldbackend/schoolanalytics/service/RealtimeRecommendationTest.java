package com.demo.scaffoldbackend.schoolanalytics.service;

import com.demo.scaffoldbackend.config.JwtUtil;
import com.demo.scaffoldbackend.entity.SchoolMajor;
import com.demo.scaffoldbackend.mapper.SchoolMajorMapper;
import com.demo.scaffoldbackend.schoolanalytics.controller.RecommendationStreamController;
import com.demo.scaffoldbackend.schoolanalytics.dto.RecommendQueryDTO;
import com.demo.scaffoldbackend.schoolanalytics.vo.BehaviorProfileVO;
import com.demo.scaffoldbackend.schoolanalytics.vo.RecommendItemVO;
import com.demo.scaffoldbackend.schoolanalytics.vo.RecommendResultVO;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class RealtimeRecommendationTest {
    SchoolRecommendService recommendations;
    StringRedisTemplate redis;
    RecommendationStreamService streams;
    MockMvc mvc;

    @BeforeEach
    void setup() {
        recommendations = mock(SchoolRecommendService.class);
        redis = mock(StringRedisTemplate.class, RETURNS_DEEP_STUBS);
        JwtUtil jwt = mock(JwtUtil.class);
        Claims claims = mock(Claims.class);
        when(jwt.parse("token")).thenReturn(claims);
        when(claims.get("type", String.class)).thenReturn("access");
        when(claims.getSubject()).thenReturn("7");
        when(redis.opsForValue().get("auth:session:7")).thenReturn("token");
        streams = new RecommendationStreamService(recommendations, redis, jwt, new ObjectMapper());
        mvc = MockMvcBuilders.standaloneSetup(new RecommendationStreamController(streams)).build();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("7", "test", List.of()));
    }

    @AfterEach
    void cleanup() {
        streams.shutdown();
        SecurityContextHolder.clearContext();
    }

    RecommendResultVO result(String note) {
        RecommendResultVO result = new RecommendResultVO();
        result.setRush(List.of()); result.setSteady(List.of()); result.setSafe(List.of()); result.setNotRecommended(List.of());
        result.setStrategyNote(note); result.setGeneratedAt(LocalDateTime.now());
        return result;
    }

    MvcResult open() throws Exception {
        return mvc.perform(post("/api/school/recommend/stream").header("Authorization", "Bearer token")
                .contentType("application/json").content("{\"major\":\"计算机\",\"score\":350,\"userId\":999}"))
                .andReturn();
    }

    @Test
    void streamUsesAuthenticatedIdentityAndSendsSnapshot() throws Exception {
        when(recommendations.recommend(any())).thenAnswer(call -> {
            assertEquals(7, ((RecommendQueryDTO) call.getArgument(0)).getUserId());
            return result("initial");
        });
        var response = open();
        assertTrue(response.getRequest().isAsyncStarted());
        assertTrue(response.getResponse().getContentAsString().contains("event:recommendation"));
        assertTrue(response.getResponse().getContentAsString().contains("initial"));
        streams.refresh();
        verify(redis.opsForValue()).get("auth:session:7");
        verify(redis.opsForValue(), never()).get("auth:session:999");
    }

    @Test
    void unchangedDataOnlyHeartbeatsAndChangedBehaviorPushesAgain() throws Exception {
        when(recommendations.recommend(any())).thenReturn(result("before"), result("before"), result("after"));
        var response = open();
        streams.refresh();
        String first = response.getResponse().getContentAsString();
        assertEquals(1, first.split("event:recommendation", -1).length - 1);
        assertEquals(2, first.split("event:heartbeat", -1).length - 1);
        streams.refresh();
        assertEquals(2, response.getResponse().getContentAsString().split("event:recommendation", -1).length - 1);
        assertTrue(response.getResponse().getContentAsString().contains("after"));
    }

    @Test
    void logoutTerminatesAndRemovesSubscription() throws Exception {
        when(recommendations.recommend(any())).thenReturn(result("initial"));
        var response = open();
        when(redis.opsForValue().get("auth:session:7")).thenReturn(null);
        streams.refresh();
        assertTrue(response.getResponse().getContentAsString().contains("auth-expired"));
        streams.refresh();
        verify(recommendations, times(1)).recommend(any());
    }

    @Test
    void dataFailureIsExplicitAndCanRecover() throws Exception {
        when(recommendations.recommend(any())).thenReturn(result("initial"))
                .thenThrow(new IllegalStateException("redis offline")).thenReturn(result("recovered"));
        var response = open();
        streams.refresh();
        assertTrue(response.getResponse().getContentAsString().contains("event:unavailable"));
        streams.refresh();
        assertTrue(response.getResponse().getContentAsString().contains("recovered"));
    }

    @Test
    void redisOutageIsNotMistakenForLogout() throws Exception {
        when(recommendations.recommend(any())).thenReturn(result("initial"));
        var response = open();
        when(redis.opsForValue().get("auth:session:7")).thenThrow(new IllegalStateException("offline"));
        streams.refresh();
        assertTrue(response.getResponse().getContentAsString().contains("event:unavailable"));
        assertFalse(response.getResponse().getContentAsString().contains("auth-expired"));
        var values = redis.opsForValue();
        doReturn("token").when(values).get("auth:session:7");
        streams.refresh();
        verify(recommendations, times(2)).recommend(any());
    }

    @Test
    void connectionLimitPreventsUnboundedSubscriptions() {
        when(recommendations.recommend(any())).thenReturn(result("initial"));
        for (int i = 0; i < 4; i++) {
            streams.subscribe(7, "token", new RecommendQueryDTO());
        }
        assertThrows(com.demo.scaffoldbackend.common.exception.BusinessException.class,
                () -> streams.subscribe(7, "token", new RecommendQueryDTO()));
    }

    @Test
    void interestsChangeRankingButNeverRiskOrProbability() {
        SchoolMajorMapper schools = mock(SchoolMajorMapper.class);
        SchoolHeatQueryService heat = mock(SchoolHeatQueryService.class);
        SchoolRecommendService service = new SchoolRecommendService(schools, heat);
        SchoolMajor first = school(1, "A校"); SchoolMajor second = school(2, "B校");
        when(schools.selectList(any())).thenReturn(List.of(first, second));
        BehaviorProfileVO profile = new BehaviorProfileVO(); profile.setTopSchools(List.of());
        when(heat.profile(7)).thenReturn(profile);
        RecommendQueryDTO query = new RecommendQueryDTO(); query.setMajor("计算机"); query.setScore(350); query.setUserId(7);
        var before = service.recommend(query);
        assertEquals("A校", before.getSteady().get(0).getSchool());
        BehaviorProfileVO.TopSchool interest = new BehaviorProfileVO.TopSchool(); interest.setSchool("B校"); interest.setScore(20D);
        profile.setTopSchools(List.of(interest));
        var after = service.recommend(query);
        assertEquals("B校", after.getSteady().get(0).getSchool());
        assertEquals(before.getSteady().get(1).getProbabilityHigh(), after.getSteady().get(0).getProbabilityHigh());
        assertEquals("稳", after.getSteady().get(0).getRiskLevel());
        assertEquals(100D, after.getSteady().get(0).getBehaviorScore());
        assertTrue(after.getSteady().get(0).getReasons().stream().anyMatch(r -> r.contains("兴趣")));
        interest.setScore(-3D);
        assertEquals(0D, service.recommend(query).getSteady().get(1).getBehaviorScore());
    }

    SchoolMajor school(int id, String name) {
        SchoolMajor school = new SchoolMajor(); school.setId(id); school.setSchool(name); school.setMajor("计算机");
        school.setScoreLine(345D); school.setRatio(1D); return school;
    }
}
