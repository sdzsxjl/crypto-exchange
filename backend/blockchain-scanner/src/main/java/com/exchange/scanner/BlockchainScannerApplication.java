package com.exchange.scanner;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class BlockchainScannerApplication {

    public static void main(String[] args) {
        SpringApplication.run(BlockchainScannerApplication.class, args);
    }
}
