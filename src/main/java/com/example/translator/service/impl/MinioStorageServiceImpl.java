package com.example.translator.service.impl;

import com.example.translator.config.MinioProperties;
import com.example.translator.exception.BusinessException;
import com.example.translator.service.FileStorageService;
import io.minio.GetObjectArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.http.Method;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Qualifier;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;

@Service
public class MinioStorageServiceImpl implements FileStorageService {
    private final MinioClient storageClient;
    private final MinioClient presignClient;
    private final MinioProperties properties;

    public MinioStorageServiceImpl(@Qualifier("minioClient") MinioClient minioClient,
                                   @Qualifier("minioPresignClient") MinioClient minioPresignClient,
                                   MinioProperties properties) {
        this.storageClient = minioClient;
        this.presignClient = minioPresignClient;
        this.properties = properties;
    }

    @Override
    public void putRaw(String objectKey, InputStream input, long size, String contentType) {
        try {
            storageClient.putObject(PutObjectArgs.builder().bucket(properties.getRawBucket()).object(objectKey)
                    .stream(input, size, -1).contentType(contentType).build());
        } catch (Exception exception) {
            throw new BusinessException("Could not store uploaded file", exception);
        }
    }

    @Override
    public byte[] readRaw(String objectKey) {
        try (InputStream input = storageClient.getObject(GetObjectArgs.builder()
                .bucket(properties.getRawBucket()).object(objectKey).build());
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            input.transferTo(output);
            return output.toByteArray();
        } catch (Exception exception) {
            throw new BusinessException("Could not read uploaded file", exception);
        }
    }

    @Override
    public void putTranslated(String objectKey, byte[] content, String contentType) {
        try {
            storageClient.putObject(PutObjectArgs.builder().bucket(properties.getTranslatedBucket()).object(objectKey)
                    .stream(new java.io.ByteArrayInputStream(content), content.length, -1)
                    .contentType(contentType).build());
        } catch (Exception exception) {
            throw new BusinessException("Could not store translated file", exception);
        }
    }

    @Override
    public String createDownloadUrl(String objectKey) {
        try {
            return presignClient.getPresignedObjectUrl(GetPresignedObjectUrlArgs.builder()
                    .method(Method.GET).bucket(properties.getTranslatedBucket()).object(objectKey)
                    .expiry(15, TimeUnit.MINUTES).build());
        } catch (Exception exception) {
            throw new BusinessException("Could not create download link", exception);
        }
    }
}
