package com.skyflow.api.election;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.random.RandomGenerator;

/**
 * One backend copy's part in choosing a leader. Inspired by Raft's leader election
 * (terms, votes, heartbeats). It is NOT full Raft: Raft also copies a log of data between
 * the servers, and we don't need that because Postgres holds our data.
 *
 *   FOLLOWER --no heartbeat, and a majority--> CANDIDATE --majority votes yes--> LEADER
 *       ^      "would" vote for me (trial)         |                               |
 *       +------- someone else is leader -----------+------ lost the majority ------+
 *
 * Why there are never two leaders at the same time:
 *  1. One vote per term, and a leader needs a majority. Two majorities always share a voter.
 *  2. A leader is only leader while a majority answered its heartbeats less than minTimeout ago.
 *     A node that heard from a leader refuses to vote for anyone else for that same minTimeout.
 *     So a cut-off or frozen leader stops being leader BEFORE a new one can be elected.
 *  3. Votes are kept in memory, so a node that restarts has forgotten them. That's why it
 *     refuses to vote for its first minTimeout: older requests are long gone by then.
 *
 * Why the trial round first (Raft calls it "pre-vote")? A copy that can't hear a healthy
 * leader would call election after election. Each one raises the term, and a higher term
 * makes the leader step down for nothing. In a trial nothing is raised, and the others
 * answer "no, our leader is fine".
 *
 * A job that is already running when leadership ends isn't stopped. The row locks in
 * Postgres (FOR UPDATE SKIP LOCKED) keep that correct; the election only avoids wasted work.
 *
 * Plain Java without network or real clock, so tests can replay crashes and split networks exactly.
 */
class ElectionNode implements Leadership {

    private static final Logger log = LoggerFactory.getLogger(ElectionNode.class);

    enum Role { FOLLOWER, CANDIDATE, LEADER }

    private final String id;
    private final List<String> peers;
    private final long heartbeatNanos;
    private final long minTimeoutNanos;
    private final long maxTimeoutNanos;
    private final ElectionTransport transport;
    private final LongSupplier clock; // nanoseconds that only go forward (System.nanoTime), not the wall clock
    private final RandomGenerator random;

    private Role role = Role.FOLLOWER;
    private long term = 0;
    private String votedFor; // in this term
    private String leader; // as far as I know
    private long lastHeardFromLeader;
    private long electionDue;
    private long nextHeartbeat;
    private final Set<String> votes = new HashSet<>();
    private final Set<String> trialVotes = new HashSet<>();
    private long trialRound = 0; // to ignore answers to an older trial, or one that no longer matters
    /** Leader only: for each peer, when I SENT the latest message it said yes to. */
    private final Map<String, Long> lastYes = new HashMap<>();

    ElectionNode(ElectionProperties settings, ElectionTransport transport, LongSupplier clock, RandomGenerator random) {
        this.id = settings.nodeId();
        this.peers = settings.peers();
        this.heartbeatNanos = settings.heartbeat().toNanos();
        this.minTimeoutNanos = settings.minTimeout().toNanos();
        this.maxTimeoutNanos = settings.maxTimeout().toNanos();
        this.transport = transport;
        this.clock = clock;
        this.random = random;
        this.lastHeardFromLeader = clock.getAsLong(); // rule 3: don't vote right after starting
        this.electionDue = peers.isEmpty() ? lastHeardFromLeader : lastHeardFromLeader + randomTimeout();
    }

    // ---- What the app asks ----

    /** Checks the time too: a leader that was frozen for a minute gets "no" the moment it wakes up. */
    @Override
    public synchronized boolean isLeader() {
        return role == Role.LEADER && majorityAnsweredRecently(clock.getAsLong());
    }

    synchronized long term() {
        return term;
    }

    // ---- The clock ticks (called about every 100 ms) ----

    synchronized void tick() {
        long now = clock.getAsLong();
        if (role == Role.LEADER) {
            if (!majorityAnsweredRecently(now)) {
                log.warn("{}: can't reach a majority, so I stop being leader (term {})", id, term);
                becomeFollower(term);
            } else if (now - nextHeartbeat >= 0) {
                sendHeartbeats(now);
            }
        } else if (now - electionDue >= 0) {
            startTrial(now);
        }
    }

    private void startTrial(long now) {
        role = Role.FOLLOWER;
        leader = null;
        long round = ++trialRound;
        trialVotes.clear();
        trialVotes.add(id);
        electionDue = now + randomTimeout(); // no majority? Try again after another random wait
        if (isMajority(trialVotes.size())) { // running alone
            startElection(now);
            return;
        }
        for (String peer : peers) {
            transport.requestVote(peer, term + 1, id, true, reply -> onTrialReply(peer, round, reply));
        }
    }

