package com.fjsp;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@MapperScan("com.fjsp.mapper")
public class FjspSchedulingApplication {
    public static void main(String[] args) {
        SpringApplication.run(FjspSchedulingApplication.class, args);
    }
}
