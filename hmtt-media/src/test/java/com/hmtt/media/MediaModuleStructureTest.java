package com.hmtt.media;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.core.io.ClassPathResource;

import static org.assertj.core.api.Assertions.assertThat;

class MediaModuleStructureTest {

    @Test
    void shouldProvideSpringBootEntryPointAndInitialFlywayMigration() {
        Class<?> applicationClass = loadApplicationClass();

        assertThat(applicationClass).isNotNull();
        assertThat(applicationClass.isAnnotationPresent(SpringBootApplication.class)).isTrue();
        assertThat(new ClassPathResource("db/migration/V1__create_media_tables.sql").exists()).isTrue();
    }

    private Class<?> loadApplicationClass() {
        try {
            return Class.forName("com.hmtt.media.MediaApplication");
        } catch (ClassNotFoundException exception) {
            return null;
        }
    }
}
