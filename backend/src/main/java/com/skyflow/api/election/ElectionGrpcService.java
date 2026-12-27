package com.skyflow.api.election;

import com.skyflow.proto.election.v1.ElectionServiceGrpc.ElectionServiceImplBase;
import com.skyflow.proto.election.v1.HeartbeatReply;
import com.skyflow.proto.election.v1.HeartbeatRequest;
import com.skyflow.proto.election.v1.VoteReply;
import com.skyflow.proto.election.v1.VoteRequest;
import io.grpc.stub.StreamObserver;
import org.springframework.stereotype.Service;

/** The other backend copies call this. It only translates: the rules are in ElectionNode. */
@Service
class ElectionGrpcService extends ElectionServiceImplBase {

    private final ElectionNode node;

    ElectionGrpcService(ElectionNode node) {
        this.node = node;
    }

    @Override
    public void requestVote(VoteRequest request, StreamObserver<VoteReply> response) {
        var reply = node.onVoteRequest(request.getTerm(), request.getCandidateId(), request.getTrial());
        response.onNext(VoteReply.newBuilder().setTerm(reply.term()).setGranted(reply.yes()).build());
        response.onCompleted();
    }

    @Override
    public void heartbeat(HeartbeatRequest request, StreamObserver<HeartbeatReply> response) {
        var reply = node.onHeartbeat(request.getTerm(), request.getLeaderId());
        response.onNext(HeartbeatReply.newBuilder().setTerm(reply.term()).setAccepted(reply.yes()).build());
        response.onCompleted();
    }
}
