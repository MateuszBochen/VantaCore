package vantaCore.application.messageBus;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import vantaCore.IntegrationTestBase;
import vantaCore.application.messageBus.BusTestFixtures.AsyncPingCommand;
import vantaCore.application.messageBus.BusTestFixtures.CapturingSink;
import vantaCore.application.messageBus.BusTestFixtures.EchoQuery;
import vantaCore.application.messageBus.BusTestFixtures.FailingAsyncCommand;
import vantaCore.application.messageBus.BusTestFixtures.FailingCommand;
import vantaCore.application.messageBus.BusTestFixtures.Journal;
import vantaCore.application.messageBus.BusTestFixtures.NoOpCommand;
import vantaCore.application.messageBus.BusTestFixtures.OptedOutCommand;
import vantaCore.application.messageBus.BusTestFixtures.OrchestratingCommand;
import vantaCore.application.messageBus.BusTestFixtures.PingCommand;
import vantaCore.application.messageBus.BusTestFixtures.RejectedEvent;
import vantaCore.application.messageBus.BusTestFixtures.SilentCommand;
import vantaCore.application.messageBus.BusTestFixtures.SilentWritingCommand;
import vantaCore.application.shared.application.command.CommandBusInterface;
import vantaCore.application.shared.application.event.EventBusInterface;
import vantaCore.application.shared.application.event.envelope.EventEnvelope;
import vantaCore.application.shared.application.exception.UnprocessableEntityException;
import vantaCore.application.shared.application.query.Item;
import vantaCore.application.shared.application.query.QueryBusInterface;
import vantaCore.application.shared.infrastructure.messaging.outbox.OutboxEventSink;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The command/event bus pipeline end to end, through the real middlewares (validation,
 correlation, domain-event guard, envelope building, transactions). */
@Import(BusTestFixtures.class)
class MessageBusIntegrationTest extends IntegrationTestBase {

    @Autowired
    private CommandBusInterface commandBus;

    @Autowired
    private QueryBusInterface queryBus;

    @Autowired
    private EventBusInterface eventBus;

    @Autowired
    private Journal journal;

    @Autowired
    private CapturingSink sink;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void reset() {
        this.journal.reset();
        this.sink.envelopes.clear();
        this.jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS bus_test_rows (id uuid PRIMARY KEY)");
    }

    @Autowired
    private ApplicationContext context;

    @Test
    void outboxIsOffWhenMessagingIsDisabled() {
        assertThat(this.context.getBeanNamesForType(OutboxEventSink.class)).isEmpty();
    }

    @Test
    void dispatchesCommandToItsHandler() throws Exception {
        this.commandBus.handle(new PingCommand("hello"));

        assertThat(this.journal.entries).startsWith("ping:hello");
    }

    @Test
    void rejectsInvalidCommandBeforeItsHandlerRuns() {
        assertThatThrownBy(() -> this.commandBus.handle(new PingCommand(null)))
            .isInstanceOf(UnprocessableEntityException.class);

        assertThat(this.journal.entries).isEmpty();
    }

    @Test
    void fansEventOutToEveryHandlerOfItsType() throws Exception {
        this.commandBus.handle(new PingCommand("fan-out"));

        assertThat(this.journal.entries).containsExactly("ping:fan-out", "first:fan-out", "second:fan-out");
    }

    @Test
    void nestedCommandFromEventHandlerSharesCorrelationAndPointsToItsCause() throws Exception {
        this.commandBus.handle(new PingCommand("nested-1"));

        assertThat(this.journal.entries).contains("nested:nested-1");

        EventEnvelope ping = envelope("test.ping-handled");
        EventEnvelope nested = envelope("test.nested-handled");
        assertThat(nested.correlationId()).isEqualTo(ping.correlationId());
        assertThat(nested.causationId()).isEqualTo(ping.eventId());
        assertThat(ping.causationId()).isNull();
    }

