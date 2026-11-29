//////////////////////////////////////////////////////////////////////////////
// IOutboxEventRepository.java
//////////////////////////////////////////////////////////////////////////////

package strata.outbox.core.repository;

import strata.server.core.repository.IRepository;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public
interface IOutboxEventRepository
    extends IRepository<UUID,OutboxEvent>
{
    List<OutboxEvent>
    findAllByStatus(OutboxEventStatus status);

    List<OutboxEvent>
    findAllByStatusOrderByCreated(OutboxEventStatus status,int limit);

    List<OutboxEvent>
    findPending(Set<String> eventTypes,boolean include,int limit);
}

//////////////////////////////////////////////////////////////////////////////
