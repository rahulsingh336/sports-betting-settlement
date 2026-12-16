package com.sportygroup.betting.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = "com.sportygroup.betting")
public class BettingApiApplication {
    public static void main(String[] args) {
        SpringApplication.run(BettingApiApplication.class, args);
    }
}
