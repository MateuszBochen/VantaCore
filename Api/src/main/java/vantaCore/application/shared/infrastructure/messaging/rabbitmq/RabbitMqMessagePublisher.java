package vantaCore.application.shared.infrastructure.messaging.rabbitmq;

import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import vantaCore.application.shared.application.messaging.MessagePublisherInterface;
import vantaCore.application.shared.application.messaging.OutboxMessage;

import java.nio.charset.StandardCharsets;

/** Publishes one outbox message to the events exchange and returns only after the broker confirmed
 it (publisher confirms, spring.rabbitmq.publisher-confirm-type=simple) - a nack or timeout throws,
 so the relay keeps the row pending and retries. Persistent delivery, message-id = eventId (what
 consumers deduplicate on), routing key = event type. */
public class RabbitMqMessagePublisher implements MessagePublisherInterface {

    private final RabbitTemplate rabbitTemplate;
    private final String exchange;
    private final long confirmTimeoutMs;

    public RabbitMqMessagePublisher(RabbitTemplate rabbitTemplate, String exchange, long confirmTimeoutMs) {
        this.rabbitTemplate = rabbitTemplate;
        this.exchange = exchange;
        this.confirmTimeoutMs = confirmTimeoutMs;
    }

    @Override
    public void publish(OutboxMessage outboxMessage) {
        MessageProperties properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        properties.setContentEncoding(StandardCharsets.UTF_8.name());
        properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        properties.setMessageId(outboxMessage.eventId().toString());
        properties.setType(outboxMessage.type());
        properties.setHeader("x-vantacore-sequence", outboxMessage.sequence());

        Message message = new Message(outboxMessage.payload().getBytes(StandardCharsets.UTF_8), properties);

        // invoke(): publish and wait for the confirm on the same channel.
        this.rabbitTemplate.invoke(operations -> {
            operations.send(this.exchange, outboxMessage.type(), message);
            operations.waitForConfirmsOrDie(this.confirmTimeoutMs);
            return null;
        });
    }
}
