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
        System.out.println("Protocol OK");
    }
}
