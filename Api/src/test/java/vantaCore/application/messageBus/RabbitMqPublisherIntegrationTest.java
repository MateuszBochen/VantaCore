package vantaCore.application.messageBus;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import vantaCore.IntegrationTestBase;
import vantaCore.application.messageBus.BusTestFixtures.CapturingSink;
import vantaCore.application.messageBus.BusTestFixtures.PingCommand;
import vantaCore.application.shared.application.command.CommandBusInterface;
import vantaCore.application.shared.application.event.envelope.EventEnvelope;
import vantaCore.application.shared.infrastructure.messaging.outbox.OutboxRelay;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/** End to end against a real RabbitMQ (VCP-13): command -> outbox row -> relay -> broker. A test
 queue bound to the events exchange stands in for a consumer. */
@Import(BusTestFixtures.class)
@TestPropertySource(properties = {
    "app.messaging.enabled=true",
    "app.messaging.relay-interval-ms=3600000",
    "app.messaging.outbox-cleanup-interval-ms=3600000"
})
class RabbitMqPublisherIntegrationTest extends IntegrationTestBase {

    private static final String TEST_QUEUE = "vantacore-test-consumer";

    @Container
    @ServiceConnection
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3-management");

    @Autowired
    private CommandBusInterface commandBus;

    @Autowired
    private OutboxRelay relay;

    @Autowired
    private CapturingSink sink;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private AmqpAdmin amqpAdmin;

    @Autowired
    private TopicExchange eventsExchange;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void bindTestQueue() {
        this.sink.envelopes.clear();
        // Only this test's events at the head of the queue (shared database).
        this.jdbcTemplate.update("UPDATE outbox_events SET published_at = now() WHERE published_at IS NULL");

        // Not auto-delete: receive() opens and cancels a consumer each time, which would drop an
        // auto-delete queue after the first read. Deleted in @AfterEach instead.
        Queue queue = new Queue(TEST_QUEUE, false, false, false);
        this.amqpAdmin.declareQueue(queue);
        this.amqpAdmin.declareBinding(BindingBuilder.bind(queue).to(this.eventsExchange).with("test.#"));
        this.amqpAdmin.purgeQueue(TEST_QUEUE, false);
    }

    @AfterEach
    void deleteTestQueues() {
        this.amqpAdmin.deleteQueue(TEST_QUEUE);
        this.amqpAdmin.deleteQueue(TEST_QUEUE + "-nested");
    }

    @Test
    void relayPublishesEnvelopeToTheExchangeWithRoutingKeyAndHeaders() throws Exception {
        this.commandBus.handle(new PingCommand("to-rabbit"));
        EventEnvelope envelope = this.sink.envelopes.stream()
            .filter(candidate -> candidate.type().equals("test.ping-handled"))
            .findFirst()
            .orElseThrow();

        assertThat(this.relay.relayOnce()).isPositive();

        Message message = this.rabbitTemplate.receive(TEST_QUEUE, 5000);
        assertThat(message).isNotNull();
        assertThat(message.getMessageProperties().getReceivedRoutingKey()).isEqualTo("test.ping-handled");
        assertThat(message.getMessageProperties().getMessageId()).isEqualTo(envelope.eventId().toString());
        assertThat(message.getMessageProperties().getContentType()).isEqualTo("application/json");
        assertThat(message.getMessageProperties().getReceivedDeliveryMode()).isEqualTo(MessageDeliveryMode.PERSISTENT);

        JsonNode body = new ObjectMapper().readTree(new String(message.getBody(), StandardCharsets.UTF_8));
        assertThat(body.get("eventId").asText()).isEqualTo(envelope.eventId().toString());
        assertThat(body.get("sequence").isNumber()).isTrue();
        assertThat(body.at("/payload/data/note").asText()).isEqualTo("to-rabbit");

        Integer pending = this.jdbcTemplate.queryForObject(
            "SELECT count(*) FROM outbox_events WHERE event_id = ? AND published_at IS NULL", Integer.class, envelope.eventId()
        );
        assertThat(pending).isZero();
    }

    @Test
    void consumerBindingOnlyReceivesMatchingRoutingKeys() throws Exception {
        Queue onlyNested = new Queue(TEST_QUEUE + "-nested", false, false, false);
        this.amqpAdmin.declareQueue(onlyNested);
        Binding binding = BindingBuilder.bind(onlyNested).to(this.eventsExchange).with("test.nested-handled");
        this.amqpAdmin.declareBinding(binding);
        this.amqpAdmin.purgeQueue(onlyNested.getName(), false);

        this.commandBus.handle(new PingCommand("nested-routing"));
        this.relay.relayOnce();

        Message message = this.rabbitTemplate.receive(onlyNested.getName(), 5000);
        assertThat(message).isNotNull();
        assertThat(message.getMessageProperties().getReceivedRoutingKey()).isEqualTo("test.nested-handled");
        assertThat(this.rabbitTemplate.receive(onlyNested.getName(), 500)).isNull();
    }
}
