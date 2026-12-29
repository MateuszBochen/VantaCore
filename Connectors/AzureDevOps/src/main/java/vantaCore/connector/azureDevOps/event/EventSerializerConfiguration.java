package vantaCore.connector.azureDevOps.event;

import io.github.mateuszbochen.messenger.transport.serialization.InteropSerializer;
import io.github.mateuszbochen.messenger.transport.serialization.JacksonMessageSerializer;
import io.github.mateuszbochen.messenger.transport.serialization.MessageSerializer;
import io.github.mateuszbochen.messenger.transport.serialization.MessageTypes;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class EventSerializerConfiguration {

    /** VantaCore publishes plain JSON without the headers of messenger-java: everything in the queue is a VantaCoreEvent. */
    @Bean
    public MessageSerializer vantaCoreEventSerializer() {
        MessageTypes types = MessageTypes.builder().register(VantaCoreEvent.class).build();

        return new InteropSerializer(new JacksonMessageSerializer(types), encoded -> VantaCoreEvent.TYPE_NAME, List.of());
    }
}
