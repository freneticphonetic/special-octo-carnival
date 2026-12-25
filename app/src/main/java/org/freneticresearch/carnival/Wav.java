package org.freneticresearch.carnival;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;

/** Bounded, uncompressed 16-bit PCM WAV import, mono or stereo (downmixed). */
final class Wav {
    final int rate; final float[] samples;
    private Wav(int rate,float[] samples){this.rate=rate;this.samples=samples;}
    static Wav read(InputStream in) throws IOException {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream(); byte[] chunk=new byte[8192]; int count; while((count=in.read(chunk))!=-1){if(bytes.size()+count>16_000_000)throw new IOException("WAV length");bytes.write(chunk,0,count);} byte[] b=bytes.toByteArray(); if(b.length>16_000_000 || b.length<12) throw new IOException("WAV length");
        ByteBuffer x=ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
        if(!tag(b,0,"RIFF")||!tag(b,8,"WAVE")) throw new IOException("Not WAV");
        int rate=0,channels=0,format=0,bits=0,offset=-1,length=0;
        for(int i=12;i<=b.length-8;) {
            int size=x.getInt(i+4); int p=i+8; if(size<0 || size>b.length-p) throw new IOException("Invalid chunk");
            if(tag(b,i,"fmt ") && size>=16){format=x.getShort(p);channels=x.getShort(p+2);rate=x.getInt(p+4);bits=x.getShort(p+14);}
            if(tag(b,i,"data")){offset=p;length=size;}
            i=p+size+(size&1);
        }
        if(format!=1||bits!=16||channels<1||channels>2||rate<8000||rate>192000||offset<0||length%(2*channels)!=0) throw new IOException("Use PCM16 mono/stereo WAV");
        int n=length/(2*channels); if(n==0||n>rate*20) throw new IOException("Voice clip must be 1–20 seconds of speech (short clips may be rejected by model)");
        float[] samples=new float[n]; for(int i=0;i<n;i++){int sum=0;for(int c=0;c<channels;c++)sum+=x.getShort(offset+2*(i*channels+c)); samples[i]=sum/(32768f*channels);}
        return new Wav(rate,samples);
    }
    private static boolean tag(byte[] b,int i,String s){return new String(b,i,4,StandardCharsets.US_ASCII).equals(s);}
}
