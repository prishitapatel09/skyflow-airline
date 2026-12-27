package com.skyflow.api.election;

import java.util.function.Consumer;

/**
 * How a node reaches the others: gRPC in the real app, a fake network in tests.
 * Must not block. No answer (peer down, too slow) = the callback is simply never called.
 */
interface ElectionTransport {

    record Reply(long term, boolean yes) {
    }

    void requestVote(String peer, long term, String candidate, boolean trial, Consumer<Reply> onReply);

    void heartbeat(String peer, long term, String leader, Consumer<Reply> onReply);
}
