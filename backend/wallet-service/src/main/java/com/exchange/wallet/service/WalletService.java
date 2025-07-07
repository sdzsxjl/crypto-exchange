package com.exchange.wallet.service;

import com.exchange.common.enums.TransactionStatus;
import com.exchange.common.enums.WalletType;
import com.exchange.common.exception.BusinessException;
import com.exchange.common.exception.ErrorCode;
import com.exchange.common.util.DecimalUtils;
import com.exchange.wallet.dto.WalletBalanceDto;
import com.exchange.wallet.dto.WithdrawRequest;
import com.exchange.wallet.entity.*;
import com.exchange.wallet.repository.*;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class WalletService {

    private final WalletRepository walletRepository;
    private final CurrencyRepository currencyRepository;
    private final DepositAddressRepository depositAddressRepository;
    private final DepositRepository depositRepository;
    private final WithdrawalRepository withdrawalRepository;

    public List<WalletBalanceDto> getBalances(Long userId) {
        List<Wallet> wallets = walletRepository.findByUserId(userId);
        return wallets.stream()
                .map(w -> WalletBalanceDto.builder()
                        .currency(w.getCurrency().getSymbol())
                        .currencyId(w.getCurrency().getId())
                        .walletType(w.getWalletType().name())
                        .balance(w.getBalance().toPlainString())
                        .frozenBalance(w.getFrozenBalance().toPlainString())
                        .availableBalance(w.getAvailableBalance().toPlainString())
                        .build())
                .collect(Collectors.toList());
    }

    public WalletBalanceDto getBalance(Long userId, String currencySymbol, WalletType walletType) {
        Currency currency = currencyRepository.findBySymbol(currencySymbol)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Currency not found"));

        return walletRepository.findByUserIdAndCurrencyIdAndWalletType(userId, currency.getId(), walletType)
                .map(wallet -> WalletBalanceDto.builder()
                        .currency(currencySymbol)
                        .currencyId(currency.getId())
                        .walletType(walletType.name())
                        .balance(wallet.getBalance().toPlainString())
                        .frozenBalance(wallet.getFrozenBalance().toPlainString())
                        .availableBalance(wallet.getAvailableBalance().toPlainString())
                        .build())
                .orElse(WalletBalanceDto.builder()
                        .currency(currencySymbol)
                        .currencyId(currency.getId())
                        .walletType(walletType.name())
                        .balance("0")
                        .frozenBalance("0")
                        .availableBalance("0")
                        .build());
    }

    public String getDepositAddress(Long userId, String currencySymbol) {
        Currency currency = currencyRepository.findBySymbol(currencySymbol)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Currency not found"));

        // Return existing address or create new one
        DepositAddress existing = depositAddressRepository
                .findByUserIdAndCurrencyId(userId, currency.getId())
                .orElse(null);

        if (existing != null) {
            return existing.getAddress();
        }

        // Generate new deposit address using HD wallet derivation
        String address = generateDepositAddress(currency, userId);
        String derivationPath = "m/44'/" + getCoinType(currency.getSymbol()) + "'/0'/0/" + userId;

        DepositAddress da = new DepositAddress();
        da.setUserId(userId);
        da.setCurrency(currency);
        da.setAddress(address);
        da.setDerivationPath(derivationPath);
        depositAddressRepository.save(da);

        log.info("Created deposit address for user {}: {} -> {}", userId, currencySymbol, address);
        return address;
    }

    @Transactional
    public void processDeposit(Deposit deposit) {
        // Deduplicate
        if (depositRepository.existsByTxHash(deposit.getTxHash())) {
            log.info("Duplicate deposit tx: {}", deposit.getTxHash());
            return;
        }

        depositRepository.save(deposit);

        if (deposit.getStatus() == TransactionStatus.CREDITED) {
            creditBalance(deposit.getUserId(), deposit.getCurrency().getId(),
                    deposit.getAmount(), WalletType.SPOT);
        }
    }

    @Transactional
    public void confirmDeposit(Long depositId, int confirmations) {
        Deposit deposit = depositRepository.findById(depositId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        deposit.setConfirmations(confirmations);

        if (confirmations >= deposit.getRequiredConfirm()
                && deposit.getStatus() == TransactionStatus.CONFIRMING) {
            deposit.setStatus(TransactionStatus.CREDITED);
            creditBalance(deposit.getUserId(), deposit.getCurrency().getId(),
                    deposit.getAmount(), WalletType.SPOT);
            log.info("Deposit confirmed and credited: tx={}, amount={} {}",
                    deposit.getTxHash(), deposit.getAmount(), deposit.getCurrency().getSymbol());
        }

        depositRepository.save(deposit);
    }

    @Transactional
    public String submitWithdrawal(Long userId, WithdrawRequest request) {
        Currency currency = currencyRepository.findBySymbol(request.getCurrency())
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Currency not found"));

        // Validate balance
        Wallet wallet = walletRepository.findByUserIdAndCurrencyIdAndWalletType(
                        userId, currency.getId(), WalletType.SPOT)
                .orElseThrow(() -> new BusinessException(ErrorCode.WALLET_NOT_FOUND));

        BigDecimal totalAmount = request.getAmount().add(currency.getWithdrawFee());
        if (DecimalUtils.lessThan(wallet.getAvailableBalance(), totalAmount)) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_BALANCE);
        }

        // Validate minimum withdrawal
        if (DecimalUtils.lessThan(request.getAmount(), currency.getMinWithdraw())) {
            throw new BusinessException(20018, "Amount below minimum withdrawal");
        }

        // Freeze balance
        wallet.setFrozenBalance(DecimalUtils.add(wallet.getFrozenBalance(), totalAmount));
        walletRepository.save(wallet);

        // Create withdrawal record
        Withdrawal withdrawal = new Withdrawal();
        withdrawal.setUserId(userId);
        withdrawal.setCurrency(currency);
        withdrawal.setRequestId(UUID.randomUUID().toString().replace("-", ""));
        withdrawal.setToAddress(request.getAddress());
        withdrawal.setAmount(request.getAmount());
        withdrawal.setFee(currency.getWithdrawFee());
        withdrawal.setActualAmount(request.getAmount().subtract(currency.getWithdrawFee()));
        withdrawal.setStatus(TransactionStatus.PENDING);
        withdrawal.setMemo(request.getMemo());
        withdrawalRepository.save(withdrawal);

        log.info("Withdrawal submitted: user={}, currency={}, amount={}, to={}",
                userId, request.getCurrency(), request.getAmount(), request.getAddress());

        return withdrawal.getRequestId();
    }

    @Transactional
    public void approveWithdrawal(Long withdrawalId, Long approverId) {
        Withdrawal withdrawal = withdrawalRepository.findById(withdrawalId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        if (withdrawal.getStatus() != TransactionStatus.PENDING) {
            throw new BusinessException(20019, "Withdrawal is not in pending status");
        }

        withdrawal.setStatus(TransactionStatus.APPROVED);
        withdrawal.setApproverId(approverId);
        withdrawalRepository.save(withdrawal);

        log.info("Withdrawal approved: id={}, approver={}", withdrawalId, approverId);
    }

    @Transactional
    public void completeWithdrawal(Long withdrawalId, String txHash) {
        Withdrawal withdrawal = withdrawalRepository.findById(withdrawalId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        // Deduct from frozen balance
        Wallet wallet = walletRepository.findByUserIdAndCurrencyIdAndWalletType(
                        withdrawal.getUserId(), withdrawal.getCurrency().getId(), WalletType.SPOT)
                .orElseThrow(() -> new BusinessException(ErrorCode.WALLET_NOT_FOUND));

        BigDecimal totalAmount = withdrawal.getAmount().add(withdrawal.getFee());
        wallet.setFrozenBalance(DecimalUtils.subtract(wallet.getFrozenBalance(), totalAmount));
        wallet.setBalance(DecimalUtils.subtract(wallet.getBalance(), totalAmount));
        walletRepository.save(wallet);

        withdrawal.setStatus(TransactionStatus.COMPLETED);
        withdrawal.setTxHash(txHash);
        withdrawalRepository.save(withdrawal);

        log.info("Withdrawal completed: id={}, tx={}", withdrawalId, txHash);
    }

    public Page<Withdrawal> getWithdrawalHistory(Long userId, int page, int size) {
        return withdrawalRepository.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(page, size));
    }

    @Transactional
    public void createWalletIfNotExists(Long userId, Long currencyId, WalletType walletType) {
        if (walletRepository.findByUserIdAndCurrencyIdAndWalletType(userId, currencyId, walletType).isEmpty()) {
            Currency currency = currencyRepository.findById(currencyId)
                    .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

            Wallet wallet = new Wallet();
            wallet.setUserId(userId);
            wallet.setCurrency(currency);
            wallet.setWalletType(walletType);
            wallet.setBalance(BigDecimal.ZERO);
            wallet.setFrozenBalance(BigDecimal.ZERO);
            walletRepository.save(wallet);
        }
    }

    @Transactional
    public void creditBalance(Long userId, Long currencyId, BigDecimal amount, WalletType walletType) {
        createWalletIfNotExists(userId, currencyId, walletType);

        Wallet wallet = walletRepository.findByUserIdAndCurrencyIdAndWalletTypeForUpdate(
                        userId, currencyId, walletType)
                .orElseThrow(() -> new BusinessException(ErrorCode.WALLET_NOT_FOUND));

        wallet.setBalance(DecimalUtils.add(wallet.getBalance(), amount));
        walletRepository.save(wallet);
    }

    @Transactional
    public void debitBalance(Long userId, Long currencyId, BigDecimal amount, WalletType walletType) {
        Wallet wallet = walletRepository.findByUserIdAndCurrencyIdAndWalletTypeForUpdate(
                        userId, currencyId, walletType)
                .orElseThrow(() -> new BusinessException(ErrorCode.WALLET_NOT_FOUND));

        if (DecimalUtils.lessThan(wallet.getAvailableBalance(), amount)) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_BALANCE);
        }

        wallet.setBalance(DecimalUtils.subtract(wallet.getBalance(), amount));
        walletRepository.save(wallet);
    }

    @Transactional
    public void freezeBalance(Long userId, Long currencyId, BigDecimal amount, WalletType walletType) {
        Wallet wallet = walletRepository.findByUserIdAndCurrencyIdAndWalletTypeForUpdate(
                        userId, currencyId, walletType)
                .orElseThrow(() -> new BusinessException(ErrorCode.WALLET_NOT_FOUND));

        if (DecimalUtils.lessThan(wallet.getAvailableBalance(), amount)) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_BALANCE);
        }

        wallet.setFrozenBalance(DecimalUtils.add(wallet.getFrozenBalance(), amount));
        walletRepository.save(wallet);
    }

    @Transactional
    public void unfreezeBalance(Long userId, Long currencyId, BigDecimal amount, WalletType walletType) {
        Wallet wallet = walletRepository.findByUserIdAndCurrencyIdAndWalletTypeForUpdate(
                        userId, currencyId, walletType)
                .orElseThrow(() -> new BusinessException(ErrorCode.WALLET_NOT_FOUND));

        if (DecimalUtils.lessThan(wallet.getFrozenBalance(), amount)) {
            throw new BusinessException(20020, "Insufficient frozen balance");
        }

        wallet.setFrozenBalance(DecimalUtils.subtract(wallet.getFrozenBalance(), amount));
        walletRepository.save(wallet);
    }

    /**
     * Generate deposit address using HD wallet derivation or simple generation.
     * In production, this would use BIP32/44 HD wallet libraries.
     */
    private String generateDepositAddress(Currency currency, Long userId) {
        // Simplified address generation - in production use bitcoinj/Web3j HD wallet
        String chain = currency.getChain();
        String prefix;

        switch (chain) {
            case "Bitcoin":
                prefix = "bc1q";
                break;
            case "Ethereum":
            case "BSC":
                prefix = "0x";
                break;
            case "TRON":
                prefix = "T";
                break;
            default:
                prefix = "0x";
        }

        // Generate a deterministic address based on userId + currency + salt
        String hash = UUID.nameUUIDFromBytes(
                (userId + "_" + currency.getSymbol() + "_" + System.currentTimeMillis()).getBytes()
        ).toString().replace("-", "");

        return prefix + hash.substring(0, prefix.equals("0x") ? 40 : 38);
    }

    /**
     * Get BIP44 coin type for a currency.
     */
    private int getCoinType(String symbol) {
        return switch (symbol.toUpperCase()) {
            case "BTC" -> 0;
            case "ETH" -> 60;
            case "TRX" -> 195;
            case "BNB" -> 714;
            default -> 60; // Default to ETH
        };
    }
}
