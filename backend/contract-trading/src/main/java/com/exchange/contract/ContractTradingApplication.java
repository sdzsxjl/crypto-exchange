package com.exchange.contract;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(scanBasePackages = {"com.exchange.contract", "com.exchange.common"})
@EnableScheduling
public class ContractTradingApplication {

    public static void main(String[] args) {
        SpringApplication.run(ContractTradingApplication.class, args);
    }
}
