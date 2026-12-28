package org.example.gs8.audiofix;
import java.util.*;

// Только чтение. Здесь нет API для отправки команд, привязки или запуска автоматики.
final class Diagnostics {
    interface Reader { String read(String key) throws Exception; }
    final List<String> rows=new ArrayList<>();
    final List<String> manual=new ArrayList<>(), automatic=new ArrayList<>();
    int source=-1;
    private static String raw(String s) {
        if(s==null)return "<null>";
        String t=s.length()>240?s.substring(0,240)+"…":s;
        return "«"+t.replace("\r","\\r").replace("\n","\\n")+"»";
    }
    private void row(String name,String method,String value,String meaning,String block,String autoOnly){
        String status=block!=null?"БЛОК · "+block:autoOnly!=null?"Вручную без запрета · авто БЛОК · "+autoOnly:"ОК";
        if(block!=null){manual.add(block);automatic.add(block);}
        if(autoOnly!=null)automatic.add(autoOnly);
        rows.add(name+" · "+status+"\n"+method+" → "+raw(value)+" · "+meaning);
    }
    String reason(boolean auto){
        List<String> list=auto?automatic:manual;
        return list.isEmpty()?null:String.join(", ",list);
    }
    private static String get(Reader r,String key){
        try{return r.read(key);}catch(Exception e){return "Ошибка "+e.getClass().getSimpleName();}
    }
    private static Integer number(String v){
        try{return Integer.valueOf(v);}catch(Exception e){return null;}
    }
    private void flag(Reader r,String name,String key,boolean expected,String yes,String no,String why,boolean info){
        String v=get(r,key);
        boolean known="true".equals(v)||"false".equals(v);
        boolean good=Boolean.toString(expected).equals(v);
        String method=key.contains(".")?key+"()":"getValue("+key+", null)";
        String meaning=known?("true".equals(v)?yes:no):"неизвестно";
        String problem=good?null:known?why:key+" · нет корректного ответа";
        if(info)row(name+" (справочно)",method,v,meaning,null,null);
        else row(name,method,v,meaning,problem,null);
    }
    static String sourceRule(int id,boolean replace){
        if(id==4096||id==4097)return null;
        if(id==0||id==1||id==3||id==9)return replace?null:"сохранён штатный источник · "+label(id);
        return "автозамена не разрешена · "+label(id);
    }
    static boolean priorityId(int id){return id==13||id==14;}
    static String label(int id){
        switch(id){
            case 0:return "Радио";case 1:return "Штатная музыка";case 2:return "Видео";
            case 3:return "Bluetooth";case 4:return "Онлайн-музыка";case 5:return "Онлайн-радио";
            case 6:return "Новости";case 7:return "Онлайн-программа";case 8:return "Онлайн-видео";
            case 9:return "Музыка SD";case 10:return "Видео SD";case 11:return "AUX";case 12:return "CarLife";
            case 13:return "Телефон";case 14:return "Голос";
            case 15:return "Внешнее аудио";case 4096:return "Не выбран";case 4097:return "OFF ARM";
            case 4098:return "OFF MCU";case 4099:return "Другое приложение";default:return "Источник";
        }
    }
    static String state(String s,boolean release){
        if("projecting".equals(s)||"TransportStarted".equals(s)||(release&&"g".equals(s)))return "Проекция активна";
        if("disconnected".equals(s)||"Disconnected".equals(s)||(release&&"c".equals(s)))return "Отключён";
        if("connecting".equals(s))return "Подключение";
        if("connected".equals(s))return "Соединение установлено";
        if("failed".equals(s))return "Сбой";
        return "Состояние не распознано";
    }
    static boolean confirmed(boolean connected,boolean wireless,boolean release,boolean live,String state){
        return connected&&!wireless&&release&&live&&("g".equals(state)||"TransportStarted".equals(state));
    }
    // Android API 28. Проверяются все видимые потоки независимо от ограничения длины вывода.
    static String priority(int usage){
        switch(usage){
            case 2:case 3:case 6:return "звонок или связь";
            case 4:return "сигнал тревоги";
            case 5:case 7:case 8:case 9:case 10:return "уведомление";
            case 11:return "речевое сопровождение";
            case 12:return "навигация";
            case 13:return "системный звук";
            case 16:return "голосовой помощник";
            case 1:case 14:return null;
            default:return "неизвестное назначение";
        }
    }
    static Diagnostics collect(Reader r,String ohuRaw,String ohuText,String ohuBlock,boolean replace){
        Diagnostics d=new Diagnostics();
        d.flag(r,"Флаг CAR_RUN","isRunning",false,"флаг установлен, скорость неизвестна",
            "флаг снят, скорость неизвестна","isRunning=true · CAR_RUN установлен",true);
        d.rows.add("Скорость · недоступна, без отдельной проверки\nCAR_SPEED / getCarSpeedState() → нет ключа ILogicInterface · скорость неизвестна");
        d.flag(r,"Питание ГУ / POWER_STATE","isPowerOn",true,"включено","выключено","isPowerOn=false · питание не подтверждено",true);
        d.flag(r,"ACC / ACC_STATE","isAccOn",true,"включён","выключен","isAccOn=false · ACC выключен",true);
        d.flag(r,"Задний ход / обзор","isInBackState",false,"активен","не активен","isInBackState=true · задний ход или обзор",false);
        String avm=get(r,"getAvmState");
        Integer a=number(avm);
        d.row("Камеры AVM","getValue(getAvmState, null)",avm,a==null?"неизвестно":a==0?"флаг снят":"ненулевой статус",
            a==null?"getAvmState · нет корректного ответа":a==0?null:"getAvmState="+a,null);
        String source=get(r,"getSourceId");
        Integer id=number(source==null?null:source.trim());
        if(id!=null)d.source=id;
        boolean known=id!=null&&((id>=0&&id<=15)||id==4096||id==4097||id==4099);
        String bad=Integer.valueOf(4098).equals(id)?"ID 4098 · OFF MCU":!known?"getSourceId · неизвестный ID":id==13?"ID 13 · телефон":id==14?"ID 14 · голос":null;
        d.row("Источник","getValue(getSourceId, \"\")",source,known?label(id):"неизвестно",bad,
            bad==null?sourceRule(id,replace):null);
        d.flag(r,"Экран","PowerManager.isInteractive",true,"активен","не активен","экран выключен",false);
        String mode=get(r,"AudioManager.getMode");
        String desc="0".equals(mode)?"обычный":"1".equals(mode)?"звонок":"2".equals(mode)?"разговор":
            "3".equals(mode)?"голосовая связь":"неизвестный режим";
        d.row("Режим аудио","AudioManager.getMode()",mode,desc,"0".equals(mode)?null:"getMode · "+desc,null);
        d.flag(r,"Bluetooth SCO","AudioManager.isBluetoothScoOn",false,"активен","выключен","Bluetooth SCO активен",false);
        String stock=get(r,"getStreamType");
        String channel="0".equals(stock)?"телефон Bluetooth":"3".equals(stock)?"обычный звук":
            "10".equals(stock)?"навигация":"4".equals(stock)?"сигнал":"11".equals(stock)?"зуммер":"неизвестный канал";
        d.row("Штатный канал","getValue(getStreamType, null)",stock,channel,
            "3".equals(stock)?null:"getStreamType · "+channel,null);
        String streams=get(r,"streams");
        boolean music=streams!=null&&streams.startsWith("count=1 usage=1 ");
        d.row("Активные потоки","AudioManager.getActivePlaybackConfigurations()",streams,
            music?"один USAGE_MEDIA, слышимость неизвестна":"количество музыки справочно",null,null);
        String priority=get(r,"priority");
        boolean quiet="нет".equals(priority);
        d.row("Звонки и предупреждения","AudioAttributes.getUsage() · все видимые потоки",priority,
            quiet?"приоритетных usage не выявлено, отдельные сигналы MCU не видны":"приоритетный поток или ошибка чтения",
            quiet?null:"приоритет звука · "+priority,null);
        d.row("OHU","ACTION_QUERY_STATE / SESSION_STATE",ohuRaw,ohuText,null,ohuBlock);
        return d;
    }
}