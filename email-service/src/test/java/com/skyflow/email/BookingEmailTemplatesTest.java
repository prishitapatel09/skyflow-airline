package com.skyflow.email;

import com.skyflow.proto.booking.v1.BookingEmail;
import com.skyflow.proto.booking.v1.EmailKind;
import com.skyflow.proto.booking.v1.Passenger;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The email texts on their own: no Spring, no mail server. */
class BookingEmailTemplatesTest {

    private static BookingEmail booking(String firstName) {
        return FakeBackend.booking("XS66RJ", EmailKind.EMAIL_KIND_BOOKING_CONFIRMED)
                .setPassengers(0, Passenger.newBuilder().setFirstName(firstName).setLastName("Patel")).build();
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