    @Test
    void separateTopLevelCommandsGetSeparateCorrelations() throws Exception {
        this.commandBus.handle(new PingCommand("first-call"));
        this.commandBus.handle(new PingCommand("second-call"));

        List<UUID> correlations = this.sink.envelopes.stream()
            .filter(envelope -> envelope.type().equals("test.ping-handled"))
            .map(EventEnvelope::correlationId)
            .toList();
        assertThat(correlations).hasSize(2).doesNotHaveDuplicates();
    }

    @Test
    void asyncEventIsHandledOnAnotherThread() throws Exception {
        String callerThread = Thread.currentThread().getName();

        this.commandBus.handle(new AsyncPingCommand("background"));

        assertThat(this.journal.asyncHandled.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(this.journal.entries).contains("async:background");
        assertThat(this.journal.asyncThreadName).isNotEqualTo(callerThread);
    }

    @Test
    void strictGuardRejectsCommandWithoutDomainEvent() {
        assertThatThrownBy(() -> this.commandBus.handle(new SilentCommand()))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("without dispatching any domain event");
    }

    @Test
    void guardAcceptsDeclaredNoChange() throws Exception {
        this.commandBus.handle(new NoOpCommand());
    }

    @Test
    void guardAcceptsOptedOutCommand() throws Exception {
        this.commandBus.handle(new OptedOutCommand());
    }

    @Test
    void failingHandlerRollsBackItsEarlierWrites() {
        UUID id = UUID.randomUUID();

        assertThatThrownBy(() -> this.commandBus.handle(new FailingCommand(id)))
            .isInstanceOf(IllegalStateException.class);

        assertThat(rowCount(id)).isZero();
    }

    @Test
    void asyncEventOfRolledBackCommandNeverRuns() throws Exception {
        assertThatThrownBy(() -> this.commandBus.handle(new FailingAsyncCommand("rolled-back")))
            .isInstanceOf(IllegalStateException.class);

        assertThat(this.journal.asyncHandled.await(1, TimeUnit.SECONDS)).isFalse();
        assertThat(this.journal.entries).doesNotContain("async:rolled-back");
    }

    @Test
    void strictGuardViolationRollsTheWriteBack() {
        UUID id = UUID.randomUUID();

        assertThatThrownBy(() -> this.commandBus.handle(new SilentWritingCommand(id)))
            .isInstanceOf(IllegalStateException.class);

        assertThat(rowCount(id)).isZero();
    }

    @Test
    void notTransactionalCommandLetsEachInnerCommandCommitOnItsOwn() throws Exception {
        UUID okId = UUID.randomUUID();
        UUID failingId = UUID.randomUUID();

        this.commandBus.handle(new OrchestratingCommand(okId, failingId));

        assertThat(rowCount(okId)).isOne();
        assertThat(rowCount(failingId)).isZero();
    }

    @Test
    void returnsTheResultOfAQuery() throws Exception {
        Item<String> item = this.queryBus.ask(new EchoQuery("hello"));

        assertThat(item.resource()).isEqualTo("hello");
    }

    @Test
    void rejectsMessageWithoutHandler() {
        assertThatThrownBy(() -> this.queryBus.ask("unknown")).hasMessageContaining("No handler for message");
    }

    @Test
    void clientErrorOfAnEventHandlerPassesUnchangedEvenWhenAnotherOneFailsToo() {
        assertThatThrownBy(() -> this.eventBus.dispatch(new RejectedEvent("no")))
            .isInstanceOf(UnprocessableEntityException.class);
    }

    private int rowCount(UUID id) {
        return this.jdbcTemplate.queryForObject("SELECT count(*) FROM bus_test_rows WHERE id = ?", Integer.class, id);
    }

    private EventEnvelope envelope(String type) {
        return this.sink.envelopes.stream()
            .filter(envelope -> envelope.type().equals(type))
            .findFirst()
            .orElseThrow(() -> new AssertionError("No envelope of type " + type + " in " + this.sink.envelopes));
    }
}
