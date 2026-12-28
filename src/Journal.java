package org.example.gs8.audiofix;
import java.io.*;
import java.util.*;
import java.text.SimpleDateFormat;
import java.nio.charset.StandardCharsets;
final class Journal {
    private final File now,old;
    private final SimpleDateFormat fmt=new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS",Locale.ROOT);
    interface Sink {OutputStream open(File destination)throws IOException;}
    private final Sink sink;
    boolean failed;
    Journal(File dir){this(dir,file->new FileOutputStream(file,true));}
    Journal(File dir,Sink sink){this.sink=sink;now=new File(dir,"events.txt");old=new File(dir,"events.old");}
    String stamp(){return stamp(System.currentTimeMillis());}
    String stamp(long time){return fmt.format(new Date(time));}
    final LogWindow window=new LogWindow();
    private final Map<String,Long> recent=new LinkedHashMap<>();
    private long since=-1;
    private int count;
    long bytes(){return old.length()+now.length();}
    // Единственная точка записи. Не трогаем файлы даже для определения их размера до проверки режима.
    boolean entry(String line,long wall,long tick,boolean important){
        if(!window.enabled(wall))return false;
        if(line.length()>1150)line=line.substring(0,1150)+"…";
        if(since<0||tick-since>=1000){count=0;since=tick;}
        Long prev=recent.get(line);
        if(count>=(important?96:48)||(!important&&prev!=null&&tick-prev<2000))return false;
        if(recent.size()>=128)recent.remove(recent.keySet().iterator().next());
        recent.put(line,tick);count++;
        try{append(line);failed=false;return true;}
        catch(IOException|RuntimeException ex){failed=true;return false;}
    }
    private void append(String line)throws IOException{
        byte[] bytes=(stamp()+"  "+line+"\r\n").getBytes(StandardCharsets.UTF_8);
        if(bytes.length>128*1024)throw new IOException();
        if(now.length()+bytes.length>128*1024){
            if(old.exists()&&!old.delete())throw new IOException();
            if(!now.renameTo(old))throw new IOException();
        }
        try(OutputStream out=sink.open(now)){
            out.write(bytes);
        }
    }
    void clear()throws IOException{
        recent.clear();count=0;
        for(File f:new File[]{old,now})if(f.exists()&&!f.delete())throw new IOException();
    }
    void copy(OutputStream out)throws IOException{
        byte[] buf=new byte[8192];
        for(File f:new File[]{old,now})if(f.exists())try(InputStream in=new FileInputStream(f)){
            int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
        }
    }
    String tail()throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();copy(out);
        String s=out.toString("UTF-8");
        return s.length()>14000?s.substring(s.indexOf('\n',s.length()-14000)+1):s;
    }
}