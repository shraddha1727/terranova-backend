package com.terranova.repository;

import com.terranova.model.WalletTransaction;
import com.terranova.model.WalletTransactionType;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface WalletTransactionRepository extends MongoRepository<WalletTransaction, String> {

    List<WalletTransaction> findTop50ByUserIdOrderByCreatedAtDesc(String userId);

    boolean existsByUserIdAndTypeAndReference(String userId, WalletTransactionType type, String reference);
}
