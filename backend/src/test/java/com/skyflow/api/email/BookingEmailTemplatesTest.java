package com.skyflow.api.email;

import com.skyflow.api.TestData;
import com.skyflow.api.booking.Booking;
import com.skyflow.api.booking.Passenger;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The email texts on their own: no Spring, no mail server. */
class BookingEmailTemplatesTest {

    private static Booking booking(String firstName) {
        Instant now = Instant.parse("2026-12-22T12:00:00Z");
        return new Booking("XS66RJ", TestData.sf101(), "a@example.com",
                List.of(new Passenger(firstName, "Patel", LocalDate.of(2002, 5, 14))),
                new BigDecimal("289.00"), now, now.plusSeconds(600));
    }

    @Test
    void theConfirmationShowsLocalTimesAtEachAirport() {
        EmailContent email = BookingEmailTemplates.confirmation(booking("Prishita"), "https://skyflow.example");

        assertThat(email.subject()).isEqualTo("Booking XS66RJ confirmed: Boston → Los Angeles on Sun, Jan 10, 2027");
        assertThat(email.text())
                .contains("Hi Prishita,")
                .contains("Sun, Jan 10, 2027 at 8:00 AM (Boston time)")       // 13:00 UTC in Boston
                .contains("Sun, Jan 10, 2027 at 11:35 AM (Los Angeles time)") // 19:35 UTC in LA
                .contains("Total paid:        $289.00")
                .contains("https://skyflow.example/manage");
        assertThat(email.html()).contains("XS66RJ").contains("$289.00");
    }

    @Test
    void namesTypedByCustomersCannotInjectHtml() {
        EmailContent email = BookingEmailTemplates.confirmation(booking("<img src=x onerror=alert(1)>"), "https://skyflow.example");

        assertThat(email.html())
                .doesNotContain("<img")
                .contains("&lt;img src=x onerror=alert(1)&gt;"); // shown as text, never run
    }

    @Test
    void theCancellationSaysHowMuchWasRefunded() {
        EmailContent email = BookingEmailTemplates.cancellation(booking("Prishita"));

        assertThat(email.subject()).isEqualTo("Booking XS66RJ cancelled: $289.00 refunded");
        assertThat(email.text()).contains("SF101, Boston → Los Angeles, Sun, Jan 10, 2027").contains("refunded $289.00");
    }
}
