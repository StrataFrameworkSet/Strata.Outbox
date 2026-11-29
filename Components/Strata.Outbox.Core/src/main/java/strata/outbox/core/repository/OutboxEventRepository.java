//////////////////////////////////////////////////////////////////////////////
// OutboxEventRepository.java
//////////////////////////////////////////////////////////////////////////////

package strata.outbox.core.repository;

import jakarta.inject.Inject;
import strata.server.core.repository.AbstractRepository;
import strata.server.core.unitofwork.IUnitOfWork;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public
class OutboxEventRepository
    extends AbstractRepository<UUID,OutboxEvent>
    implements IOutboxEventRepository
{
    private static final String FIND_BY_STATUS_ORDERED =
        "select e from OutboxEvent e where e.status = :status order by e.created asc";
    private static final String FIND_PENDING_INCLUDE =
        "select e from OutboxEvent e " +
        "where e.status = :status and e.eventType in (:types) " +
        "order by e.created asc limit :limit";
    private static final String FIND_PENDING_EXCLUDE =
        "select e from OutboxEvent e " +
        "where e.status = :status and e.eventType not in (:types) " +
        "order by e.created asc limit :limit";
    private static final String FIND_PENDING_ALL =
        "select e from OutboxEvent e " +
        "where e.status = :status " +
        "order by e.created asc limit :limit";

    @Inject
    public
    OutboxEventRepository(IUnitOfWork uow)
    {
        super(OutboxEvent.class,"id",uow);
        getUnitOfWork()
            .registerQuery("findByStatusOrdered",FIND_BY_STATUS_ORDERED)
            .registerQuery("findPendingInclude",FIND_PENDING_INCLUDE)
            .registerQuery("findPendingExclude",FIND_PENDING_EXCLUDE)
            .registerQuery("findPendingAll",FIND_PENDING_ALL);
    }

    @Override
    public List<OutboxEvent>
    findAllByStatus(OutboxEventStatus status)
    {
        return
            getUnitOfWork()
                .findManyByCriteria(OutboxEvent.class,"status",status);
    }

    @Override
    public List<OutboxEvent>
    findAllByStatusOrderByCreated(OutboxEventStatus status,int limit)
    {
        return
            getUnitOfWork()
                .findManyByQuery(
                    OutboxEvent.class,
                    "findByStatusOrdered",
                    Map.of("status",status))
                .stream()
                .limit(limit)
                .toList();
    }

    @Override
    public List<OutboxEvent>
    findPending(Set<String> eventTypes,boolean include,int limit)
    {
        if (limit <= 0 || (include && eventTypes.isEmpty()))
            return List.of();

        if (eventTypes.isEmpty())
            return
                getUnitOfWork()
                    .findManyByQuery(
                        OutboxEvent.class,
                        "findPendingAll",
                        Map.of(
                            "status",OutboxEventStatus.PENDING,
                            "limit",limit));

        return
            getUnitOfWork()
                .findManyByQuery(
                    OutboxEvent.class,
                    include ? "findPendingInclude" : "findPendingExclude",
                    Map.of(
                        "status",OutboxEventStatus.PENDING,
                        "types",eventTypes,
                        "limit",limit));
    }
}

//////////////////////////////////////////////////////////////////////////////
