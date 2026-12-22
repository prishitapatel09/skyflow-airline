package com.skyflow.api.airport;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Database access for airports. Spring Data writes the implementation:
 * it reads the method names and generates the SQL through Hibernate.
 */
public interface AirportRepository extends JpaRepository<Airport, Long> {

    // -> SELECT ... FROM airports WHERE code = ?
    Optional<Airport> findByCode(String code);

    // -> SELECT ... FROM airports ORDER BY city
    List<Airport> findAllByOrderByCityAsc();
}
