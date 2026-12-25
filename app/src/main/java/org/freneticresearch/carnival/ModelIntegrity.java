package org.freneticresearch.carnival;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Compare local models with an operator-provisioned, independently authenticated release manifest. */
final class ModelIntegrity {
    static void verify(File model, File manifest) throws IOException {
        String expected=null;
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(new FileInputStream(manifest),StandardCharsets.UTF_8))){
            String line; int lines=0;
            while((line=reader.readLine())!=null){
                if(++lines>10000 || line.length()>4096) throw new IOException("Invalid checksum manifest");
                String[] fields=line.trim().split("\\s+",2);
                if(fields.length!=2)continue;
                String name=fields[1].replaceFirst("^\\*","").replaceFirst("^\\./","");
                if(!name.equals(model.getName()))continue;
                if(expected!=null||!fields[0].matches("[0-9a-fA-F]{64}"))throw new IOException("Ambiguous or malformed model checksum");
                expected=fields[0];
            }
        }
        if(expected==null)throw new IOException("No checksum for "+model.getName());
        try {
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            try(InputStream in=new FileInputStream(model)){byte[] buf=new byte[32768];int n;while((n=in.read(buf))!=-1)digest.update(buf,0,n);}
            StringBuilder hex=new StringBuilder();for(byte b:digest.digest())hex.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
            if(!expected.equalsIgnoreCase(hex.toString()))throw new IOException("Checksum mismatch: "+model.getName());
        }catch(java.security.NoSuchAlgorithmException e){throw new IOException("SHA-256 unavailable",e);}
    }
}
