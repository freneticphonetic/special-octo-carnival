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
        System.out.println("PASS: lossless segmentation and PCM WAV decoding");
    }
}
