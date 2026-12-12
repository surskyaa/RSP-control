package ru.rsp.control;
import android.app.*;
import android.content.*;
import android.os.*;
import java.util.*;

public class RelayService extends Service {
    final Queue<Intent> tasks=new ArrayDeque<>();
    PowerManager.WakeLock lock;
    Session running;
    public IBinder onBind(Intent intent){return null;}
    public int onStartCommand(Intent i,int flags,int id){
        try{
            NotificationManager n=getSystemService(NotificationManager.class);
            n.createNotificationChannel(new NotificationChannel("relay","Расписание",NotificationManager.IMPORTANCE_LOW));
            startForeground(1,new Notification.Builder(this,"relay").setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("RSP Control").setContentText("Выполняется расписание розеток").build());
            if(lock==null){
                lock=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"RSP:relay");
                lock.setReferenceCounted(false);
            }
            lock.acquire(125000);
            tasks.add(i);
            if(running==null)next();
        }catch(RuntimeException e){
            Schedule.log(this,i.getStringExtra("mac"),i.getIntExtra("op",0),"Проверьте разрешения Bluetooth");
            if(running==null)stopSelf();
        }
        return START_NOT_STICKY;
    }
    void next(){
        Intent i=tasks.poll();
        if(i==null){stopSelf();return;}
        String m=i.getStringExtra("mac");
        int op=i.getIntExtra("op",0);
        if(!Schedule.devices(this).contains(m)||Schedule.prefs(this).getInt(Schedule.key(m,op),0)!=i.getIntExtra("rule",-1)){
            next();return;
        }
        if(System.currentTimeMillis()-i.getLongExtra("due",0)>90000){
            Schedule.log(this,m,op,"Пропущено из-за задержки");next();return;
        }
        running=new Session(this,m,op,s->{},s->{
            Schedule.log(this,m,op,s);
            running=null;
            next();
        });
        running.connect();
    }
    public void onDestroy(){
        tasks.clear();
        if(running!=null)running.finish("Прервано");
        if(lock!=null&&lock.isHeld())lock.release();
        super.onDestroy();
    }
}
