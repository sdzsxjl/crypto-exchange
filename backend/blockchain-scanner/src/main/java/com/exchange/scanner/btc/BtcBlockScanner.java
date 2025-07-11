package com.exchange.scanner.btc;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bitcoin block scanner for deposit detection.
 *
 * In production, this would use bitcoinj or a Bitcoin Core JSON-RPC client
 * to parse blocks and detect deposits to watched addresses.
 */
@Slf4j
@Component
public class BtcBlockScanner {

    private final Set<String> watchedAddresses = ConcurrentHashMap.newKeySet();
    private long lastScannedBlock = 0;

    @Value("${blockchain.bitcoin.rpc-url:http://localhost:8332}")
    private String rpcUrl;

    @Value("${blockchain.bitcoin.rpc-user:bitcoin}")
    private String rpcUser;

    @Value("${blockchain.bitcoin.rpc-password:bitcoin}")
    private String rpcPassword;

    @Value("${blockchain.bitcoin.confirmations-required:2}")
    private int confirmationsRequired;

    @PostConstruct
    public void init() {
        log.info("BtcBlockScanner initialized. RPC: {}", rpcUrl);
        // In production: connect to Bitcoin Core RPC
        // Set lastScannedBlock from checkpoint
    }

    @Scheduled(fixedDelayString = "${blockchain.bitcoin.poll-interval-ms:10000}")
    public void scanNewBlocks() {
        try {
            // In production: call bitcoin RPC
            // 1. getblockcount -> compare with lastScannedBlock
            // 2. For each new block: getblock <hash> 2 (verbose=2)
            // 3. For each tx.vout[]: check if scriptPubKey.addresses contains watched addresses
            // 4. If match: record deposit, track confirmations

            log.debug("BTC block scan tick. Watched addresses: {}", watchedAddresses.size());
        } catch (Exception e) {
            log.error("Error scanning Bitcoin blocks", e);
        }
    }

    public void addWatchedAddress(String address) {
        watchedAddresses.add(address);
        log.info("Added watched BTC address: {}", address);
    }

    public void removeWatchedAddress(String address) {
        watchedAddresses.remove(address);
    }
}
