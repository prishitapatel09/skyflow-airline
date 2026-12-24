package com.skyflow.api.booking;

import com.skyflow.api.flight.Flight;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * One booking (one row of "bookings"), with its passengers.
 */
@Entity
@Table(name = "bookings")
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 6, unique = true)
    private String reference;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "flight_id")
    private Flight flight;

    @Enumerated(EnumType.STRING) // stored as the text 'CONFIRMED' / 'CANCELLED'
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private BookingStatus status;

    @Column(name = "contact_email", nullable = false, length = 254)
    private String contactEmail;

    @Column(name = "passenger_count", nullable = false)
    private int passengerCount;

    @Column(name = "total_price", nullable = false, precision = 10, scale = 2)
    private BigDecimal totalPrice;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    // The account that made this booking, or null for a guest booking.
    // Just the id (not a User object): bookings only need to know WHO, never load the whole account.
    @Column(name = "user_id")
    private Long userId;

    // One booking -> many passengers. Saving the booking saves its passengers too (cascade).
    @OneToMany(mappedBy = "booking", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<Passenger> passengers = new ArrayList<>();

    protected Booking() {
        // required by JPA
    }

    public Booking(String reference, Flight flight, String contactEmail,
                   List<Passenger> passengers, BigDecimal totalPrice, Instant createdAt) {
        this.reference = reference;
        this.flight = flight;
        this.contactEmail = contactEmail;
        this.totalPrice = totalPrice;
        this.createdAt = createdAt;
        this.status = BookingStatus.CONFIRMED;
        passengers.forEach(this::addPassenger);
        this.passengerCount = this.passengers.size();
    }

    private void addPassenger(Passenger passenger) {
        passenger.setBooking(this);
        passengers.add(passenger);
    }

    public void cancel(Instant now) {
        this.status = BookingStatus.CANCELLED;
        this.cancelledAt = now;
    }

    public void belongTo(Long userId) {
        this.userId = userId;
    }

    public boolean isCancelled() {
        return status == BookingStatus.CANCELLED;
    }

    public boolean hasPassengerWithLastName(String lastName) {
        String wanted = lastName.trim().toLowerCase(Locale.ROOT);
        return passengers.stream()
                .anyMatch(p -> p.getLastName().toLowerCase(Locale.ROOT).equals(wanted));
    }

    public Long getId() { return id; }
    public String getReference() { return reference; }
    public Flight getFlight() { return flight; }
    public BookingStatus getStatus() { return status; }
    public String getContactEmail() { return contactEmail; }
    public int getPassengerCount() { return passengerCount; }
    public BigDecimal getTotalPrice() { return totalPrice; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getCancelledAt() { return cancelledAt; }
    public Long getUserId() { return userId; }
    public List<Passenger> getPassengers() { return Collections.unmodifiableList(passengers); }
}
