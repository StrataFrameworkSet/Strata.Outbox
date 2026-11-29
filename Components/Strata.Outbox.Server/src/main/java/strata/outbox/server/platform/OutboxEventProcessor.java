//////////////////////////////////////////////////////////////////////////////
// OutboxEventProcessor.java
//////////////////////////////////////////////////////////////////////////////

package strata.outbox.server.platform;

import jakarta.inject.Inject;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.transaction.annotation.Transactional;
import strata.outbox.core.repository.IOutboxEventRepository;
import strata.outbox.core.repository.OutboxEvent;
import strata.outbox.core.repository.OutboxEventStatus;
import strata.outbox.server.domain.IOutboxEventProcessor;
import strata.outbox.server.domain.IOutboxEventRouter;
import strata.outbox.server.domain.OutboxLane;

import java.time.Instant;
import java.util.List;
import java.util.Set;

@Transactional
public
class OutboxEventProcessor
    implements IOutboxEventProcessor
{
    private final IOutboxEventRepository repository;
    private final IOutboxEventRouter     router;
    private final Logger                 logger;

    public static final int              MAX_ATTEMPTS = 5;
    public static final int              BATCH_SIZE = 100;

    @Inject
    public
    OutboxEventProcessor(
        IOutboxEventRepository repository,
        IOutboxEventRouter     router)
    {
        this.repository = repository;
        this.router = router;
        this.logger = LogManager.getLogger(getClass());
    }

    @Override
    public List<OutboxEvent>
    getPending(OutboxLane lane)
    {
        return
            repository.findPending(
                lane.getEventTypes(),
                lane.isInclude(),
                lane.getBatchSize());
    }

    @Deprecated
    @Override
    public List<OutboxEvent>
    getPending()
    {
        return repository.findPending(Set.of(),false,BATCH_SIZE);
    }

    @Override
    public OutboxEvent
    checkOut(OutboxEvent pending)
    {
        return
            repository.save(
                pending
                    .setStatus(OutboxEventStatus.WORKING)
                    .setLastModified(Instant.now()));
    }

    @Override
    public void
    complete(OutboxEvent event)
    {
        logger.info("Deleting completed outbox event {}",event.getId());
        repository.delete(event);
    }

    @Override
    public void
    fail(OutboxEvent event)
    {
        int attempt = event.getAttempt() == null ? 1 : event.getAttempt();

        if (attempt >= MAX_ATTEMPTS)
        {
            logger.error(
                "Aborting outbox event {} after {} attempts",
                event.getId(),
                attempt);
            repository.save(
                event
                    .setStatus(OutboxEventStatus.FAILED)
                    .setLastModified(Instant.now()));
            return;
        }

        logger.info(
            "Incrementing attempt for outbox event {} and re-saving",
            event.getId());
        repository.save(
            event
                .setStatus(OutboxEventStatus.PENDING)
                .incrementAttempt()
                .setLastModified(Instant.now()));
    }

    @Override
    public void
    release(OutboxEvent event)
    {
        logger.debug("Releasing outbox event {}",event.getId());
        repository.save(
            event
                .setStatus(OutboxEventStatus.PENDING)
                .setLastModified(Instant.now()));
    }

    @Override
    public void
    expire(OutboxEvent event)
    {
        logger.info(
            "Deleting expired outbox event {} of type {}",
            event.getId(),
            event.getEventType());
        repository.delete(event);
    }

    @Deprecated
    @Override
    public void
    processEvent(OutboxEvent event)
    {
        try
        {
            logger.info(
                "Attempt {} for outbox event {}",
                event.getAttempt(),
                event.getId());

            if (event.getAttempt() != null && event.getAttempt() > MAX_ATTEMPTS)
            {
                fail(event);
                return;
            }

            router.route(event);
            logger.info("Deleting completed outbox event {}",event.getId());
            repository.delete(event);
        }
        catch (Exception ex)
        {
            logger.error("Error processing outbox event {}",event.getId(),ex);
            fail(event);
        }
    }
}

//////////////////////////////////////////////////////////////////////////////
