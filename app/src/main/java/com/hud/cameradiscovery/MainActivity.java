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
 Button recordButton, savedButton;
 boolean recordingFinalizing=false;
 SurfaceView directView;
 android.widget.FrameLayout videoFrame;
 long startedAt;
 int bufferingCount;
 Button play;
 Network cameraNetwork() {
 ConnectivityManager cm=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
 for(Network n:cm.getAllNetworks()){
 NetworkCapabilities c=cm.getNetworkCapabilities(n); LinkProperties lp=cm.getLinkProperties(n);
 if(c==null||lp==null||!c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)||c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))continue;
 for(LinkAddress a:lp.getLinkAddresses())if(a.getAddress().getHostAddress().startsWith("192.168.1."))return n;
 }return null;
 }
 void stopVideo(){if(direct!=null&&direct.recordingFile!=null){direct.stop();recordingFinalizing=true;recordButton.setText("FINALIZING MP4...");recordButton.setEnabled(false);return;}if(direct!=null){direct.stop();direct=null;}if(directView!=null)directView.setVisibility(View.GONE);if(preview!=null)preview.setVisibility(View.VISIBLE);if(player!=null){preview.setPlayer(null);player.release();player=null;}if(play!=null)play.setText("START STREAM");if(profile!=null)profile.setEnabled(true);if(tcp!=null)tcp.setEnabled(true);}
 void startVideo(){if(recordingFinalizing||direct!=null&&direct.recordingFile!=null)return;
 Network n=cameraNetwork();if(n==null){log("Connect to AKASO Wi-Fi (192.168.1.x, no internet) first.");return;}
 stopVideo();
 try{
 int mode=profile.getSelectedItemPosition();
 if(mode==3){startDirect(n);return;}
 startedAt=SystemClock.elapsedRealtime();bufferingCount=0;
 androidx.media3.exoplayer.ExoPlayer.Builder builder=new androidx.media3.exoplayer.ExoPlayer.Builder(this);
 if(mode!=0){
 int min=mode==1?500:150, max=mode==1?1500:500, initial=mode==1?200:50, rebuffer=mode==1?400:100;
 builder.setLoadControl(new androidx.media3.exoplayer.DefaultLoadControl.Builder().setBufferDurationsMs(min,max,initial,rebuffer).setPrioritizeTimeOverSizeThresholds(true).build());
 log("Requested buffers ms: min="+min+" max="+max+" start="+initial+" rebuffer="+rebuffer);
 }
 log("Profile: "+profile.getSelectedItem());
 player=builder.build();
 preview.setPlayer(player);
 player.addListener(new androidx.media3.common.Player.Listener(){
 @Override public void onPlaybackStateChanged(int state){if(state==2)bufferingCount++;log("Playback state: "+state+(state==3?" READY":state==2?" BUFFERING":"")+"; buffering events="+bufferingCount);}
 @Override public void onVideoSizeChanged(androidx.media3.common.VideoSize size){log("Decoded video: "+size.width+" x "+size.height);}
 @Override public void onRenderedFirstFrame(){log("FIRST VIDEO FRAME RENDERED; startup="+(SystemClock.elapsedRealtime()-startedAt)+" ms (not end-to-end latency)");}
 @Override public void onPlayerError(androidx.media3.common.PlaybackException e){log("Playback error: "+e.getErrorCodeName()+" "+e.getMessage());Throwable t=e.getCause();while(t!=null){log(t.toString());t=t.getCause();}}
 });
 androidx.media3.exoplayer.rtsp.RtspMediaSource source=new androidx.media3.exoplayer.rtsp.RtspMediaSource.Factory().setSocketFactory(n.getSocketFactory()).setForceUseRtpTcp(tcp.isChecked()).setTimeoutMs(8000).createMediaSource(androidx.media3.common.MediaItem.fromUri("rtsp://192.168.1.1/H264"));
 profile.setEnabled(false);tcp.setEnabled(false);player.setMediaSource(source);player.prepare();player.play();play.setText("STOP STREAM");log("Starting RTSP; forced TCP="+tcp.isChecked());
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
 if(recordingFinalizing)return;
 if(direct!=null&&direct.recordingFile!=null){stopVideo();return;}
 Network n=cameraNetwork();if(n==null){log("Connect to AKASO Wi-Fi first.");return;}
 stopVideo();
 File dir=new File(getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES),"AKASO");if(!dir.exists()&&!dir.mkdirs()){log("Cannot create recording directory");return;}
 File file=new File(dir,"AKASO_"+new java.text.SimpleDateFormat("yyyyMMdd_HHmmss_SSS",java.util.Locale.US).format(new Date())+".mp4");
 final DirectReceiver[] ref=new DirectReceiver[1];
 ref[0]=new DirectReceiver(n,null,this::log,()->runOnUiThread(()->{if(direct==ref[0]){direct=null;recordingFinalizing=false;recordButton.setEnabled(true);recordButton.setText("START RECORDING");play.setEnabled(true);savedButton.setEnabled(true);scan.setEnabled(true);stopVideo();}}));
 ref[0].recordingFile=file;direct=ref[0];profile.setEnabled(false);tcp.setEnabled(false);play.setEnabled(false);savedButton.setEnabled(false);scan.setEnabled(false);recordButton.setText("STOP RECORDING");log("Recording-only mode; live preview paused. Waiting for keyframe.");new Thread(direct,"mp4-record").start();
 }
 void showSaved(){
 if(recordingFinalizing||direct!=null&&direct.recordingFile!=null)return;
 stopVideo();File dir=new File(getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES),"AKASO");File[] files=dir.listFiles((d,name)->name.endsWith(".mp4"));if(files==null||files.length==0){log("No saved recordings.");return;}
 Arrays.sort(files,(a,b)->Long.compare(b.lastModified(),a.lastModified()));String[] names=new String[files.length];for(int i=0;i<files.length;i++)names[i]=files[i].getName()+" ("+files[i].length()/1024+" KB)";
 new AlertDialog.Builder(this).setTitle("Saved recordings").setItems(names,(dialog,index)->{try{player=new androidx.media3.exoplayer.ExoPlayer.Builder(this).build();preview.setPlayer(player);player.setMediaItem(androidx.media3.common.MediaItem.fromUri(android.net.Uri.fromFile(files[index])));player.prepare();player.play();profile.setEnabled(false);tcp.setEnabled(false);play.setText("STOP PLAYBACK");log("Playing saved MP4: "+files[index].getName());}catch(Exception e){log("Saved playback error: "+e);stopVideo();}}).setNegativeButton("Close",null).show();
 }
 @Override protected void onStop(){stopVideo();super.onStop();}
 TextView output; Button scan; EditText address; StringBuilder report=new StringBuilder();
 void log(String s){runOnUiThread(()->{report.append(s).append("\n");output.setText(report.toString());});}
 @Override public void onCreate(Bundle b){super.onCreate(b);
 LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(20,40,20,20);root.setOnApplyWindowInsetsListener((v,insets)->{v.setPadding(20+insets.getSystemWindowInsetLeft(),20+insets.getSystemWindowInsetTop(),20+insets.getSystemWindowInsetRight(),20+insets.getSystemWindowInsetBottom());return insets;});root.setBackgroundColor(0xff08141e);
 TextView title=new TextView(this);title.setText("HUD CAMERA DISCOVERY V1.2");title.setTextColor(0xff00e5ff);title.setTextSize(22);root.addView(title);
 TextView hint=new TextView(this);hint.setText("Connect to your camera Wi-Fi first. Close its companion app. Scan only your own camera.");root.addView(hint);
 address=new EditText(this);address.setSingleLine(true);address.setHint("Camera IP override (optional)");root.addView(address);
 preview=new androidx.media3.ui.PlayerView(this);preview.setUseController(false);videoFrame=new FrameLayout(this);root.addView(videoFrame,new LinearLayout.LayoutParams(-1,(int)(140*getResources().getDisplayMetrics().density)));videoFrame.addView(preview,new FrameLayout.LayoutParams(-1,-1));directView=new SurfaceView(this);videoFrame.addView(directView,new FrameLayout.LayoutParams(-1,-1));directView.setVisibility(View.GONE);
 profile=new Spinner(this);
 ArrayAdapter<String> profiles=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,new String[]{"Smooth (original)","Low latency","Ultra-low latency (experimental)","Direct RTP (experimental)"});
 profiles.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);profile.setAdapter(profiles);root.addView(profile);
 tcp=new CheckBox(this);tcp.setText("Force RTP over TCP");tcp.setChecked(true);root.addView(tcp);
 play=new Button(this);play.setText("START STREAM");root.addView(play);play.setOnClickListener(v->{if(!profile.isEnabled())stopVideo();else startVideo();});
 recordButton=new Button(this);recordButton.setText("START RECORDING");root.addView(recordButton);recordButton.setOnClickListener(v->startRecording());
 savedButton=new Button(this);savedButton.setText("SAVED VIDEOS");root.addView(savedButton);savedButton.setOnClickListener(v->showSaved());
 scan=new Button(this);scan.setText("SCAN CAMERA");root.addView(scan);
 Button copy=new Button(this);copy.setText("COPY DIAGNOSTICS");root.addView(copy);
 output=new TextView(this);output.setTextColor(0xffb5f4ff);output.setTextIsSelectable(true);ScrollView scroll=new ScrollView(this);scroll.addView(output);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
 copy.setOnClickListener(v->{((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Camera diagnostics",report.toString()));Toast.makeText(this,"Copied",Toast.LENGTH_SHORT).show();});
 scan.setOnClickListener(v->{String override=address.getText().toString().trim();scan.setEnabled(false);report.setLength(0);output.setText("");new Thread(()->{try{discover(override);}catch(Exception e){log("Error: "+e);}finally{runOnUiThread(()->scan.setEnabled(true));}}).start();});
 }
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
