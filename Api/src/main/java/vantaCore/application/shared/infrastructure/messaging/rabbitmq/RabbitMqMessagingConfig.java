package vantaCore.application.shared.infrastructure.messaging.rabbitmq;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** RabbitMQ side of app.messaging (ADR-002), only with messaging enabled. The exchange bean is
 declared on the broker by Spring AMQP's RabbitAdmin when the first connection opens - VantaCore
 declares no queues; every consumer owns its queue and bindings. */
@Configuration
@ConditionalOnProperty(name = "app.messaging.enabled", havingValue = "true")
public class RabbitMqMessagingConfig {

    @Bean
    TopicExchange vantaCoreEventsExchange(@Value("${app.messaging.exchange:vantacore.events}") String exchange) {
        // durable, not auto-deleted: must outlive restarts of VantaCore and of its consumers
        return new TopicExchange(exchange, true, false);
    }

    @Bean
    RabbitMqMessagePublisher rabbitMqMessagePublisher(
        RabbitTemplate rabbitTemplate,
        @Value("${app.messaging.exchange:vantacore.events}") String exchange,
        @Value("${app.messaging.publish-confirm-timeout-ms:5000}") long confirmTimeoutMs
    ) {
        return new RabbitMqMessagePublisher(rabbitTemplate, exchange, confirmTimeoutMs);
    }
}
