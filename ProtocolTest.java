package ru.rsp.control;
import static ru.rsp.control.Protocol.*;
import java.util.HexFormat;
class ProtocolTest {
    static byte[] hex(String s){return HexFormat.of().parseHex(s);}
    static void reject(String s,int seq,int op){
        try{response(hex(s),seq,op);throw new AssertionError();}
        catch(IllegalArgumentException expected){}
    }
    public static void main(String[] args){
        byte[] key=hex("b62c27b3b8ac5aef");
        assert HexFormat.of().formatHex(request(0,AUTH,key)).equals("5500ffb62c27b3b8ac5aefaa");
        assert response(hex("5500ff01aa"),0,AUTH);
        assert !response(hex("5500ff00aa"),0,AUTH);
        for(int op:new int[]{ON,OFF}){
            String cmd=op==ON?"03":"04";
            assert HexFormat.of().formatHex(request(1,op,key)).equals("5501"+cmd+"aa");
            assert response(hex("5501"+cmd+"01aa"),1,op);
            assert !response(hex("5501"+cmd+"00aa"),1,op);
        }
        assert HexFormat.of().formatHex(request(2,STATE,key)).equals("550206aa");
        byte[] b=hex("550206"+"00".repeat(16)+"aa");
        assert !response(b,2,STATE);
        b[11]=2;
        assert response(b,2,STATE);
        reject("550206aa",2,STATE);
        reject("55010301aa",2,ON);
        reject("55010301aa",1,OFF);
        reject("5501030100",1,ON);
        java.time.ZonedDateTime monday=java.time.ZonedDateTime.parse("2026-12-14T07:00:00+03:00");
        assert Week.next(0,monday)==0;
        assert Week.next(2048+480,monday)==monday.plusHours(1).toInstant().toEpochMilli();
        assert Week.next(2048+420,monday)==monday.plusWeeks(1).toInstant().toEpochMilli();
        assert Week.next((2048<<6),monday)==monday.plusDays(6).withHour(0).toInstant().toEpochMilli();
        assert Week.next((127<<11),monday)==monday.plusDays(1).withHour(0).toInstant().toEpochMilli();
        java.time.ZonedDateTime early=monday.withHour(1);
        Event ev=new Event(Event.build(early,1,ON));
        assert ev.enabled&&ev.type==2&&ev.mask==64&&ev.action==ON&&ev.epoch==early.toEpochSecond();
        assert new Event(Event.build(monday,127,OFF)).type==1;
        assert new Event(Event.build(monday,0,OFF)).type==0;
        for(int i=1;i<=127;i++)assert Event.rotate(Event.rotate(i,-1),1)==i;
        System.out.println("Protocol OK");
    }
}
