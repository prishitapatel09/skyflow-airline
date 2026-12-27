package com.skyflow.email;

import com.google.protobuf.Timestamp;
import com.skyflow.proto.booking.v1.Airport;
import com.skyflow.proto.booking.v1.BookingEmail;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.stream.Collectors;

import static org.springframework.web.util.HtmlUtils.htmlEscape;

/**
 * The text of each email. Pure functions (booking in, email out), so they're easy to test.
 *
 * Every value typed by a customer (names) is HTML-escaped: a passenger called
 * "<img src=x onerror=...>" must show up as text, not run as code in someone's inbox.
 */
public final class BookingEmailTemplates {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy 'at' h:mm a", Locale.US);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy", Locale.US);

    private BookingEmailTemplates() {
    }

    public static EmailContent confirmation(BookingEmail booking, String siteUrl) {
        Airport origin = booking.getOrigin();
        Airport destination = booking.getDestination();
        String route = origin.getCity() + " → " + destination.getCity();
        String departs = local(booking.getDepartureTime(), origin, WHEN);
        String arrives = local(booking.getArrivalTime(), destination, WHEN);
        String subject = "Booking " + booking.getBookingReference() + " confirmed: " + route + " on "
                + local(booking.getDepartureTime(), origin, DAY);

        String text = """
                Hi %s,

                Your booking is confirmed. Have a great trip!

                Booking reference: %s
                Flight:            %s, %s (%s) → %s (%s)
                Departs:           %s (%s time)
                Arrives:           %s (%s time)
                Passengers:        %s
                Total paid:        %s

                Manage your booking: %s/manage
                (you'll need the booking reference and a passenger's last name)

                Skyflow
                """.formatted(firstName(booking), booking.getBookingReference(), booking.getFlightNumber(),
                origin.getCity(), origin.getCode(),
                destination.getCity(), destination.getCode(),
                departs, origin.getCity(), arrives, destination.getCity(),
                passengerNames(booking), money(booking), siteUrl);

        String html = page("Your booking is confirmed ✈️", firstName(booking), """
                <p>Have a great trip! Here are your details.</p>
                <table cellpadding="6" style="border-collapse:collapse">
                  %s%s%s%s%s%s
                </table>
                <p><a href="%s/manage" style="color:#1f7ae0">Manage your booking</a>
                   (you'll need the booking reference and a passenger's last name)</p>
                """.formatted(
                row("Booking reference", "<strong style=\"font-size:18px;letter-spacing:2px\">"
                        + htmlEscape(booking.getBookingReference()) + "</strong>"),
                row("Flight", htmlEscape(booking.getFlightNumber() + " · " + route)),
                row("Departs", htmlEscape(departs + " (" + origin.getCode() + ")")),
                row("Arrives", htmlEscape(arrives + " (" + destination.getCode() + ")")),
                row("Passengers", htmlEscape(passengerNames(booking))),
                row("Total paid", htmlEscape(money(booking))),
                htmlEscape(siteUrl)));

        return new EmailContent(subject, text, html);
    }

    public static EmailContent cancellation(BookingEmail booking) {
        Airport origin = booking.getOrigin();
        Airport destination = booking.getDestination();
        String trip = booking.getFlightNumber() + ", " + origin.getCity() + " → "
                + destination.getCity() + ", " + local(booking.getDepartureTime(), origin, DAY);
        String subject = "Booking " + booking.getBookingReference() + " cancelled: " + money(booking) + " refunded";

        String text = """
                Hi %s,

                Your booking %s (%s) has been cancelled.

                We've refunded %s to your card. Depending on your bank, it can take
                5 to 10 business days to show up.

                Skyflow
                """.formatted(firstName(booking), booking.getBookingReference(), trip, money(booking));

        String html = page("Your booking is cancelled", firstName(booking), """
                <p>Your booking <strong>%s</strong> (%s) has been cancelled.</p>
                <p>We've refunded <strong>%s</strong> to your card. Depending on your bank,
                   it can take 5 to 10 business days to show up.</p>
                """.formatted(htmlEscape(booking.getBookingReference()), htmlEscape(trip), htmlEscape(money(booking))));

        return new EmailContent(subject, text, html);
    }

    private static String page(String title, String firstName, String body) {
        return """
                <div style="font-family:Arial,sans-serif;color:#0b3a66;max-width:560px">
                  <h2 style="color:#1f7ae0">%s</h2>
                  <p>Hi %s,</p>
                  %s
                  <p style="color:#4a5b6d">Skyflow</p>
                </div>
                """.formatted(htmlEscape(title), htmlEscape(firstName), body);
    }

    private static String row(String label, String safeHtmlValue) {
        return "<tr><td style=\"color:#4a5b6d\">" + htmlEscape(label) + "</td><td>" + safeHtmlValue + "</td></tr>";
    }

    private static String firstName(BookingEmail booking) {
        return booking.getPassengers(0).getFirstName();
    }

    private static String passengerNames(BookingEmail booking) {
        return booking.getPassengersList().stream()
                .map(p -> p.getFirstName() + " " + p.getLastName())
                .collect(Collectors.joining(", "));
    }

    private static String money(BookingEmail booking) {
        return NumberFormat.getCurrencyInstance(Locale.US).format(BigDecimal.valueOf(booking.getTotalCents(), 2)); // $578.00
    }

    /** Times in the airport's own time zone: "8:00 AM" in Boston, whatever the server's zone. */
    private static String local(Timestamp time, Airport airport, DateTimeFormatter format) {
        return Instant.ofEpochSecond(time.getSeconds()).atZone(ZoneId.of(airport.getTimeZone())).format(format);
    }
}
