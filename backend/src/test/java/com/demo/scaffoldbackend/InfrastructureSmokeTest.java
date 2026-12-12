package com.demo.scaffoldbackend;

import org.apache.kafka.clients.admin.AdminClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Duration;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

/** Explicit opt-in, read-only probes. No keys, topics or business rows are created. */
@EnabledIfEnvironmentVariable(named = "INFRA_SMOKE", matches = "true")
class InfrastructureSmokeTest {
    String setting(String key, String fallback) throws Exception {
        String value = System.getenv(key);
        if(value != null) return value;
        Properties properties = new Properties();
        if(Files.exists(Path.of(".env"))) {
            try(var reader = Files.newBufferedReader(Path.of(".env"))) { properties.load(reader); }
        }
        return properties.getProperty(key, fallback);
    }
    @Test void mysqlExecutesReadOnlyQuery() throws Exception {
        String url = setting("DB_URL", "jdbc:mysql://127.0.0.1:"+setting("DB_PORT","3380")+
            "/kaoyan?serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true");
        try(var db = DriverManager.getConnection(url, setting("DB_USERNAME",""), setting("DB_PASSWORD",""));
            var statement = db.createStatement()) {
            statement.setQueryTimeout(5);
            try(var result = statement.executeQuery("select 1")) {
                assertTrue(result.next()); assertEquals(1,result.getInt(1));
            }
        }
    }
    @Test void redisRespondsToAuthenticatedPing() throws Exception {
        var configuration = new RedisStandaloneConfiguration(setting("REDIS_HOST","127.0.0.1"),
            Integer.parseInt(setting("REDIS_PORT","6379")));
        String password = setting("REDIS_PASSWORD","");
        if(!password.isEmpty()) configuration.setPassword(password);
        var client = LettuceClientConfiguration.builder().commandTimeout(Duration.ofSeconds(5)).build();
        var factory = new LettuceConnectionFactory(configuration, client);
        try {
            factory.afterPropertiesSet(); factory.start();
            try(var connection = factory.getConnection()) { assertEquals("PONG",connection.ping()); }
        } finally { factory.destroy(); }
    }
    @Test void kafkaReturnsBrokerMetadata() throws Exception {
        try(var admin = AdminClient.create(Map.of(
            "bootstrap.servers",setting("KAFKA_BOOTSTRAP","127.0.0.1:9092"),
            "request.timeout.ms","5000", "default.api.timeout.ms","10000"))) {
            var cluster = admin.describeCluster();
            assertFalse(cluster.nodes().get(12,TimeUnit.SECONDS).isEmpty());
            assertNotNull(cluster.clusterId().get(12,TimeUnit.SECONDS));
        }
    }
}
