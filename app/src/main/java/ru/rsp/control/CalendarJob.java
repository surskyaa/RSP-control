package ru.rsp.control;

import java.time.*;
import java.util.*;

final class CalendarJob {
    final Map<Integer,Event> entries=new LinkedHashMap<>();
    final byte[] add;
    final Event remove;
    final boolean sync;
    Session link;
    int max,count,index,phase;
    long drift;
    boolean verified,modified;
    Event expected;
    String error;
    CalendarJob(byte[] add,Event remove,boolean sync){
        this.add=add;this.remove=remove;this.sync=sync;
    }
    void request(int op,byte... bytes){link.write(op,bytes);}
    void start(Session session){
        link=session;
        link.status.accept("Проверяем календарь розетки…");
        request(0x73);
    }
    void require(boolean valid){
        if(!valid)throw new IllegalArgumentException("Календарь не поддерживается или неожиданный ответ");
    }
    void accept(int op,byte[] data){
        try{
            require(data.length>=5&&data[0]==85&&data[data.length-1]==(byte)170);
            parse(op,Arrays.copyOfRange(data,3,data.length-1));
        }catch(IllegalArgumentException ex){
            if((op==0x70||op==0x71||op==0x74)&&error==null){
                error=ex.getMessage();request(0x77,new byte[4]);
            }else link.finish(ex.getMessage());
        }
    }
    void parse(int op,byte[] b){
        switch(op){
            case 0x73:
                require(b.length>=3&&b[0]!=0&&(b[1]&255)>0&&(b[2]&255)<=(b[1]&255));
                max=b[1]&255;count=b[2]&255;
                entries.clear();index=0;
                request(0x6f);break;
            case 0x6f:
                require(b.length>=8);
                drift=Integer.toUnsignedLong(Event.little(b).getInt())-Instant.now().getEpochSecond();
                if(sync&&!modified){
                    ZonedDateTime now=ZonedDateTime.now();
                    modified=true;
                    request(0x6e,Event.little(new byte[8]).putInt((int)now.toEpochSecond()).putInt(now.getOffset().getTotalSeconds()).array());
                }else if(count==0)readDone();
                else{phase=0;request(0x76,new byte[4]);}
                break;
            case 0x6e:
                require(b[0]==0);request(0x6f);break;
            case 0x76:
                if(b[0]!=0){link.finish("Календарь занят или недоступен • код "+(b[0]&255));return;}
                if(phase==0)request(0x70,(byte)0);
                else if(add!=null)request(0x71,add);
                else request(0x74,(byte)remove.uid);
                break;
            case 0x70:
                if(b.length>=15&&(Event.little(b).getInt()!=0||b[5]!=0||b[9]!=0)){
                    Event e=new Event(b);
                    entries.put(e.uid,e);
                }
                if(entries.size()<count&&++index<=max)request(0x70,(byte)index);
                else request(0x77,new byte[4]);
                break;
            case 0x71:
                require(b.length>=2&&b[1]==0);
                byte[] copy=add.clone();copy[4]=b[0];
                expected=new Event(copy);
                request(0x77,new byte[4]);break;
            case 0x74:
                require(b[0]==0);request(0x77,new byte[4]);break;
            case 0x77:
                if(error!=null){link.finish(error);return;}
                if(phase==0)readDone();
                else{modified=true;phase=0;request(0x73);}
                break;
            default:require(false);
        }
    }
    void readDone(){
        require(entries.size()==count);
        if(!modified&&(add!=null||remove!=null)){
            if(remove!=null&&!remove.matches(entries.get(remove.uid))){
                link.finish("Список изменился. Прочитайте календарь заново");return;
            }
            if(add!=null){
                if(count>=max){link.finish("Память календаря заполнена");return;}
                if(Math.abs(drift)>60){link.finish("Сначала синхронизируйте часы розетки");return;}
                if(new Event(add).epoch<=Instant.now().getEpochSecond()){
                    link.finish("Выбранное время уже прошло");return;
                }
            }
            phase=1;request(0x76,(byte)1,(byte)0,(byte)0,(byte)0);return;
        }
        if((expected!=null&&!expected.matches(entries.get(expected.uid)))||
           (remove!=null&&entries.containsKey(remove.uid))||(sync&&Math.abs(drift)>60)){
            link.finish("Изменение не подтверждено. Прочитайте календарь снова");return;
        }
        verified=true;
        link.finish((modified?"Изменение подтверждено • ":"")+"Календарь "+count+" из "+max+" • часы "+drift+" с");
    }
}
