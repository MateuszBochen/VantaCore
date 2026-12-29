package vantaCore.application.messageBus;

import jakarta.validation.constraints.NotNull;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import vantaCore.application.shared.application.command.CommandBusInterface;
import vantaCore.application.shared.application.command.CommandHandlerInterface;
import vantaCore.application.shared.application.event.AsyncEvent;
import vantaCore.application.shared.application.event.DomainEventRecorder;
import vantaCore.application.shared.application.event.EventBusInterface;
import vantaCore.application.shared.application.event.EventHandlerInterface;
import vantaCore.application.shared.application.event.envelope.EventAggregate;
import vantaCore.application.shared.application.event.envelope.EventEnvelope;
import vantaCore.application.shared.application.event.envelope.EventEnvelopeSinkInterface;
import vantaCore.application.shared.application.event.envelope.EventPayload;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapperInterface;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapping;
import vantaCore.application.shared.application.query.Item;
import vantaCore.application.shared.application.query.QueryHandlerInterface;
import vantaCore.application.shared.application.dto.Notification;
import vantaCore.application.shared.application.dto.NotificationCollection;
import vantaCore.application.shared.domain.bus.NotTransactional;
import vantaCore.application.shared.domain.event.NoDomainEvent;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;

/** Test-only messages, handlers and sinks registered into the real buses for MessageBusIntegrationTest.
 Handlers are plain classes implementing the handler interface directly - the bus resolves the message
 type from the class's generic interface. */
@TestConfiguration
public class BusTestFixtures {

    /** What the handlers did, in order - reset by the test before each case. */
    public static final class Journal {
        public final List<String> entries = new CopyOnWriteArrayList<>();
        public volatile String asyncThreadName;
        public volatile CountDownLatch asyncHandled = new CountDownLatch(1);

        public void reset() {
            this.entries.clear();
            this.asyncThreadName = null;
            this.asyncHandled = new CountDownLatch(1);
        }
    }

    /** Captures every envelope EventEnvelopeMiddleware builds. */
    public static final class CapturingSink implements EventEnvelopeSinkInterface {
        public final List<EventEnvelope> envelopes = new CopyOnWriteArrayList<>();

        @Override
        public void accept(EventEnvelope envelope) {
            this.envelopes.add(envelope);
        }
    }

    // --- messages -----------------------------------------------------------------------------

    public static final class PingCommand {
        @NotNull
        private final String note;

        public PingCommand(String note) {
            this.note = note;
        }

        public String getNote() {
            return this.note;
        }
    }

    public record PingWasHandled(String note) {
    }

    public record NestedCommand(String note) {
    }

    public record NestedWasHandled(String note) {
    }

    public record AsyncPingCommand(String note) {
    }

    public record AsyncPinged(String note) implements AsyncEvent {
    }

    public record SilentCommand() {
    }

    public record NoOpCommand() {
    }

    @NoDomainEvent(reason = "test fixture for the opt-out path")
    public record OptedOutCommand() {
    }

    /** Writes a row, raises its event, then fails - see the rollback test. */
    public record FailingCommand(UUID id) {
    }

    public record FailingRowWasWritten(UUID id) {
    }

    /** Raises an AsyncEvent, then fails - its background handler must never run. */
    public record FailingAsyncCommand(String note) {
    }

    /** Writes a row but raises no event - strict guard must reject it and roll the write back. */
    public record SilentWritingCommand(UUID id) {
    }

    public record InsertRowCommand(UUID id) {
    }

    public record RowWasInserted(UUID id) {
    }

    /** Runs two commands, swallowing the second one's failure - like a bulk update. */
    @NotTransactional(reason = "test fixture: each inner command commits on its own")
    public record OrchestratingCommand(UUID okId, UUID failingId) {
    }

    public record OrchestrationWasRun(UUID okId) {
    }

    public record EchoQuery(String text) {
    }

    /** Two listeners fail for this event, the first one with a client error. */
    public record RejectedEvent(String note) {
    }

