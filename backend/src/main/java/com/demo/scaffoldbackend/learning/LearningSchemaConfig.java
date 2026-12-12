package com.demo.scaffoldbackend.learning;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import javax.sql.DataSource;

@Configuration
public class LearningSchemaConfig {

    /** Additive and repeatable: never changes or deletes legacy study data. */
    @Bean
    public InitializingBean learningSchemaInitializer(
        DataSource dataSource,
        @Value("${learning.schema-initialize:true}") boolean initialize
    ) {
        return () -> {
            if (initialize) {
                var migration = new ResourceDatabasePopulator(new ClassPathResource("db/learning-center.sql"));
                migration.setSqlScriptEncoding("UTF-8");
                migration.execute(dataSource);
            }
        };
    }
}
