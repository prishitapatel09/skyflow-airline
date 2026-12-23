package com.skyflow.api.airport;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.ZoneId;

/**
 * One row of the "airports" table, as a Java object.
 * Flyway creates the table; Hibernate only maps it (see ddl-auto=validate).
 */
@Entity
@Table(name = "airports")
public class Airport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY) // the database numbers the ids
    private Long id;

    @JdbcTypeCode(SqlTypes.CHAR) // the column is CHAR(3), not VARCHAR
    @Column(nullable = false, length = 3)
    private String code;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String city;

    @Column(nullable = false)
    private String country;

    @Column(name = "time_zone", nullable = false)
    private String timeZone;

    protected Airport() {
        // JPA needs an empty constructor to create objects from rows
    }

    public Airport(String code, String name, String city, String country, String timeZone) {
        this.code = code;
        this.name = name;
        this.city = city;
        this.country = country;
        this.timeZone = timeZone;
    }

    public Long getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public String getCity() { return city; }
    public String getCountry() { return country; }
    public String getTimeZone() { return timeZone; }

    public ZoneId zoneId() {
        return ZoneId.of(timeZone);
    }
}
