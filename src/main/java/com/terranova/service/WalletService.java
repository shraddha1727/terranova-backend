package com.terranova.service;

import com.terranova.dto.response.GatewayResponses.WalletResponse;
import com.terranova.dto.response.GatewayResponses.WalletTransactionResponse;
import com.terranova.exception.BadRequestException;
import com.terranova.model.Wallet;
import com.terranova.model.WalletTransaction;
import com.terranova.model.WalletTransactionType;
import com.terranova.repository.WalletTransactionRepository;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Wallet ledger. Balance changes use a single atomic findAndModify:
 * a debit only matches when {@code balancePaise >= amount}, so concurrent debits can never overdraw.
 */
@Service
public class WalletService {

    public static final String INSUFFICIENT_BALANCE = "Insufficient wallet balance";

    private final MongoTemplate mongoTemplate;
    private final WalletTransactionRepository transactionRepository;
    private final Clock clock;

    public WalletService(MongoTemplate mongoTemplate, WalletTransactionRepository transactionRepository, Clock clock) {
        this.mongoTemplate = mongoTemplate;
        this.transactionRepository = transactionRepository;
        this.clock = clock;
    }

    /** Returns the user's wallet, creating an empty one on first use (atomic upsert). */
    public Wallet getOrCreate(String userId) {
        return mongoTemplate.findAndModify(
                new Query(Criteria.where("userId").is(userId)),
                new Update().setOnInsert("balancePaise", 0L).setOnInsert("createdAt", LocalDateTime.now(clock)),
                FindAndModifyOptions.options().upsert(true).returnNew(true),
                Wallet.class);
    }

    public double balance(String userId) {
        return getOrCreate(userId).balance();
    }

    public WalletResponse view(String userId) {
        Wallet wallet = getOrCreate(userId);
        return new WalletResponse(wallet.balance(),
                transactionRepository.findTop50ByUserIdOrderByCreatedAtDesc(userId).stream()
                        .map(WalletTransactionResponse::from).toList());
    }

    public WalletTransaction credit(String userId, double amount, String description, String reference) {
        long paise = toPaise(amount);
        getOrCreate(userId);
        Wallet updated = mongoTemplate.findAndModify(
                new Query(Criteria.where("userId").is(userId)),
                new Update().inc("balancePaise", paise),
                FindAndModifyOptions.options().returnNew(true),
                Wallet.class);
        return record(userId, WalletTransactionType.CREDIT, paise, description, reference, updated);
    }

    /** Debits the wallet or throws 400 "Insufficient wallet balance". */
    public WalletTransaction debit(String userId, double amount, String description, String reference) {
        long paise = toPaise(amount);
        getOrCreate(userId);
        Wallet updated = mongoTemplate.findAndModify(
                new Query(Criteria.where("userId").is(userId).and("balancePaise").gte(paise)),
                new Update().inc("balancePaise", -paise),
                FindAndModifyOptions.options().returnNew(true),
                Wallet.class);
        if (updated == null) {
            throw new BadRequestException(INSUFFICIENT_BALANCE);
        }
        return record(userId, WalletTransactionType.DEBIT, paise, description, reference, updated);
    }

    /**
     * True if the wallet was actually debited for this reference (booking id). Legacy /payments/mock calls with
     * method WALLET never touched the wallet, so their refunds go through the mock gateway instead.
     */
    public boolean hasDebitFor(String userId, String reference) {
        return transactionRepository.existsByUserIdAndTypeAndReference(userId, WalletTransactionType.DEBIT, reference);
    }

    private WalletTransaction record(String userId, WalletTransactionType type, long paise, String description,
                                     String reference, Wallet after) {
        WalletTransaction t = new WalletTransaction();
        t.setUserId(userId);
        t.setType(type);
        t.setAmount(paise / 100.0);
        t.setDescription(description);
        t.setReference(reference);
        t.setBalanceAfter(after == null ? 0 : after.balance());
        t.setCreatedAt(LocalDateTime.now(clock));
        return transactionRepository.save(t);
    }

    static long toPaise(double amount) {
        if (amount <= 0) {
            throw new BadRequestException("Amount must be positive");
        }
        return Math.round(amount * 100);
    }
}