    private void startElection(long now) {
        trialRound++; // the trial is over
        role = Role.CANDIDATE;
        term++;
        votedFor = id;
        votes.clear();
        votes.add(id);
        lastYes.clear();
        electionDue = now + randomTimeout(); // nobody wins (split vote)? Try again after another random wait
        log.info("{}: no leader, asking for votes (term {})", id, term);
        if (isMajority(votes.size())) { // running alone
            becomeLeader(now);
            return;
        }
        long askedIn = term;
        for (String peer : peers) {
            transport.requestVote(peer, askedIn, id, false, reply -> onVoteReply(peer, askedIn, now, reply));
        }
    }

    private void sendHeartbeats(long now) {
        nextHeartbeat = now + heartbeatNanos;
        long sentIn = term;
        for (String peer : peers) {
            transport.heartbeat(peer, sentIn, id, reply -> onHeartbeatReply(peer, sentIn, now, reply));
        }
    }

    // ---- Answers to my questions ----

    private synchronized void onTrialReply(String peer, long round, ElectionTransport.Reply reply) {
        if (reply.term() > term) {
            becomeFollower(reply.term()); // I'm behind: catch up, and try again later
        } else if (round == trialRound && reply.yes()) {
            trialVotes.add(peer);
            if (isMajority(trialVotes.size())) {
                startElection(clock.getAsLong());
            }
        }
    }

    private synchronized void onVoteReply(String peer, long askedIn, long sentAt, ElectionTransport.Reply reply) {
        if (reply.term() > term) {
            becomeFollower(reply.term());
        } else if (role == Role.CANDIDATE && askedIn == term && reply.yes()) {
            votes.add(peer);
            lastYes.put(peer, sentAt);
            if (isMajority(votes.size())) {
                becomeLeader(clock.getAsLong());
            }
        }
    }

    private synchronized void onHeartbeatReply(String peer, long sentIn, long sentAt, ElectionTransport.Reply reply) {
        if (reply.term() > term) {
            log.info("{}: {} is already in term {}, so I step down", id, peer, reply.term());
            becomeFollower(reply.term());
        } else if (role == Role.LEADER && sentIn == term && reply.yes()) {
            lastYes.merge(peer, sentAt, Math::max);
        }
    }

    // ---- Questions from the others ----

    synchronized ElectionTransport.Reply onVoteRequest(long candidateTerm, String candidate, boolean trial) {
        long now = clock.getAsLong();
        boolean leaderIsFine = isLeader() || (role == Role.FOLLOWER && now - lastHeardFromLeader < minTimeoutNanos);
        if (candidateTerm < term || leaderIsFine) {
            return new ElectionTransport.Reply(term, false); // rule 2
        }
        if (trial) {
            return new ElectionTransport.Reply(term, candidateTerm > term); // only an answer, nothing changes
        }
        if (candidateTerm > term) {
            becomeFollower(candidateTerm);
        }
        if (votedFor != null && !votedFor.equals(candidate)) {
            return new ElectionTransport.Reply(term, false); // rule 1: my vote for this term is gone
        }
        votedFor = candidate;
        trialRound++; // I support someone else now
        lastHeardFromLeader = now; // it may win with my vote, so give it the same protection as a leader
        electionDue = now + randomTimeout();
        return new ElectionTransport.Reply(term, true);
    }

    synchronized ElectionTransport.Reply onHeartbeat(long leaderTerm, String leaderId) {
        if (leaderTerm < term) {
            return new ElectionTransport.Reply(term, false); // an old leader: my higher term tells it to stop
        }
        if (leaderTerm > term || role != Role.FOLLOWER) {
            becomeFollower(leaderTerm);
        }
        if (!leaderId.equals(leader)) {
            log.info("{}: following {} (term {})", id, leaderId, term);
            leader = leaderId;
        }
        trialRound++; // there is a leader, so my own trial no longer matters
        lastHeardFromLeader = clock.getAsLong();
        electionDue = lastHeardFromLeader + randomTimeout();
        return new ElectionTransport.Reply(term, true);
    }

    // ---- Changing roles ----

    private void becomeLeader(long now) {
        role = Role.LEADER;
        leader = id;
        log.info("{}: I am the leader now (term {})", id, term);
        sendHeartbeats(now); // right away, so nobody else starts an election
    }

    private void becomeFollower(long newTerm) {
        if (newTerm > term) {
            term = newTerm;
            votedFor = null; // a new term: a new vote
        }
        role = Role.FOLLOWER;
        leader = null;
        trialRound++;
        electionDue = clock.getAsLong() + randomTimeout();
    }

    // ---- Counting ----

    private boolean isMajority(int count) {
        return count > (peers.size() + 1) / 2; // 2 of 3, 3 of 5
    }

    private boolean majorityAnsweredRecently(long now) {
        long recent = lastYes.values().stream().filter(sentAt -> now - sentAt < minTimeoutNanos).count();
        return isMajority((int) recent + 1); // + 1: me
    }

    private long randomTimeout() {
        return random.nextLong(minTimeoutNanos, maxTimeoutNanos);
    }
}
