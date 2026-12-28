package org.example.gs8.audiofix;
import android.app.*;
import android.content.*;
import android.os.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import android.text.InputType;
import java.util.*;

public final class MainActivity extends Activity {
    TextView mediaStatus;
    ImageView cover;
    Monitor m; SharedPreferences prefs;
    LinearLayout root,body;ScrollView scroll;
    final Button[] tabs=new Button[3];
    final ArrayList<Button> operations=new ArrayList<>();
    TextView service,logSize,logMode,zh,ohu,src,last,mode,result,logText,feedback,diagnostics;
    Button stop;
    int page;
    boolean bound,pending;
    static final int TEXT=0xffedf5fa, DIM=0xffb3c5d3, MINT=0xff5de2c1, PANEL=0xff1d2c38;
    final Handler ui=new Handler(Looper.getMainLooper());
    final Runnable repaint=this::render;
    final ServiceConnection connection=new ServiceConnection(){
        public void onServiceConnected(ComponentName n,IBinder b){
            m=((Monitor.Local)b).get();
            m.listener=()->{ui.removeCallbacks(repaint);ui.post(repaint);};
            m.showLog(page==2);
            if(Monitor.background(prefs))m.applyBackground(true);
            if(exportUri!=null){m.export(exportUri);exportUri=null;}
            render();
        }
        public void onServiceDisconnected(ComponentName n){m=null;render();}
    };
    android.net.Uri exportUri;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);prefs=getSharedPreferences("cfg4",0);
        root=layout(false);root.setPadding(dp(16),dp(6),dp(16),dp(8));setContentView(root);
        LinearLayout row=layout(true);root.addView(row);
        String[] names={"Главная","Настройки","Диагностика"};
        for(int i=0;i<3;i++){final int ix=i;tabs[i]=button(names[i],v->open(ix));cell(row,tabs[i]);}
        scroll=new ScrollView(this);scroll.setFillViewport(true);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        body=layout(false);scroll.addView(body);open(0);
    }
    protected void onStart(){
        super.onStart();bound=bindService(new Intent(this,Monitor.class),connection,BIND_AUTO_CREATE);
    }
    protected void onStop(){
        if(m!=null){m.listener=null;m.showLog(false);m.leave();}
        if(bound)unbindService(connection);
        bound=false;m=null;pending=false;super.onStop();
    }
    int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
    LinearLayout layout(boolean row){
        LinearLayout l=new LinearLayout(this);l.setOrientation(row?0:1);l.setGravity(Gravity.CENTER_VERTICAL);return l;
    }
    void cell(LinearLayout row,View v){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.setMargins(dp(3),dp(3),dp(3),dp(3));row.addView(v,p);
    }
    void paint(View v,int color){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(10));v.setBackground(g);
    }
    TextView label(String t,int size,int color){
        TextView v=new TextView(this);v.setText(t);v.setTextSize(size);v.setTextColor(color);
        v.setPadding(dp(10),dp(6),dp(10),dp(6));return v;
    }
    Button button(String text,View.OnClickListener action){
        Button b=new Button(this);b.setAllCaps(false);b.setText(text);b.setTextSize(17);b.setMinHeight(dp(54));
        b.setMinWidth(0);b.setTextColor(TEXT);paint(b,0xff284254);b.setPadding(dp(6),dp(7),dp(6),dp(7));
        b.setOnClickListener(action);return b;
    }
    TextView card(LinearLayout row,String title){
        LinearLayout tile=layout(false);paint(tile,PANEL);cell(row,tile);tile.addView(label(title,14,DIM));
        TextView value=label("—",18,TEXT);tile.addView(value);return value;
    }
    LinearLayout row(){LinearLayout r=layout(true);body.addView(r);return r;}
    void open(int ix){
        page=ix;body.removeAllViews();operations.clear();
        for(int i=0;i<3;i++){paint(tabs[i],i==ix?MINT:PANEL);tabs[i].setTextColor(i==ix?0xff0a2423:TEXT);}
        if(ix==1)settings();else control();
        if(m!=null)m.showLog(ix==2);
        render();scroll.post(()->scroll.scrollTo(0,0));
    }
    void control(){
        LinearLayout header=row();cell(header,label("GS8 AudioFix  0.5",20,MINT));cell(header,mode=label("",16,DIM));
        LinearLayout a=row();zh=card(a,"ZHLogic");ohu=card(a,"OHU");src=card(a,"Штатный источник");
        LinearLayout b=row();last=card(b,"Последняя команда");result=card(b,"Результат операции");
        LinearLayout state=row();service=card(state,"Служба");logMode=card(state,"Диагностика");
        mediaStatus=null;cover=null;
        if(ProjectionMedia.enabled(prefs)){
            LinearLayout panel=row();paint(panel,PANEL);
            cover=new ImageView(this);panel.addView(cover,new LinearLayout.LayoutParams(dp(72),dp(72)));
            cell(panel,mediaStatus=label("Медиасессия OHU",16,TEXT));
            Button access=button("Доступ к уведомлениям",v->{
                try{startActivity(new Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}
                catch(ActivityNotFoundException|SecurityException ex){toast("Системный экран недоступен");}
            });
            panel.addView(access,new LinearLayout.LayoutParams(dp(193),-2));
        }
        if(page==0){
            LinearLayout actions=row();
            addOp(actions,"Восстановить звук · один OFF",v->confirm(1));
            cell(actions,stop=button("Отмена",v->{if(m!=null)m.stopSeries();}));
            addOp(actions,"Обновить состояние",v->{if(m!=null)m.check();});
            body.addView(feedback=label("",15,MINT));
            body.addView(label("Ручная проверка только на стоянке. Отправка команды не подтверждает слышимость.",15,DIM));
            return;
        }
        LinearLayout checks=row();
        addOp(checks,"Полная диагностика · только чтение",v->{
            if(m!=null&&!m.busy){
                m.diagnose();
                scroll.post(()->scroll.smoothScrollTo(0,Math.max(0,diagnostics.getTop()-dp(18))));
            }
        });
        addOp(checks,"Наблюдение за источником",v->{if(m!=null&&!m.busy)m.observe();});
        LinearLayout c=row();
        addOp(c,"Проверить состояние",v->{if(m!=null)m.check();});
        addOp(c,"OFF ×1",v->confirm(1));
        addOp(c,"OFF ×2 · BB2",v->confirm(2));
        LinearLayout d=row();addOp(d,"Выполнить по настройкам",v->confirm(0));
        cell(d,stop=button("Отменить серию",v->{if(m!=null)m.stopSeries();}));
        marks();
        body.addView(label("При выключенной записи данные остаются на экране. Для сохранения выберите режим в настройках.",15,DIM));
        diagnostics=label("",16,TEXT);diagnostics.setTextIsSelectable(true);
        diagnostics.setLineSpacing(dp(2),1f);paint(diagnostics,PANEL);body.addView(diagnostics);
        logs();
    }
    void marks(){
        LinearLayout r=row();cell(r,button("Звук появился",v->{if(m!=null)m.mark(true);}));
        cell(r,button("Звука нет",v->{if(m!=null)m.mark(false);}));
        body.addView(feedback=label("",15,MINT));
    }
    void addOp(LinearLayout r,String name,View.OnClickListener action){
        Button b=button(name,action);operations.add(b);cell(r,b);
    }
    void confirm(int n){
        if(m==null||m.busy||pending)return;
        final int id=m.sourceId;
        if(id<0){toast("Сначала проверьте состояние ZHLogic");return;}
        new AlertDialog.Builder(this).setTitle("Автомобиль неподвижен. Выполнить команду?").setMessage(
            m.src+"\nКоманда может отключить штатный источник. Подтвердите стоянку, отсутствие звонка, камер, предупреждений и голосовых подсказок. Громкость должна быть безопасной.")
            .setNegativeButton("Отмена",null).setPositiveButton("Выполнить",(d,w)->{
                if(m!=null&&!m.busy&&!pending){
                    pending=true;render();m.manual(n,id,true);ui.postDelayed(()->{pending=false;render();},500);
                }
            }).show();
    }
    void render(){
        if(page!=1){
            boolean free=m!=null&&!m.busy&&!pending;
            for(Button b:operations){b.setEnabled(free);b.setAlpha(free?1f:.45f);}
            stop.setText(m!=null&&m.watching?"Завершить наблюдение":"Отменить серию");
            stop.setEnabled(m!=null&&m.busy);stop.setAlpha(stop.isEnabled()?1f:.45f);
            mode.setText("Авто · "+(prefs.getBoolean("auto",false)?"включено":"выключено")+
                (m!=null&&m.watching?"   •   Наблюдение 30 с":m!=null&&m.busy?"   •   Выполнение":""));
            zh.setText(m==null?"Ожидание":m.zh);ohu.setText(m==null?"—":m.ohu);
            src.setText(m==null?"—":m.src);last.setText(m==null?"—":m.last);
            result.setText(m==null?"—":m.result);
            service.setText(m==null?"Подключение":m.foreground?"Работает в фоне":"Только при открытом окне");
            logMode.setText(m==null?"—":m.diag);
            if(mediaStatus!=null){
                ProjectionMedia p=m==null?null:m.media;
                boolean display=p!=null&&prefs.getBoolean("showTrack",false);
                Bitmap art=display?p.image:null;
                cover.setVisibility(art==null?View.GONE:View.VISIBLE);cover.setImageBitmap(art);
                mediaStatus.setText(p==null?"Ожидание OHU":p.state+
                    (display&&!p.track.isEmpty()?"\n"+p.track:"")+
                    (prefs.getBoolean("syncPause",false)&&!p.outcome.isEmpty()?"\n"+p.outcome:""));
            }
            String details=m==null||m.details.isEmpty()?"Здесь появятся показания и причины блокировки":m.details;
            if(page==2&&!details.contentEquals(diagnostics.getText()))diagnostics.setText(details);
        }
        if(page==2&&m!=null){
            logSize.setText("Журнал · "+m.size+"   /   до 256 КиБ");
            String text=m.tail.isEmpty()?"Журнал пуст":m.tail;
            if(!text.contentEquals(logText.getText())){logText.setText(text);}
        }
        if(page!=1)feedback.setText(m==null?"":m.notice);
    }
    Switch toggle(String text,String key,boolean def){
        Switch sw=new Switch(this);sw.setText(text);sw.setTextSize(18);sw.setMinHeight(dp(54));sw.setTextColor(TEXT);
        sw.setChecked(prefs.getBoolean(key,def));sw.setPadding(dp(10),0,dp(14),0);body.addView(sw);return sw;
    }
    EditText number(String title,String key,int def){
        LinearLayout r=row();r.addView(label(title,17,DIM),new LinearLayout.LayoutParams(0,-2,1));
        EditText ed=new EditText(this);ed.setText(""+prefs.getInt(key,def));ed.setTextSize(19);
        ed.setSingleLine();ed.setInputType(InputType.TYPE_CLASS_NUMBER);ed.setSelectAllOnFocus(true);
        r.addView(ed,new LinearLayout.LayoutParams(dp(105),dp(52)));return ed;
    }
    int value(EditText v,int low,int high){
        int x=Integer.parseInt(v.getText().toString().trim());
        if(x<low||x>high){v.requestFocus();throw new IllegalArgumentException();}return x;
    }
    void hint(String s){body.addView(label(s,15,DIM));}
    void settings(){
        Switch auto=toggle("Автоматическое восстановление","auto",false);
        hint("Одна операция при подключении USB-проекции OHU. Для работы без открытия включите также запуск с ГУ.");
        Switch boot=toggle("Запуск вместе с ГУ","boot",false);
        hint("После загрузки появится уведомление службы. Сама загрузка не вызывает OFF.");
        EditText wait=number("Задержка после подключения · 0–60 с","wait",3);
        hint("Начните с 3 секунд. При медленной загрузке можно увеличить.");
        Switch replace=toggle("Разрешить отключение радио, Bluetooth-музыки и локального плеера","replace",false);
        hint("По умолчанию сохраняется выбранный источник. При разрешении он может замолчать без автоматического возврата.");
        body.addView(label("Запись диагностики",18,MINT));
        Spinner diag=new Spinner(this);
        diag.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,LogWindow.NAMES));
        int choice=m==null?prefs.getInt("diag",0):m.selected;
        diag.setSelection(choice);body.addView(diag,new LinearLayout.LayoutParams(-1,dp(54)));
        hint("Следующая сессия сохраняется через перезагрузку до 48 часов. Включите запуск вместе с ГУ. Для TXT включите запись до опыта.");
        body.addView(label("Carlinkit и OHU · эксперимент",18,MINT));
        Switch sync=toggle("Пауза OHU при выборе радио, Bluetooth или плеера","syncPause",false);
        hint("Только при переходе с 4096 или 4097, активной песне и доступной паузе. Плеер на коробке не идентифицирован. Автозамена штатного источника блокируется.");
        Switch show=toggle("Показывать трек OHU в AudioFix","showTrack",false);
        hint("Только в AudioFix. Штатный виджет не меняется. Нужен системный доступ к уведомлениям. После сохранения кнопка доступа появится на главной.");
        Switch more=toggle("Расширенные настройки","expanded",false);
        hint("Показать настройки серии. Для обычной работы достаточно одной отправки.");
        int start=body.getChildCount();
        EditText count=number("Количество команд · 1–3","count",1);
        hint("Влияет на автоматику и кнопку «Выполнить по настройкам».");
        EditText gap=number("Интервал · 100–3000 мс","gap",600);
        hint("Пауза между командами в серии. Для одного OFF не применяется.");
        Switch retry=toggle("Одна дополнительная попытка","retry",false);
        hint("Повторить серию после чтения 4097, даже если звук уже есть.");
        EditText delay=number("Задержка повтора · 5–60 с","delay",10);
        hint("Отсчитывается после проверки результата. Рекомендуется оставить повтор выключенным.");
        int end=body.getChildCount();
        more.setOnCheckedChangeListener((b,on)->{for(int i=start;i<end;i++)body.getChildAt(i).setVisibility(on?View.VISIBLE:View.GONE);});
        for(int i=start;i<end;i++)body.getChildAt(i).setVisibility(View.GONE);
        LinearLayout r=row();
        cell(r,button("Сохранить",v->{
            try{
                SharedPreferences.Editor edit=prefs.edit().putBoolean("boot",boot.isChecked()).putBoolean("auto",auto.isChecked())
                    .putBoolean("retry",retry.isChecked()).putBoolean("replace",replace.isChecked())
                    .putBoolean("syncPause",sync.isChecked()).putBoolean("showTrack",show.isChecked())
                    .putInt("wait",value(wait,0,60)).putInt("count",value(count,1,3))
                    .putInt("gap",value(gap,100,3000)).putInt("delay",value(delay,5,60));
                int pos=diag.getSelectedItemPosition();
                if(auto.isChecked()&&!prefs.getBoolean("auto",false)||replace.isChecked()&&!prefs.getBoolean("replace",false)||sync.isChecked()&&!prefs.getBoolean("syncPause",false)||show.isChecked()&&!prefs.getBoolean("showTrack",false))
                    new AlertDialog.Builder(this).setTitle("Применить настройки?")
                        .setMessage("Проверьте на стоянке. Не все предупреждения видны. Медиарежимам нужен отдельный системный доступ ко всем уведомлениям. AudioFix использует его для сессии OHU. Пауза может затронуть другой плеер проекции.")
                        .setNegativeButton("Отмена",null).setPositiveButton("Применить",(d,w)->save(edit,pos,false)).show();
                else save(edit,pos,false);
            }catch(IllegalArgumentException ex){toast("Проверьте числа и допустимые диапазоны");more.setChecked(true);}
        }));
        cell(r,button("Сбросить настройки",v->{
            SharedPreferences.Editor edit=prefs.edit();
            for(String key:new String[]{"boot","auto","retry","replace","syncPause","showTrack","wait","count","gap","delay"})edit.remove(key);
            save(edit,0,true);
        }));
    }
    void save(SharedPreferences.Editor edit,int mode,boolean reset){
        if(m==null){toast("Дождитесь подключения службы");return;}
        edit.apply();m.settingsChanged(mode,reset);m.applyBackground(Monitor.background(prefs));
        toast("Настройки сохранены");open(0);
    }
    void toast(String text){Toast.makeText(this,text,Toast.LENGTH_SHORT).show();}
    void logs(){
        LinearLayout r=row();
        cell(r,button("Экспорт в TXT",v->{
            try{startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/plain").putExtra(Intent.EXTRA_TITLE,"GS8-AudioFix-"+System.currentTimeMillis()+".txt"),40);}
            catch(ActivityNotFoundException e){toast("Нет системного приложения для сохранения файлов");}
        }));
        cell(r,button("Очистить",v->new AlertDialog.Builder(this).setTitle("Очистить локальный журнал?")
            .setNegativeButton("Отмена",null).setPositiveButton("Очистить",(d,w)->{if(m!=null)m.clear();}).show()));
        body.addView(logSize=label("",16,MINT));body.addView(label("Последние записи · экспорт сохраняет весь доступный журнал",15,DIM));
        body.addView(logText=label("",15,TEXT));logText.setTypeface(Typeface.MONOSPACE);logText.setTextIsSelectable(true);
    }
    protected void onActivityResult(int request,int code,Intent data){
        super.onActivityResult(request,code,data);
        if(request==40&&code==RESULT_OK&&data!=null&&data.getData()!=null){
            if(m==null)exportUri=data.getData();else m.export(data.getData());
        }
    }
}