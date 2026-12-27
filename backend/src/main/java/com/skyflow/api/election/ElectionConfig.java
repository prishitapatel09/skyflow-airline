package com.skyflow.api.election;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.random.RandomGenerator;

/** Puts the election together and keeps its clock ticking. */
@Configuration(proxyBeanMethods = false)
class ElectionConfig {

    @Bean
    GrpcElectionTransport electionTransport(ElectionProperties settings) {
        // Give up on an answer before the next heartbeat is due
        return new GrpcElectionTransport(settings.peers(), settings.heartbeat().multipliedBy(4).dividedBy(5));
    }

    @Bean
    ElectionNode electionNode(ElectionProperties settings, GrpcElectionTransport transport) {
        return new ElectionNode(settings, transport, System::nanoTime, RandomGenerator.getDefault());
    }

    @Bean
    ElectionClock electionClock(ElectionNode node) {
        return new ElectionClock(node);
    }

    /**
     * Its own thread, on purpose: @Scheduled jobs share one, and a slow job there would hold
     * up the heartbeats and make the others replace a perfectly healthy leader.
     */
    static class ElectionClock implements SmartLifecycle {

        private static final Logger log = LoggerFactory.getLogger(ElectionClock.class);

        private final ElectionNode node;
        private volatile ScheduledExecutorService thread;

        ElectionClock(ElectionNode node) {
            this.node = node;
        }

        @Override
        public void start() {
            thread = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name("election").daemon().factory());
            thread.scheduleWithFixedDelay(this::tick, 0, 100, TimeUnit.MILLISECONDS);
        }

        private void tick() {
            try {
                node.tick();
            } catch (RuntimeException e) {
                log.error("Election tick failed, trying again", e); // an exception would end the schedule for good
            }
        }

        @Override
        public void stop() {
            thread.shutdownNow();
            thread = null;
        }

        @Override
        public boolean isRunning() {
            return thread != null;
        }
    }
}
