package com.hmtt.article;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 公开文章服务启动入口。
 */
@MapperScan("com.hmtt.article.mapper")
@SpringBootApplication
@EnableScheduling
public class ArticleApplication {

    /** 启动公开文章服务。 */
    public static void main(String[] args) {
        SpringApplication.run(ArticleApplication.class, args);
    }
}
