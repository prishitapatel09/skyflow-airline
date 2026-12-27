package com.skyflow.api.election;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.Map;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Three copies in a make-believe world: a clock we move by hand and a network we can cut.
 * Minutes of crashes and split networks run in milliseconds, exactly the same every time.
 */
class ElectionNodeTest {

    private static final long MS = 1_000_000; // in nanoseconds
    private static final List<String> ALL = List.of("A", "B", "C");

    // ---- The make-believe world ----

    private static class World {

        private record Delivery(long at, long order, Runnable action) {
        }

        final Random random;
        final Map<String, ElectionNode> nodes = new TreeMap<>();
        final Set<String> down = new HashSet<>();   // crashed: gone, memory lost
        final Set<String> frozen = new HashSet<>(); // alive but not running (e.g. a long pause)
        final Set<String> cutOff = new HashSet<>(); // can't reach the others
        final Set<Set<String>> brokenLinks = new HashSet<>(); // these two can't reach each other, the rest can
        final PriorityQueue<Delivery> wire = new PriorityQueue<>(
                (a, b) -> a.at != b.at ? Long.compare(a.at, b.at) : Long.compare(a.order, b.order));
        int lossPercent = 0;
        int maxDelayMs = 20;
        long now = 0;
        long sent = 0;

        World(long seed) {
            random = new Random(seed);
            ALL.forEach(this::boot);
        }

        void boot(String id) {
            down.remove(id);
            List<String> peers = ALL.stream().filter(other -> !other.equals(id)).toList();
            var settings = new ElectionProperties(id, peers, Duration.ofSeconds(1), Duration.ofSeconds(3), Duration.ofSeconds(5));
            nodes.put(id, new ElectionNode(settings, network(id), () -> now, random));
        }

        void crash(String id) {
            down.add(id);
            nodes.remove(id);
        }

        private ElectionTransport network(String from) {
            return new ElectionTransport() {
                @Override
                public void requestVote(String to, long term, String candidate, boolean trial, Consumer<Reply> onReply) {
                    ask(from, to, node -> node.onVoteRequest(term, candidate, trial), onReply);
                }

                @Override
                public void heartbeat(String to, long term, String leader, Consumer<Reply> onReply) {
                    ask(from, to, node -> node.onHeartbeat(term, leader), onReply);
                }
            };
        }

        private void ask(String from, String to, java.util.function.Function<ElectionNode, ElectionTransport.Reply> question,
                         Consumer<ElectionTransport.Reply> onReply) {
            ElectionNode asker = nodes.get(from);
            deliver(from, to, () -> {
                ElectionTransport.Reply reply = question.apply(nodes.get(to));
                deliver(to, from, () -> {
                    if (nodes.get(from) == asker) { // not to a copy that was restarted in the meantime
                        onReply.accept(reply);
                    }
                });
            });
        }

        private void deliver(String from, String to, Runnable action) {
            if (random.nextInt(100) < lossPercent) {
                return;
            }
            long at = now + random.nextLong(1, maxDelayMs + 1) * MS;
            wire.add(new Delivery(at, sent++, () -> {
                boolean reachable = !cutOff.contains(from) && !cutOff.contains(to)
                        && !brokenLinks.contains(Set.of(from, to));
                if (reachable && !down.contains(to) && !frozen.contains(to)) {
                    action.run();
                }
            }));
        }

        /** Let time pass in steps of 10 ms. After every step: never two leaders. */
        void run(Duration duration) {
            long end = now + duration.toNanos();
            while (now < end) {
                now += 10 * MS;
                while (!wire.isEmpty() && wire.peek().at <= now) {
                    wire.poll().action.run();
                }
                if (now % (100 * MS) == 0) {
                    List.copyOf(nodes.entrySet()).stream().filter(e -> !frozen.contains(e.getKey()))
                            .forEach(e -> e.getValue().tick());
                }
                assertThat(leaders()).as("leaders at %d ms", now / MS).hasSizeLessThanOrEqualTo(1);
            }
        }

        /** Asks every copy, frozen ones too: they must give the right answer the moment they wake up. */
        List<String> leaders() {
            List<String> leaders = new ArrayList<>();
            nodes.forEach((id, node) -> {
                if (node.isLeader()) {
                    leaders.add(id);
                }
            });
            return leaders;
        }

        String leader() {
            assertThat(leaders()).hasSize(1);
            return leaders().getFirst();
        }
    }

    // ---- The tests ----

    @Test
    void threeCopiesChooseExactlyOneLeaderAndKeepIt() {
        World world = new World(1);
        world.run(Duration.ofSeconds(15));
        String leader = world.leader();
        long term = world.nodes.get(leader).term();

        world.run(Duration.ofMinutes(10));

        assertThat(world.leader()).isEqualTo(leader);
        assertThat(world.nodes.get(leader).term()).isEqualTo(term); // no needless elections
    }

    @Test
    void whenTheLeaderCrashesAnotherCopyTakesOver() {
        World world = new World(2);
        world.run(Duration.ofSeconds(15));
        String old = world.leader();

        world.crash(old);
        world.run(Duration.ofSeconds(15));

        assertThat(world.leader()).isNotEqualTo(old);
    }

