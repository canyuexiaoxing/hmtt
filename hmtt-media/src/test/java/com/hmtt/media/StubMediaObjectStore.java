package com.hmtt.media;

import com.hmtt.media.image.MediaObjectStore;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.io.InputStream;

@Component
@Profile("test")
public class StubMediaObjectStore implements MediaObjectStore {
    @Override public void put(String key, InputStream body, long size, String contentType) {
        throw new UnsupportedOperationException("OSS is disabled in tests");
    }
    @Override public InputStream open(String key) {
        throw new UnsupportedOperationException("OSS is disabled in tests");
    }
}
