import java.nio.*;
import java.util.*;
import java.util.zip.*;
import javax.xml.parsers.*;
import org.xml.sax.*;
import org.xml.sax.helpers.DefaultHandler;

// Проверка платформенных ссылок в итоговом DEX по локальной таблице Android SDK.
public final class ApiCheck extends DefaultHandler {
    static final class Type {
        int since;
        List<String> parents=new ArrayList<>();
        Map<String,Integer> members=new HashMap<>();
    }
    Map<String,Type> types=new HashMap<>();
    Type current;
    int checked=0;
    List<String> issues=new ArrayList<>();
    public void startElement(String uri,String local,String tag,Attributes a){
        String name=a.getValue("name");
        int v=a.getValue("since")==null?1:(int)Double.parseDouble(a.getValue("since"));
        if(tag.equals("class")){
            current=new Type();current.since=v;types.put(name,current);
        } else if(current!=null){
            if(tag.equals("extends")||tag.equals("implements")){if(v<=28)current.parents.add(name);}
            if(tag.equals("method")||tag.equals("field"))current.members.put(name,v);
        }
    }
    boolean exists(String owner,String name,Set<String> seen){
        Type type=types.get(owner);
        if(type==null||type.since>28||!seen.add(owner))return false;
        if(name.isEmpty()||type.members.getOrDefault(name,999)<=28)return true;
        for(String p:type.parents)if(exists(p,name,seen))return true;
        return false;
    }
    void check(String desc,String member){
        if(!desc.startsWith("L"))return;
        String owner=desc.substring(1,desc.length()-1);
        if(!(owner.startsWith("android/")||owner.startsWith("java/")||owner.startsWith("org/json/")))return;
        checked++;
        if(!exists(owner,member,new HashSet<>()))issues.add(owner+" "+member);
    }
    ByteBuffer d;
    int i(int p){return d.getInt(p);}
    int h(int p){return Short.toUnsignedInt(d.getShort(p));}
    String str(int n){
        int p=i(i(60)+4*n);while(d.get(p++)<0){}
        int e=p;while(d.get(e)!=0)e++;
        return new String(d.array(),p,e-p,java.nio.charset.StandardCharsets.UTF_8);
    }
    String type(int n){return str(i(i(68)+4*n));}
    void inspect(byte[] data){
        d=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        for(int n=0;n<i(64);n++)check(type(n),"");
        for(int n=0;n<i(80);n++){
            int p=i(84)+8*n;check(type(h(p)),str(i(p+4)));
        }
        for(int n=0;n<i(88);n++){
            int p=i(92)+8*n,proto=i(76)+12*h(p+2),args=i(proto+8);
            String name=str(i(p+4))+"(";
            if(args!=0)for(int j=0;j<i(args);j++)name+=type(h(args+4+2*j));
            check(type(h(p)),name+")"+type(i(proto+4)));
        }
    }
    public static void main(String[] args)throws Exception{
        ApiCheck a=new ApiCheck();
        SAXParserFactory.newInstance().newSAXParser().parse(new java.io.File(args[0]),a);
        try(ZipFile zip=new ZipFile(args[1])){
            for(ZipEntry e:Collections.list(zip.entries()))if(e.getName().matches("classes[0-9]*[.]dex"))
                a.inspect(zip.getInputStream(e).readAllBytes());
        }
        System.out.println("API 28: "+a.checked+" platform references, "+a.issues.size()+" unresolved");
        a.issues.forEach(System.out::println);
        if(!a.issues.isEmpty()||a.checked==0)System.exit(1);
    }
}