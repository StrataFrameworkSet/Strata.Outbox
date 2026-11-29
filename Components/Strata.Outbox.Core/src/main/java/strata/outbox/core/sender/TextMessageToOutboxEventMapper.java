/// ///////////////////////////////////////////////////////////////////////////
// EmailMessageToOutboxEventMapper.java
//////////////////////////////////////////////////////////////////////////////

package strata.outbox.core.sender;

import strata.outbox.core.repository.OutboxEvent;
import strata.outbox.core.shared.MappingException;
import strata.server.core.notification.*;

import java.time.Duration;
import java.util.UUID;

public
class TextMessageToOutboxEventMapper
    extends ObjectMapperBasedSourceToOutboxEventMapper
    implements ISourceToOutboxEventMapper<ITextMessage>
{
    private final Duration timeToLive;

    public
    TextMessageToOutboxEventMapper()
    {
        this(null);
    }

    public
    TextMessageToOutboxEventMapper(Duration timeToLive)
    {
        this.timeToLive = timeToLive;
    }

    @Override
    public OutboxEvent
    map(ITextMessage source)
        throws MappingException
    {
        SerializableTextMessage message =
            new SerializableTextMessage()
                .setRecipients(source.getRecipients())
                .setContent(source.getContent());

        try
        {
            OutboxEvent event =
                new OutboxEvent()
                    .setSourceId(
                        UUID
                            .randomUUID()
                            .toString())
                    .setSourceType(
                        ITextMessage
                            .class
                            .getSimpleName())
                    .setEventType(
                        ITextMessage
                            .class
                            .getSimpleName())
                    .setEventPayload(getMapper().writeValueAsString(message));

            if (timeToLive != null)
                event.setExpires(event.getCreated().plus(timeToLive));

            return event;
        }
        catch (Exception e)
        {
            throw new MappingException(e);
        }
    }
}

//////////////////////////////////////////////////////////////////////////////
