package com.skyflow.email;

import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.FanoutExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/**
 * The RabbitMQ setup, created by the app on startup if missing:
 *
 *   exchange "skyflow.email" --(send)--> queue "skyflow.email.send" --> EmailWorker
 *                                              | a message that failed every retry
 *                                              v
 *   exchange "skyflow.email.dead-letter" --> queue "skyflow.email.failed"  (kept for a human to look at)
 *
 * The backend's EmailQueues declares exactly the same: whoever starts first creates them.
 * (If the two ever differ, RabbitMQ refuses with PRECONDITION_FAILED, so it can't go unnoticed.)
 *
 * An exchange is RabbitMQ's post office: it routes each message into queues. "Durable"
 * queues and messages survive a RabbitMQ restart.
 */
@Configuration(proxyBeanMethods = false)
class EmailQueues {

    static final String EXCHANGE = "skyflow.email";
    static final String ROUTING_KEY = "send";
    static final String QUEUE = "skyflow.email.send";
    static final String DEAD_LETTER_EXCHANGE = "skyflow.email.dead-letter";
    static final String FAILED_QUEUE = "skyflow.email.failed";

    @Bean
    Declarables emailExchangesAndQueues() {
        DirectExchange exchange = new DirectExchange(EXCHANGE);
        Queue queue = QueueBuilder.durable(QUEUE).deadLetterExchange(DEAD_LETTER_EXCHANGE).build();
        FanoutExchange deadLetters = new FanoutExchange(DEAD_LETTER_EXCHANGE);
        Queue failed = QueueBuilder.durable(FAILED_QUEUE).build();
        return new Declarables(exchange, queue, BindingBuilder.bind(queue).to(exchange).with(ROUTING_KEY),
                deadLetters, failed, BindingBuilder.bind(failed).to(deadLetters));
    }

    /** Messages as JSON (readable in RabbitMQ's web UI) instead of Java's binary format. */
    @Bean
    MessageConverter jsonMessages(JsonMapper jsonMapper) {
        return new JacksonJsonMessageConverter(jsonMapper);
    }
}
