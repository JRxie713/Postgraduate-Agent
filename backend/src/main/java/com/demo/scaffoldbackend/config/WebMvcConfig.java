package com.demo.scaffoldbackend.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Paths;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final RateLimitInterceptor rateLimitInterceptor;
    private final String mockUploadsDir;

    public WebMvcConfig(RateLimitInterceptor rateLimitInterceptor,
                        @Value("${mock.storage.local-dir:./data/mock-uploads}") String mockUploadsDir) {
        this.rateLimitInterceptor = rateLimitInterceptor;
        this.mockUploadsDir = mockUploadsDir;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOriginPatterns("*")
                .allowedMethods("GET","POST","PUT","DELETE","OPTIONS")
                .allowCredentials(true)
                .maxAge(3600);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(rateLimitInterceptor).addPathPatterns("/**");
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String mockUploadsPath = Paths.get(mockUploadsDir)
                .toAbsolutePath().normalize().toUri().toString();
        registry.addResourceHandler("/mock-uploads/**")
                .addResourceLocations(mockUploadsPath);
    }
}
