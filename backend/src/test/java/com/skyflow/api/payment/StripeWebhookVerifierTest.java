package com.skyflow.api.payment;

import com.skyflow.api.common.BadRequestException;
import com.skyflow.api.common.ServiceUnavailableException;
import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The signature check on its own: no Spring, no database. */
class StripeWebhookVerifierTest {

    private static final String SECRET = "whsec_unit_test";
    private static final String EVENT = """
            {"id": "evt_1", "type": "payment_intent.succeeded",
             "data": {"object": {"id": "pi_1", "amount_received": 57800,
                                 "metadata": {"booking_reference": "ABC123"}}}}""";

    private final StripeWebhookVerifier verifier =
            new StripeWebhookVerifier(new StripeProperties("", "", SECRET, "local"));

    private static String sign(String payload, long time, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String v1 = HexFormat.of().formatHex(mac.doFinal((time + "." + payload).getBytes(StandardCharsets.UTF_8)));
        return "t=" + time + ",v1=" + v1;
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }

    @Test
    void aCorrectlySignedEventIsReadIntoItsParts() throws Exception {
        StripeEvent event = verifier.verify(EVENT, sign(EVENT, now(), SECRET));

        assertThat(event).isEqualTo(new StripeEvent("evt_1", "payment_intent.succeeded", "pi_1", "ABC123", null, 57800));
    }

    @Test
    void changingEvenOneCharacterBreaksTheSignature() throws Exception {
        String header = sign(EVENT, now(), SECRET);
        String tampered = EVENT.replace("57800", "100");

        assertThatThrownBy(() -> verifier.verify(tampered, header)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void aSignatureMadeWithAnotherSecretIsRejected() throws Exception {
        assertThatThrownBy(() -> verifier.verify(EVENT, sign(EVENT, now(), "whsec_guess")))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void anOldCapturedEventCannotBeReplayed() throws Exception {
        String tenMinutesAgo = sign(EVENT, now() - 600, SECRET); // genuine signature, but too old

        assertThatThrownBy(() -> verifier.verify(EVENT, tenMinutesAgo)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void withoutAWebhookSecretTheEndpointSaysItIsNotSetUp() {
        StripeWebhookVerifier notSetUp = new StripeWebhookVerifier(new StripeProperties("", "", "", "local"));

        assertThatThrownBy(() -> notSetUp.verify(EVENT, "t=1,v1=00"))
                .isInstanceOf(ServiceUnavailableException.class);
    }

    @Test
    void withoutStripeKeysPaymentsSayTheyAreNotSetUpInsteadOfCrashing() {
        StripePaymentGateway gateway = new StripePaymentGateway(new StripeProperties("", "", "", "local"));

        assertThatThrownBy(() -> gateway.createPayment("ABC123", 57800, "key"))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("Payments are not set up");
    }
}
