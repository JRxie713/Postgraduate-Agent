package com.demo.scaffoldbackend;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

// WebSocket configuration requires the embedded servlet container, absent in MOCK mode.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ScaffoldBackendApplicationTests {

    @Test
    void contextLoads() {
    }

}
