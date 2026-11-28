package com.hud.cameradiscovery;
import android.media.*;
import java.io.*;
import java.nio.*;
import java.util.function.Consumer;
import androidx.media3.common.Format;
import androidx.media3.decoder.DecoderInputBuffer;
import androidx.media3.common.util.UnstableApi;

@UnstableApi
final class SmoothRecorder {
 final Consumer<String> log;
 File file; MediaMuxer mux; int track, count; long first,last; boolean failed;
 SmoothRecorder(Consumer<String> l){log=l;}
 synchronized boolean active(){return file!=null;}
 synchronized void start(File f){file=f;count=0;first=0;last=-1;failed=false;log.accept("Waiting for Media3 keyframe");}
 synchronized void sample(Format format,DecoderInputBuffer b){
 if(file==null||failed||format==null||b.data==null||b.isDecodeOnly()||b.isEncrypted())return;
 try{
 if(mux==null){
 if(!b.isKeyFrame())return;
 if(!"video/avc".equals(format.sampleMimeType)||format.initializationData.isEmpty())throw new IOException("Missing AVC format");
 MediaFormat mf=MediaFormat.createVideoFormat("video/avc",format.width,format.height);
 for(int i=0;i<format.initializationData.size();i++)mf.setByteBuffer("csd-"+i,ByteBuffer.wrap(format.initializationData.get(i)));
 mux=new MediaMuxer(file.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);track=mux.addTrack(mf);mux.start();first=b.timeUs;
 log.accept("Media3 recording started: "+format.width+" x "+format.height);
 }
 ByteBuffer data=b.data.duplicate();if(!data.hasRemaining())return;
 long pts=b.timeUs-first;if(pts<0||pts<=last){log.accept("Skipped non-increasing sample timestamp");return;}
 MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();info.set(data.position(),data.remaining(),pts,b.isKeyFrame()?MediaCodec.BUFFER_FLAG_KEY_FRAME:0);
 mux.writeSampleData(track,data,info);last=pts;count++;
 if(count%100==0)log.accept("Recorded samples="+count+"; media seconds="+last/1000000.0+"; average FPS="+(count*1000000.0/Math.max(1,last)));
 }catch(Exception e){failed=true;log.accept("Recording error: "+e);}
 }
 synchronized void stop(){
 if(file==null)return;boolean ok=false;
 try{if(mux!=null&&count>0){mux.stop();ok=!failed;}}catch(Exception e){log.accept("MP4 finalization error: "+e);}
 finally{try{if(mux!=null)mux.release();}catch(Exception ignored){}mux=null;}
 if(ok)log.accept("MP4 SAVED: "+file.getName()+"; samples="+count+"; duration="+last/1000000.0+" s; bytes="+file.length()+"; average FPS="+(count*1000000.0/Math.max(1,last)));
 else{file.delete();log.accept("No valid recording saved");}file=null;
 }
}
