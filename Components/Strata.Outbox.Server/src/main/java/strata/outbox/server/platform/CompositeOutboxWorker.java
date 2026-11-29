//////////////////////////////////////////////////////////////////////////////
// CompositeOutboxWorker.java
//////////////////////////////////////////////////////////////////////////////

package strata.outbox.server.platform;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import strata.outbox.server.application.IOutboxWorker;
import strata.outbox.server.domain.IOutboxEventRouter;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public
class CompositeOutboxWorker
    implements IOutboxWorker
{
    private final IOutboxEventRouter  router;
    private final List<IOutboxWorker> workers;
    private final AtomicBoolean       working;
    private final Logger              logger;

    public
    CompositeOutboxWorker(IOutboxEventRouter router,List<IOutboxWorker> workers)
    {
        this.router  = router;
        this.workers = List.copyOf(workers);
        this.working = new AtomicBoolean(false);
        this.logger  = LogManager.getLogger(getClass());
    }

    public List<IOutboxWorker>
    getWorkers()
    {
        return workers;
    }

    @Override
    public synchronized void
    start()
    {
        if (working.compareAndSet(false,true))
        {
            logger.info("Starting {} outbox lane worker(s)",workers.size());

            try
            {
                router.open();
            }
            catch (Exception e)
            {
                logger.error("Error opening router",e);
                working.set(false);
                return;
            }

            workers.forEach(IOutboxWorker::start);
        }
    }

    @Override
    public synchronized void
    stop()
    {
        if (working.compareAndSet(true,false))
        {
            logger.info("Stopping outbox lane workers");

            for (IOutboxWorker worker : workers)
            {
                try
                {
                    worker.stop();
                }
                catch (Exception e)
                {
                    logger.error("Error stopping outbox lane worker",e);
                }
            }

            try
            {
                router.close();
            }
            catch (Exception e)
            {
                logger.error("Error closing router",e);
            }
        }
    }

    @Override
    public boolean
    isWorking()
    {
        return working.get();
    }
}

//////////////////////////////////////////////////////////////////////////////
