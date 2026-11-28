package com.hud.cameradiscovery;
import android.net.Network;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.util.function.Consumer;
import java.nio.charset.StandardCharsets;

final class PtpProbe {
 static void send(OutputStream out,int type,byte[] payload)throws IOException{
 ByteBuffer b=ByteBuffer.allocate(8+payload.length).order(ByteOrder.LITTLE_ENDIAN);b.putInt(b.capacity()).putInt(type).put(payload);out.write(b.array());out.flush();
 }
 static ByteBuffer packet(DataInputStream in)throws IOException{
 int len=Integer.reverseBytes(in.readInt());if(len<8||len>1048576)throw new IOException("Invalid PTP/IP packet length "+len);
 byte[] b=new byte[len-4];in.readFully(b);return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
 }
 static String str(ByteBuffer b){int n=b.get()&255;if(n==0)return "";byte[] a=new byte[n*2];b.get(a);return new String(a,0,a.length-2,StandardCharsets.UTF_16LE);}
 static void array(ByteBuffer b,String label,Consumer<String> log){int n=b.getInt();if(n<0||n>4096||n>b.remaining()/2)throw new IllegalArgumentException("Invalid capability array");StringBuilder s=new StringBuilder(label+": ");for(int i=0;i<n;i++)s.append(String.format("%04X ",b.getShort()&65535));log.accept(s.toString());}
 static void run(Network network,Consumer<String> log){
 try(Socket sock=network.getSocketFactory().createSocket()){
 sock.connect(new InetSocketAddress("192.168.1.1",15740),2000);sock.setSoTimeout(3000);
 DataInputStream in=new DataInputStream(sock.getInputStream());OutputStream out=sock.getOutputStream();
 byte[] name="HUD Discovery\u0000".getBytes(StandardCharsets.UTF_16LE);
 ByteBuffer init=ByteBuffer.allocate(16+name.length+4).order(ByteOrder.LITTLE_ENDIAN);java.util.UUID id=java.util.UUID.randomUUID();init.putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).put(name).putInt(0x00010000);
 send(out,1,init.array());ByteBuffer ack=packet(in);int type=ack.getInt();log.accept("PTP/IP handshake packet type="+type);
 if(type!=2){log.accept("PTP/IP command connection not confirmed; stopping.");return;}
 int connection=ack.getInt();log.accept("PTP/IP command connection confirmed; connection="+connection);
 try(Socket event=network.getSocketFactory().createSocket()){
 event.connect(new InetSocketAddress("192.168.1.1",15740),2000);event.setSoTimeout(3000);
 send(event.getOutputStream(),3,ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(connection).array());
 ByteBuffer ev=packet(new DataInputStream(event.getInputStream()));if(ev.getInt()!=4){log.accept("Event handshake not accepted; stopping.");return;}
 log.accept("Event connection confirmed. Querying GetDeviceInfo only (0x1001).");
 send(out,6,ByteBuffer.allocate(10).order(ByteOrder.LITTLE_ENDIAN).putInt(1).putShort((short)0x1001).putInt(0).array());
 ByteArrayOutputStream data=new ByteArrayOutputStream();boolean ok=false;
 for(int i=0;i<32;i++){ByteBuffer p=packet(in);int t=p.getInt();if(t==7){int code=p.getShort()&65535;log.accept(String.format("GetDeviceInfo response: 0x%04X",code));ok=code==0x2001;break;}if(t==10||t==12){p.getInt();byte[] chunk=new byte[p.remaining()];p.get(chunk);if(data.size()+chunk.length>1048576)throw new IOException("Device info too large");data.write(chunk);}else if(t!=9){log.accept("Unexpected packet type "+t);return;}}
 if(!ok||data.size()==0){log.accept("No successful DeviceInfo dataset.");return;}
 ByteBuffer b=ByteBuffer.wrap(data.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
 log.accept("PTP standard version: "+(b.getShort()&65535));log.accept("Vendor extension ID: "+Integer.toUnsignedString(b.getInt()));log.accept("Vendor extension version: "+(b.getShort()&65535));log.accept("Vendor description: "+str(b));b.getShort();
 array(b,"Supported operations",log);array(b,"Supported events",log);array(b,"Supported device properties",log);array(b,"Capture formats",log);array(b,"Image formats",log);
 log.accept("Manufacturer: "+str(b));log.accept("Model: "+str(b));log.accept("Device version: "+str(b));log.accept("DeviceInfo complete. No settings changed.");
 }
 }catch(Exception e){log.accept("PTP/IP probe stopped: "+e);log.accept("Protocol or capabilities may remain unconfirmed. No further commands attempted.");}
 }
}
