package org.freneticresearch.carnival;
import java.io.*;
import java.nio.*;
public class QualificationTest {
    public static void main(String[] args)throws Exception {
        String[] inputs={"", "A sentence. Another one.\n\n“Hello!”", "x".repeat(500), "a😀b😀c", "  \n\t"};
        for(String text:inputs)for(int limit:new int[]{2,7,180}) {
            var parts=Passages.split(text,limit); if(!String.join("",parts).equals(text))throw new AssertionError("coverage");
            for(String s:parts)if(s.length()>limit||s.isEmpty()||Character.isHighSurrogate(s.charAt(s.length()-1)))throw new AssertionError("split");
        }
        ByteBuffer wav=ByteBuffer.allocate(48).order(ByteOrder.LITTLE_ENDIAN);
        wav.put("RIFF".getBytes()).putInt(40).put("WAVEfmt ".getBytes()).putInt(16).putShort((short)1).putShort((short)1).putInt(24000).putInt(48000).putShort((short)2).putShort((short)16).put("data".getBytes()).putInt(4).putShort((short)16384).putShort((short)-32768);
        Wav audio=Wav.read(new ByteArrayInputStream(wav.array()));
        if(audio.rate!=24000||audio.samples.length!=2||audio.samples[0]!=0.5f||audio.samples[1]!=-1f)throw new AssertionError("PCM");
        try{Wav.read(new ByteArrayInputStream(new byte[12]));throw new AssertionError("bad WAV accepted");}catch(IOException expected){}
        java.nio.file.Path tmp=java.nio.file.Files.createTempDirectory("carnival-integrity");
        try {
            File model=tmp.resolve("example.gguf").toFile(), sums=tmp.resolve("SHA256SUMS").toFile();
            java.nio.file.Files.writeString(model.toPath(),"abc");
            java.nio.file.Files.writeString(sums.toPath(),"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad  example.gguf\n");
            ModelIntegrity.verify(model,sums);
            java.nio.file.Files.writeString(model.toPath(),"tampered");
            try{ModelIntegrity.verify(model,sums);throw new AssertionError("tampered model accepted");}catch(IOException expected){}
        }finally{java.nio.file.Files.deleteIfExists(tmp.resolve("example.gguf"));java.nio.file.Files.deleteIfExists(tmp.resolve("SHA256SUMS"));java.nio.file.Files.deleteIfExists(tmp);}
        java.util.List<String> ordered=java.util.List.of("one","two"," ","three");
        var stop=new java.util.concurrent.atomic.AtomicBoolean();
        var heard=new java.util.ArrayList<Integer>();
        var completed=new java.util.ArrayList<Integer>();
        NarrationQueue.run(ordered,1,stop,t->new float[]{1},(i,pcm)->{heard.add(i);return true;},completed::add);
        if(!heard.equals(java.util.List.of(1,3))||!completed.equals(java.util.List.of(2,3,4)))throw new AssertionError("ordered resume");
        heard.clear();completed.clear();
        NarrationQueue.run(ordered,0,stop,t->new float[]{1},(i,pcm)->{heard.add(i);stop.set(true);return false;},completed::add);
        if(!heard.equals(java.util.List.of(0))||!completed.isEmpty())throw new AssertionError("incomplete passage checkpointed");
        stop.set(false);completed.clear();
        try{NarrationQueue.run(ordered,0,stop,t->{throw new IOException("test");},(i,pcm)->true,completed::add);throw new AssertionError("synthesis failure lost");}catch(IllegalStateException expected){}
        if(!completed.isEmpty())throw new AssertionError("failed synthesis checkpointed");
        File idFile=File.createTempFile("carnival-id",".mtv");
        try{
            java.nio.file.Files.writeString(idFile.toPath(),"first");
            String key=NarrationIdentity.key("text","transcript","en",idFile);
            if(!key.equals(NarrationIdentity.key("text","transcript","en",idFile)))throw new AssertionError("unstable key");
            java.nio.file.Files.writeString(idFile.toPath(),"second");
            if(key.equals(NarrationIdentity.key("text","transcript","en",idFile)))throw new AssertionError("voice change not detected");
        }finally{idFile.delete();}
        System.out.println("PASS: lossless segmentation, PCM WAV decoding, model checksum validation, ordered prefetch, cancellation, resume and voice identity keys");
    }
}
