package com.skyflow.api.election;

import com.skyflow.proto.election.v1.ElectionServiceGrpc;
import com.skyflow.proto.election.v1.ElectionServiceGrpc.ElectionServiceStub;
import com.skyflow.proto.election.v1.HeartbeatRequest;
import com.skyflow.proto.election.v1.VoteRequest;
import io.grpc.InsecureChannelCredentials;
import io.grpc.ManagedChannel;
import io.grpc.netty.NettyChannelBuilder;
import io.grpc.stub.StreamObserver;
import io.netty.channel.ChannelOption;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Votes and heartbeats over gRPC. "Insecure" = not encrypted: fine on Docker's private network only. */
class GrpcElectionTransport implements ElectionTransport, AutoCloseable {

    private final Map<String, ManagedChannel> channels; // one connection per peer, kept open
    private final Duration deadline;

    GrpcElectionTransport(List<String> peers, Duration deadline) {
        this.channels = peers.stream().collect(Collectors.toMap(Function.identity(),
                peer -> NettyChannelBuilder.forTarget(peer, InsecureChannelCredentials.create())
                        // A copy that just died doesn't refuse, it's silent. Don't hang on it for 30 s,
                        // or we'd be late to notice that it's back.
                        .withOption(ChannelOption.CONNECT_TIMEOUT_MILLIS, 1_000)
                        .build()));
        this.deadline = deadline;
    }

    @Override
    public void requestVote(String peer, long term, String candidate, boolean trial, Consumer<Reply> onReply) {
        to(peer).requestVote(VoteRequest.newBuilder().setTerm(term).setCandidateId(candidate).setTrial(trial).build(),
                whenAnswered(reply -> onReply.accept(new Reply(reply.getTerm(), reply.getGranted()))));
    }

    @Override
    public void heartbeat(String peer, long term, String leader, Consumer<Reply> onReply) {
        to(peer).heartbeat(HeartbeatRequest.newBuilder().setTerm(term).setLeaderId(leader).build(),
                whenAnswered(reply -> onReply.accept(new Reply(reply.getTerm(), reply.getAccepted()))));
    }

    private ElectionServiceStub to(String peer) {
        ManagedChannel channel = channels.get(peer);
        // gRPC waits longer and longer (up to 2 minutes) before reconnecting to a dead peer.
        // We want a restarted copy back within a second.
        channel.resetConnectBackoff();
        return ElectionServiceGrpc.newStub(channel).withDeadlineAfter(deadline);
    }

    private static <T> StreamObserver<T> whenAnswered(Consumer<T> onReply) {
        return new StreamObserver<>() {
            @Override
            public void onNext(T reply) {
                onReply.accept(reply);
            }

            @Override
            public void onError(Throwable t) {
                // Peer down or too slow. Silence IS the signal: ElectionNode counts who answered.
            }

            @Override
            public void onCompleted() {
            }
        };
    }

    @Override
    public void close() {
        channels.values().forEach(ManagedChannel::shutdownNow);
    }
}