    // --- handlers -----------------------------------------------------------------------------

    public static final class PingCommandHandler implements CommandHandlerInterface<PingCommand> {
        private final Journal journal;
        private final EventBusInterface eventBus;

        public PingCommandHandler(Journal journal, EventBusInterface eventBus) {
            this.journal = journal;
            this.eventBus = eventBus;
        }

        @Override
        public Void handle(PingCommand command) {
            this.journal.entries.add("ping:" + command.getNote());
            this.eventBus.dispatch(new PingWasHandled(command.getNote()));
            return null;
        }
    }

    public static final class FirstPingListener implements EventHandlerInterface<PingWasHandled> {
        private final Journal journal;

        public FirstPingListener(Journal journal) {
            this.journal = journal;
        }

        @Override
        public Void handle(PingWasHandled event) {
            this.journal.entries.add("first:" + event.note());
            return null;
        }
    }

    /** Also reacts by dispatching a command - the nested-command case. */
    public static final class SecondPingListener implements EventHandlerInterface<PingWasHandled> {
        private final Journal journal;
        private final CommandBusInterface commandBus;

        public SecondPingListener(Journal journal, CommandBusInterface commandBus) {
            this.journal = journal;
            this.commandBus = commandBus;
        }

        @Override
        public Void handle(PingWasHandled event) {
            this.journal.entries.add("second:" + event.note());
            if (event.note().startsWith("nested")) {
                try {
                    this.commandBus.handle(new NestedCommand(event.note()));
                } catch (Exception exception) {
                    throw new IllegalStateException(exception);
                }
            }
            return null;
        }
    }

    public static final class NestedCommandHandler implements CommandHandlerInterface<NestedCommand> {
        private final Journal journal;
        private final EventBusInterface eventBus;

        public NestedCommandHandler(Journal journal, EventBusInterface eventBus) {
            this.journal = journal;
            this.eventBus = eventBus;
        }

        @Override
        public Void handle(NestedCommand command) {
            this.journal.entries.add("nested:" + command.note());
            this.eventBus.dispatch(new NestedWasHandled(command.note()));
            return null;
        }
    }

    public static final class AsyncPingCommandHandler implements CommandHandlerInterface<AsyncPingCommand> {
        private final EventBusInterface eventBus;

        public AsyncPingCommandHandler(EventBusInterface eventBus) {
            this.eventBus = eventBus;
        }

        @Override
        public Void handle(AsyncPingCommand command) {
            this.eventBus.dispatch(new AsyncPinged(command.note()));
            return null;
        }
    }

    public static final class AsyncPingedListener implements EventHandlerInterface<AsyncPinged> {
        private final Journal journal;

        public AsyncPingedListener(Journal journal) {
            this.journal = journal;
        }

        @Override
        public Void handle(AsyncPinged event) {
            this.journal.asyncThreadName = Thread.currentThread().getName();
            this.journal.entries.add("async:" + event.note());
            this.journal.asyncHandled.countDown();
            return null;
        }
    }

    public static final class SilentCommandHandler implements CommandHandlerInterface<SilentCommand> {
        @Override
        public Void handle(SilentCommand command) {
            return null;
        }
    }

    public static final class NoOpCommandHandler implements CommandHandlerInterface<NoOpCommand> {
        @Override
        public Void handle(NoOpCommand command) {
            DomainEventRecorder.nothingChanged();
            return null;
        }
    }

    public static final class OptedOutCommandHandler implements CommandHandlerInterface<OptedOutCommand> {
        @Override
        public Void handle(OptedOutCommand command) {
            return null;
        }
    }

    public static final class FailingCommandHandler implements CommandHandlerInterface<FailingCommand> {
        private final JdbcTemplate jdbcTemplate;
        private final EventBusInterface eventBus;

        public FailingCommandHandler(JdbcTemplate jdbcTemplate, EventBusInterface eventBus) {
            this.jdbcTemplate = jdbcTemplate;
            this.eventBus = eventBus;
        }

