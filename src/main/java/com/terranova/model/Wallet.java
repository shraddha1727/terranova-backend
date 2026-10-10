package com.terranova.model;

import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * A user's prepaid wallet (one per user). The balance is kept in integer paise so that
 * atomic $inc updates never accumulate floating-point error.
 */
@Document("wallets")
public class Wallet extends BaseDocument {

    @Indexed(unique = true)
    private String userId;
    private long balancePaise;

    /** Balance in rupees. */
    public double balance() {
        return balancePaise / 100.0;
    }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public long getBalancePaise() { return balancePaise; }
    public void setBalancePaise(long balancePaise) { this.balancePaise = balancePaise; }
}
