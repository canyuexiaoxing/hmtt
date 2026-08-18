package com.hmtt.media;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 自媒体稿件服务启动入口。
 */
@MapperScan("com.hmtt.media.mapper")
@EnableScheduling
@SpringBootApplication
public class MediaApplication {

    /** 启动自媒体稿件服务。 */
    public static void main(String[] args) {
        SpringApplication.run(MediaApplication.class, args);
    }
}
