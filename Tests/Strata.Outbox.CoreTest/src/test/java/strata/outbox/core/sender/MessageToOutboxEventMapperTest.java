//////////////////////////////////////////////////////////////////////////////
// MessageToOutboxEventMapperTest.java
//////////////////////////////////////////////////////////////////////////////

package strata.outbox.core.sender;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import strata.foundation.core.value.EmailAddress;
import strata.foundation.core.value.PhoneNumber;
import strata.outbox.core.repository.OutboxEvent;
import strata.server.core.notification.IEmailMessage;
import strata.server.core.notification.ITextMessage;
import strata.server.core.notification.SerializableEmailMessage;
import strata.server.core.notification.SerializableTextMessage;

import java.time.Duration;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@Tag("CommitStage")
public
class MessageToOutboxEventMapperTest
{
    private SerializableEmailMessage emailMessage;
    private SerializableTextMessage  textMessage;

    @BeforeEach
    public void
    setUp()
    {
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
    testEmailMapperWithoutTimeToLiveLeavesExpiresNull()
    {
        OutboxEvent actual = new EmailMessageToOutboxEventMapper().map(emailMessage);

        assertEquals(IEmailMessage.class.getSimpleName(),actual.getEventType());
        assertNull(actual.getExpires());
    }

    @Test
    public void
    testEmailMapperWithTimeToLiveSetsExpires()
    {
        Duration    ttl    = Duration.ofMinutes(5);
        OutboxEvent actual = new EmailMessageToOutboxEventMapper(ttl).map(emailMessage);

        assertEquals(actual.getCreated().plus(ttl),actual.getExpires());
    }

    @Test
    public void
    testTextMapperWithoutTimeToLiveLeavesExpiresNull()
    {
        OutboxEvent actual = new TextMessageToOutboxEventMapper().map(textMessage);

        assertEquals(ITextMessage.class.getSimpleName(),actual.getEventType());
        assertNull(actual.getExpires());
    }

    @Test
    public void
    testTextMapperWithTimeToLiveSetsExpires()
    {
        Duration    ttl    = Duration.ofSeconds(90);
        OutboxEvent actual = new TextMessageToOutboxEventMapper(ttl).map(textMessage);

        assertEquals(actual.getCreated().plus(ttl),actual.getExpires());
    }

    @Test
    public void
    testIsExpiredAt()
    {
        OutboxEvent event =
            new EmailMessageToOutboxEventMapper(Duration.ofMinutes(5)).map(emailMessage);

        assertFalse(event.isExpiredAt(event.getCreated()));
        assertTrue(event.isExpiredAt(event.getExpires()));
        assertTrue(event.isExpiredAt(event.getExpires().plusSeconds(1)));
        assertFalse(new OutboxEvent().isExpiredAt(event.getExpires().plusSeconds(1)));
    }
}

//////////////////////////////////////////////////////////////////////////////
