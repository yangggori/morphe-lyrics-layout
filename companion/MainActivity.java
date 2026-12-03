package app.lyrics.layout.companion;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Independent lyrics display using only Android's public media metadata APIs. */
public final class MainActivity extends Activity {
    private static final int PICK_LRC = 101;
    private static final int MAX_BYTES = 512 * 1024;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Map<String,String> cache = new LinkedHashMap<String,String>(16, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String,String> e) { return size() > 30; }
    };
    private LinearLayout root, rows, header, options;
    private TextView title, status, clock;
    private ImageView artwork;
    private ScrollView scroll;
    private Button toggle, follow, search;
    private CheckBox auto;
    private MediaController player;
    private String key = null, artist = "", track = "", album = "";
    private long duration, lastTouch;
    private int active = -2, generation;
    private boolean expanded = true, loading, resumed;
    private List<Lrc.Line> lyrics = Collections.emptyList();
    private final List<TextView> cells = new ArrayList<>();
    private float touchX, touchY;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(24, 24, 29));
        getWindow().setNavigationBarColor(Color.rgb(24, 24, 29));
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(24,24,29));
        root.setPadding(dp(16), dp(14), dp(16), dp(10));
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                v.setPadding(dp(16)+bars.left, dp(14)+bars.top, dp(16)+bars.right, dp(10)+bars.bottom);
            }
            return insets;
        });
        setContentView(root);
        header = new LinearLayout(this); header.setGravity(Gravity.CENTER_VERTICAL);
        artwork = new ImageView(this); artwork.setScaleType(ImageView.ScaleType.CENTER_CROP);
        header.addView(artwork, new LinearLayout.LayoutParams(dp(56),dp(56)));
        title = label("Lyrics Dock", 18, Color.WHITE); title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setMaxLines(3); title.setPadding(dp(12),0,dp(8),0);
        header.addView(title, new LinearLayout.LayoutParams(0,-2,1));
        toggle = button("접기", v -> setExpanded(!expanded));
        header.addView(toggle); root.addView(header);
        header.setOnTouchListener((v,e) -> {
            if (e.getActionMasked()==MotionEvent.ACTION_DOWN) { touchX=e.getX(); touchY=e.getY(); return true; }
            if (e.getActionMasked()==MotionEvent.ACTION_UP) {
                if (e.getX()-touchX>dp(48) || e.getY()-touchY>dp(48)) setExpanded(false);
                else if (e.getX()-touchX < -dp(48) || e.getY()-touchY < -dp(48)) setExpanded(true);
                else v.performClick();
                return true;
            }
            return true;
        });
        status = label("음악을 재생한 후 연결해 주세요.", 13, 0xffbdbdc7); root.addView(status);
        clock = label("", 12, 0xffbdbdc7); root.addView(clock);
        options = new LinearLayout(this); options.setOrientation(LinearLayout.VERTICAL);
        LinearLayout buttons = new LinearLayout(this);
        buttons.addView(button("연결 권한", v -> startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))), new LinearLayout.LayoutParams(0,-2,1));
        search = button("가사 검색", v -> requestLyrics(true)); buttons.addView(search,new LinearLayout.LayoutParams(0,-2,1));
        buttons.addView(button("LRC 파일", v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(intent,PICK_LRC);
        }),new LinearLayout.LayoutParams(0,-2,1));
        options.addView(buttons);
        auto = new CheckBox(this); auto.setText("곡 변경 시 자동 검색 (LRCLIB에 곡 정보 전송)");
        auto.setTextColor(0xffe0e0e5); auto.setTextSize(12);
        auto.setChecked(getPreferences(MODE_PRIVATE).getBoolean("auto",false));
        auto.setOnCheckedChangeListener((v,on) -> {
            getPreferences(MODE_PRIVATE).edit().putBoolean("auto",on).apply();
            if (on && key!=null) requestLyrics(false);
        });
        options.addView(auto); root.addView(options);
        follow=button("현재 가사로 이동", v -> { lastTouch=0; highlight(true); }); root.addView(follow);
        scroll = new ScrollView(this); scroll.setFillViewport(true);
        rows = new LinearLayout(this); rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(0,dp(24),0,dp(96)); scroll.addView(rows);
        scroll.setOnTouchListener((v,e) -> { lastTouch=SystemClock.elapsedRealtime(); return false; });
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        expanded=getPreferences(MODE_PRIVATE).getBoolean("expanded",true); setExpanded(expanded);
    }

    private int dp(float n) { return (int)(n*getResources().getDisplayMetrics().density+.5f); }
    private TextView label(String text, int sp, int color) { TextView t=new TextView(this); t.setText(text); t.setTextSize(sp); t.setTextColor(color); return t; }
    private Button button(String text, View.OnClickListener click) { Button b=new Button(this); b.setAllCaps(false); b.setText(text); b.setTextSize(12); b.setOnClickListener(click); return b; }
    private void setExpanded(boolean show) {
        expanded=show; toggle.setText(show?"접기":"가사 열기");
        options.setVisibility(show?View.VISIBLE:View.GONE); scroll.setVisibility(show?View.VISIBLE:View.GONE);
        follow.setVisibility(show?View.VISIBLE:View.GONE);
        getPreferences(MODE_PRIVATE).edit().putBoolean("expanded",show).apply();
        if (show) highlight(true);
    }
    @Override public void onConfigurationChanged(Configuration c) { super.onConfigurationChanged(c); for(TextView cell:cells) cell.setTextSize(getResources().getConfiguration().screenWidthDp>=600?32:26); }

    private final Runnable ticker=new Runnable(){ public void run(){ if(!resumed)return; poll(); ui.postDelayed(this,350); }};
    @Override protected void onResume(){super.onResume(); resumed=true; ui.removeCallbacks(ticker); ui.post(ticker);}
    @Override protected void onPause(){resumed=false; ui.removeCallbacks(ticker); super.onPause();}
    @Override protected void onDestroy(){generation++; worker.shutdownNow(); ui.removeCallbacksAndMessages(null); super.onDestroy();}

    private void poll() {
        try {
            MediaSessionManager manager=(MediaSessionManager)getSystemService(MEDIA_SESSION_SERVICE);
            List<MediaController> sessions=manager.getActiveSessions(new ComponentName(this,MediaAccessService.class));
            MediaController fallback=null, playing=null;
            for(MediaController c:sessions) {
                if(c.getMetadata()==null || c.getPlaybackState()==null) continue;
                if(fallback==null)fallback=c;
                if(c.getPlaybackState().getState()==PlaybackState.STATE_PLAYING){playing=c;break;}
            }
            player=playing!=null?playing:fallback;
            if(player==null){status.setText("재생 중인 미디어가 없습니다. 음악 앱에서 재생하세요."); search.setEnabled(false);return;}
            MediaMetadata m=player.getMetadata(); if(m==null)return;
            String t=safe(m.getString(MediaMetadata.METADATA_KEY_TITLE));
            String a=safe(m.getString(MediaMetadata.METADATA_KEY_ARTIST));
            String alb=safe(m.getString(MediaMetadata.METADATA_KEY_ALBUM));
            long d=m.getLong(MediaMetadata.METADATA_KEY_DURATION);
            String next=player.getPackageName()+"\n"+t+"\n"+a+"\n"+d;
            if(!next.equals(key)){
                key=next; track=t; artist=a; album=alb; duration=d; generation++; loading=false;
                title.setText(t+(a.isEmpty()?"":"\n"+a));
                android.graphics.Bitmap image=m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
                if(image==null)image=m.getBitmap(MediaMetadata.METADATA_KEY_ART);
                artwork.setImageBitmap(image); render("");
                status.setText("가사 검색 또는 LRC 파일을 선택하세요.");
                String found=cache.get(key); if(found!=null){render(found);status.setText("가사 연결됨");}
                else if(auto.isChecked()&&!track.isEmpty())requestLyrics(false);
            }
            search.setEnabled(!loading&&!track.isEmpty());
            clock.setText(format(position())+" / "+format(duration)); highlight(false);
        } catch(SecurityException denied){status.setText("연결 권한 버튼에서 Lyrics Dock 알림 접근을 허용해야 합니다.");search.setEnabled(false);}
        catch(RuntimeException unavailable){status.setText("미디어 연결을 확인 중입니다.");}
    }
    private static String safe(String s){return s==null?"":s;}
    private long position(){
        if(player==null)return 0;
        PlaybackState state=player.getPlaybackState(); if(state==null)return 0;
        long pos=state.getPosition();
        if(state.getState()==PlaybackState.STATE_PLAYING && state.getLastPositionUpdateTime()>0)
            pos+=(long)(Math.max(0,SystemClock.elapsedRealtime()-state.getLastPositionUpdateTime())*state.getPlaybackSpeed());
        return Math.max(0,duration>0?Math.min(pos,duration):pos);
    }
    private static String format(long ms){long s=Math.max(0,ms/1000);return String.format(java.util.Locale.ROOT,"%d:%02d",s/60,s%60);}
    private void render(String text){
        rows.removeAllViews();cells.clear();lyrics=Lrc.parse(text);active=-2;lastTouch=0;
        if(lyrics.isEmpty()){
            if(!text.trim().isEmpty()){TextView plain=label(text,24,Color.WHITE);plain.setLineSpacing(dp(8),1);rows.addView(plain);}
        }else for(Lrc.Line line:lyrics){
            TextView cell=label(line.text,getResources().getConfiguration().screenWidthDp>=600?32:26,0xff81818b);
            cell.setTypeface(Typeface.DEFAULT,Typeface.BOLD);cell.setPadding(dp(6),dp(14),dp(6),dp(14));
            rows.addView(cell,new LinearLayout.LayoutParams(-1,-2));cells.add(cell);
        }
        scroll.scrollTo(0,0);highlight(true);
    }
    private void highlight(boolean force){
        if(lyrics.isEmpty()||!expanded)return;
        int n=Lrc.active(lyrics,position());
        if(n==active&&!force)return;
        if(active>=0&&active<cells.size()) cells.get(active).setTextColor(0xff81818b);
        active=n; if(n<0||n>=cells.size())return;
        View view=cells.get(n);cells.get(n).setTextColor(Color.WHITE);
        if(force||SystemClock.elapsedRealtime()-lastTouch>6500) scroll.post(() -> scroll.smoothScrollTo(0,Math.max(0,view.getTop()-scroll.getHeight()/3)));
    }
    private void requestLyrics(boolean manual){
        if(key==null||track.isEmpty()||loading)return;
        if(!manual && !auto.isChecked())return;
        final String k=key, t=track,a=artist,b=album;final long d=duration;final int id=++generation;
        loading=true;status.setText("LRCLIB에서 가사를 검색하고 있습니다…");
        worker.execute(() -> {
            String result=null,error=null;
            try {
                Uri.Builder url=Uri.parse("https://lrclib.net/api/get").buildUpon().appendQueryParameter("track_name",t).appendQueryParameter("artist_name",a);
                if(!b.isEmpty())url.appendQueryParameter("album_name",b);
                if(d>=1000)url.appendQueryParameter("duration",Long.toString(Math.round(d/1000.0)));
                HttpURLConnection conn=(HttpURLConnection)new URL(url.build().toString()).openConnection();
                conn.setRequestProperty("User-Agent","Lyrics Dock/0.1.0 (https://github.com/yangggori/morphe-lyrics-layout)");
                conn.setConnectTimeout(10000);conn.setReadTimeout(15000);conn.setInstanceFollowRedirects(false);
                try {
                    int code=conn.getResponseCode();
                    if(code==404)error="가사를 찾지 못했어요. LRC 파일을 선택할 수 있어요.";
                    else if(code!=200)error="가사 서버 응답: "+code;
                    else try(InputStream in=conn.getInputStream()){
                        JSONObject data=new JSONObject(readLimited(in));
                        result=data.optString("syncedLyrics",""); if(result.trim().isEmpty()||result.equals("null"))result=data.optString("plainLyrics","");
                        if(result.trim().isEmpty()||result.equals("null")){result=null;error="제공되는 가사가 없습니다.";}
                    }
                }finally{conn.disconnect();}
            }catch(Exception e){error="가사 서버에 연결할 수 없습니다.";}
            final String got=result, message=error;
            ui.post(() -> {if(isFinishing()||isDestroyed()||id!=generation||!k.equals(key))return;loading=false;
                if(got!=null){cache.put(k,got);render(got);status.setText(lyrics.isEmpty()?"일반 가사 (싱크 정보 없음)":"가사 연결됨 · LRCLIB");}
                else status.setText(message==null?"가사를 가져오지 못했습니다.":message);
            });
        });
    }
    private static String readLimited(InputStream in)throws Exception{
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buffer=new byte[4096];int n;
        while((n=in.read(buffer))!=-1){if(out.size()+n>MAX_BYTES)throw new java.io.IOException("Input too large");out.write(buffer,0,n);}
        return new String(out.toByteArray(),StandardCharsets.UTF_8);
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(code!=PICK_LRC||result!=RESULT_OK||data==null||data.getData()==null)return;
        final Uri uri=data.getData();final int id=++generation;loading=false;
        worker.execute(() -> {try(InputStream in=getContentResolver().openInputStream(uri)){
            if(in==null)throw new java.io.IOException();String raw=readLimited(in);
            ui.post(() -> {if(id!=generation||isDestroyed())return;if(key!=null)cache.put(key,raw);render(raw);status.setText("직접 불러온 가사");});
        }catch(Exception e){ui.post(()->{if(id==generation)status.setText("가사 파일을 읽지 못했습니다.");});}});
    }
}
