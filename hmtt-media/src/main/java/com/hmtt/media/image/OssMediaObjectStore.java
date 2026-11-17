package com.hmtt.media.image;

import com.aliyun.sdk.service.oss2.OSSClient;
import com.aliyun.sdk.service.oss2.credentials.EnvironmentVariableCredentialsProvider;
import com.aliyun.sdk.service.oss2.models.GetObjectRequest;
import com.aliyun.sdk.service.oss2.models.GetObjectResult;
import com.aliyun.sdk.service.oss2.models.PutObjectRequest;
import com.aliyun.sdk.service.oss2.transport.BinaryData;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.io.FilterInputStream;
import java.io.IOException;

/** 生产环境的 OSS 上传与读取适配器；凭据不进入业务配置和返回体。 */
@Component
@Profile("!test")
public class OssMediaObjectStore implements MediaObjectStore {
    private final OSSClient client;
    private final String bucket;

    public OssMediaObjectStore(@Value("${hmtt.oss.region:cn-beijing}") String region,
                               @Value("${hmtt.oss.bucket:hmsccanyuexiaoxing}") String bucket) {
        if (System.getenv("OSS_ACCESS_KEY_ID") == null || System.getenv("OSS_ACCESS_KEY_SECRET") == null) {
            throw new IllegalStateException("OSS credentials are required in environment variables");
        }
        this.bucket = bucket;
        this.client = OSSClient.newBuilder().region(region)
                .credentialsProvider(new EnvironmentVariableCredentialsProvider()).build();
    }

    @Override public void put(String key, InputStream body, long size, String contentType) {
        client.putObject(PutObjectRequest.newBuilder().bucket(bucket).key(key)
                .contentLength(Math.toIntExact(size)).contentType(contentType)
                .body(BinaryData.fromStream(body, size)).build());
    }

    @Override public InputStream open(String key) {
        GetObjectResult result = client.getObject(GetObjectRequest.newBuilder().bucket(bucket).key(key).build());
        return new FilterInputStream(result.body()) {
            @Override public void close() throws IOException {
                try { result.close(); }
                catch (Exception exception) { throw new IOException(exception); }
            }
        };
    }

    @PreDestroy public void close() throws Exception { client.close(); }
}
