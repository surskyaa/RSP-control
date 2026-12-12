package ru.rsp.control;
import android.app.*;
import android.content.*;
import java.time.*;
import java.util.*;
import static ru.rsp.control.Protocol.*;

public class Schedule extends BroadcastReceiver {
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("sockets",0);}
    static String key(String mac,int op){return "rule:"+mac+":"+op;}
    static Set<String> devices(Context c){
        SharedPreferences p=prefs(c);
        Set<String> list=new TreeSet<>(p.getStringSet("devices",Collections.emptySet()));
        if(!p.contains("devices")){
            for(int i=1;i<=2;i++){
                String m=p.getString("address"+i,"");
                if(!m.isEmpty()){
                    list.add(m);
                    if(!p.contains(m))p.edit().putString(m,"Розетка "+i).apply();
                }
            }
            p.edit().putStringSet("devices",new HashSet<>(list)).apply();
        }
        return list;
    }
    static void arm(Context c,String m,int op){
        AlarmManager a=c.getSystemService(AlarmManager.class);
        String k=key(m,op);
        SharedPreferences p=prefs(c);
        int rule=p.getInt(k,0);
        long due=Week.next(rule,ZonedDateTime.now());
        Intent i=new Intent(c,Schedule.class).setAction(k).putExtra("mac",m).putExtra("op",op).putExtra("due",due);
        PendingIntent pi=PendingIntent.getBroadcast(c,0,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        a.cancel(pi);
        p.edit().remove("due"+k).apply();
        if(due==0||!a.canScheduleExactAlarms())return;
        try{
            a.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,due,pi);
            p.edit().putLong("due"+k,due).apply();
        }catch(SecurityException ignored){}
    }
    static void restore(Context c){
        for(String m:devices(c))for(int op:new int[]{ON,OFF})
            if(prefs(c).getInt(key(m,op),0)!=0)arm(c,m,op);
    }
    static void log(Context c,String m,int op,String result){
        prefs(c).edit().putString("last"+m,android.text.format.DateFormat.format("dd.MM HH:mm",new Date())+
            (op==ON?" • Включение • ":" • Выключение • ")+result).apply();
    }
    public void onReceive(Context c,Intent i){
        String m=i.getStringExtra("mac");
        if(m==null){restore(c);return;}
        long now=System.currentTimeMillis();
        for(int op:new int[]{OFF,ON})for(String device:devices(c)){
            String k=key(device,op);
            long due=prefs(c).getLong("due"+k,0);
            if(due>0&&due<=now)dispatch(c,device,op,k,due);
        }
    }
    private void dispatch(Context c,String m,int op,String k,long due){
        arm(c,m,op);
        if(System.currentTimeMillis()-due>90000){log(c,m,op,"Пропущено из-за задержки");return;}
        try{
            c.startForegroundService(new Intent(c,RelayService.class).putExtra("mac",m).putExtra("op",op)
                .putExtra("rule",prefs(c).getInt(k,0)).putExtra("due",due));
        }catch(RuntimeException e){log(c,m,op,"Фоновый запуск запрещён");}
    }
}