    @Test
    void aCrashedCopyThatComesBackFollowsTheNewLeader() {
        World world = new World(3);
        world.run(Duration.ofSeconds(15));
        String old = world.leader();
        world.crash(old);
        world.run(Duration.ofSeconds(15));
        String current = world.leader();

        world.boot(old);
        world.run(Duration.ofMinutes(1));

        assertThat(world.leader()).isEqualTo(current);
    }

    @Test
    void aLeaderCutOffFromTheOthersStopsAndTheMajorityChoosesANewOne() {
        World world = new World(4);
        world.run(Duration.ofSeconds(15));
        String old = world.leader();

        world.cutOff.add(old);
        world.run(Duration.ofSeconds(4)); // longer than min-timeout
        assertThat(world.nodes.get(old).isLeader()).isFalse(); // it noticed by itself

        world.run(Duration.ofSeconds(15));
        assertThat(world.leader()).isNotEqualTo(old);
    }

    @Test
    void aCopyThatCannotHearTheLeaderDoesNotPushItOut() {
        World world = new World(8);
        world.run(Duration.ofSeconds(15));
        String leader = world.leader();
        long term = world.nodes.get(leader).term();
        String other = ALL.stream().filter(id -> !id.equals(leader)).findFirst().orElseThrow();

        world.brokenLinks.add(Set.of(leader, other)); // it can still talk to the third copy
        world.run(Duration.ofMinutes(1));
        world.brokenLinks.clear();
        world.run(Duration.ofMinutes(1));

        assertThat(world.leader()).isEqualTo(leader);
        assertThat(world.nodes.get(leader).term()).isEqualTo(term);
    }

    @Test
    void withoutAMajorityThereIsNoLeader() {
        World world = new World(5);
        world.run(Duration.ofSeconds(15));
        String leader = world.leader();
        ALL.stream().filter(id -> !id.equals(leader)).forEach(world::crash);

        world.run(Duration.ofMinutes(1));

        assertThat(world.leaders()).isEmpty(); // 1 of 3 may not decide alone
    }

    @Test
    void aFrozenLeaderKnowsItIsNotTheLeaderTheMomentItWakesUp() {
        World world = new World(6);
        world.run(Duration.ofSeconds(15));
        String old = world.leader();

        world.frozen.add(old); // run() checks after every step that old + new are never both leader
        world.run(Duration.ofSeconds(20));

        assertThat(world.nodes.get(old).isLeader()).isFalse(); // before it did anything at all
        assertThat(world.leader()).isNotEqualTo(old);
    }

    @Test
    void aCopyThatJustRestartedDoesNotVoteYet() {
        World world = new World(7);
        // It may have promised its vote to someone a moment ago, and forgotten it
        assertThat(world.nodes.get("A").onVoteRequest(9, "B", false).yes()).isFalse();

        world.now += Duration.ofSeconds(3).toNanos();
        assertThat(world.nodes.get("A").onVoteRequest(9, "B", false).yes()).isTrue();
    }

    @Test
    void aCopyRunningAloneIsTheLeaderStraightAway() {
        var settings = new ElectionProperties("local", List.of(), Duration.ofSeconds(1), Duration.ofSeconds(3), Duration.ofSeconds(5));
        ElectionNode node = new ElectionNode(settings, null, () -> 0L, new Random(1));

        node.tick();

        assertThat(node.isLeader()).isTrue();
    }

    /** 300 different worlds, each with 3 minutes of random trouble. run() checks for two leaders every 10 ms. */
    @Test
    void neverTwoLeadersWhateverGoesWrong() {
        for (long seed = 0; seed < 300; seed++) {
            World world = new World(seed);
            world.lossPercent = 10;
            world.maxDelayMs = 400;
            try {
                for (int i = 0; i < 60; i++) {
                    String id = ALL.get(world.random.nextInt(3));
                    String other = ALL.get((ALL.indexOf(id) + 1) % 3);
                    switch (world.random.nextInt(8)) {
                        case 0 -> { if (!world.down.contains(id)) world.crash(id); }
                        case 1 -> world.down.stream().findFirst().ifPresent(world::boot);
                        case 2 -> world.cutOff.add(id);
                        case 3 -> { world.cutOff.clear(); world.brokenLinks.clear(); }
                        case 4 -> { world.crash(id); world.boot(id); } // back at once, but its memory is gone
                        case 5 -> world.brokenLinks.add(Set.of(id, other));
                        case 6 -> world.frozen.add(id);
                        default -> world.frozen.clear();
                    }
                    world.run(Duration.ofMillis(world.random.nextInt(100, 6_000)));
                }

                // The trouble is over: everyone is back, so there must be a leader again
                List.copyOf(world.down).forEach(world::boot);
                world.cutOff.clear();
                world.brokenLinks.clear();
                world.frozen.clear();
                world.lossPercent = 0;
                world.maxDelayMs = 20;
                world.run(Duration.ofSeconds(40));
                assertThat(world.leaders()).hasSize(1);
            } catch (AssertionError e) {
                throw new AssertionError("World number " + seed + ": " + e.getMessage(), e);
            }
        }
    }
}
