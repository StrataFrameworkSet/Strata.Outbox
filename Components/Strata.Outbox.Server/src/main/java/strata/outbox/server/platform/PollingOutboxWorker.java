//////////////////////////////////////////////////////////////////////////////
// PollingOutboxWorker.java
//////////////////////////////////////////////////////////////////////////////

package strata.outbox.server.platform;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import strata.outbox.core.repository.OutboxEvent;
import strata.outbox.server.application.IOutboxWorker;
import strata.outbox.server.domain.IOutboxEventProcessor;
import strata.outbox.server.domain.IOutboxEventRouter;
import strata.outbox.server.domain.OutboxLane;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public
class PollingOutboxWorker
    implements IOutboxWorker
{
    private final OutboxLane                lane;
    private final IOutboxEventProcessor     processor;
    private final IOutboxEventRouter        router;
    private final AtomicBoolean             working;
    private final Logger                    logger;
    private volatile ScheduledExecutorService poller;
    private volatile ExecutorService        routers;

    private static final long               STOP_TIMEOUT_SECONDS = 30;
    private static final int                UNKNOWN = -1;

    public
    PollingOutboxWorker(
        OutboxLane            lane,
        IOutboxEventProcessor processor,
        IOutboxEventRouter    router)
    {
        this.lane      = lane;
        this.processor = processor;
        this.router    = router;
        this.working   = new AtomicBoolean(false);
        this.logger    = LogManager.getLogger(getClass());
        this.poller    = null;
        this.routers   = null;
    }

    public OutboxLane
    getLane()
    {
        return lane;
    }

    @Override
    public synchronized void
    start()
    {
        if (working.compareAndSet(false,true))
        {
            logger.info("Starting polling outbox worker for {}",lane);
            routers =
                Executors.newFixedThreadPool(
                    lane.getThreads(),
                    createThreadFactory("outbox-" + lane.getName() + "-router-",true));
            poller =
                Executors.newSingleThreadScheduledExecutor(
                    createThreadFactory("outbox-" + lane.getName() + "-poller",false));
            poller.scheduleWithFixedDelay(
                this::pollSafely,
                0,
                lane.getPollInterval().toMillis(),
                TimeUnit.MILLISECONDS);
        }
    }

    @Override
    public synchronized void
    stop()
    {
        if (working.compareAndSet(true,false))
        {
            logger.info("Stopping polling outbox worker for lane {}",lane.getName());
            shutdown(poller);
            shutdown(routers);
            poller  = null;
            routers = null;
        }
    }

    @Override
    public boolean
    isWorking()
    {
        return working.get();
    }

    protected void
    poll()
    {
        List<OutboxEvent> live = checkOutLive(getPending());

        if (live.isEmpty())
            return;

        List<List<OutboxEvent>> groups  = groupBySourceId(live);
        List<Future<Integer>>   futures = new ArrayList<>();

        for (List<OutboxEvent> group : groups)
            futures.add(submit(group));

        for (int i = 0;i < groups.size();i++)
            record(groups.get(i),await(futures.get(i)));
    }

    protected int
    routeGroup(List<OutboxEvent> group)
    {
        for (int i = 0;i < group.size();i++)
        {
            OutboxEvent event = group.get(i);

            try
            {
                router.route(event);
            }
            catch (Exception e)
            {
                logger.error(
                    "Error routing outbox event {} of type {}",
                    event.getId(),
                    event.getEventType(),
                    e);
                return i;
            }
        }

        return group.size();
    }

    private void
    pollSafely()
    {
        try
        {
            poll();
        }
        catch (Exception e)
        {
            logger.error("Error polling outbox lane {}",lane.getName(),e);
        }
    }

    private List<OutboxEvent>
    getPending()
    {
        try
        {
            synchronized (processor)
            {
                return processor.getPending(lane);
            }
        }
        catch (Exception e)
        {
            logger.error("Error reading pending outbox events for lane {}",lane.getName(),e);
            return List.of();
        }
    }

    private List<OutboxEvent>
    checkOutLive(List<OutboxEvent> pending)
    {
        List<OutboxEvent> live = new ArrayList<>();
        Instant           now  = Instant.now();

        for (OutboxEvent event : pending)
            checkOut(event)
                .ifPresent(
                    working ->
                    {
                        if (working.isExpiredAt(now))
                            expire(working);
                        else
                            live.add(working);
                    });

        return live;
    }

    private Optional<OutboxEvent>
    checkOut(OutboxEvent event)
    {
        try
        {
            synchronized (processor)
            {
                return Optional.ofNullable(processor.checkOut(event));
            }
        }
        catch (Exception e)
        {
            logger.error("Error checking out outbox event {}",event.getId(),e);
            return Optional.empty();
        }
    }

    private List<List<OutboxEvent>>
    groupBySourceId(List<OutboxEvent> events)
    {
        Map<String,List<OutboxEvent>> groups = new LinkedHashMap<>();

        for (OutboxEvent event : events)
            groups
                .computeIfAbsent(getGroupKey(event),key -> new ArrayList<>())
                .add(event);

        return new ArrayList<>(groups.values());
    }

    private String
    getGroupKey(OutboxEvent event)
    {
        return
            event.getSourceId() != null
                ? "source:" + event.getSourceId()
                : "event:" + event.getId();
    }

    private Future<Integer>
    submit(List<OutboxEvent> group)
    {
        try
        {
            return routers.submit(() -> routeGroup(group));
        }
        catch (Exception e)
        {
            logger.error("Error submitting outbox events for lane {}",lane.getName(),e);
            return null;
        }
    }

    private int
    await(Future<Integer> future)
    {
        if (future == null)
            return UNKNOWN;

        try
        {
            return future.get();
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
            return UNKNOWN;
        }
        catch (ExecutionException e)
        {
            logger.error("Error routing outbox events for lane {}",lane.getName(),e.getCause());
            return UNKNOWN;
        }
    }

    private void
    record(List<OutboxEvent> group,int routed)
    {
        for (int i = 0;i < group.size();i++)
        {
            OutboxEvent event = group.get(i);

            try
            {
                synchronized (processor)
                {
                    if (routed == UNKNOWN || i > routed)
                        processor.release(event);
                    else if (i < routed)
                        processor.complete(event);
                    else
                        processor.fail(event);
                }
            }
            catch (Exception e)
            {
                logger.error("Error recording outcome of outbox event {}",event.getId(),e);
            }
        }
    }

    private void
    expire(OutboxEvent event)
    {
        try
        {
            synchronized (processor)
            {
                processor.expire(event);
            }
        }
        catch (Exception e)
        {
            logger.error("Error deleting expired outbox event {}",event.getId(),e);
        }
    }

    private void
    shutdown(ExecutorService executor)
    {
        if (executor == null)
            return;

        executor.shutdown();

        try
        {
            if (!executor.awaitTermination(STOP_TIMEOUT_SECONDS,TimeUnit.SECONDS))
                executor.shutdownNow();
        }
        catch (InterruptedException e)
        {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private ThreadFactory
    createThreadFactory(String prefix,boolean numbered)
    {
        AtomicInteger counter = new AtomicInteger(0);

        return
            runnable ->
            {
                Thread thread =
                    new Thread(
                        runnable,
                        numbered ? prefix + counter.incrementAndGet() : prefix);

                thread.setDaemon(true);
                return thread;
            };
    }
}

//////////////////////////////////////////////////////////////////////////////