        @Override
        public Void handle(FailingCommand command) {
            this.jdbcTemplate.update("INSERT INTO bus_test_rows (id) VALUES (?)", command.id());
            this.eventBus.dispatch(new FailingRowWasWritten(command.id()));
            throw new IllegalStateException("handler failed after writing");
        }
    }

    public static final class FailingAsyncCommandHandler implements CommandHandlerInterface<FailingAsyncCommand> {
        private final EventBusInterface eventBus;

        public FailingAsyncCommandHandler(EventBusInterface eventBus) {
            this.eventBus = eventBus;
        }

        @Override
        public Void handle(FailingAsyncCommand command) {
            this.eventBus.dispatch(new AsyncPinged(command.note()));
            throw new IllegalStateException("failed after raising an async event");
        }
    }

    public static final class SilentWritingCommandHandler implements CommandHandlerInterface<SilentWritingCommand> {
        private final JdbcTemplate jdbcTemplate;

        public SilentWritingCommandHandler(JdbcTemplate jdbcTemplate) {
            this.jdbcTemplate = jdbcTemplate;
        }

        @Override
        public Void handle(SilentWritingCommand command) {
            this.jdbcTemplate.update("INSERT INTO bus_test_rows (id) VALUES (?)", command.id());
            return null;
        }
    }

    public static final class InsertRowCommandHandler implements CommandHandlerInterface<InsertRowCommand> {
        private final JdbcTemplate jdbcTemplate;
        private final EventBusInterface eventBus;

        public InsertRowCommandHandler(JdbcTemplate jdbcTemplate, EventBusInterface eventBus) {
            this.jdbcTemplate = jdbcTemplate;
            this.eventBus = eventBus;
        }

        @Override
        public Void handle(InsertRowCommand command) {
            this.jdbcTemplate.update("INSERT INTO bus_test_rows (id) VALUES (?)", command.id());
            this.eventBus.dispatch(new RowWasInserted(command.id()));
            return null;
        }
    }

    public static final class OrchestratingCommandHandler implements CommandHandlerInterface<OrchestratingCommand> {
        private final CommandBusInterface commandBus;
        private final EventBusInterface eventBus;

        public OrchestratingCommandHandler(CommandBusInterface commandBus, EventBusInterface eventBus) {
            this.commandBus = commandBus;
            this.eventBus = eventBus;
        }

        @Override
        public Void handle(OrchestratingCommand command) {
            try {
                this.commandBus.handle(new InsertRowCommand(command.okId()));
                this.commandBus.handle(new FailingCommand(command.failingId()));
            } catch (Exception expected) {
                // the second command's failure is deliberately swallowed, like a bulk item failure
            }
            this.eventBus.dispatch(new OrchestrationWasRun(command.okId()));
            return null;
        }
    }

    public static final class EchoQueryHandler implements QueryHandlerInterface<EchoQuery, Item<String>> {
        @Override
        public Item<String> handle(EchoQuery query) {
            return Item.fromPayload("echo", query.text());
        }
    }

    public static final class RejectingListener implements EventHandlerInterface<RejectedEvent> {
        @Override
        public Void handle(RejectedEvent event) {
            NotificationCollection notifications = new NotificationCollection();
            notifications.append(new Notification("note", event.note(), true));
            notifications.assertAllowed();
            return null;
        }
    }

    public static final class BrokenListener implements EventHandlerInterface<RejectedEvent> {
        @Override
        public Void handle(RejectedEvent event) {
            throw new IllegalStateException("second failure");
        }
    }

    /** Maps the fixture events so envelopes (and therefore correlation/causation) are built for them. */
    public static final class FixtureEventMapper implements ExternalEventMapperInterface {
        @Override
        public List<ExternalEventMapping<?>> mappings() {
            return List.of(
                ExternalEventMapping.of(PingWasHandled.class, "test.ping-handled",
                    event -> new EventAggregate("test", UUID.nameUUIDFromBytes(event.note().getBytes()), null),
                    event -> EventPayload.ofData(Map.of("note", event.note()))),
                ExternalEventMapping.of(NestedWasHandled.class, "test.nested-handled",
                    event -> new EventAggregate("test", UUID.nameUUIDFromBytes(event.note().getBytes()), null),
                    event -> EventPayload.ofData(Map.of("note", event.note()))),
                ExternalEventMapping.of(FailingRowWasWritten.class, "test.failing-row-written",
                    event -> new EventAggregate("test", event.id(), null),
                    event -> EventPayload.ofData(Map.of("id", event.id())))
            );
        }
    }

