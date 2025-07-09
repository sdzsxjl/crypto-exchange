package com.exchange.spot;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = {"com.exchange.spot", "com.exchange.common"})
public class SpotTradingApplication {

    public static void main(String[] args) {
        SpringApplication.run(SpotTradingApplication.class, args);
    }
}
