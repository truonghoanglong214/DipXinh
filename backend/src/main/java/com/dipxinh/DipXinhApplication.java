package com.dipxinh;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class DipXinhApplication {

    public static void main(String[] args) {
        SpringApplication.run(DipXinhApplication.class, args);
    }

}
