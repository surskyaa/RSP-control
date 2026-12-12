package ru.rsp.control;
import java.time.*;
import java.util.function.Consumer;

// Transport double for exercising the calendar state machine without Android.
class Session {
    Consumer<String> status=s->{};
    int command;
    String result;
    void finish(String msg){result=msg;}
    void write(int cmd,byte[] payload){command=cmd;}
}
class CalendarTest {
    static void reply(CalendarJob job,int op,byte... payload){
        assert job.link.command==op;
        byte[] response=new byte[4+payload.length];
        response[0]=85;response[2]=(byte)op;response[response.length-1]=(byte)170;
        System.arraycopy(payload,0,response,3,payload.length);
        job.accept(op,response);
    }
    static void read(CalendarJob job,byte[] saved){
        reply(job,0x73,new byte[]{1,10,(byte)(saved==null?0:1)});
        reply(job,0x6f,Event.little(new byte[8]).putInt((int)Instant.now().getEpochSecond()).array());
        if(saved!=null){
            reply(job,0x76,(byte)0);
            reply(job,0x70,saved);
            reply(job,0x77,(byte)0);
        }
    }
    public static void main(String[] args){
        byte[] payload=Event.build(ZonedDateTime.now().plusHours(1),5,3);
        CalendarJob add=new CalendarJob(payload,null,false);
        add.start(new Session());
        read(add,null);
        reply(add,0x76,(byte)0);
        reply(add,0x71,(byte)0,(byte)0);
        reply(add,0x77,(byte)0);
        assert !add.verified;
        read(add,payload);
        assert add.verified;
        CalendarJob delete=new CalendarJob(null,new Event(payload),false);
        delete.start(new Session());
        read(delete,payload);
        reply(delete,0x76,(byte)0);
        reply(delete,0x74,(byte)0);
        reply(delete,0x77,(byte)0);
        read(delete,null);
        assert delete.verified;
        CalendarJob bad=new CalendarJob(payload,null,false);
        bad.start(new Session());
        reply(bad,0x73,(byte)0);
        assert !bad.verified&&bad.link.result!=null&&bad.link.command==0x73;
        System.out.println("Calendar OK");
    }
}
