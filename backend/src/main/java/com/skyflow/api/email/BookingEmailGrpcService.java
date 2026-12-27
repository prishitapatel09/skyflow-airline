package com.skyflow.api.email;

import com.google.protobuf.Timestamp;
import com.skyflow.api.booking.Booking;
import com.skyflow.api.booking.BookingRepository;
import com.skyflow.proto.booking.v1.Airport;
import com.skyflow.proto.booking.v1.BookingEmail;
import com.skyflow.proto.booking.v1.BookingEmailServiceGrpc.BookingEmailServiceImplBase;
import com.skyflow.proto.booking.v1.GetBookingEmailRequest;
import com.skyflow.proto.booking.v1.MarkEmailSentRequest;
import com.skyflow.proto.booking.v1.MarkEmailSentResponse;
import com.skyflow.proto.booking.v1.Passenger;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

/**
 * Answers the email service (see proto/booking_email.proto). Only the backend reads the
 * booking tables; the email service gets just what an email needs (no dates of birth).
 *
 * There is no login on this door, so it must never be reachable from outside: it listens on
 * this computer only, or on Docker's private network (spring.grpc.server.address).
 */
@Service
class BookingEmailGrpcService extends BookingEmailServiceImplBase {

    private final EmailOutbox outbox;
    private final BookingRepository bookings;
    private final Clock clock;

    BookingEmailGrpcService(EmailOutbox outbox, BookingRepository bookings, Clock clock) {
        this.outbox = outbox;
        this.bookings = bookings;
        this.clock = clock;
    }

    @Override
    public void getBookingEmail(GetBookingEmailRequest request, StreamObserver<BookingEmail> response) {
        Optional<BookingEmail> email = outbox.find(request.getOutboxId())
                .flatMap(note -> bookings.findByReferenceWithDetails(note.bookingReference())
                        .map(booking -> toMessage(note, booking)));
        if (email.isEmpty()) {
            response.onError(Status.NOT_FOUND.withDescription("No email note " + request.getOutboxId()).asRuntimeException());
            return;
        }
        response.onNext(email.get());
        response.onCompleted();
    }

    @Override
    public void markEmailSent(MarkEmailSentRequest request, StreamObserver<MarkEmailSentResponse> response) {
        outbox.markSent(request.getOutboxId(), clock.instant());
        response.onNext(MarkEmailSentResponse.getDefaultInstance());
        response.onCompleted();
    }

    private static BookingEmail toMessage(EmailOutbox.Note note, Booking booking) {
        var flight = booking.getFlight();
        return BookingEmail.newBuilder()
                .setKind(switch (note.kind()) {
                    case BOOKING_CONFIRMED -> com.skyflow.proto.booking.v1.EmailKind.EMAIL_KIND_BOOKING_CONFIRMED;
                    case BOOKING_CANCELLED -> com.skyflow.proto.booking.v1.EmailKind.EMAIL_KIND_BOOKING_CANCELLED;
                })
                .setAlreadySent(note.alreadySent())
                .setTo(booking.getContactEmail())
                .setBookingReference(booking.getReference())
                .addAllPassengers(booking.getPassengers().stream()
                        .map(p -> Passenger.newBuilder().setFirstName(p.getFirstName()).setLastName(p.getLastName()).build())
                        .toList())
                .setTotalCents(booking.getTotalPrice().movePointRight(2).longValueExact())
                .setFlightNumber(flight.getFlightNumber())
                .setOrigin(toMessage(flight.getOrigin()))
                .setDestination(toMessage(flight.getDestination()))
                .setDepartureTime(toMessage(flight.getDepartureTime()))
                .setArrivalTime(toMessage(flight.getArrivalTime()))
                .build();
    }

    private static Airport toMessage(com.skyflow.api.airport.Airport airport) {
        return Airport.newBuilder().setCode(airport.getCode()).setCity(airport.getCity())
                .setTimeZone(airport.zoneId().getId()).build();
    }

    private static Timestamp toMessage(Instant time) {
        return Timestamp.newBuilder().setSeconds(time.getEpochSecond()).setNanos(time.getNano()).build();
    }
}
