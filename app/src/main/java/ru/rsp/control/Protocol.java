package ru.rsp.control;

final class Protocol {
    static final int AUTH=255, ON=3, OFF=4, STATE=6;
    static byte[] request(int seq,int op,byte[] id) {
        byte[] frame=new byte[op==AUTH?12:4];
        frame[0]=0x55;
        frame[1]=(byte)seq;
        frame[2]=(byte)op;
        if(op==AUTH) System.arraycopy(id,0,frame,3,8);
        frame[frame.length-1]=(byte)0xaa;
        return frame;
    }
    static boolean response(byte[] b,int seq,int op) {
        if(b.length!=(op==STATE?20:5)||b[0]!=85||b[1]!=(byte)seq||
           b[2]!=(byte)op||b[b.length-1]!=(byte)170)
            throw new IllegalArgumentException("Некорректный ответ розетки");
        if(op==STATE) return b[11]!=0;
        return op==AUTH?b[3]!=0:b[3]==1;
    }
}
