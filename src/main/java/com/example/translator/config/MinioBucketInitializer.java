package com.example.translator.config;

import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MinioBucketInitializer {
    @Bean
    ApplicationRunner initializeBuckets(@Qualifier("minioClient") MinioClient minioClient, MinioProperties properties) {
        return args -> {
            for (String bucket : new String[]{properties.getRawBucket(), properties.getTranslatedBucket()}) {
                if (!minioClient.bucketExists(BucketExistsArgs.builder().bucket(bucket).build())) {
                    minioClient.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
                }
            }
        };
    }
}
