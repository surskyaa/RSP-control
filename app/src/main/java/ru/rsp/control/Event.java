package ru.rsp.control;
import java.nio.*;
import java.time.*;
import java.util.*;

final class Event {
    final int uid,action,type,mask;
    final long epoch;
    final boolean enabled;
    static ByteBuffer little(byte[] b){return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);}
    Event(byte[] b){
        epoch=Integer.toUnsignedLong(little(b).getInt());
        uid=b[4]&255;
        enabled=(b[5]&1)!=0;
        type=(b[5]&255)>>1;
        mask=b[6]&127;
        action=b[9]&255;
    }
    static int rotate(int mask,int shift){
        int n=Math.floorMod(shift,7);
        return ((mask<<n)|(mask>>(7-n)))&127;
    }
    static byte[] build(ZonedDateTime local,int days,int action){
        byte[] b=new byte[16];
        little(b).putInt((int)local.toEpochSecond());
        int shift=local.withZoneSameInstant(ZoneOffset.UTC).getDayOfWeek().getValue()-local.getDayOfWeek().getValue();
        b[5]=(byte)(days==0?1:days==127?3:5);
        b[6]=(byte)(days==127?0:rotate(days,shift));
        b[9]=(byte)action;
        b[10]=1;
        return b;
    }
    boolean matches(Event e){
        return e!=null&&uid==e.uid&&epoch==e.epoch&&type==e.type&&mask==e.mask&&action==e.action&&enabled==e.enabled;
    }
    public String toString(){
        ZonedDateTime local=Instant.ofEpochSecond(epoch).atZone(ZoneId.systemDefault());
        String when=local.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
        if(type==0)when+="  "+local.toLocalDate();
        else if(type==1)when+="  ежедневно";
        else if(type==2){
            int bits=rotate(mask,local.getDayOfWeek().getValue()-local.withZoneSameInstant(ZoneOffset.UTC).getDayOfWeek().getValue());
            String[] days={"Пн","Вт","Ср","Чт","Пт","Сб","Вс"};
            for(int i=0;i<7;i++)if((bits&(1<<i))!=0)when+=" "+days[i];
        }else when+="  тип "+type;
        return when+"  •  "+(action==3?"Вкл.":action==4?"Выкл.":"Код "+action)+(enabled?"":" (отключено)");
    }
}
