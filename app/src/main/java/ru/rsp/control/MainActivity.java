package ru.rsp.control;

import android.app.*;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.graphics.drawable.GradientDrawable;
import java.util.*;
import static ru.rsp.control.Protocol.*;

public class MainActivity extends Activity {
    final Handler ui=new Handler(Looper.getMainLooper());
    SharedPreferences prefs;
    LinearLayout page;
    Session active;
    final List<Button> actions=new ArrayList<>();
    final int ink=0xff162f40, teal=0xff006c61;
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    void box(View v,int color,int radius){
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radius));
        v.setBackground(bg);
    }
    TextView label(LinearLayout parent,String value,int size,int color){
        TextView t=new TextView(this);
        t.setText(value);
        t.setTextColor(color);
        t.setTextSize(size);
        t.setPadding(0,dp(5),0,dp(5));
        parent.addView(t);
        return t;
    }
    Button button(LinearLayout p,String text,boolean primary,View.OnClickListener click){
        Button b=new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        b.setTextColor(primary?0xffffffff:teal);
        box(b,primary?teal:0xffe6f4f1,14);
        b.setOnClickListener(click);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=dp(8);
        if(p.getOrientation()==0){lp.width=0;lp.weight=1;}
        p.addView(b,lp);
        return b;
    }
    protected void onCreate(Bundle state){
        super.onCreate(state);
        prefs=getSharedPreferences("sockets",0);
        ScrollView scroll=new ScrollView(this);
        scroll.setBackgroundColor(0xffeff4f6);
        scroll.setOnApplyWindowInsetsListener((v,i)->{
            android.graphics.Insets a=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            v.setPadding(a.left,a.top,a.right,a.bottom);
            return i;
        });
        page=new LinearLayout(this);
        page.setOrientation(1);
        page.setPadding(dp(16),dp(24),dp(16),dp(32));
        scroll.addView(page,new FrameLayout.LayoutParams(Math.min(dp(1140),getResources().getDisplayMetrics().widthPixels),-2,Gravity.CENTER_HORIZONTAL));
        label(page,"RSP CONTROL     /     BLUETOOTH",13,teal);
        label(page,"Мой дом",34,ink).setTypeface(null,1);
        Set<String> list=Schedule.devices(this);
        int number=0;
        LinearLayout root=page;
        LinearLayout line=null;
        int columns=getResources().getConfiguration().screenWidthDp>=820?2:1;
        List<String> ordered=new ArrayList<>(list);
        ordered.add("");
        for(String m:ordered){
            if(number%columns==0){
                line=new LinearLayout(this);
                root.addView(line,new LinearLayout.LayoutParams(-1,-2));
            }
            page=new LinearLayout(this);
            page.setOrientation(1);
            page.setPadding(dp(6),0,dp(6),0);
            line.addView(page,new LinearLayout.LayoutParams(0,-2,1));
            card(m,++number);
        }
        page=root;
        if(columns==2&&number%2==1)line.addView(new Space(this),new LinearLayout.LayoutParams(0,1,1));
        if(list.isEmpty())label(page,"При первом подключении включите режим сопряжения и проверьте состояние розетки.",15,ink);
        setContentView(scroll);
    }
    static UUID uart(int n){return UUID.fromString("6e40000"+n+"-b5a3-f393-e0a9-e50e24dcca9e");}
    int pendingSlot;
    Search search;
    void findSocket(int slot){
        String[] permissions={android.Manifest.permission.BLUETOOTH_SCAN,android.Manifest.permission.BLUETOOTH_CONNECT};
        for(String permission:permissions){
            if(checkSelfPermission(permission)!=0){
                pendingSlot=slot;
                requestPermissions(permissions,2);
                return;
            }
        }
        try{
            BluetoothAdapter adapter=getSystemService(BluetoothManager.class).getAdapter();
            BluetoothLeScanner scanner=adapter==null?null:adapter.getBluetoothLeScanner();
            if(scanner==null){
                Toast.makeText(this,"Включите Bluetooth и повторите поиск",Toast.LENGTH_LONG).show();
                return;
            }
            search=new Search(scanner,slot);
            search.begin();
        }catch(SecurityException e){
            Toast.makeText(this,"Разрешите доступ к устройствам поблизости",Toast.LENGTH_LONG).show();
        }
    }
    public void onRequestPermissionsResult(int code,String[] names,int[] results){
        super.onRequestPermissionsResult(code,names,results);
        if(code!=2||pendingSlot==0)return;
        if(results.length==2&&results[0]==0&&results[1]==0)findSocket(pendingSlot);
        else Toast.makeText(this,"Для поиска разрешите доступ к устройствам поблизости в настройках приложения",Toast.LENGTH_LONG).show();
    }
    protected void onStop(){
        if(search!=null)search.dialog.dismiss();
        super.onStop();
    }
    class Search extends ScanCallback {
        final BluetoothLeScanner scanner;
        final int slot;
        final Map<String,String> names=new LinkedHashMap<>();
        final Set<String> likely=new HashSet<>();
        final List<String> addresses=new ArrayList<>();
        final ArrayAdapter<String> rows=new ArrayAdapter<>(MainActivity.this,android.R.layout.simple_list_item_1);
        AlertDialog dialog;
        TextView info;
        CheckBox all;
        boolean scanning;
        final Runnable timeout=()->stop("Поиск завершён");
        Search(BluetoothLeScanner scanner,int slot){this.scanner=scanner;this.slot=slot;}
        void begin(){
            LinearLayout panel=new LinearLayout(MainActivity.this);
            panel.setOrientation(1);
            panel.setPadding(dp(20),dp(8),dp(20),0);
            info=label(panel,"Ищем розетки рядом…",16,teal);
            all=new CheckBox(MainActivity.this);
            all.setText("Все BLE-устройства, включая безымянные");
            all.setOnCheckedChangeListener((v,on)->refresh());
            panel.addView(all);
            ListView list=new ListView(MainActivity.this);
            list.setAdapter(rows);
            panel.addView(list,new LinearLayout.LayoutParams(-1,dp(240)));
            list.setOnItemClickListener((parent,v,pos,id)->{
                String address=addresses.get(pos);
                if(Schedule.devices(MainActivity.this).contains(address)){
                    info.setText("Эта розетка уже добавлена в другую карточку");
                    return;
                }
                addDevice(address);
                dialog.dismiss();
                recreate();
            });
            dialog=new AlertDialog.Builder(MainActivity.this).setTitle("Выберите розетку "+slot)
                .setView(panel).setNegativeButton("Закрыть",null).create();
            dialog.setOnDismissListener(d->{stop("");if(search==this)search=null;});
            dialog.show();
            scanning=true;
            ui.postDelayed(timeout,15000);
            try{scanner.startScan(this);}
            catch(RuntimeException e){stop("Не удалось запустить поиск. Проверьте Bluetooth и разрешения");}
        }
        void refresh(){
            addresses.clear();
            rows.setNotifyOnChange(false);
            rows.clear();
            for(String address:names.keySet()){
                if(!all.isChecked()&&!likely.contains(address))continue;
                addresses.add(address);
                rows.add(names.get(address)+"\n"+address);
            }
            rows.notifyDataSetChanged();
        }
        void stop(String message){
            if(!scanning)return;
            scanning=false;
            ui.removeCallbacks(timeout);
            try{scanner.stopScan(this);}catch(RuntimeException ignored){}
            info.setText(message+(addresses.isEmpty()&&!all.isChecked()?". Попробуйте показать все устройства.":""));
        }
        public void onScanFailed(int code){ui.post(()->stop("Ошибка поиска "+code+". Повторите через минуту"));}
        public void onScanResult(int type,ScanResult result){
            ui.post(()->{
                if(!scanning||search!=this)return;
                String address=result.getDevice().getAddress();
                ScanRecord record=result.getScanRecord();
                String name=record==null?null:record.getDeviceName();
                if(name==null||name.trim().isEmpty())name=names.getOrDefault(address,"Без имени");
                String normalized=name.toUpperCase(Locale.ROOT).replace("-","").replace(" ","");
                boolean match=normalized.contains("RSP")||normalized.contains("SKYPORT")
                    ||normalized.contains("REDMOND")||normalized.startsWith("R4S")
                    ||(record!=null&&record.getServiceUuids()!=null&&record.getServiceUuids().contains(new ParcelUuid(uart(1))));
                boolean changed=match&&likely.add(address);
                if(!name.equals(names.put(address,name))||changed)refresh();
            });
        }
    }
    final Map<String,TextView> summaries=new HashMap<>();
    final Map<String,TextView> history=new HashMap<>();
    final String[] days={"Пн","Вт","Ср","Чт","Пт","Сб","Вс"};
    void addDevice(String m){
        Set<String> devices=Schedule.devices(this);
        devices.add(m);
        SharedPreferences.Editor e=prefs.edit().putStringSet("devices",devices);
        if(!prefs.contains(m)){
            int number=prefs.getInt("serial",devices.size()-1)+1;
            e.putString(m,"Розетка "+number).putInt("serial",number);
        }
        e.apply();
    }
    void removeDevice(String m){
        new AlertDialog.Builder(this).setTitle("Удалить розетку?")
            .setMessage(prefs.getString(m,m)+" и её расписание исчезнут из списка. События в памяти розетки продолжат работать. Питание не изменится.")
            .setNegativeButton("Отмена",null).setPositiveButton("Удалить",(dialog,w)->{
                Set<String> devices=Schedule.devices(this);
                devices.remove(m);
                prefs.edit().putStringSet("devices",devices).remove(Schedule.key(m,ON))
                    .remove(Schedule.key(m,OFF)).remove("last"+m).apply();
                Schedule.arm(this,m,ON);
                Schedule.arm(this,m,OFF);
                recreate();
            }).show();
    }
    String describe(int rule){
        if(rule==0)return "Не задано";
        int min=rule&2047;
        String text=String.format(Locale.ROOT,"%02d:%02d   ",min/60,min%60);
        if((rule>>11)==127)return text+"Каждый день";
        for(int j=0;j<7;j++)if((rule&(2048<<j))!=0)text+=days[j]+" ";
        return text;
    }
    void refreshPlans(){
        for(String m:summaries.keySet()){
            int on=prefs.getInt(Schedule.key(m,ON),0),off=prefs.getInt(Schedule.key(m,OFF),0);
            String summary=on+off==0?"На планшете нет расписания":"Вкл.   "+describe(on)+"\nВыкл. "+describe(off);
            if(on+off!=0&&!getSystemService(AlarmManager.class).canScheduleExactAlarms())
                summary+="\nПриостановлено • разрешите точные будильники";
            summaries.get(m).setText(summary);
            TextView last=history.get(m);
            String msg=prefs.getString("last"+m,"");
            last.setVisibility(msg.isEmpty()?View.GONE:View.VISIBLE);
            last.setText("По расписанию • "+msg);
        }
    }
    final SharedPreferences.OnSharedPreferenceChangeListener observer=(p,k)->{
        if(k!=null&&k.startsWith("last"))refreshPlans();
    };
    protected void onResume(){
        super.onResume();
        prefs.registerOnSharedPreferenceChangeListener(observer);
        if(getSystemService(AlarmManager.class).canScheduleExactAlarms()){
            for(String m:summaries.keySet())for(int op:new int[]{ON,OFF}){
                String k=Schedule.key(m,op);
                if(prefs.getInt(k,0)!=0&&!prefs.contains("due"+k))Schedule.arm(this,m,op);
            }
        }
        refreshPlans();
    }
    protected void onPause(){
        prefs.unregisterOnSharedPreferenceChangeListener(observer);
        super.onPause();
    }
    void calendar(String m,TextView status,CalendarJob job){
        if(active!=null)return;
        if(checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)!=0){
            requestPermissions(new String[]{android.Manifest.permission.BLUETOOTH_CONNECT},1);
            status.setText("Разрешите Bluetooth и повторите");return;
        }
        active=new Session(this,m,STATE,status::setText,msg->{
            active=null;
            for(Button b:actions)b.setEnabled(true);
            if(job.verified&&!isFinishing()&&!isDestroyed())showCalendar(m,status,job,msg);
        });
        active.job=job;
        for(Button b:actions)b.setEnabled(false);
        active.connect();
    }
    void showCalendar(String m,TextView status,CalendarJob job,String msg){
        ScrollView scroll=new ScrollView(this);
        LinearLayout form=new LinearLayout(this);
        form.setOrientation(1);
        form.setPadding(dp(18),dp(10),dp(18),dp(10));
        scroll.addView(form);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("В памяти розетки • "+prefs.getString(m,m))
            .setView(scroll).setNegativeButton("Закрыть",null).create();
        label(form,msg,16,teal);
        label(form,"Время планшета. Нажмите на событие, чтобы удалить его. Записи сохраняются в розетке даже после удаления карточки.",15,ink);
        if(prefs.getInt(Schedule.key(m,ON),0)+prefs.getInt(Schedule.key(m,OFF),0)>0)
            label(form,"На планшете тоже есть расписание. Проверьте, нет ли конфликтов.",16,0xff983b20);
        for(Event e:job.entries.values()){
            button(form,e.toString(),false,v->new AlertDialog.Builder(this).setTitle("Удалить из памяти розетки?")
                .setMessage(e.toString()).setNegativeButton("Отмена",null)
                .setPositiveButton("Удалить",(d,w)->{dialog.dismiss();calendar(m,status,new CalendarJob(null,e,false));}).show());
        }
        if(job.count==0)label(form,"Событий пока нет",17,ink);
        button(form,"Синхронизировать часы",false,v->new AlertDialog.Builder(this)
            .setMessage("Установить время и часовой пояс планшета? Это повлияет на все события розетки.")
            .setNegativeButton("Отмена",null).setPositiveButton("Установить",(d,w)->{
                dialog.dismiss();calendar(m,status,new CalendarJob(null,null,true));
            }).show());
        if(Math.abs(job.drift)<=60&&job.count<job.max){
            button(form,"＋  Включение",true,v->{dialog.dismiss();pickTime(m,status,ON);});
            button(form,"＋  Выключение",false,v->{dialog.dismiss();pickTime(m,status,OFF);});
        }else if(Math.abs(job.drift)>60)label(form,"Для добавления событий синхронизируйте часы.",16,ink);
        dialog.show();
    }
    void pickTime(String m,TextView status,int action){
        java.time.ZonedDateTime start=java.time.ZonedDateTime.now().plusMinutes(5);
        new TimePickerDialog(this,(picker,h,min)->{
            String title=(action==ON?"Включить":"Выключить")+String.format(Locale.ROOT," в %02d:%02d",h,min);
            boolean[] chosen=new boolean[7];
            AlertDialog dialog=new AlertDialog.Builder(this).setTitle(title+" • дни повтора")
                .setMultiChoiceItems(days,chosen,(d,i,on)->chosen[i]=on)
                .setNegativeButton("Отмена",null).setNeutralButton("Один раз",null)
                .setPositiveButton("Повторять",null).show();
            View.OnClickListener save=v->{
                int mask=0;
                boolean once=v==dialog.getButton(-3);
                if(!once)for(int j=0;j<7;j++)if(chosen[j])mask|=1<<j;
                if(!once&&mask==0){Toast.makeText(this,"Отметьте дни недели",Toast.LENGTH_SHORT).show();return;}
                java.time.ZonedDateTime now=java.time.ZonedDateTime.now();
                long first=Week.next(((once?127:mask)<<11)+h*60+min,now);
                java.time.ZonedDateTime local=java.time.Instant.ofEpochMilli(first).atZone(now.getZone());
                byte[] event=Event.build(local,mask,action);
                dialog.dismiss();
                new AlertDialog.Builder(this).setTitle("Записать в розетку?")
                    .setMessage(prefs.getString(m,m)+"\n"+new Event(event)+"\nПервый запуск "+local.toLocalDate()+
                        "\nПроверьте работу без нагрузки. Поддержка RSP-100S экспериментальная.")
                    .setNegativeButton("Отмена",null).setPositiveButton("Записать",(d,w)->calendar(m,status,new CalendarJob(event,null,false))).show();
            };
            dialog.getButton(-3).setOnClickListener(save);
            dialog.getButton(-1).setOnClickListener(save);
        },start.getHour(),start.getMinute(),true).show();
    }
    void editPlan(String m){
        ScrollView scroll=new ScrollView(this);
        LinearLayout form=new LinearLayout(this);
        form.setOrientation(1);
        form.setPadding(dp(20),dp(10),dp(20),dp(10));
        scroll.addView(form);
        label(form,"По местному времени планшета. Оставьте его рядом с розеткой и включите Bluetooth.",15,ink);
        int[] ops={ON,OFF},minutes={480,1320};
        CheckBox[] enabled=new CheckBox[2];
        ToggleButton[][] checks=new ToggleButton[2][7];
        for(int n=0;n<2;n++){
            final int i=n;
            int rule=prefs.getInt(Schedule.key(m,ops[i]),0);
            if(rule!=0)minutes[i]=rule&2047;
            CheckBox box=enabled[i]=new CheckBox(this);
            box.setText(i==0?"Включать":"Выключать");
            box.setTextSize(19);
            box.setChecked(rule!=0);
            form.addView(box);
            Button time=button(form,describe(2048+minutes[i]).substring(0,5),true,null);
            time.setTextSize(24);
            time.setOnClickListener(v->new TimePickerDialog(this,(picker,h,min)->{
                minutes[i]=h*60+min;
                time.setText(String.format(Locale.ROOT,"%02d:%02d",h,min));
                box.setChecked(true);
            },minutes[i]/60,minutes[i]%60,true).show());
            LinearLayout row=new LinearLayout(this);
            form.addView(row,new LinearLayout.LayoutParams(-1,-2));
            for(int j=0;j<7;j++){
                ToggleButton day=checks[i][j]=new ToggleButton(this);
                day.setTextOn(days[j]);
                day.setTextOff(days[j]);
                day.setPadding(0,0,0,0);
                day.setChecked(rule==0||(rule&(2048<<j))!=0);
                day.setTextColor(new android.content.res.ColorStateList(
                    new int[][]{{android.R.attr.state_checked},{}},new int[]{0xffffffff,ink}));
                day.setBackgroundTintList(new android.content.res.ColorStateList(
                    new int[][]{{android.R.attr.state_checked},{}},new int[]{teal,0xffe6edf2}));
                day.setOnClickListener(v->box.setChecked(true));
                row.addView(day,new LinearLayout.LayoutParams(0,dp(54),1));
            }
        }
        TextView error=label(form,"",15,0xffa52a21);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Расписание • "+prefs.getString(m,m))
            .setView(scroll).setPositiveButton("Сохранить",null).setNegativeButton("Отмена",null).show();
        dialog.getButton(-1).setOnClickListener(v->{
            int[] rules=new int[2];
            for(int i=0;i<2;i++)if(enabled[i].isChecked()){
                int mask=0;
                for(int j=0;j<7;j++)if(checks[i][j].isChecked())mask|=2048<<j;
                if(mask==0){error.setText("Выберите хотя бы один день");return;}
                rules[i]=mask+minutes[i];
            }
            if(minutes[0]==minutes[1]&&(rules[0]&rules[1])>=2048){
                error.setText("Время включения и выключения совпадает");return;
            }
            if(rules[0]+rules[1]!=0){
                if(checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)!=0){
                    requestPermissions(new String[]{android.Manifest.permission.BLUETOOTH_CONNECT},1);
                    error.setText("Разрешите Bluetooth и снова нажмите «Сохранить»");return;
                }
                if(!getSystemService(AlarmManager.class).canScheduleExactAlarms()){
                    error.setText("Разрешите будильники и напоминания, затем снова нажмите «Сохранить»");
                    try{startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        android.net.Uri.parse("package:"+getPackageName())));}catch(ActivityNotFoundException ignored){}
                    return;
                }
            }
            prefs.edit().putInt(Schedule.key(m,ON),rules[0]).putInt(Schedule.key(m,OFF),rules[1]).apply();
            for(int op:ops)Schedule.arm(this,m,op);
            refreshPlans();
            dialog.dismiss();
        });
    }
    void card(String mac,int index){
        LinearLayout c=new LinearLayout(this);
        c.setOrientation(1);
        c.setPadding(dp(18),dp(14),dp(18),dp(18));
        box(c,0xffffffff,22);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=dp(16);
        page.addView(c,lp);
        if(mac.isEmpty()){
        actions.add(button(c,"＋  Добавить розетку",true,v->findSocket(index)));
        actions.add(button(c,"Ввести адрес вручную",false,v->{
            EditText input=new EditText(this);
            input.setSingleLine();
            input.setHint("XX:XX:XX:XX:XX:XX");
            input.setText(mac);
            AlertDialog dialog=new AlertDialog.Builder(this).setTitle("MAC-адрес розетки "+index)
                .setView(input).setPositiveButton("Сохранить",null).setNegativeButton("Отмена",null).show();
            dialog.getButton(-1).setOnClickListener(view->{
                String addr=input.getText().toString().trim().toUpperCase(Locale.ROOT).replace('-',':');
                if(!BluetoothAdapter.checkBluetoothAddress(addr)){input.setError("Проверьте MAC-адрес");return;}
                if(Schedule.devices(this).contains(addr)){input.setError("Адрес уже используется");return;}
                addDevice(addr);
                dialog.dismiss();
                recreate();
            });
        }));
        return;
        }
        TextView title=label(c,prefs.getString(mac,"Розетка "+index),24,ink);
        title.setTypeface(null,1);
        label(c,"RSP-100S   •   "+mac,14,0xff526575);
        TextView status=label(c,"Состояние не проверено",18,teal);
        LinearLayout row=new LinearLayout(this);
        c.addView(row,new LinearLayout.LayoutParams(-1,-2));
        actions.add(button(row,"Включить",true,v->start(mac,ON,status)));
        row.addView(new Space(this),dp(8),1);
        actions.add(button(row,"Выключить",false,v->start(mac,OFF,status)));
        actions.add(button(c,"Проверить состояние",false,v->start(mac,STATE,status)));
        summaries.put(mac,label(c,"",16,ink));
        history.put(mac,label(c,"",14,teal));
        actions.add(button(c,"В памяти розетки • календарь",true,v->calendar(mac,status,new CalendarJob(null,null,false))));
        actions.add(button(c,"Расписание на планшете",false,v->editPlan(mac)));
        LinearLayout tools=new LinearLayout(this);
        c.addView(tools,new LinearLayout.LayoutParams(-1,-2));
        button(tools,"Переименовать",false,v->{
            EditText name=new EditText(this);
            name.setSingleLine();
            name.setText(title.getText());
            name.selectAll();
            new AlertDialog.Builder(this).setTitle("Имя розетки").setView(name)
                .setPositiveButton("Сохранить",(d,w)->{
                    String s=name.getText().toString().trim();
                    if(!s.isEmpty()){prefs.edit().putString(mac,s).apply();title.setText(s);}
                }).setNegativeButton("Отмена",null).show();
        });
        tools.addView(new Space(this),dp(8),1);
        actions.add(button(tools,"Удалить",false,v->removeDevice(mac)));
    }
    void start(String mac,int op,TextView status){
        if(active!=null)return;
        if(checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)!=0){
            requestPermissions(new String[]{android.Manifest.permission.BLUETOOTH_CONNECT},1);
            status.setText("Разрешите доступ к устройствам поблизости и повторите действие");
            return;
        }
        active=new Session(this,mac,op,status::setText,msg->{active=null;for(Button b:actions)b.setEnabled(true);});
        for(Button b:actions)b.setEnabled(false);
        active.connect();
    }
    protected void onDestroy(){
        if(active!=null)active.finish("Отключено");
        super.onDestroy();
    }
}
