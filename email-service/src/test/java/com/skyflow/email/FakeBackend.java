package com.skyflow.email;

import com.google.protobuf.Timestamp;
import com.skyflow.proto.booking.v1.Airport;
import com.skyflow.proto.booking.v1.BookingEmail;
import com.skyflow.proto.booking.v1.BookingEmailServiceGrpc.BookingEmailServiceImplBase;
import com.skyflow.proto.booking.v1.EmailKind;
import com.skyflow.proto.booking.v1.GetBookingEmailRequest;
import com.skyflow.proto.booking.v1.MarkEmailSentRequest;
import com.skyflow.proto.booking.v1.MarkEmailSentResponse;
import com.skyflow.proto.booking.v1.Passenger;
import io.grpc.Grpc;
import io.grpc.InsecureServerCredentials;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Plays the backend: a real gRPC server on a free port, with bookings kept in memory. */
public class FakeBackend extends BookingEmailServiceImplBase implements AutoCloseable {

    public final Map<Long, BookingEmail> notes = new ConcurrentHashMap<>();
    /** How many of the next calls fail, as if the backend were restarting. */
    public volatile int failNextGets = 0;
    public volatile boolean failMarkSent = false;

    private final Server server;

    public FakeBackend() throws IOException {
        server = Grpc.newServerBuilderForPort(0, InsecureServerCredentials.create()).addService(this).build().start();
    }

    public int port() {
        return server.getPort();
    }

    public void reset() {
        notes.clear();
        failNextGets = 0;
        failMarkSent = false;
    }

    /** SF101, Boston 8:00 AM -> Los Angeles 11:35 AM on January 10, 2027, for $289. */
    public static BookingEmail.Builder booking(String reference, EmailKind kind) {
        return BookingEmail.newBuilder().setKind(kind).setBookingReference(reference).setTo("traveler@example.com")
                .addPassengers(Passenger.newBuilder().setFirstName("Maya").setLastName("Shah"))
                .setTotalCents(28_900).setFlightNumber("SF101")
                .setOrigin(Airport.newBuilder().setCode("BOS").setCity("Boston").setTimeZone("America/New_York"))
                .setDestination(Airport.newBuilder().setCode("LAX").setCity("Los Angeles").setTimeZone("America/Los_Angeles"))
                .setDepartureTime(at("2027-01-10T13:00:00Z")).setArrivalTime(at("2027-01-10T19:35:00Z"));
    }

    private static Timestamp at(String time) {
        return Timestamp.newBuilder().setSeconds(Instant.parse(time).getEpochSecond()).build();
    }

    @Override
    public void getBookingEmail(GetBookingEmailRequest request, StreamObserver<BookingEmail> response) {
        if (failNextGets > 0) {
            failNextGets--;
            response.onError(Status.UNAVAILABLE.asRuntimeException());
            return;
        }
        BookingEmail note = notes.get(request.getOutboxId());
        if (note == null) {
            response.onError(Status.NOT_FOUND.asRuntimeException());
            return;
        }
        response.onNext(note);
        response.onCompleted();
    }

    @Override
    public void markEmailSent(MarkEmailSentRequest request, StreamObserver<MarkEmailSentResponse> response) {
        if (failMarkSent) {
            response.onError(Status.UNAVAILABLE.asRuntimeException());
            return;
        }
        notes.computeIfPresent(request.getOutboxId(), (id, note) -> note.toBuilder().setAlreadySent(true).build());
        response.onNext(MarkEmailSentResponse.getDefaultInstance());
        response.onCompleted();
    }

    @Override
    public void close() {
        server.shutdownNow();
    }
}
