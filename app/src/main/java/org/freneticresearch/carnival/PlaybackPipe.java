package org.freneticresearch.carnival;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

/** One AudioTrack per narration session. A completed boundary means audio actually drained. */
final class PlaybackPipe implements AutoCloseable {
    private final AudioTrack track;
    private final AtomicBoolean stop;
    private long written, played, lastHead;
    PlaybackPipe(AtomicBoolean stop)throws IOException {
        this.stop=stop;
        int min=AudioTrack.getMinBufferSize(24000,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_FLOAT);
        if(min<=0)throw new IOException("Unsupported playback configuration: "+min);
        track=new AudioTrack.Builder()
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(new AudioFormat.Builder().setSampleRate(24000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).build())
            .setBufferSizeInBytes(Math.max(min,4096)).setTransferMode(AudioTrack.MODE_STREAM).build();
        if(track.getState()!=AudioTrack.STATE_INITIALIZED){track.release();throw new IOException("AudioTrack initialization failed");}
    }
    boolean play(float[] pcm)throws IOException,InterruptedException {
        if(stop.get())return false;
        if(track.getPlayState()!=AudioTrack.PLAYSTATE_PLAYING)track.play();
        int pos=0;
        while(pos<pcm.length&&!stop.get()){
            int n=track.write(pcm,pos,Math.min(1024,pcm.length-pos),AudioTrack.WRITE_BLOCKING);
            if(n<=0)throw new IOException("AudioTrack write: "+n);
            written+=n;pos+=n;
        }
        long deadline=System.nanoTime()+32_000_000_000L;
        while(!stop.get()){
            long head=Integer.toUnsignedLong(track.getPlaybackHeadPosition());
            played+=(head-lastHead)&0xffff_ffffL;lastHead=head;
            if(played>=written)return true;
            if(System.nanoTime()>deadline)throw new IOException("Playback did not drain");
            Thread.sleep(10);
        }
        return false;
    }
    public void close(){track.release();}
}
