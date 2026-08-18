package com.hmtt.user;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 用户服务启动入口。
 *
 * <p>负责启动 Spring Boot 应用，并扫描用户服务中的 MyBatis Mapper。</p>
 */
@MapperScan("com.hmtt.user.mapper")
@SpringBootApplication
public class UserApplication {

    public static void main(String[] args) {
        SpringApplication.run(UserApplication.class, args);
    }
}
