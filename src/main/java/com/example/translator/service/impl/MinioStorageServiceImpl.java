package com.example.translator.service.impl;

import com.example.translator.config.MinioProperties;
import com.example.translator.exception.BusinessException;
import com.example.translator.service.FileStorageService;
import io.minio.GetObjectArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import org.springframework.stereotype.Service;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

@Service
public class MinioStorageServiceImpl implements FileStorageService {
    private final MinioClient storageClient;
    private final MinioProperties properties;

    public MinioStorageServiceImpl(MinioClient minioClient, MinioProperties properties) {
        this.storageClient = minioClient;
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
        return readObject(properties.getRawBucket(), objectKey, "Could not read uploaded file");
    }

    @Override
    public byte[] readTranslated(String objectKey) {
        return readObject(properties.getTranslatedBucket(), objectKey, "Could not read translated file");
    }

    private byte[] readObject(String bucket, String objectKey, String errorMessage) {
        try (InputStream input = storageClient.getObject(GetObjectArgs.builder()
                .bucket(bucket).object(objectKey).build());
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            input.transferTo(output);
            return output.toByteArray();
        } catch (Exception exception) {
            throw new BusinessException(errorMessage, exception);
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
    public void deleteRaw(String objectKey) {
        removeObject(properties.getRawBucket(), objectKey, "Could not delete uploaded file");
    }

    @Override
    public void deleteTranslated(String objectKey) {
        removeObject(properties.getTranslatedBucket(), objectKey, "Could not delete translated file");
    }

    private void removeObject(String bucket, String objectKey, String errorMessage) {
        try {
            storageClient.removeObject(RemoveObjectArgs.builder().bucket(bucket).object(objectKey).build());
        } catch (Exception exception) {
            throw new BusinessException(errorMessage, exception);
        }
    }

}
