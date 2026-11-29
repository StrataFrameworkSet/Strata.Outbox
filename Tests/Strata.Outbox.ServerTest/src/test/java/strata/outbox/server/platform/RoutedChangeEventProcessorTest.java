//////////////////////////////////////////////////////////////////////////////
// RoutedChangeEventProcessorTest.java
//////////////////////////////////////////////////////////////////////////////

package strata.outbox.server.platform;

import io.debezium.engine.ChangeEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import strata.outbox.core.repository.IOutboxEventRepository;
import strata.outbox.core.repository.OutboxEvent;
import strata.outbox.server.domain.IOutboxEventRouter;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("CommitStage")
public
class RoutedChangeEventProcessorTest
{
    private static final String ID = "4f0b7f61-4c4c-4b8f-9a55-5d2f8d5d0a11";

    private IOutboxEventRouter         router;
    private IOutboxEventRepository     repository;
    private OutboxEvent                stored;
    private RoutedChangeEventProcessor subject;

    @BeforeEach
    public void
    setUp()
    {
        router     = mock(IOutboxEventRouter.class);
        repository = mock(IOutboxEventRepository.class);
        stored     = new OutboxEvent().setId(UUID.fromString(ID));
        subject    = new RoutedChangeEventProcessor(router,repository);
        when(repository.findById(UUID.fromString(ID))).thenReturn(Optional.of(stored));
    }

    @Test
    public void
    testExpiredEventIsDeletedWithoutRouting()
    {
        subject.process(createEvent("\"" + Instant.now().minusSeconds(1) + "\""));

        verify(router,never()).route(any(OutboxEvent.class));
        verify(repository).delete(stored);
    }

    @Test
    public void
    testLiveEventIsRoutedThenDeleted()
    {
        subject.process(createEvent("\"" + Instant.now().plusSeconds(300) + "\""));

        verify(router).route(any(OutboxEvent.class));
        verify(repository).delete(stored);
    }

    @Test
    public void
    testEventWithoutExpiresIsRouted()
    {
        subject.process(createEvent("null"));

        verify(router).route(any(OutboxEvent.class));
        verify(repository).delete(stored);
    }

    private ChangeEvent<String,String>
    createEvent(String expires)
    {
        String value =
            "{\"payload\":{\"before\":null,\"after\":{" +
                "\"id\":\"" + ID + "\"," +
                "\"attempt\":1," +
                "\"eventpayload\":\"{}\"," +
                "\"eventtype\":\"IEmailMessage\"," +
                "\"sourceid\":\"" + UUID.randomUUID() + "\"," +
                "\"sourcetype\":\"IEmailMessage\"," +
                "\"created\":null," +
                "\"lastmodified\":null," +
                "\"expires\":" + expires + "," +
                "\"status\":\"PENDING\"," +
                "\"version\":null" +
            "}}}";

        return
            new ChangeEvent<>()
            {
                @Override
                public String
                key() { return null; }

                @Override
                public String
                value() { return value; }

                @Override
                public String
                destination() { return "outbox.public.outboxevent"; }

                @Override
                public Integer
                partition() { return null; }
            };
    }
}

//////////////////////////////////////////////////////////////////////////////
