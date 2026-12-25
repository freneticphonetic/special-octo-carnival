package org.freneticresearch.carnival;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** A checkpoint is bound to the actual model/voice/text bytes and segmentation policy. */
final class NarrationIdentity {
    static String key(String text, String transcript, String lang, File... files)throws IOException {
        try {
            MessageDigest d=MessageDigest.getInstance("SHA-256");
            field(d,"carnival-passages-v1/180/seed42");
            field(d,text);field(d,transcript);field(d,lang);
            for(File file:files){
                field(d,file.getName());
                MessageDigest content=MessageDigest.getInstance("SHA-256");
                try(InputStream in=new FileInputStream(file)){byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1)content.update(b,0,n);}
                d.update(content.digest());
            }
            StringBuilder hex=new StringBuilder();for(byte b:d.digest())hex.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return hex.toString();
        }catch(java.security.NoSuchAlgorithmException e){throw new IOException(e);}
    }
    private static void field(MessageDigest d,String s){
        byte[] b=s.getBytes(StandardCharsets.UTF_8);
        d.update(new byte[]{(byte)(b.length>>>24),(byte)(b.length>>>16),(byte)(b.length>>>8),(byte)b.length});d.update(b);
    }
}
