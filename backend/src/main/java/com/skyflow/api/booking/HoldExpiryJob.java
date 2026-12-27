package com.skyflow.api.booking;

import com.skyflow.api.election.Leadership;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Background job: every 30 seconds, find HELD bookings whose payment deadline
 * has passed, mark them EXPIRED and put their seats back on sale.
 *
 * Why a job that checks every 30 s (and not one timer per booking)?
 * The deadline is saved in the database, so nothing is lost if the server
 * restarts, and one simple query handles any number of bookings.
 * The cost: seats can come back up to ~30 s after the deadline.
 *
 * With several backend copies, only the leader runs it (see election/). Two copies running
 * it at once would still be correct (row locks), just wasted work.
 *
 * Integration tests switch it off (skyflow.booking.expiry-job.enabled=false)
 * and call BookingService.expireOverdueHolds directly, at exact moments.
 */
@Component
@ConditionalOnProperty(name = "skyflow.booking.expiry-job.enabled", havingValue = "true", matchIfMissing = true)
public class HoldExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(HoldExpiryJob.class);
    private static final int BATCH = 100;

    private final BookingService bookingService;
    private final Leadership leadership;

    public HoldExpiryJob(BookingService bookingService, Leadership leadership) {
        this.bookingService = bookingService;
        this.leadership = leadership;
    }

    @Scheduled(fixedDelayString = "${skyflow.booking.expiry-job.interval:30s}", initialDelayString = "10s")
    public void expireOverdueHolds() {
        if (!leadership.isLeader()) {
            return;
        }
        int total = 0;
        int expired;
        do {
            expired = bookingService.expireOverdueHolds(BATCH); // its own short transaction
            total += expired;
        } while (expired == BATCH); // a full batch means there may be more
        if (total > 0) {
            log.info("Expired {} unpaid booking hold(s) and released their seats", total);
        }
    }
}
