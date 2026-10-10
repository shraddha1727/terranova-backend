package com.terranova.service;

import com.terranova.exception.BadRequestException;
import com.terranova.model.Wallet;
import com.terranova.model.WalletTransaction;
import com.terranova.model.WalletTransactionType;
import com.terranova.repository.WalletTransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WalletServiceTest {

    @Mock MongoTemplate mongoTemplate;
    @Mock WalletTransactionRepository transactionRepository;

    private WalletService service;

    @BeforeEach
    void setUp() {
        service = new WalletService(mongoTemplate, transactionRepository, Clock.systemDefaultZone());
    }

    private static Wallet wallet(long paise) {
        Wallet w = new Wallet();
        w.setUserId("u1");
        w.setBalancePaise(paise);
        return w;
    }

    @Test
    void debitWithEnoughBalanceRecordsDebitTransaction() {
        // 1st findAndModify = getOrCreate (upsert), 2nd = conditional debit
        when(mongoTemplate.findAndModify(any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Wallet.class)))
                .thenReturn(wallet(50_000), wallet(32_000));
        when(transactionRepository.save(any(WalletTransaction.class))).thenAnswer(inv -> inv.getArgument(0));

        WalletTransaction t = service.debit("u1", 180.0, "Booking", "b1");

        assertThat(t.getType()).isEqualTo(WalletTransactionType.DEBIT);
        assertThat(t.getAmount()).isEqualTo(180.0);
        assertThat(t.getBalanceAfter()).isEqualTo(320.0);
        assertThat(t.getReference()).isEqualTo("b1");

        ArgumentCaptor<Query> query = ArgumentCaptor.forClass(Query.class);
        ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
        verify(mongoTemplate, times(2)).findAndModify(query.capture(), update.capture(),
                any(FindAndModifyOptions.class), eq(Wallet.class));
        // the debit is guarded by balancePaise >= amount and decrements atomically
        assertThat(query.getAllValues().get(1).getQueryObject().toJson()).contains("\"$gte\": 18000");
        assertThat(update.getAllValues().get(1).getUpdateObject().toJson()).contains("\"balancePaise\": -18000");
    }

    @Test
    void debitWithInsufficientBalanceThrows400AndRecordsNothing() {
        when(mongoTemplate.findAndModify(any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Wallet.class)))
                .thenReturn(wallet(5_000), (Wallet) null);

        assertThatThrownBy(() -> service.debit("u1", 180.0, "Booking", "b1"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Insufficient wallet balance");
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void creditRecordsCreditTransaction() {
        when(mongoTemplate.findAndModify(any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Wallet.class)))
                .thenReturn(wallet(0), wallet(50_000));
        when(transactionRepository.save(any(WalletTransaction.class))).thenAnswer(inv -> inv.getArgument(0));

        WalletTransaction t = service.credit("u1", 500.0, "Welcome bonus", "WELCOME");

        assertThat(t.getType()).isEqualTo(WalletTransactionType.CREDIT);
        assertThat(t.getBalanceAfter()).isEqualTo(500.0);
    }

    @Test
    void nonPositiveAmountsAreRejected() {
        assertThatThrownBy(() -> service.debit("u1", 0, "x", "y")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.credit("u1", -5, "x", "y")).isInstanceOf(BadRequestException.class);
    }

    @Test
    void amountsAreConvertedToPaiseWithoutFloatingPointDrift() {
        assertThat(WalletService.toPaise(0.1 + 0.2)).isEqualTo(30);
        assertThat(WalletService.toPaise(86.25)).isEqualTo(8625);
    }
}
