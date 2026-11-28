package com.hud.cameradiscovery;
import android.app.*;
import android.os.*;
import android.content.*;
import android.net.*;
import android.graphics.Color;
import android.widget.*;
import android.view.*;
import java.net.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

@androidx.media3.common.util.UnstableApi
public class MainActivity extends Activity {
 androidx.media3.exoplayer.ExoPlayer player;
 androidx.media3.ui.PlayerView preview;
 CheckBox tcp;
 Spinner profile;
 DirectReceiver direct;
 SmoothRecorder recorder=new SmoothRecorder(this::log);
 boolean liveMedia3=false;
 Button recordButton, savedButton;
 boolean recordingFinalizing=false;
 SurfaceView directView;
 android.widget.FrameLayout videoFrame;
 long startedAt;
 int bufferingCount;
 Button play;
 String streamPath="/H264";
 Button hd;
 boolean probing=false;
 Network cameraNetwork() {
 ConnectivityManager cm=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
 for(Network n:cm.getAllNetworks()){
 NetworkCapabilities c=cm.getNetworkCapabilities(n); LinkProperties lp=cm.getLinkProperties(n);
 if(c==null||lp==null||!c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)||c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))continue;
 for(LinkAddress a:lp.getLinkAddresses())if(a.getAddress().getHostAddress().startsWith("192.168.1."))return n;
 }return null;
 }
 void stopVideo(){recorder.stop();liveMedia3=false;if(recordButton!=null)recordButton.setText("START RECORDING");if(direct!=null&&direct.recordingFile!=null){direct.stop();recordingFinalizing=true;recordButton.setText("FINALIZING MP4...");recordButton.setEnabled(false);return;}if(direct!=null){direct.stop();direct=null;}if(directView!=null)directView.setVisibility(View.GONE);if(preview!=null)preview.setVisibility(View.VISIBLE);if(player!=null){preview.setPlayer(null);player.release();player=null;}if(play!=null)play.setText("START STREAM");if(profile!=null)profile.setEnabled(true);if(tcp!=null)tcp.setEnabled(true);}
 void startVideo(){if(probing)return;preview.setUseController(false);if(recordingFinalizing||direct!=null&&direct.recordingFile!=null)return;
 Network n=cameraNetwork();if(n==null){log("Connect to AKASO Wi-Fi (192.168.1.x, no internet) first.");return;}
 stopVideo();
 try{
 int mode=profile.getSelectedItemPosition();
 if(mode==3){if(!streamPath.equals("/H264")){log("Direct mode supports only original H264 path");return;}startDirect(n);return;}
 startedAt=SystemClock.elapsedRealtime();bufferingCount=0;
 androidx.media3.exoplayer.ExoPlayer.Builder builder=new androidx.media3.exoplayer.ExoPlayer.Builder(this,new androidx.media3.exoplayer.DefaultRenderersFactory(this){
 @Override protected void buildVideoRenderers(Context context,int extensionRendererMode,androidx.media3.exoplayer.mediacodec.MediaCodecSelector selector,boolean fallback,Handler handler,androidx.media3.exoplayer.video.VideoRendererEventListener listener,long joining,ArrayList<androidx.media3.exoplayer.Renderer> out){
 out.add(new androidx.media3.exoplayer.video.MediaCodecVideoRenderer(context,selector,joining,fallback,handler,listener,50){
 androidx.media3.common.Format inputFormat;
 @Override protected androidx.media3.exoplayer.DecoderReuseEvaluation onInputFormatChanged(androidx.media3.exoplayer.FormatHolder holder) throws androidx.media3.exoplayer.ExoPlaybackException {
 inputFormat=holder.format;if(inputFormat!=null)log("Stream format: "+inputFormat.width+" x "+inputFormat.height+"; advertised FPS="+inputFormat.frameRate+"; codec="+inputFormat.codecs);return super.onInputFormatChanged(holder);
 }
 @Override protected void onQueueInputBuffer(androidx.media3.decoder.DecoderInputBuffer buffer) throws androidx.media3.exoplayer.ExoPlaybackException {recorder.sample(inputFormat,buffer);super.onQueueInputBuffer(buffer);}
 });
 }
 });
 if(mode!=0){
 int min=mode==1?500:150, max=mode==1?1500:500, initial=mode==1?200:50, rebuffer=mode==1?400:100;
 builder.setLoadControl(new androidx.media3.exoplayer.DefaultLoadControl.Builder().setBufferDurationsMs(min,max,initial,rebuffer).setPrioritizeTimeOverSizeThresholds(true).build());
 log("Requested buffers ms: min="+min+" max="+max+" start="+initial+" rebuffer="+rebuffer);
 }
 log("Profile: "+profile.getSelectedItem());
 player=builder.build();liveMedia3=true;
 preview.setPlayer(player);
 player.addListener(new androidx.media3.common.Player.Listener(){
 @Override public void onPlaybackStateChanged(int state){if(state==2)bufferingCount++;log("Playback state: "+state+(state==3?" READY":state==2?" BUFFERING":"")+"; buffering events="+bufferingCount);}
 @Override public void onVideoSizeChanged(androidx.media3.common.VideoSize size){log("Decoded video: "+size.width+" x "+size.height);}
 @Override public void onRenderedFirstFrame(){log("FIRST VIDEO FRAME RENDERED; startup="+(SystemClock.elapsedRealtime()-startedAt)+" ms (not end-to-end latency)");}
 @Override public void onPlayerError(androidx.media3.common.PlaybackException e){recorder.stop();recordButton.setText("START RECORDING");log("Playback error: "+e.getErrorCodeName()+" "+e.getMessage());Throwable t=e.getCause();while(t!=null){log(t.toString());t=t.getCause();}}
 });
 androidx.media3.exoplayer.rtsp.RtspMediaSource source=new androidx.media3.exoplayer.rtsp.RtspMediaSource.Factory().setSocketFactory(n.getSocketFactory()).setForceUseRtpTcp(tcp.isChecked()).setTimeoutMs(8000).createMediaSource(androidx.media3.common.MediaItem.fromUri("rtsp://192.168.1.1"+streamPath));
 profile.setEnabled(false);tcp.setEnabled(false);player.setMediaSource(source);player.prepare();player.play();play.setText("STOP STREAM");log("Starting RTSP "+streamPath+"; forced TCP="+tcp.isChecked());
 }catch(Exception e){log("Start failed: "+e);stopVideo();}
 }
 void startDirect(Network n){
 preview.setVisibility(View.GONE);directView.setVisibility(View.VISIBLE);
 profile.setEnabled(false);tcp.setEnabled(false);play.setText("STOP STREAM");
 log("Direct RTP mode: TCP, no Media3 playback buffer");
 if(directView.getHolder().getSurface().isValid())launchDirect(n);
 else directView.getHolder().addCallback(new SurfaceHolder.Callback(){
 public void surfaceCreated(SurfaceHolder h){h.removeCallback(this);if(!profile.isEnabled()&&profile.getSelectedItemPosition()==3&&direct==null)launchDirect(n);}
 public void surfaceChanged(SurfaceHolder h,int f,int w,int height){}
 public void surfaceDestroyed(SurfaceHolder h){}
 });
 }
 void launchDirect(Network n){
 final DirectReceiver[] ref=new DirectReceiver[1];
 ref[0]=new DirectReceiver(n,directView.getHolder().getSurface(),this::log,()->runOnUiThread(()->{if(direct==ref[0])stopVideo();}));
 direct=ref[0];new Thread(direct,"direct-rtp").start();
 }
 void startRecording(){
 if(recorder.active()){recorder.stop();recordButton.setText("START RECORDING");return;}
 if(!liveMedia3){stopVideo();profile.setSelection(0);tcp.setChecked(false);startVideo();}
 if(!liveMedia3){log("Start Smooth live stream first.");return;}
 File dir=new File(getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES),"AKASO");if(!dir.exists()&&!dir.mkdirs()){log("Cannot create recording directory");return;}
 File file=new File(dir,"AKASO_"+new java.text.SimpleDateFormat("yyyyMMdd_HHmmss_SSS",java.util.Locale.US).format(new Date())+".mp4");
 recorder.start(file);recordButton.setText("STOP RECORDING");log("Media3 single-stream preview + recording");
 }
 void showSaved(){
 if(recordingFinalizing||recorder.active()||direct!=null&&direct.recordingFile!=null){log("Stop recording before opening saved videos.");return;}
 stopVideo();File dir=new File(getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES),"AKASO");File[] files=dir.listFiles((d,name)->name.endsWith(".mp4"));if(files==null||files.length==0){log("No saved recordings.");return;}
 Arrays.sort(files,(a,b)->Long.compare(b.lastModified(),a.lastModified()));String[] names=new String[files.length];long total=0;for(int i=0;i<files.length;i++){total+=files[i].length();names[i]=files[i].getName()+"\n"+String.format(Locale.US,"%.2f MB",files[i].length()/1000000.0);}
 new AlertDialog.Builder(this).setTitle(String.format(Locale.US,"%d videos • %.2f MB",files.length,total/1000000.0)).setItems(names,(dialog,index)->videoActions(files[index])).setNegativeButton("Close",null).show();
 }
 void videoActions(File file){
 new AlertDialog.Builder(this).setTitle(file.getName()).setItems(new String[]{"Play video","Share / Save to Google Drive","Delete video"},(d,i)->{
 if(i==0)playSaved(file);
 else if(i==1){try{
 Uri uri=androidx.core.content.FileProvider.getUriForFile(this,getPackageName()+".videos",file);
 Intent send=new Intent(Intent.ACTION_SEND);send.setType("video/mp4");send.putExtra(Intent.EXTRA_STREAM,uri);send.setClipData(ClipData.newUri(getContentResolver(),file.getName(),uri));send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(Intent.createChooser(send,"Share recording"));
 }catch(Exception e){log("Share error: "+e);}}
 else new AlertDialog.Builder(this).setTitle("Delete recording?").setMessage(file.getName()+"\nThis permanently deletes the local copy.").setNegativeButton("Cancel",null).setPositiveButton("Delete",(a,b)->{if(file.delete())log("Deleted: "+file.getName());else log("Delete failed");showSaved();}).show();
 }).setNegativeButton("Back",(d,i)->showSaved()).show();
 }
 void playSaved(File file){try{stopVideo();player=new androidx.media3.exoplayer.ExoPlayer.Builder(this).build();preview.setUseController(true);preview.setPlayer(player);player.setMediaItem(androidx.media3.common.MediaItem.fromUri(Uri.fromFile(file)));player.prepare();player.play();profile.setEnabled(false);tcp.setEnabled(false);play.setText("STOP PLAYBACK");log("Playing saved MP4: "+file.getName());}catch(Exception e){log("Saved playback error: "+e);stopVideo();}}
 @Override protected void onStop(){stopVideo();super.onStop();}
 TextView output; Button scan; EditText address; StringBuilder report=new StringBuilder();
 void log(String s){runOnUiThread(()->{report.append(s).append("\n");output.setText(report.toString());});}
 @Override public void onCreate(Bundle b){super.onCreate(b);
 LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(20,40,20,20);root.setOnApplyWindowInsetsListener((v,insets)->{v.setPadding(20+insets.getSystemWindowInsetLeft(),20+insets.getSystemWindowInsetTop(),20+insets.getSystemWindowInsetRight(),20+insets.getSystemWindowInsetBottom());return insets;});root.setBackgroundColor(0xff08141e);
 TextView title=new TextView(this);title.setText("HUD CAMERA DISCOVERY V1.4.1");title.setTextColor(0xff00e5ff);title.setTextSize(22);root.addView(title);
 TextView hint=new TextView(this);hint.setText("Connect to your camera Wi-Fi first. Close its companion app. Scan only your own camera.");root.addView(hint);
 address=new EditText(this);address.setSingleLine(true);address.setHint("Camera IP override (optional)");root.addView(address);
 preview=new androidx.media3.ui.PlayerView(this);preview.setUseController(false);videoFrame=new FrameLayout(this);root.addView(videoFrame,new LinearLayout.LayoutParams(-1,(int)(140*getResources().getDisplayMetrics().density)));videoFrame.addView(preview,new FrameLayout.LayoutParams(-1,-1));directView=new SurfaceView(this);videoFrame.addView(directView,new FrameLayout.LayoutParams(-1,-1));directView.setVisibility(View.GONE);
 profile=new Spinner(this);
 ArrayAdapter<String> profiles=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,new String[]{"Smooth (original)","Low latency","Ultra-low latency (experimental)","Direct RTP (experimental)"});
 profiles.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);profile.setAdapter(profiles);root.addView(profile);
 tcp=new CheckBox(this);tcp.setText("Force RTP over TCP");tcp.setChecked(false);root.addView(tcp);
 play=new Button(this);play.setText("START STREAM");root.addView(play);play.setOnClickListener(v->{if(!profile.isEnabled())stopVideo();else startVideo();});
 recordButton=new Button(this);recordButton.setText("START RECORDING");root.addView(recordButton);recordButton.setOnClickListener(v->startRecording());
 savedButton=new Button(this);savedButton.setText("SAVED VIDEOS");root.addView(savedButton);savedButton.setOnClickListener(v->showSaved());
 scan=new Button(this);scan.setText("SCAN CAMERA");root.addView(scan);
 hd=new Button(this);hd.setText("HD STREAM INVESTIGATION");root.addView(hd);hd.setOnClickListener(v->hdMenu());
 Button copy=new Button(this);copy.setText("COPY DIAGNOSTICS");root.addView(copy);
 output=new TextView(this);output.setTextColor(0xffb5f4ff);output.setTextIsSelectable(true);ScrollView scroll=new ScrollView(this);scroll.addView(output);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
 copy.setOnClickListener(v->{((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Camera diagnostics",report.toString()));Toast.makeText(this,"Copied",Toast.LENGTH_SHORT).show();});
 scan.setOnClickListener(v->{String override=address.getText().toString().trim();scan.setEnabled(false);report.setLength(0);output.setText("");new Thread(()->{try{discover(override);}catch(Exception e){log("Error: "+e);}finally{runOnUiThread(()->scan.setEnabled(true));}}).start();});
 }
 void hdMenu(){
 if(probing||recorder.active()){log("Stop recording or wait for probe first.");return;}
 new AlertDialog.Builder(this).setTitle("HD stream investigation").setItems(new String[]{"Probe alternate stream descriptions","Choose stream for playback","Restore original /H264","Compare camera recording settings manually","Read-only port 15740 protocol probe"},(d,i)->{
 if(i==0)hdProbe();
 if(i==4)ptpProbe();
 if(i==1){String[] paths={"/H264","/liveRTSP/av4","/live","/stream1","/stream2","/H264_1","/H264_2","/liveRTSP/av2","/liveRTSP/av1","/1080p","/720p"};new AlertDialog.Builder(this).setTitle("Experimental stream path").setItems(paths,(a,b)->{stopVideo();streamPath=paths[b];profile.setSelection(0);log("Selected "+streamPath+"; press START STREAM to verify decoded resolution.");}).show();}
 if(i==2){stopVideo();streamPath="/H264";log("Original stream restored");}
 if(i==3)new AlertDialog.Builder(this).setTitle("Manual resolution comparison").setMessage("Stop stream. On the camera itself select a supported video recording resolution, re-enable Wi-Fi if needed, reconnect and start /H264. Compare decoded dimensions. Camera recording resolution may not affect Wi-Fi preview. No settings are changed by this app.").setPositiveButton("OK",null).show();
 }).show();
 }
 void ptpProbe(){
 if(probing||recorder.active())return;
 Network n=cameraNetwork();if(n==null){log("Connect to AKASO Wi-Fi first.");return;}
 stopVideo();probing=true;hd.setEnabled(false);scan.setEnabled(false);play.setEnabled(false);recordButton.setEnabled(false);savedButton.setEnabled(false);
 log("Port 15740: testing standard PTP/IP handshake and GetDeviceInfo only.");
 new Thread(()->{try{PtpProbe.run(n,this::log);}finally{runOnUiThread(()->{probing=false;hd.setEnabled(true);scan.setEnabled(true);play.setEnabled(true);recordButton.setEnabled(true);savedButton.setEnabled(true);});}},"ptp-probe").start();
 }
 void hdProbe(){
 Network n=cameraNetwork();if(n==null){log("Connect to AKASO Wi-Fi first.");return;}stopVideo();probing=true;hd.setEnabled(false);scan.setEnabled(false);play.setEnabled(false);recordButton.setEnabled(false);
 new Thread(()->{try{
 String[] paths={"/H264","/liveRTSP/av4","/live","/stream1","/stream2","/H264_1","/H264_2","/liveRTSP/av2","/liveRTSP/av1","/1080p","/720p"};
 Map<String,String> seen=new HashMap<>();
 for(String path:paths){try(Socket sock=n.getSocketFactory().createSocket()){
 sock.connect(new InetSocketAddress("192.168.1.1",554),1500);sock.setSoTimeout(2500);
 String req="DESCRIBE rtsp://192.168.1.1"+path+" RTSP/1.0\r\nCSeq: 1\r\nAccept: application/sdp\r\n\r\n";
 sock.getOutputStream().write(req.getBytes(java.nio.charset.StandardCharsets.US_ASCII));sock.getOutputStream().flush();
 BufferedInputStream input=new BufferedInputStream(sock.getInputStream());String status=hdLine(input);int length=0;String line;while(!(line=hdLine(input)).isEmpty()){if(line.toLowerCase(Locale.US).startsWith("content-length:"))length=Integer.parseInt(line.substring(15).trim());}
 if(length<0||length>65536)throw new IOException("Invalid SDP size");byte[] body=new byte[length];new DataInputStream(input).readFully(body);String sdp=new String(body,java.nio.charset.StandardCharsets.US_ASCII);
 java.util.regex.Matcher m=java.util.regex.Pattern.compile("sprop-parameter-sets=([^;\\s]+)").matcher(sdp);String signature=m.find()?m.group(1):"";String prior=signature.isEmpty()?null:seen.putIfAbsent(signature,path);
 log(path+" "+status+(prior==null?"":"; same SPS/PPS as "+prior));if(!signature.isEmpty())log("SPS/PPS: "+signature);for(String l:sdp.split("\\r?\\n"))if(l.startsWith("a=framerate:")||l.startsWith("a=framesize:")||l.startsWith("a=rtpmap:")||l.startsWith("m=video"))log(l);
 }catch(Exception e){log(path+": "+e);}}
 try(Socket sock=n.getSocketFactory().createSocket()){sock.connect(new InetSocketAddress("192.168.1.1",15740),1500);log("Port 15740 reachable; protocol unconfirmed. No commands sent.");}catch(Exception e){log("Port 15740: "+e);}
 log("HD probe complete. Matching SPS/PPS suggests aliases; actual playback dimensions are decisive.");
 }finally{runOnUiThread(()->{probing=false;hd.setEnabled(true);scan.setEnabled(true);play.setEnabled(true);recordButton.setEnabled(true);});}},"hd-probe").start();
 }
 String hdLine(InputStream in)throws IOException{ByteArrayOutputStream b=new ByteArrayOutputStream();int c;while((c=in.read())!=-1){if(c==10)return b.toString("US-ASCII");if(c!=13)b.write(c);if(b.size()>16384)throw new IOException("Header too long");}throw new EOFException();}
 void discover(String override)throws Exception{
 ConnectivityManager cm=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);Network wifi=null;LinkProperties lp=null;
 for(Network n:cm.getAllNetworks()){NetworkCapabilities c=cm.getNetworkCapabilities(n);if(c==null)continue;log("Network: "+(c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)?"Wi-Fi":c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)?"Cellular":"Other")+" validated internet="+c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED));if(c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)){wifi=n;lp=cm.getLinkProperties(n);}}
 if(wifi==null||lp==null||cameraNetwork()==null){log("Connect to AKASO Wi-Fi first; refusing to scan other networks.");return;} wifi=cameraNetwork();lp=cm.getLinkProperties(wifi);
 String host=null;for(LinkAddress a:lp.getLinkAddresses())if(a.getAddress() instanceof Inet4Address)log("Phone IPv4: "+a);
 for(RouteInfo r:lp.getRoutes()){if(r.isDefaultRoute()&&r.getGateway() instanceof Inet4Address){host=r.getGateway().getHostAddress();log("Wi-Fi gateway: "+host);}}
 if(!override.isEmpty())host=override;
 if(host==null)host="192.168.1.1";
 if(!host.matches("[0-9.]+")||!InetAddress.getByName(host).isSiteLocalAddress()){log("Only private IPv4 camera addresses supported.");return;}
 log("Target: "+host+" (Wi-Fi bound sockets)");
 int[] ports={80,443,554,8554,8080,8081,8000,8888,5000,6666,7878,9000,10000,15740,32768};
 ArrayList<Integer> open=new ArrayList<>();
 for(int p:ports){try(Socket s=wifi.getSocketFactory().createSocket()){s.connect(new InetSocketAddress(host,p),650);open.add(p);log("TCP "+p+" OPEN");}catch(Exception e){log("TCP "+p+" "+e.getClass().getSimpleName());}}
 for(int p:open){if(p==554||p==8554||p==7070||p==8555){for(String path:new String[]{"/H264","/liveRTSP/av4","/","/live","/stream1"})probe(wifi,host,p,"DESCRIBE rtsp://"+host+":"+p+path+" RTSP/1.0\r\nCSeq: 1\r\nAccept: application/sdp\r\n\r\n",path);}
 if(p==80||p==8080||p==8000||p==8081)probe(wifi,host,p,"GET / HTTP/1.0\r\nHost: "+host+"\r\n\r\n","HTTP root");}
 log("Finished. Open ports alone do not prove video compatibility. UDP and playback not tested.");
 }
 void probe(Network n,String host,int p,String request,String label){try(Socket s=n.getSocketFactory().createSocket()){s.connect(new InetSocketAddress(host,p),1000);s.setSoTimeout(1800);s.getOutputStream().write(request.getBytes(java.nio.charset.StandardCharsets.US_ASCII));s.getOutputStream().flush();byte[] buf=new byte[4096];int count=s.getInputStream().read(buf);log(p+" "+label+": "+(count>0?new String(buf,0,count,java.nio.charset.StandardCharsets.UTF_8):"No response"));}catch(Exception e){log(p+" "+label+": "+e.getClass().getSimpleName());}}
}
