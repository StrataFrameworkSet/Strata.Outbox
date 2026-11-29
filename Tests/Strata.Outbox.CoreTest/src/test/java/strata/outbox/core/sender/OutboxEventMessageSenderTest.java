//////////////////////////////////////////////////////////////////////////////
// OutboxEventMessageSenderTest.java
//////////////////////////////////////////////////////////////////////////////

package strata.outbox.core.sender;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import strata.foundation.core.value.EmailAddress;
import strata.foundation.core.value.PhoneNumber;
import strata.outbox.core.repository.IOutboxEventRepository;
import strata.outbox.core.repository.OutboxEvent;
import strata.server.core.notification.SerializableEmailMessage;
import strata.server.core.notification.SerializableTextMessage;

import java.time.Duration;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("CommitStage")
public
class OutboxEventMessageSenderTest
{
    private IOutboxEventRepository     repository;
    private ArgumentCaptor<OutboxEvent> saved;
    private SerializableEmailMessage   emailMessage;
    private SerializableTextMessage    textMessage;

    @BeforeEach
    public void
    setUp()
    {
        repository = mock(IOutboxEventRepository.class);
        saved      = ArgumentCaptor.forClass(OutboxEvent.class);
        when(repository.save(any(OutboxEvent.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));
        emailMessage =
            new SerializableEmailMessage()
                .setSender(new EmailAddress("sender@example.com"))
                .setRecipients(Set.of(new EmailAddress("recipient@example.com")))
                .setSubject("Subject")
                .setContent("Content");
        textMessage =
            new SerializableTextMessage()
                .setRecipients(Set.of(new PhoneNumber("+1234567890")))
                .setContent("Content");
    }

    @Test
    public void
    testEmailSenderWithTimeToLive()
    {
        Duration ttl = Duration.ofMinutes(5);

        new OutboxEventEmailMessageSender(repository,ttl).send(emailMessage);

        verify(repository).save(saved.capture());
        assertEquals(saved.getValue().getCreated().plus(ttl),saved.getValue().getExpires());
    }

    @Test
    public void
    testEmailSenderWithTimeToLiveAndAutoDelete()
    {
        Duration ttl = Duration.ofMinutes(5);

        new OutboxEventEmailMessageSender(repository,true,ttl).send(emailMessage);

        verify(repository).save(saved.capture());
        verify(repository).delete(saved.getValue());
        assertEquals(saved.getValue().getCreated().plus(ttl),saved.getValue().getExpires());
    }

    @Test
    public void
    testEmailSenderWithoutTimeToLive()
    {
        new OutboxEventEmailMessageSender(repository).send(emailMessage);

        verify(repository).save(saved.capture());
        assertNull(saved.getValue().getExpires());
    }

    @Test
    public void
    testTextSenderWithTimeToLive()
    {
        Duration ttl = Duration.ofMinutes(2);

        new OutboxEventTextMessageSender(repository,ttl).send(textMessage);

        verify(repository).save(saved.capture());
        assertEquals(saved.getValue().getCreated().plus(ttl),saved.getValue().getExpires());
    }

    @Test
    public void
    testTextSenderWithTimeToLiveAndAutoDelete()
    {
        Duration ttl = Duration.ofMinutes(2);

        new OutboxEventTextMessageSender(repository,true,ttl).send(textMessage);

        verify(repository).save(saved.capture());
        verify(repository).delete(saved.getValue());
        assertEquals(saved.getValue().getCreated().plus(ttl),saved.getValue().getExpires());
    }

    @Test
    public void
    testTextSenderWithoutTimeToLive()
    {
        new OutboxEventTextMessageSender(repository).send(textMessage);

        verify(repository).save(saved.capture());
        assertNull(saved.getValue().getExpires());
    }
}

//////////////////////////////////////////////////////////////////////////////
