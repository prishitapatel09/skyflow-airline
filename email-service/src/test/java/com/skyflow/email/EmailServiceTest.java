package com.skyflow.email;

import com.skyflow.email.MailpitContainer.Email;
import com.skyflow.proto.booking.v1.BookingEmailServiceGrpc.BookingEmailServiceBlockingStub;
import com.skyflow.proto.booking.v1.EmailKind;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.rabbitmq.RabbitMQContainer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * The whole service for real: RabbitMQ message -> gRPC question -> SMTP -> inbox. Only the
 * backend is fake. Emails arrive in the background, so the tests wait for them (Awaitility).
 */
@SpringBootTest(properties = {
        "spring.rabbitmq.listener.simple.retry.initial-interval=20ms", // retry fast: no 2 s, 6 s, 18 s waits
        "spring.rabbitmq.listener.simple.retry.max-interval=50ms",
        "skyflow.email.site-url=https://skyflow.example"})
@Import(EmailServiceTest.Containers.class)
class EmailServiceTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class Containers {

        @Bean
        @ServiceConnection
        RabbitMQContainer rabbitContainer() {
            return new RabbitMQContainer("rabbitmq:4-management");
        }

        @Bean
        MailpitContainer mailpitContainer() {
            return new MailpitContainer();
        }

        @Bean
        FakeBackend fakeBackend() throws IOException {
            return new FakeBackend();
        }

        @Bean
        DynamicPropertyRegistrar addresses(MailpitContainer mailpit, FakeBackend backend) {
            return registry -> {
                registry.add("spring.mail.host", mailpit::getHost);
                registry.add("spring.mail.port", () -> mailpit.getMappedPort(MailpitContainer.SMTP_PORT));
                registry.add("spring.grpc.client.channel.backend.target", () -> "dns:///localhost:" + backend.port());
            };
        }
    }

    @Autowired
    private RabbitTemplate rabbit;
    @Autowired
    private AmqpAdmin rabbitAdmin;
    @Autowired
    private MailpitContainer mailpit;
    @Autowired
    private FakeBackend backend;
    @Autowired
    private BookingEmailServiceBlockingStub stub;
    @Autowired
    private JavaMailSender mail;

    @BeforeEach
    void startClean() {
        rabbitAdmin.purgeQueue(EmailQueues.QUEUE);
        rabbitAdmin.purgeQueue(EmailQueues.FAILED_QUEUE);
        mailpit.deleteAll();
        backend.reset();
    }

    /** Exactly what the backend's relay sends, including the Java class name it adds as a header. */
    private void sendMessage(long outboxId) {
        String json = "{\"outboxId\":%d,\"kind\":\"BOOKING_CONFIRMED\",\"bookingReference\":\"XS66RJ\"}".formatted(outboxId);
        rabbit.send(EmailQueues.EXCHANGE, EmailQueues.ROUTING_KEY, MessageBuilder
                .withBody(json.getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setHeader("__TypeId__", "com.skyflow.api.email.EmailMessage")
                .build());
    }

    private List<Email> waitForEmails(int count) {
        await().atMost(Duration.ofSeconds(10)).until(() -> mailpit.inbox().size() >= count);
        return mailpit.inbox();
    }

    private void neverMoreThanOneEmail() {
        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(3)).until(() -> mailpit.inbox().size() == 1);
    }

    @Test
    void aMessageBecomesAnEmail() {
        backend.notes.put(1L, FakeBackend.booking("XS66RJ", EmailKind.EMAIL_KIND_BOOKING_CONFIRMED).build());

        sendMessage(1);

        Email email = waitForEmails(1).getFirst();
        assertThat(email.to()).isEqualTo("traveler@example.com");
        assertThat(email.subject()).isEqualTo("Booking XS66RJ confirmed: Boston → Los Angeles on Sun, Jan 10, 2027");
        assertThat(email.text()).contains("Hi Maya,").contains("https://skyflow.example/manage");
        await().atMost(Duration.ofSeconds(5)).until(() -> backend.notes.get(1L).getAlreadySent());
    }

    @Test
    void aRepeatedMessageDoesNotSendASecondEmail() {
        backend.notes.put(1L, FakeBackend.booking("XS66RJ", EmailKind.EMAIL_KIND_BOOKING_CONFIRMED).build());

        sendMessage(1);
        sendMessage(1); // RabbitMQ delivers "at least once"

        waitForEmails(1);
        neverMoreThanOneEmail();
    }

    @Test
    void aBackendThatIsBrieflyDownOnlyDelaysTheEmail() {
        backend.notes.put(1L, FakeBackend.booking("XS66RJ", EmailKind.EMAIL_KIND_BOOKING_CANCELLED).build());
        backend.failNextGets = 2;

        sendMessage(1);

        assertThat(waitForEmails(1).getFirst().subject()).isEqualTo("Booking XS66RJ cancelled: $289.00 refunded");
    }

    @Test
    void ifTheBackendCannotBeToldTheEmailIsStillSentOnlyOnce() {
        backend.notes.put(1L, FakeBackend.booking("XS66RJ", EmailKind.EMAIL_KIND_BOOKING_CONFIRMED).build());
        backend.failMarkSent = true;

        sendMessage(1);

        waitForEmails(1);
        neverMoreThanOneEmail(); // a retry here would email the customer again and again
        assertThat(rabbitAdmin.getQueueInfo(EmailQueues.FAILED_QUEUE).getMessageCount()).isZero();
    }

    @Test
    void aMessageThatCanNeverWorkEndsUpInTheFailedQueue() {
        sendMessage(999_999); // no such note

        await().atMost(Duration.ofSeconds(10)).until(() ->
                rabbitAdmin.getQueueInfo(EmailQueues.FAILED_QUEUE).getMessageCount() == 1);
        assertThat(mailpit.inbox()).isEmpty();
    }

    @Test
    void whenEmailsAreSwitchedOffNothingIsSentAndNothingWaits() {
        backend.notes.put(1L, FakeBackend.booking("XS66RJ", EmailKind.EMAIL_KIND_BOOKING_CONFIRMED).build());
        EmailProperties off = new EmailProperties(false, "Skyflow <bookings@skyflow.test>", "https://skyflow.example");

        new BookingEmails(stub, mail, off).send(1);

        assertThat(mailpit.inbox()).isEmpty();
        assertThat(backend.notes.get(1L).getAlreadySent()).isTrue();
    }
}
