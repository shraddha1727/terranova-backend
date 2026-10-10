package com.terranova.model;

import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

/** Ledger entry for a wallet credit or debit. */
@Document("wallet_transactions")
@CompoundIndex(name = "user_created_idx", def = "{'userId': 1, 'createdAt': -1}")
public class WalletTransaction extends BaseDocument {

    private String userId;
    private WalletTransactionType type;
    private double amount;
    private String description;
    /** Booking id, transaction ref or Razorpay payment id this entry relates to. */
    private String reference;
    private double balanceAfter;

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public WalletTransactionType getType() { return type; }
    public void setType(WalletTransactionType type) { this.type = type; }
    public double getAmount() { return amount; }
    public void setAmount(double amount) { this.amount = amount; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getReference() { return reference; }
    public void setReference(String reference) { this.reference = reference; }
    public double getBalanceAfter() { return balanceAfter; }
    public void setBalanceAfter(double balanceAfter) { this.balanceAfter = balanceAfter; }
}
