//////////////////////////////////////////////////////////////////////////////
// IOutboxEventProcessor.java
//////////////////////////////////////////////////////////////////////////////

package strata.outbox.server.domain;

import strata.outbox.core.repository.OutboxEvent;

import java.util.List;

public
interface IOutboxEventProcessor
{
    List<OutboxEvent>
    getPending(OutboxLane lane);

    @Deprecated
    List<OutboxEvent>
    getPending();

    OutboxEvent
    checkOut(OutboxEvent pending);

    void
    complete(OutboxEvent event);

    void
    fail(OutboxEvent event);

    void
    release(OutboxEvent event);

    void
    expire(OutboxEvent event);

    @Deprecated
    void
    processEvent(OutboxEvent event);
}

//////////////////////////////////////////////////////////////////////////////
