package org.freneticresearch.carnival;

import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Bounded, ordered prefetch. Only the producer accesses the engine.
 * Checkpoint advances only after the sink confirms actual playback completion.
 */
final class NarrationQueue {
    interface Synth { float[] render(String text) throws Exception; }
    interface Sink { boolean play(int index, float[] pcm) throws Exception; }
    interface Checkpoint { void completed(int nextIndex) throws Exception; }
    private static final class Item {
        final int index; final float[] pcm; final Throwable failure;
        Item(int index, float[] pcm, Throwable failure) { this.index=index; this.pcm=pcm; this.failure=failure; }
    }
    static void run(List<String> passages, int start, AtomicBoolean stop, Synth synth, Sink sink, Checkpoint checkpoint) throws Exception {
        if(start<0||start>passages.size())throw new IllegalArgumentException("Invalid checkpoint");
        ArrayBlockingQueue<Item> buffered=new ArrayBlockingQueue<>(2);
        AtomicBoolean cancel=new AtomicBoolean();
        Thread producer=new Thread(()->{
            try {
                for(int i=start;i<passages.size()&&!stop.get()&&!cancel.get();i++){
                    String text=passages.get(i);
                    float[] pcm=text.trim().isEmpty()?new float[0]:synth.render(text);
                    if(!text.trim().isEmpty()&&(pcm==null||pcm.length==0||pcm.length>720000))throw new IllegalStateException("Invalid synthesized PCM");
                    if(!offer(buffered,new Item(i,pcm,null),stop,cancel))return;
                }
                offer(buffered,new Item(-1,null,null),stop,cancel);
            } catch(Throwable error) {
                try { offer(buffered,new Item(-1,null,error),stop,cancel); }
                catch(InterruptedException interrupted){Thread.currentThread().interrupt();}
            }
        },"carnival-synthesis");
        producer.start();
        try {
            int expected=start;
            while(!stop.get()){
                Item item=buffered.poll(100,TimeUnit.MILLISECONDS);
                if(item==null){if(!producer.isAlive()&&buffered.isEmpty())throw new IllegalStateException("Synthesis stopped unexpectedly");continue;}
                if(item.failure!=null)throw new IllegalStateException("Synthesis failed: "+item.failure.getMessage(),item.failure);
                if(item.index==-1){if(expected!=passages.size())throw new IllegalStateException("Incomplete narration");break;}
                if(item.index!=expected)throw new IllegalStateException("Narration sequence mismatch");
                if(item.pcm.length!=0&&!sink.play(item.index,item.pcm))break;
                if(stop.get())break;
                checkpoint.completed(++expected);
            }
        } finally {
            cancel.set(true);
            // Native synthesis is cooperative: never free the model during an in-flight call.
            boolean interrupted=false;
            while(producer.isAlive())try{producer.join();}catch(InterruptedException e){interrupted=true;}
            if(interrupted)Thread.currentThread().interrupt();
        }
    }
    private static boolean offer(ArrayBlockingQueue<Item> queue,Item item,AtomicBoolean stop,AtomicBoolean cancel)throws InterruptedException{
        while(!stop.get()&&!cancel.get())if(queue.offer(item,100,TimeUnit.MILLISECONDS))return true;
        return false;
    }
}
