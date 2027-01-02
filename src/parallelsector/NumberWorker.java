package parallelsector;

import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;

/** One reusable numerical worker per lane. No queue, joins or per-frame tasks. */
final class NumberWorker {
    abstract static class Job {
        volatile boolean done=true;
        volatile Throwable failure;
        abstract void compute();
    }
    private final AtomicReference<Job> mailbox=new AtomicReference<>();
    private final Thread thread;
    volatile long finished,nanos;

    NumberWorker(String name) {
        thread=new Thread(null,this::run,name,0,false);
        thread.setDaemon(true);
        thread.setContextClassLoader(null);
        thread.start();
    }

    boolean offer(Job job) {
        if(!job.done || job.failure!=null) return false;
        job.done=false;
        if(!mailbox.compareAndSet(null,job)) { job.done=true; return false; }
        LockSupport.unpark(thread);
        return true;
    }
    private void run() {
        for(;;) {
            Job job=mailbox.getAndSet(null);
            if(job==null) { LockSupport.park(); Thread.interrupted(); continue; }
            try {
                long start=System.nanoTime();
                job.compute();
                nanos+=System.nanoTime()-start;
                finished++;
            } catch(Throwable ex) {
                job.failure=ex;
                Agent.log("Numerical batch failed on "+thread.getName()+": "+ex);
            } finally {job.done=true;}
        }
    }
}
