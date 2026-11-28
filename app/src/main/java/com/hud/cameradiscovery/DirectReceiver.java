package com.hud.cameradiscovery;
import android.net.Network;
import android.media.*;
import android.view.Surface;
import android.os.SystemClock;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.util.*;
import java.util.function.Consumer;

final class DirectReceiver implements Runnable {
 final Network network; final Surface surface; final Consumer<String> log; final Runnable finished;
 File recordingFile; MediaMuxer muxer; int trackIndex=-1, samples=0; long recordStart=-1,lastPts=-1; boolean recordFailed=false;
 void record(byte[] data,long ts,boolean idr)throws Exception{
 if(muxer==null){if(!idr)return;MediaFormat format=MediaFormat.createVideoFormat("video/avc",720,400);format.setByteBuffer("csd-0",ByteBuffer.wrap(annex(sps)));format.setByteBuffer("csd-1",ByteBuffer.wrap(annex(pps)));muxer=new MediaMuxer(recordingFile.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);trackIndex=muxer.addTrack(format);muxer.start();recordStart=ts;log("RECORDING STARTED: "+recordingFile.getName());}
 long pts=((ts-recordStart)&0xffffffffL)*1000000L/90000L;
 if(pts<=lastPts){log("Non-increasing RTP timestamp; sample skipped");return;}
 MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();info.set(0,data.length,pts,idr?MediaCodec.BUFFER_FLAG_KEY_FRAME:0);muxer.writeSampleData(trackIndex,ByteBuffer.wrap(data),info);lastPts=pts;samples++;
 }
 void finishRecording(){if(recordingFile==null)return;boolean ok=false;try{if(muxer!=null&&samples>0){muxer.stop();ok=true;}}catch(Exception e){log("MP4 finalization error: "+e);}finally{try{if(muxer!=null)muxer.release();}catch(Exception ignored){}}
 if(ok&&!recordFailed){log("MP4 SAVED: "+recordingFile.getName()+"; samples="+samples+"; duration="+(lastPts/1000000.0)+" s; bytes="+recordingFile.length());}else{recordingFile.delete();log("Recording failed or empty; incomplete file removed.");}}
 volatile boolean running=true; volatile Socket socket;
 DataInputStream in; OutputStream out; MediaCodec codec;
 int cseq=0, channel=0, lastSeq=-1; String session="";
 final String url="rtsp://192.168.1.1/H264";
 byte[] sps,pps; ByteArrayOutputStream au=new ByteArrayOutputStream();
 long timestamp=-1, firstTimestamp=-1, started, lastReport; int packets,frames,dropped; boolean damaged=false,fragment=false,key=false,waitingKey=true;
 DirectReceiver(Network n,Surface s,Consumer<String> l,Runnable f){network=n;surface=s;log=l;finished=f;}
 void log(String message){log.accept(message);}
 void stop(){running=false;try{if(socket!=null)socket.close();}catch(Exception ignored){}}
 String line() throws IOException {ByteArrayOutputStream b=new ByteArrayOutputStream();int c;while((c=in.read())!=-1){if(c==10)break;if(c!=13)b.write(c);if(b.size()>16384)throw new IOException("Header too long");}if(c==-1)throw new EOFException();return b.toString("US-ASCII");}
 Map<String,String> response(String method,String uri,String extra)throws IOException{
 String req=method+" "+uri+" RTSP/1.0\r\nCSeq: "+(++cseq)+"\r\nUser-Agent: HUD-Direct/1.1.2\r\n"+(session.isEmpty()?"":"Session: "+session+"\r\n")+extra+"\r\n";
 out.write(req.getBytes("US-ASCII"));out.flush();
 String status=line();while(status.isEmpty())status=line();log(method+": "+status);
 if(!status.startsWith("RTSP/1.0 200"))throw new IOException(status);
 Map<String,String> h=new HashMap<>();String l;while(!(l=line()).isEmpty()){int p=l.indexOf(':');if(p>0)h.put(l.substring(0,p).toLowerCase(Locale.US),l.substring(p+1).trim());}
 int len=Integer.parseInt(h.getOrDefault("content-length","0"));if(len<0||len>65536)throw new IOException("Invalid SDP length");byte[] b=new byte[len];in.readFully(b);h.put("body",new String(b,"US-ASCII"));return h;
 }
 public void run(){started=SystemClock.elapsedRealtime();try{
 socket=network.getSocketFactory().createSocket();if(!running)return;socket.connect(new InetSocketAddress("192.168.1.1",554),3000);socket.setSoTimeout(8000);socket.setTcpNoDelay(true);
 in=new DataInputStream(new BufferedInputStream(socket.getInputStream(),32768));out=socket.getOutputStream();
 Map<String,String> d=response("DESCRIBE",url,"Accept: application/sdp\r\n");String sdp=d.get("body");
 java.util.regex.Matcher m=java.util.regex.Pattern.compile("sprop-parameter-sets=([^,;\\s]+),([^;\\s]+)").matcher(sdp);
 if(!m.find())throw new IOException("Missing H264 parameter sets");sps=android.util.Base64.decode(m.group(1),0);pps=android.util.Base64.decode(m.group(2),0);
 String base=d.getOrDefault("content-base",url+"/");String track="track1";
 for(String l:sdp.split("\\r?\\n"))if(l.startsWith("a=control:")&&!l.equals("a=control:*"))track=l.substring(10).trim();
 String trackUrl=track.startsWith("rtsp://")?track:(base.endsWith("/")?base:base+"/")+track;
 Map<String,String> setup=response("SETUP",trackUrl,"Transport: RTP/AVP/TCP;unicast;interleaved=0-1\r\n");
 session=setup.getOrDefault("session","").split(";")[0];if(session.isEmpty())throw new IOException("Missing RTSP session");
 String transport=setup.getOrDefault("transport","");m=java.util.regex.Pattern.compile("interleaved=(\\d+)-(\\d+)").matcher(transport);if(!m.find())throw new IOException("No interleaved TCP transport");channel=Integer.parseInt(m.group(1));
 MediaFormat fmt=MediaFormat.createVideoFormat("video/avc",720,400);fmt.setByteBuffer("csd-0",ByteBuffer.wrap(annex(sps)));fmt.setByteBuffer("csd-1",ByteBuffer.wrap(annex(pps)));
 if(recordingFile==null){codec=MediaCodec.createDecoderByType("video/avc");if(android.os.Build.VERSION.SDK_INT>=30){try{if(codec.getCodecInfo().getCapabilitiesForType("video/avc").isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_LowLatency)){fmt.setInteger(MediaFormat.KEY_LOW_LATENCY,1);log("Decoder low-latency feature enabled");}}catch(Exception ignored){}}
 log("Decoder: "+codec.getName());codec.configure(fmt,surface,null,0);codec.start();}
 response("PLAY",url,"Range: npt=0.000-\r\n");log("Direct RTP TCP started");lastReport=SystemClock.elapsedRealtime();
 while(running){int b=in.read();if(b<0)throw new EOFException();if(b!=36){if(b==13||b==10)continue;throw new IOException("Unexpected RTSP stream byte "+b);}int ch=in.readUnsignedByte(),len=in.readUnsignedShort();byte[] p=new byte[len];in.readFully(p);if(ch==channel)rtp(p);drain();long now=SystemClock.elapsedRealtime();if(now-lastReport>=5000){log("Direct: packets="+packets+" rendered="+frames+" dropped AU="+dropped+" recorded samples="+samples);lastReport=now;}}
 }catch(Exception e){if(running){log("Direct error: "+e);if(recordingFile!=null)log("Recording interrupted; attempting to save received samples.");}}finally{running=false;finishRecording();try{if(codec!=null)codec.release();}catch(Exception ignored){}try{if(socket!=null)socket.close();}catch(Exception ignored){}finished.run();}}
 static byte[] annex(byte[] b){byte[] a=new byte[b.length+4];a[3]=1;System.arraycopy(b,0,a,4,b.length);return a;}
 void nal(byte[] p,int off,int len){if(len<=0)return;int type=p[off]&31;if(type==5)key=true;au.write(0);au.write(0);au.write(0);au.write(1);au.write(p,off,len);}
 void rtp(byte[] p)throws Exception{
 if(p.length<12||(p[0]&192)!=128||(p[1]&127)!=96)return;packets++;
 int seq=((p[2]&255)<<8)|(p[3]&255);long ts=((p[4]&255L)<<24)|((p[5]&255L)<<16)|((p[6]&255L)<<8)|(p[7]&255L);
 boolean gap=lastSeq>=0&&seq!=((lastSeq+1)&65535);lastSeq=seq;
 if(ts!=timestamp){if(au.size()>0){dropped++;waitingKey=true;}au.reset();timestamp=ts;damaged=false;fragment=false;key=false;}
 if(gap){damaged=true;waitingKey=true;}
 int off=12+4*(p[0]&15),end=p.length;if((p[0]&32)!=0)end-=p[p.length-1]&255;
 if((p[0]&16)!=0){if(off+4>end){damaged=true;return;}off+=4+4*(((p[off+2]&255)<<8)|(p[off+3]&255));}
 if(off>=end){damaged=true;return;}int type=p[off]&31;
 if(type>=1&&type<=23){if(fragment)damaged=true;nal(p,off,end-off);}
 else if(type==24){int i=off+1;while(i+2<=end){int n=((p[i]&255)<<8)|(p[i+1]&255);i+=2;if(n==0||i+n>end){damaged=true;break;}nal(p,i,n);i+=n;}if(i!=end)damaged=true;}
 else if(type==28&&off+2<end){int h=p[off+1]&255;if((h&128)!=0){if(fragment)damaged=true;fragment=true;int nt=h&31;if(nt==5)key=true;au.write(0);au.write(0);au.write(0);au.write(1);au.write((p[off]&224)|nt);}else if(!fragment)damaged=true;if(fragment)au.write(p,off+2,end-off-2);if((h&64)!=0)fragment=false;}
 else damaged=true;
 if(au.size()>2000000){au.reset();damaged=true;}
 if((p[1]&128)!=0){if(!damaged&&!fragment&&au.size()>0&&(!waitingKey||key)){byte[] data=au.toByteArray();if(recordingFile!=null){try{record(data,ts,key);waitingKey=false;}catch(Exception e){recordFailed=true;throw e;}au.reset();fragment=false;key=false;damaged=false;return;}drain();int idx=codec.dequeueInputBuffer(0);if(idx>=0){ByteBuffer buf=codec.getInputBuffer(idx);buf.clear();if(buf.remaining()>=data.length){buf.put(data);if(firstTimestamp<0)firstTimestamp=ts;long pts=((ts-firstTimestamp)&0xffffffffL)*1000000L/90000L;codec.queueInputBuffer(idx,0,data.length,pts,0);waitingKey=false;}else{codec.queueInputBuffer(idx,0,0,0,0);dropped++;waitingKey=true;}}else{dropped++;waitingKey=true;}}else{dropped++;waitingKey=true;}au.reset();fragment=false;key=false;damaged=false;}
 }
 void drain(){if(codec==null)return;MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();for(int i=0;i<16;i++){int idx=codec.dequeueOutputBuffer(info,0);if(idx==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){log("Direct output: "+codec.getOutputFormat());continue;}if(idx<0)break;boolean render=info.size>0;codec.releaseOutputBuffer(idx,render);if(render&&++frames==1)log("DIRECT FIRST FRAME; startup="+(SystemClock.elapsedRealtime()-started)+" ms");}}
}
