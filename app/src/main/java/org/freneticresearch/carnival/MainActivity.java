package org.freneticresearch.carnival;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.widget.*;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Foreground-only qualification harness, not the finished reader. */
public final class MainActivity extends Activity {
    private static final String BACKBONE="neutts-backbone-q8_0.gguf", DECODER="neutts-decoder-q8_0.gguf", ENCODER="neutts-voice-encoder-q8_0.gguf", SUMS="SHA256SUMS";
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final AtomicBoolean stopped=new AtomicBoolean(false);
    private final AtomicBoolean busy=new AtomicBoolean(false);
    private File root, voice, sample;
    private EditText text, transcript, language;
    private TextView status;
    @Override public void onCreate(Bundle state){
        super.onCreate(state); root=new File(getFilesDir(),"qualification"); root.mkdirs();
        voice=new File(root,"selected.mtv"); sample=new File(root,"sample.wav");
        ScrollView scroll=new ScrollView(this); LinearLayout panel=new LinearLayout(this); panel.setOrientation(LinearLayout.VERTICAL); panel.setPadding(24,24,24,24); scroll.addView(panel); setContentView(scroll);
        TextView title=new TextView(this); title.setText("Carnival — single-engine qualification"); title.setTextSize(22); panel.addView(title);
        status=new TextView(this); panel.addView(status);
        button(panel,"Import GGUF files and SHA256SUMS",1); button(panel,"Import existing voice profile (MTV)",2); button(panel,"Import authorized sample (PCM16 WAV)",3);
        transcript=field(panel,"Exact voice recording transcript", "");
        language=field(panel,"Voice/text language code","en");
        text=field(panel,"Narration corpus","The rain had ceased. A pale light fell across the garden.\n\n“I thought you had gone,” she said.");
        Button clone=new Button(this); clone.setText("Create voice locally"); panel.addView(clone); clone.setOnClickListener(v->run(true));
        Button play=new Button(this); play.setText("Read passages"); panel.addView(play); play.setOnClickListener(v->run(false));
        Button stop=new Button(this); stop.setText("Stop after current synthesis"); panel.addView(stop); stop.setOnClickListener(v->stopped.set(true));
        show("Provisioning: import approved model files, authenticated SHA256SUMS and voice profile, or a sample and transcript. No networking.");
    }
    private EditText field(LinearLayout p,String hint,String value){EditText e=new EditText(this);e.setHint(hint);e.setText(value);p.addView(e);return e;}
    private void button(LinearLayout p,String label,int request){Button b=new Button(this);b.setText(label);p.addView(b);b.setOnClickListener(v->{if(busy.get())return; Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE); i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,request==1);startActivityForResult(i,request);});}
    private void show(String message){runOnUiThread(()->status.setText(message));}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data); if(result!=RESULT_OK||data==null||!busy.compareAndSet(false,true))return;
        worker.execute(()->{try{
            if(request==1 && data.getClipData()!=null){for(int j=0;j<data.getClipData().getItemCount();j++)importFile(request,data.getClipData().getItemAt(j).getUri());}
            else if(data.getData()!=null)importFile(request,data.getData());
            show("Import complete. Files remain in private application storage.");
        }catch(Exception e){show("Import failed: "+e.getMessage());}finally{busy.set(false);}});
    }
    private void importFile(int request,Uri uri)throws IOException{
        File dst; long limit;
        if(request==1){String name=""; try(android.database.Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())name=c.getString(0);}
            if(!BACKBONE.equals(name)&&!DECODER.equals(name)&&!ENCODER.equals(name)&&!SUMS.equals(name))throw new IOException("Unrecognized model filename"); dst=new File(root,name);limit=SUMS.equals(name)?1024*1024:100L*1024*1024;
        }else if(request==2){dst=voice;limit=2*1024*1024;}else if(request==3){dst=sample;limit=16_000_000;}else throw new IOException("Unknown import");
        File temp=new File(root,dst.getName()+".part");
        try {try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(temp)){if(in==null)throw new IOException("Cannot open file");copy(in,out,limit);} if(!temp.renameTo(dst))throw new IOException("Cannot install imported file");}finally{temp.delete();}
    }
    private static void copy(InputStream in,OutputStream out,long max)throws IOException{byte[] buf=new byte[32768];long total=0;int n;while((n=in.read(buf))!=-1){total+=n;if(total>max)throw new IOException("File too large");out.write(buf,0,n);}}
    private void extract(String path,File target)throws IOException{
        String[] list=getAssets().list(path); if(list!=null&&list.length>0){if(!target.isDirectory()&&!target.mkdirs())throw new IOException("Cannot create data folder");for(String name:list)extract(path+"/"+name,new File(target,name));}
        else {try(InputStream in=getAssets().open(path);OutputStream out=new FileOutputStream(target)){copy(in,out,100L*1024*1024);}}
    }
    private String required(String filename)throws IOException{
        File f=new File(root,filename); if(!f.isFile()){try{extract("models/"+filename,f);}catch(IOException e){f.delete();throw new IOException("Import "+filename,e);}}if(!SUMS.equals(filename))ModelIntegrity.verify(f,new File(required(SUMS)));return f.getAbsolutePath();
    }
    private void run(boolean cloning){
        if(!busy.compareAndSet(false,true))return;
        final String words=text.getText().toString(), reference=transcript.getText().toString(), lang=language.getText().toString().trim(); stopped.set(false);
        worker.execute(()->{try{
            if(reference.trim().isEmpty()||lang.isEmpty())throw new IOException("Voice transcript and language required");
            File data=new File(root,"neutts-data"); extract("neutts-data",data);
            try(NativeEngine engine=new NativeEngine(required(BACKBONE),required(DECODER),data.getAbsolutePath())){
                if(cloning){Wav wav;try(InputStream in=new FileInputStream(sample)){wav=Wav.read(in);} File temp=new File(root,"voice.part.mtv");
                    try {int warnings=engine.cloneVoice(required(ENCODER),wav.samples,wav.rate,reference,lang,temp.getAbsolutePath()); if(!temp.renameTo(voice))throw new IOException("Cannot save profile");show("Voice created; warning bits: "+warnings);}finally{temp.delete();}
                }else{
                    engine.voice(voice.getAbsolutePath(),reference,lang); int number=0;
                    for(String passage:Passages.split(words,180)){if(stopped.get())break;if(passage.trim().isEmpty())continue;long t=System.nanoTime();float[] pcm=engine.speak(passage,lang,42);double sec=(System.nanoTime()-t)/1e9;show(String.format(java.util.Locale.ROOT,"Passage %d | audio %.2fs | synthesis %.2fs",++number,pcm.length/24000.0,sec)); if(!stopped.get())play(pcm);}
                    show(stopped.get()?"Stopped":"Corpus finished");
                }
            }
        }catch(Exception|LinkageError e){show("Qualification stopped: "+e.getMessage());}finally{busy.set(false);}});
    }
    private void play(float[] pcm)throws IOException,InterruptedException{
        int min=AudioTrack.getMinBufferSize(24000,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_FLOAT);
        AudioTrack track=new AudioTrack.Builder().setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).setAudioFormat(new AudioFormat.Builder().setSampleRate(24000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).build()).setBufferSizeInBytes(Math.max(min,4096)).setTransferMode(AudioTrack.MODE_STREAM).build();
        try {track.play();int pos=0;while(pos<pcm.length&&!stopped.get()){int n=track.write(pcm,pos,Math.min(1024,pcm.length-pos),AudioTrack.WRITE_BLOCKING);if(n<=0)throw new IOException("AudioTrack write: "+n);pos+=n;}long deadline=System.nanoTime()+32_000_000_000L;while(!stopped.get()&&track.getPlaybackHeadPosition()<pos){if(System.nanoTime()>deadline)throw new IOException("Playback did not drain");Thread.sleep(20);}}finally{track.release();}
    }
    @Override protected void onStop(){stopped.set(true);super.onStop();}
    @Override protected void onDestroy(){stopped.set(true);worker.shutdown();super.onDestroy();}
}
