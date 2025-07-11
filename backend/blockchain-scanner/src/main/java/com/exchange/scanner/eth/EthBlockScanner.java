package com.exchange.scanner.eth;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.web3j.protocol.Web3j;
import org.web3j.protocol.core.DefaultBlockParameterNumber;
import org.web3j.protocol.core.methods.response.EthBlock;
import org.web3j.protocol.core.methods.response.TransactionReceipt;
import org.web3j.protocol.http.HttpService;

import jakarta.annotation.PostConstruct;
import java.math.BigInteger;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ethereum/ERC20 block scanner for deposit detection.
 *
 * Polls blocks from an Ethereum node, parses transactions and ERC20 Transfer events,
 * matches against known deposit addresses, and emits deposit events.
 */
@Slf4j
@Component
public class EthBlockScanner {

    private Web3j web3j;
    private final Set<String> watchedAddresses = ConcurrentHashMap.newKeySet();
    private long lastScannedBlock = 0;

    @Value("${blockchain.ethereum.rpc-url:http://localhost:8545}")
    private String rpcUrl;

    @Value("${blockchain.ethereum.poll-interval-ms:3000}")
    private long pollIntervalMs;

    @Value("${blockchain.ethereum.confirmations-required:12}")
    private int confirmationsRequired;

    @PostConstruct
    public void init() {
        this.web3j = Web3j.build(new HttpService(rpcUrl));
        try {
            this.lastScannedBlock = web3j.ethBlockNumber().send().getBlockNumber().longValue() - 100;
            log.info("EthBlockScanner initialized. Starting from block: {}", lastScannedBlock);
        } catch (Exception e) {
            log.error("Failed to connect to Ethereum node at {}", rpcUrl, e);
        }
    }

    @Scheduled(fixedDelayString = "${blockchain.ethereum.poll-interval-ms:3000}")
    public void scanNewBlocks() {
        try {
            long currentBlock = web3j.ethBlockNumber().send().getBlockNumber().longValue();
            long targetBlock = currentBlock - confirmationsRequired;

            while (lastScannedBlock < targetBlock) {
                lastScannedBlock++;
                scanBlock(lastScannedBlock);
            }
        } catch (Exception e) {
            log.error("Error scanning Ethereum blocks", e);
        }
    }

    private void scanBlock(long blockNumber) {
        try {
            EthBlock block = web3j.ethGetBlockByNumber(
                    new DefaultBlockParameterNumber(BigInteger.valueOf(blockNumber)), true).send();

            if (block == null || block.getBlock() == null) return;

            for (EthBlock.TransactionResult txResult : block.getBlock().getTransactions()) {
                EthBlock.TransactionObject tx = (EthBlock.TransactionObject) txResult.get();

                // Check native ETH transfer
                if (tx.getTo() != null && watchedAddresses.contains(tx.getTo().toLowerCase())) {
                    DepositEvent event = new DepositEvent();
                    event.setChain("ETHEREUM");
                    event.setTxHash(tx.getHash());
                    event.setFromAddress(tx.getFrom());
                    event.setToAddress(tx.getTo());
                    event.setAmount(tx.getValue());
                    event.setCurrency("ETH");
                    event.setBlockNumber(blockNumber);
                    event.setBlockHash(block.getBlock().getHash());
                    event.setConfirmations(1);
                    onDepositDetected(event);
                }

                // Check ERC20 transfers via receipt logs
                if (tx.getTo() != null) {
                    checkErc20Transfers(tx.getHash(), blockNumber, block.getBlock().getHash());
                }
            }
        } catch (Exception e) {
            log.error("Error scanning block {}", blockNumber, e);
        }
    }

    private void checkErc20Transfers(String txHash, long blockNumber, String blockHash) {
        try {
            TransactionReceipt receipt = web3j.ethGetTransactionReceipt(txHash).send().getResult();
            if (receipt == null || receipt.getLogs() == null) return;

            for (org.web3j.protocol.core.methods.response.Log logEntry : receipt.getLogs()) {
                // ERC20 Transfer event: topics[0] = keccak("Transfer(address,address,uint256)")
                if (logEntry.getTopics().size() == 3
                        && logEntry.getTopics().get(0).equals(
                        "0xddf252ad1be2c89b69c2b068fc378daa952ba7f163c4a11628f55a4df523b3ef")) {

                    String toAddress = "0x" + logEntry.getTopics().get(2).substring(26);
                    if (watchedAddresses.contains(toAddress.toLowerCase())) {
                        String fromAddress = "0x" + logEntry.getTopics().get(1).substring(26);
                        BigInteger amount = new BigInteger(logEntry.getData().substring(0, 66), 16);

                        DepositEvent event = new DepositEvent();
                        event.setChain("ETHEREUM");
                        event.setTxHash(txHash);
                        event.setFromAddress(fromAddress);
                        event.setToAddress(toAddress);
                        event.setAmount(amount);
                        event.setCurrency("ERC20"); // Contract address lookup needed
                        event.setContractAddress(logEntry.getAddress());
                        event.setBlockNumber(blockNumber);
                        event.setBlockHash(blockHash);
                        event.setConfirmations(1);
                        onDepositDetected(event);
                    }
                }
            }
        } catch (Exception e) {
            log.debug("Error checking ERC20 transfers for tx {}", txHash, e);
        }
    }

    public void addWatchedAddress(String address) {
        watchedAddresses.add(address.toLowerCase());
        log.info("Added watched address: {}", address);
    }

    public void removeWatchedAddress(String address) {
        watchedAddresses.remove(address.toLowerCase());
    }

    /**
     * Override this or publish to Kafka for deposit processing.
     */
    protected void onDepositDetected(DepositEvent event) {
        log.info("Deposit detected: chain={}, tx={}, to={}, amount={}",
                event.getChain(), event.getTxHash(), event.getToAddress(), event.getAmount());
        // TODO: Publish to Kafka topic "deposit.detected"
        // kafkaTemplate.send("deposit.detected", event);
    }

    @lombok.Data
    public static class DepositEvent {
        private String chain;
        private String txHash;
        private String fromAddress;
        private String toAddress;
        private BigInteger amount;
        private String currency;
        private String contractAddress;
        private long blockNumber;
        private String blockHash;
        private int confirmations;
    }
}
