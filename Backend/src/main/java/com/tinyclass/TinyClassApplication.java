package com.tinyclass;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class TinyClassApplication {

    public static void main(String[] args) {
        SpringApplication.run(TinyClassApplication.class, args);
    }

}
