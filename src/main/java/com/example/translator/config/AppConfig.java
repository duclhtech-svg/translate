package com.example.translator.config;

import io.minio.MinioClient;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import java.util.concurrent.Executor;

@Configuration
@EnableConfigurationProperties({
        MinioProperties.class,
        LiveKitProperties.class,
        GeminiProperties.class,
        ChatProperties.class,
        GoogleAppsScriptProperties.class
})
public class AppConfig {
    @Bean
    MinioClient minioClient(MinioProperties properties) {
        return MinioClient.builder().endpoint(properties.getEndpoint())
                .credentials(properties.getAccessKey(), properties.getSecretKey()).build();
    }

    @Bean
    MinioClient minioPresignClient(MinioProperties properties) {
        return MinioClient.builder().endpoint(properties.getPublicEndpoint())
                .credentials(properties.getAccessKey(), properties.getSecretKey()).build();
    }

    @Bean(name = "translationExecutor")
    Executor translationExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("translation-");
        executor.initialize();
        return executor;
    }
}
