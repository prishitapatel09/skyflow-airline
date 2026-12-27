package com.skyflow.api.booking;

import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The job keeps going while batches come back full, then stops. */
class HoldExpiryJobTest {

    private final BookingService service = mock(BookingService.class);
    private boolean leader = true;
    private final HoldExpiryJob job = new HoldExpiryJob(service, () -> leader);

    @Test
    void runsAnotherBatchWhileTheLastOneWasFull() {
        when(service.expireOverdueHolds(100)).thenReturn(100, 100, 3);

        job.expireOverdueHolds();

        verify(service, times(3)).expireOverdueHolds(100);
    }

    @Test
    void oneQuietRunWhenNothingIsOverdue() {
        when(service.expireOverdueHolds(100)).thenReturn(0);

        job.expireOverdueHolds();

        verify(service, times(1)).expireOverdueHolds(100);
    }

    @Test
    void aCopyThatIsNotTheLeaderDoesNothing() {
        leader = false;

        job.expireOverdueHolds();

        verifyNoInteractions(service);
    }
}
