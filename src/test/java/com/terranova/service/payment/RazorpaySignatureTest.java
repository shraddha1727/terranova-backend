package com.terranova.service.payment;

import com.terranova.exception.ServiceUnavailableException;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RazorpaySignatureTest {

    private static final String SECRET = "test_secret_123";
    private static final String ORDER = "order_ABC123";
    private static final String PAYMENT = "pay_XYZ789";
    /** Independently computed: node -e "crypto.createHmac('sha256','test_secret_123').update('order_ABC123|pay_XYZ789').digest('hex')" */
    private static final String EXPECTED = "90511c59f2aa7699da2a34ba3a75734d33a8a58fb5d02eedd9bda84fe5f42f99";

    @Test
    void computesHmacSha256OfOrderPipePayment() {
        assertThat(RazorpaySignature.compute(ORDER, PAYMENT, SECRET)).isEqualTo(EXPECTED);
    }

    @Test
    void verifiesValidSignature() {
        assertThat(RazorpaySignature.verify(ORDER, PAYMENT, EXPECTED, SECRET)).isTrue();
        assertThat(RazorpaySignature.verify(ORDER, PAYMENT, EXPECTED.toUpperCase(), SECRET)).isTrue();
    }

    @Test
    void rejectsTamperedInputs() {
        assertThat(RazorpaySignature.verify(ORDER, "pay_OTHER", EXPECTED, SECRET)).isFalse();
        assertThat(RazorpaySignature.verify("order_OTHER", PAYMENT, EXPECTED, SECRET)).isFalse();
        assertThat(RazorpaySignature.verify(ORDER, PAYMENT, EXPECTED, "wrong_secret")).isFalse();
        assertThat(RazorpaySignature.verify(ORDER, PAYMENT, "deadbeef", SECRET)).isFalse();
        assertThat(RazorpaySignature.verify(ORDER, PAYMENT, null, SECRET)).isFalse();
        assertThat(RazorpaySignature.verify(ORDER, PAYMENT, EXPECTED, "")).isFalse();
    }

    @Test
    void gatewayWithoutKeysIsDisabledAndRefusesToVerify() {
        RazorpayPaymentGateway gw = new RazorpayPaymentGateway("", "", "http://localhost:1", RestClient.builder());
        assertThat(gw.isEnabled()).isFalse();
        assertThat(gw.keyId()).isNull();
        assertThatThrownBy(() -> gw.verifySignature(ORDER, PAYMENT, EXPECTED))
                .isInstanceOf(ServiceUnavailableException.class);
        assertThat(gw.refund("pay_1", 10).success()).isFalse();
    }

    @Test
    void gatewayWithFakeKeysVerifiesLocallyWithoutNetwork() {
        RazorpayPaymentGateway gw = new RazorpayPaymentGateway("rzp_test_fake", SECRET, "http://localhost:1",
                RestClient.builder());
        assertThat(gw.isEnabled()).isTrue();
        assertThat(gw.keyId()).isEqualTo("rzp_test_fake");
        assertThat(gw.verifySignature(ORDER, PAYMENT, EXPECTED)).isTrue();
        assertThat(gw.verifySignature(ORDER, PAYMENT, "0" + EXPECTED.substring(1))).isFalse();
    }
}
