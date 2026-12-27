package com.skyflow.email;

import com.skyflow.proto.booking.v1.BookingEmailServiceGrpc;
import com.skyflow.proto.booking.v1.BookingEmailServiceGrpc.BookingEmailServiceBlockingStub;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.grpc.client.GrpcChannelFactory;

@Configuration(proxyBeanMethods = false)
class GrpcConfig {

    /** The "stub": calling a method on it calls that method in the backend, over the network. */
    @Bean
    BookingEmailServiceBlockingStub backend(GrpcChannelFactory channels) {
        return BookingEmailServiceGrpc.newBlockingStub(channels.createChannel("backend"));
    }
}
