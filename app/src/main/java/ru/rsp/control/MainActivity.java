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
        scroll.addView(page,new FrameLayout.LayoutParams(Math.min(dp(660),getResources().getDisplayMetrics().widthPixels),-2,Gravity.CENTER_HORIZONTAL));
        label(page,"RSP Control",32,ink);
        label(page,"RSP-100S   •   Прямое подключение по Bluetooth",15,teal);
        for(int i=1;i<=2;i++)card(prefs.getString("address"+i,""),i);
        label(page,"При первом подключении включите режим сопряжения на розетке и нажмите «Проверить состояние».",15,ink);
        setContentView(scroll);
    }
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
                if(address.equals(prefs.getString("address"+(3-slot),""))){
                    info.setText("Эта розетка уже добавлена в другую карточку");
                    return;
                }
                prefs.edit().putString("address"+slot,address).apply();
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
    void card(String mac,int index){
        LinearLayout c=new LinearLayout(this);
        c.setOrientation(1);
        c.setPadding(dp(18),dp(14),dp(18),dp(18));
        box(c,0xffffffff,22);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=dp(16);
        page.addView(c,lp);
        actions.add(button(c,mac.isEmpty()?"Найти розетку "+index:"Найти другую розетку",mac.isEmpty(),v->findSocket(index)));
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
                if(addr.equals(prefs.getString("address"+(3-index),""))){input.setError("Адрес уже используется");return;}
                prefs.edit().putString("address"+index,addr).apply();
                dialog.dismiss();
                recreate();
            });
        }));
        if(mac.isEmpty())return;
        TextView title=label(c,prefs.getString(mac,"Розетка "+index),24,ink);
        label(c,mac,14,0xff526575);
        TextView status=label(c,"Состояние неизвестно",18,teal);
        LinearLayout row=new LinearLayout(this);
        c.addView(row,new LinearLayout.LayoutParams(-1,-2));
        actions.add(button(row,"Включить",true,v->start(mac,ON,status)));
        row.addView(new Space(this),dp(8),1);
        actions.add(button(row,"Выключить",false,v->start(mac,OFF,status)));
        actions.add(button(c,"Проверить состояние",false,v->start(mac,STATE,status)));
        button(c,"Переименовать",false,v->{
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
    }
    void start(String mac,int op,TextView status){
        if(active!=null)return;
        if(checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)!=0){
            requestPermissions(new String[]{android.Manifest.permission.BLUETOOTH_CONNECT},1);
            status.setText("Разрешите доступ к устройствам поблизости и повторите действие");
            return;
        }
        active=new Session(mac,op,status);
        for(Button b:actions)b.setEnabled(false);
        active.connect();
    }
    protected void onDestroy(){
        if(active!=null)active.finish("Отключено");
        super.onDestroy();
    }
    UUID uart(int n){return UUID.fromString("6e40000"+n+"-b5a3-f393-e0a9-e50e24dcca9e");}
    class Session extends BluetoothGattCallback {
        final String mac;
        final TextView status;
        final int target;
        final byte[] id=new byte[8];
        BluetoothGatt g;
        BluetoothGattCharacteristic tx,rx;
        int seq,op;
        boolean writing;
        byte[] pending;
        final Runnable timeout=()->finish("Нет ответа. Проверьте Bluetooth и расстояние до розетки");
        Session(String m,int t,TextView s){
            mac=m;target=t;status=s;
            String k="id:"+mac;
            long value=prefs.getLong(k,0);
            if(value==0){
                value=new java.security.SecureRandom().nextLong();
                prefs.edit().putLong(k,value).apply();
            }
            java.nio.ByteBuffer.wrap(id).putLong(value);
        }
        void connect(){
            status.setText("Подключение…");
            try{
                BluetoothAdapter a=getSystemService(BluetoothManager.class).getAdapter();
                if(a==null||!a.isEnabled()){finish("Включите Bluetooth");return;}
                BluetoothDevice d=a.getRemoteLeDevice(mac,BluetoothDevice.ADDRESS_TYPE_RANDOM);
                g=d.connectGatt(MainActivity.this,false,this,BluetoothDevice.TRANSPORT_LE);
                if(g==null)finish("Не удалось подключиться");
                else ui.postDelayed(timeout,20000);
            }catch(RuntimeException e){finish("Ошибка доступа к Bluetooth");}
        }
        void finish(String msg){
            if(active!=this)return;
            active=null;
            ui.removeCallbacks(timeout);
            status.setText(msg);
            for(Button b:actions)b.setEnabled(true);
            try{if(g!=null)g.close();}catch(SecurityException ignored){}
        }
        void event(Runnable r){
            ui.post(()->{
                if(active!=this)return;
                try{r.run();}catch(RuntimeException e){finish("Ошибка обмена Bluetooth");}
            });
        }
        public void onConnectionStateChange(BluetoothGatt b,int code,int state){
            event(()->{
                if(code!=0||state==0)finish("Соединение прервано ("+code+")");
                else if(state==2&&!b.discoverServices())finish("Не удалось найти службы");
            });
        }
        public void onServicesDiscovered(BluetoothGatt b,int code){
            event(()->{
                BluetoothGattService service=b.getService(uart(1));
                if(code!=0||service==null){finish("Служба R4S недоступна");return;}
                tx=service.getCharacteristic(uart(2));
                rx=service.getCharacteristic(uart(3));
                BluetoothGattDescriptor desc=rx==null?null:rx.getDescriptor(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"));
                if(tx==null||desc==null||!b.setCharacteristicNotification(rx,true)||
                   b.writeDescriptor(desc,BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)!=0)
                    finish("Не удалось включить уведомления");
            });
        }
        public void onDescriptorWrite(BluetoothGatt b,BluetoothGattDescriptor d,int code){
            event(()->{if(code==0)send(AUTH);else finish("Ошибка подписки ("+code+")");});
        }
        void send(int cmd){
            op=cmd;
            status.setText(cmd==AUTH?"Авторизация…":cmd==STATE?"Проверка…":"Переключение…");
            writing=true;
            if(g.writeCharacteristic(tx,request(seq,op,id),BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)!=0)
                finish("Ошибка отправки команды");
        }
        public void onCharacteristicWrite(BluetoothGatt b,BluetoothGattCharacteristic c,int code){
            event(()->{
                if(code!=0){finish("Ошибка записи ("+code+")");return;}
                writing=false;
                if(pending!=null){byte[] data=pending;pending=null;receive(data);}
            });
        }
        public void onCharacteristicChanged(BluetoothGatt b,BluetoothGattCharacteristic c,byte[] data){
            event(()->{
                if(c!=rx||data.length<3||data[1]!=(byte)seq||data[2]!=(byte)op)return;
                if(writing)pending=data;else receive(data);
            });
        }
        void receive(byte[] data){
            boolean ok;
            try{ok=response(data,seq,op);}catch(IllegalArgumentException e){finish(e.getMessage());return;}
            seq++;
            if(op==STATE){
                String result=ok?"Включена":"Выключена";
                if(target!=STATE&&ok!=(target==ON))result+=" • переключение не подтверждено";
                finish(result+"  ·  "+android.text.format.DateFormat.format("HH:mm:ss",new Date()));
            }else if(op==AUTH){
                if(ok)send(target);else finish("Авторизация отклонена. Включите режим сопряжения");
            }else if(ok)ui.postDelayed(()->{if(active==this)event(()->send(STATE));},450);
            else finish("Розетка отклонила команду");
        }
    }
}