    // --- beans --------------------------------------------------------------------------------

    @Bean
    EchoQueryHandler busTestEchoQueryHandler() {
        return new EchoQueryHandler();
    }

    @Bean
    RejectingListener busTestARejectingListener() {
        return new RejectingListener();
    }

    @Bean
    BrokenListener busTestBrokenListener() {
        return new BrokenListener();
    }

    @Bean
    Journal busTestJournal() {
        return new Journal();
    }

    @Bean
    CapturingSink busTestCapturingSink() {
        return new CapturingSink();
    }

    @Bean
    FixtureEventMapper busTestFixtureEventMapper() {
        return new FixtureEventMapper();
    }

    @Bean
    PingCommandHandler busTestPingCommandHandler(Journal journal, EventBusInterface eventBus) {
        return new PingCommandHandler(journal, eventBus);
    }

    @Bean
    FirstPingListener busTestFirstPingListener(Journal journal) {
        return new FirstPingListener(journal);
    }

    // @Lazy CommandBus - same construction-time cycle as any event handler that dispatches a command
    // (see CLAUDE.md, PropagateTimeSpentWhenTicketTimeWasLogged).
    @Bean
    SecondPingListener busTestSecondPingListener(Journal journal, @Lazy CommandBusInterface commandBus) {
        return new SecondPingListener(journal, commandBus);
    }

    @Bean
    NestedCommandHandler busTestNestedCommandHandler(Journal journal, EventBusInterface eventBus) {
        return new NestedCommandHandler(journal, eventBus);
    }

    @Bean
    AsyncPingCommandHandler busTestAsyncPingCommandHandler(EventBusInterface eventBus) {
        return new AsyncPingCommandHandler(eventBus);
    }

    @Bean
    AsyncPingedListener busTestAsyncPingedListener(Journal journal) {
        return new AsyncPingedListener(journal);
    }

    @Bean
    SilentCommandHandler busTestSilentCommandHandler() {
        return new SilentCommandHandler();
    }

    @Bean
    NoOpCommandHandler busTestNoOpCommandHandler() {
        return new NoOpCommandHandler();
    }

    @Bean
    OptedOutCommandHandler busTestOptedOutCommandHandler() {
        return new OptedOutCommandHandler();
    }

    @Bean
    FailingAsyncCommandHandler busTestFailingAsyncCommandHandler(EventBusInterface eventBus) {
        return new FailingAsyncCommandHandler(eventBus);
    }

    @Bean
    SilentWritingCommandHandler busTestSilentWritingCommandHandler(JdbcTemplate jdbcTemplate) {
        return new SilentWritingCommandHandler(jdbcTemplate);
    }

    @Bean
    InsertRowCommandHandler busTestInsertRowCommandHandler(JdbcTemplate jdbcTemplate, EventBusInterface eventBus) {
        return new InsertRowCommandHandler(jdbcTemplate, eventBus);
    }

    // @Lazy CommandBus: a command handler that dispatches commands (CommandBus collects its handlers
    // at construction).
    @Bean
    OrchestratingCommandHandler busTestOrchestratingCommandHandler(@Lazy CommandBusInterface commandBus, EventBusInterface eventBus) {
        return new OrchestratingCommandHandler(commandBus, eventBus);
    }

    @Bean
    FailingCommandHandler busTestFailingCommandHandler(JdbcTemplate jdbcTemplate, EventBusInterface eventBus) {
        return new FailingCommandHandler(jdbcTemplate, eventBus);
    }
}
