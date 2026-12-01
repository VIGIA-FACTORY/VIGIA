package ec.edu.uce.vigia.community.adapter.out.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ec.edu.uce.vigia.community.adapter.out.persistence.OutboxEntity;
import ec.edu.uce.vigia.community.adapter.out.persistence.OutboxJpaRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

class OutboxRelayTest {

    private static final Instant NOW = Instant.parse("2026-11-27T12:00:00Z");

    private final OutboxJpaRepository outbox = mock(OutboxJpaRepository.class);

    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);

    private final RabbitTemplate rabbit = mock(RabbitTemplate.class);
    private final OutboxRelay relay = new OutboxRelay(outbox, kafka, rabbit, Clock.fixed(NOW, ZoneOffset.UTC));

    private static OutboxEntity pending() {
        return new OutboxEntityStub(UUID.randomUUID(), UUID.randomUUID());
    }

    @Test
    void publishesToKafkaAndRabbitThenMarksTheEvent() {
        OutboxEntity event = pending();
        when(outbox.findTop50ByPublishedAtIsNullOrderByCreatedAtAsc()).thenReturn(List.of(event));
        when(kafka.send(anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.completedFuture(mock(SendResult.class)));

        relay.publishPending();

        verify(kafka).send("vigia.community.people.v1", event.getAggregateId().toString(), "{}");
        verify(rabbit).convertAndSend(eq(""), eq("automation.n8n"), eq("{}"), any(MessagePostProcessor.class));
        assertThat(((OutboxEntityStub) event).published()).isEqualTo(NOW);
    }

    @Test
    void stopsAtTheFirstFailureAndKeepsTheEventPending() {
        OutboxEntity first = pending();
        OutboxEntity second = pending();
        when(outbox.findTop50ByPublishedAtIsNullOrderByCreatedAtAsc()).thenReturn(List.of(first, second));
        when(kafka.send(anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker down")));

        relay.publishPending();

        assertThat(((OutboxEntityStub) first).published()).isNull();
        verify(kafka, never()).send(anyString(), eq(second.getAggregateId().toString()), anyString());
        verify(rabbit, never())
                .convertAndSend(anyString(), anyString(), any(Object.class), any(MessagePostProcessor.class));
    }

    /** Outbox row with a fixed payload that records when it was marked published. */
    private static final class OutboxEntityStub extends OutboxEntity {

        private final UUID id;
        private final UUID aggregateId;
        private Instant published;

        OutboxEntityStub(UUID id, UUID aggregateId) {
            this.id = id;
            this.aggregateId = aggregateId;
        }

        @Override
        public UUID getId() {
            return id;
        }

        @Override
        public UUID getAggregateId() {
            return aggregateId;
        }

        @Override
        public String getEventType() {
            return "PersonRegistered";
        }

        @Override
        public String getTopic() {
            return "vigia.community.people.v1";
        }

        @Override
        public String getPayload() {
            return "{}";
        }

        @Override
        public void markPublished(Instant now) {
            this.published = now;
        }

        Instant published() {
            return published;
        }
    }
}
