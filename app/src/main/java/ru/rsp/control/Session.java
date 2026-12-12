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

final class Session extends BluetoothGattCallback {
    UUID uart(int n){return UUID.fromString("6e40000"+n+"-b5a3-f393-e0a9-e50e24dcca9e");}

        final String mac;
        final Context context;
        final Handler ui=new Handler(Looper.getMainLooper());
        final java.util.function.Consumer<String> status,done;
        boolean closed;
        final int target;
        final byte[] id=new byte[8];
        BluetoothGatt g;
        BluetoothGattCharacteristic tx,rx;
        CalendarJob job;
        int seq,op;
        void write(int cmd,byte[] payload){
            op=cmd;
            byte[] frame=new byte[payload.length+4];
            frame[0]=85;frame[1]=(byte)seq;frame[2]=(byte)cmd;
            System.arraycopy(payload,0,frame,3,payload.length);
            frame[frame.length-1]=(byte)170;
            writing=true;
            ui.removeCallbacks(timeout);
            ui.postDelayed(timeout,6500);
            if(g.writeCharacteristic(tx,frame,BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)!=0)
                finish("Запись не подтверждена. Проверьте календарь");
        }
        boolean writing;
        byte[] pending;
        final Runnable timeout=()->finish("Нет ответа. Проверьте Bluetooth и расстояние до розетки");
        Session(Context c,String m,int t,java.util.function.Consumer<String> s,java.util.function.Consumer<String> done){
            this.context=c;this.done=done;
            SharedPreferences prefs=Schedule.prefs(c);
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
            status.accept("Подключение…");
            try{
                BluetoothAdapter a=context.getSystemService(BluetoothManager.class).getAdapter();
                if(a==null||!a.isEnabled()){finish("Включите Bluetooth");return;}
                BluetoothDevice d=a.getRemoteLeDevice(mac,BluetoothDevice.ADDRESS_TYPE_RANDOM);
                g=d.connectGatt(context,false,this,BluetoothDevice.TRANSPORT_LE);
                if(g==null)finish("Не удалось подключиться");
                else ui.postDelayed(timeout,20000);
            }catch(RuntimeException e){finish("Ошибка доступа к Bluetooth");}
        }
        void finish(String msg){
            if(closed)return;
            closed=true;
            ui.removeCallbacks(timeout);
            status.accept(msg);
            
            try{if(g!=null)g.close();}catch(SecurityException ignored){}
            done.accept(msg);
        }
        void event(Runnable r){
            ui.post(()->{
                if(closed)return;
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
            status.accept(cmd==AUTH?"Авторизация…":cmd==STATE?"Проверка…":"Переключение…");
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
            if(job!=null&&op!=AUTH){
                seq=(seq+1)%100;
                job.accept(op,data);
                return;
            }
            boolean ok;
            try{ok=response(data,seq,op);}catch(IllegalArgumentException e){finish(e.getMessage());return;}
            seq++;
            if(op==STATE){
                String result=ok?"Включена":"Выключена";
                if(target!=STATE&&ok!=(target==ON))result+=" • переключение не подтверждено";
                finish(result+"  ·  "+android.text.format.DateFormat.format("HH:mm:ss",new Date()));
            }else if(op==AUTH){
                if(ok&&job!=null)job.start(this);else if(ok)send(target);else finish("Авторизация отклонена. Включите режим сопряжения");
            }else if(ok)ui.postDelayed(()->{if(!closed)event(()->send(STATE));},450);
            else finish("Розетка отклонила команду");
        }
    }
