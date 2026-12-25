package org.freneticresearch.carnival;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.widget.*;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Foreground-only qualification harness, not the finished reader. */
public final class MainActivity extends Activity {
    private static final int MAX_CORPUS_BYTES=2*1024*1024;
    private static final String BACKBONE="neutts-backbone-q8_0.gguf", DECODER="neutts-decoder-q8_0.gguf", ENCODER="neutts-voice-encoder-q8_0.gguf", SUMS="SHA256SUMS";
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final AtomicBoolean stopped=new AtomicBoolean(false);
    private final AtomicBoolean busy=new AtomicBoolean(false);
    private File root, voice, sample;
    private EditText text, transcript, language;
    private TextView status;
    private CheckBox resume;
    @Override public void onCreate(Bundle state){
        super.onCreate(state); root=new File(getFilesDir(),"qualification"); root.mkdirs();
        voice=new File(root,"selected.mtv"); sample=new File(root,"sample.wav");
        ScrollView scroll=new ScrollView(this); LinearLayout panel=new LinearLayout(this); panel.setOrientation(LinearLayout.VERTICAL); panel.setPadding(24,24,24,24); scroll.addView(panel); setContentView(scroll);
        TextView title=new TextView(this); title.setText("Carnival — single-engine qualification"); title.setTextSize(22); panel.addView(title);
        status=new TextView(this); panel.addView(status);
        button(panel,"Import GGUF files and SHA256SUMS",1); button(panel,"Import existing voice profile (MTV)",2); button(panel,"Import authorized sample (PCM16 WAV)",3);
        android.content.SharedPreferences settings=getSharedPreferences("qualification-input",MODE_PRIVATE);
        transcript=field(panel,"Exact voice recording transcript",settings.getString("transcript",""));
        language=field(panel,"Voice/text language code",settings.getString("language","en"));
        String corpus="The rain had ceased. A pale light fell across the garden.";
        File savedCorpus=new File(root,"corpus.txt");
        try(InputStream in=savedCorpus.isFile()?new FileInputStream(savedCorpus):getAssets().open("qualification/continuity-en.txt")){corpus=readCorpus(in);}catch(IOException ignored){}
        text=field(panel,"Narration corpus",corpus);
        button(panel,"Import UTF-8 narration text",4);
        Button clone=new Button(this); clone.setText("Create voice locally"); panel.addView(clone); clone.setOnClickListener(v->run(true));
        resume=new CheckBox(this); resume.setText("Resume last completed passage"); resume.setChecked(true); panel.addView(resume);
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
        }else if(request==2){dst=voice;limit=2*1024*1024;}else if(request==3){dst=sample;limit=16_000_000;}else if(request==4){
            try(InputStream in=getContentResolver().openInputStream(uri)){if(in==null)throw new IOException("Cannot open text");String content=readCorpus(in);saveCorpus(content);runOnUiThread(()->text.setText(content));}return;
        }else throw new IOException("Unknown import");
        File temp=new File(root,dst.getName()+".part");
        try {try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(temp)){if(in==null)throw new IOException("Cannot open file");copy(in,out,limit);} if(!temp.renameTo(dst))throw new IOException("Cannot install imported file");}finally{temp.delete();}
    }
    private static String readCorpus(InputStream in)throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();copy(in,bytes,MAX_CORPUS_BYTES);
        try{return java.nio.charset.StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes.toByteArray())).toString();}
        catch(java.nio.charset.CharacterCodingException e){throw new IOException("Expected UTF-8 plain text",e);}
    }
    private void saveCorpus(String content)throws IOException{
        byte[] bytes=content.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if(bytes.length>MAX_CORPUS_BYTES)throw new IOException("Corpus exceeds qualification limit");
        File temp=new File(root,"corpus.part");
        try{try(OutputStream out=new FileOutputStream(temp)){out.write(bytes);}if(!temp.renameTo(new File(root,"corpus.txt")))throw new IOException("Cannot save corpus");}finally{temp.delete();}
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
        final String words=text.getText().toString(), reference=transcript.getText().toString(), lang=language.getText().toString().trim(); stopped.set(false); final boolean shouldResume=resume.isChecked();
        worker.execute(()->{try{
            if(reference.trim().isEmpty()||lang.isEmpty())throw new IOException("Voice transcript and language required");
            if(!getSharedPreferences("qualification-input",MODE_PRIVATE).edit().putString("transcript",reference).putString("language",lang).commit())throw new IOException("Cannot save input settings");
            if(!cloning)saveCorpus(words);
            File data=new File(root,"neutts-data"); extract("neutts-data",data);
            String backbone=required(BACKBONE), decoder=required(DECODER);
            try(NativeEngine engine=new NativeEngine(backbone,decoder,data.getAbsolutePath())){
                if(cloning){Wav wav;try(InputStream in=new FileInputStream(sample)){wav=Wav.read(in);} File temp=new File(root,"voice.part.mtv");
                    try {int warnings=engine.cloneVoice(required(ENCODER),wav.samples,wav.rate,reference,lang,temp.getAbsolutePath()); if(!temp.renameTo(voice))throw new IOException("Cannot save profile");show("Voice created; warning bits: "+warnings);}finally{temp.delete();}
                }else{
                    engine.voice(voice.getAbsolutePath(),reference,lang);
                    java.util.List<String> passages=Passages.split(words,180);
                    String key=NarrationIdentity.key(words,reference,lang,new File(backbone),new File(decoder),voice);
                    android.content.SharedPreferences progress=getSharedPreferences("qualification-progress",MODE_PRIVATE);
                    int saved=key.equals(progress.getString("key",""))?progress.getInt("next",0):0;
                    int start=shouldResume&&saved>=0&&saved<passages.size()?saved:0;
                    if(!progress.edit().putString("key",key).putInt("next",start).commit())throw new IOException("Cannot save progress");
                    try(PlaybackPipe playback=new PlaybackPipe(stopped)){NarrationQueue.run(passages,start,stopped,
                        passage->engine.speak(passage,lang,42),
                        (index,pcm)->{show(String.format(java.util.Locale.ROOT,"Passage %d/%d | %.2fs",index+1,passages.size(),pcm.length/24000.0));return playback.play(pcm);},
                        next->{if(!progress.edit().putInt("next",next).commit())throw new IOException("Cannot save progress");});}
                    show(stopped.get()?"Stopped. Resume repeats the unfinished passage.":"Corpus finished");
                }
            }
        }catch(Exception|LinkageError e){show("Qualification stopped: "+e.getMessage());}finally{busy.set(false);}});
    }
    @Override protected void onStop(){stopped.set(true);super.onStop();}
    @Override protected void onDestroy(){stopped.set(true);worker.shutdown();super.onDestroy();}
}
