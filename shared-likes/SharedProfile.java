// SPDX-License-Identifier: GPL-3.0-only
package app.morphe.addon.xshared;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** App-local UI only. No network client, clipboard reads or account access. */
public final class SharedProfile {
    private static final String PREFS = "local.shared.links.v1";
    private static final Pattern LINK = Pattern.compile(
        "(?i)(?:^|\\s)https://(?:(?:www|mobile)\\.)?(?:x|twitter)\\.com/([a-z0-9_]{1,15}|i/web)/status/([0-9]{1,22})(?=$|[\\s/?#.,)])"
    );
    private static WeakReference<View> visible = new WeakReference<>(null);
    private static WeakReference<AlertDialog> dialog = new WeakReference<>(null);
    private SharedProfile() {}

    public static void onProfileBuilt() {
        try {
            new Handler(Looper.getMainLooper()).postDelayed(() -> show(0), 280);
        } catch (RuntimeException | LinkageError ignored) {}
    }

    private static void show(int attempt) {
        try {
            Activity a = (Activity) Class.forName("app.morphe.extension.newx.utils.NewXUtils")
                .getMethod("findUsableActivity", Context.class).invoke(null, new Object[]{null});
            if (a == null || a.isFinishing() || a.isDestroyed() || !a.hasWindowFocus()) {
                if (attempt < 2) new Handler(Looper.getMainLooper()).postDelayed(() -> show(attempt+1), 500);
                return;
            }
            AlertDialog d = dialog.get();
            if (d != null && d.isShowing()) return;
            ViewGroup parent = a.findViewById(android.R.id.content);
            if (!(parent instanceof FrameLayout)) return;
            View old = visible.get();
            if (old != null && old.getParent() == parent) return;
            remove(old);
            TextView chip = new TextView(a);
            chip.setText("♡  마음에 들어요");
            chip.setTextColor(Color.WHITE);
            chip.setTextSize(14);
            chip.setGravity(Gravity.CENTER);
            chip.setContentDescription("공유받은 마음에 들어요 목록 열기. 길게 눌러 닫기");
            chip.setPadding(dp(a,16),0,dp(a,16),0);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(a,24));
            bg.setColor(Color.rgb(147,25,77));
            chip.setBackground(bg);
            chip.setElevation(dp(a,12));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2,dp(a,46),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
            lp.bottomMargin=dp(a,104);
            chip.setOnLongClickListener(v -> {remove(v);return true;});
            chip.setOnClickListener(v -> {
                remove(v);
                try { choose(a); } catch (RuntimeException ignored) { info(a,"목록을 열 수 없어요."); }
            });
            parent.addView(chip,lp);
            visible = new WeakReference<>(chip);
            chip.postDelayed(() -> remove(chip), 15000);
        } catch (Exception | LinkageError ignored) { /* Leave the original X screen intact. */ }
    }

    private static int dp(Activity a,int n) {return Math.round(n*a.getResources().getDisplayMetrics().density);}
    private static void remove(View v) {
        if (v != null && v.getParent() instanceof ViewGroup) ((ViewGroup)v.getParent()).removeView(v);
    }
    private static void info(Activity a,String s){Toast.makeText(a,s,Toast.LENGTH_SHORT).show();}
    private static SharedPreferences prefs(Activity a){return a.getSharedPreferences(PREFS,Context.MODE_PRIVATE);}
    private static LinearLayout layout(Activity a) {
        LinearLayout col=new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(a,18),dp(a,8),dp(a,18),dp(a,12));
        return col;
    }
    private static void label(Activity a,LinearLayout box,String text){
        TextView tv=new TextView(a);tv.setText(text);tv.setTextSize(14);
        tv.setPadding(0,dp(a,6),0,dp(a,6));box.addView(tv);
    }
    private static Button button(Activity a,String name, View.OnClickListener f){
        Button b=new Button(a);b.setAllCaps(false);b.setText(name);b.setOnClickListener(f);return b;
    }
    private static AlertDialog showDialog(Activity a,String title,View body) {
        AlertDialog d=new AlertDialog.Builder(a).setTitle(title).setView(body).setNegativeButton("닫기",null).create();
        d.show();dialog=new WeakReference<>(d);return d;
    }
    private static void choose(Activity a){
        LinearLayout box=layout(a);
        label(a,box,"상대가 공유한 링크만 이 기기에 저장해요. 비공개 좋아요는 가져오지 않아요.");
        EditText id=new EditText(a);id.setSingleLine(true);id.setHint("@아이디 직접 입력");
        id.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        id.setFilters(new InputFilter[]{new InputFilter.LengthFilter(32)});
        box.addView(id);
        AlertDialog d=showDialog(a,"공유 목록 선택",box);
        box.addView(button(a,"마음에 들어요 열기",v->{
            String name=id.getText().toString().trim().replaceFirst("^@","").toLowerCase(Locale.ROOT);
            if(!name.matches("[a-z0-9_]{1,15}")){id.setError("X 아이디를 확인해 주세요.");return;}
            d.dismiss();list(a,name,false);
        }));
        ArrayList<String> keys=new ArrayList<>(prefs(a).getAll().keySet());
        Collections.sort(keys);
        if(!keys.isEmpty()){
            label(a,box,"이 기기에 저장한 목록");
            HorizontalScrollView sc=new HorizontalScrollView(a);
            LinearLayout row=new LinearLayout(a);sc.addView(row);box.addView(sc);
            for(String key:keys)if(key.matches("[a-z0-9_]{1,15}"))
                row.addView(button(a,"@"+key,v->{d.dismiss();list(a,key,false);}));
        }
    }
    private static void list(Activity a,String name,boolean edit){
        String raw=prefs(a).getString(name,"");
        ArrayList<String> links=new ArrayList<>();
        if(raw!=null&&!raw.isEmpty())Collections.addAll(links,raw.split("\n"));
        LinearLayout box=layout(a);
        AlertDialog d=showDialog(a,"@"+name+" · 공유 목록",box);
        LinearLayout tabs=new LinearLayout(a);box.addView(tabs);
        Button heart=button(a,"마음에 들어요 "+links.size(),v->{if(edit){d.dismiss();list(a,name,false);}});
        Button add=button(a,"링크 추가",v->{if(!edit){d.dismiss();list(a,name,true);}});
        for(Button t:new Button[]{heart,add})tabs.addView(t,new LinearLayout.LayoutParams(0,-2,1));
        (edit?add:heart).setTextColor(Color.rgb(218,56,123));
        if(edit){
            EditText input=new EditText(a);input.setHint("공유받은 게시물 주소를 한 줄에 하나씩 붙여넣기");
            input.setMinLines(3);input.setMaxLines(5);
            input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(60000)});
            box.addView(input);
            box.addView(button(a,"이 기기에 저장",v->{
                LinkedHashSet<String> ids=new LinkedHashSet<>(), out=new LinkedHashSet<>();
                for(String old:links){ids.add(old.substring(old.lastIndexOf('/')+1));out.add(old);}
                Matcher m=LINK.matcher(input.getText().toString());
                while(m.find())if(ids.add(m.group(2)))out.add("https://x.com/"+m.group(1)+"/status/"+m.group(2));
                if(out.size()==links.size()){info(a,"새 X 게시물 주소가 없어요.");return;}
                if(out.size()>300){info(a,"목록 하나에 최대 300개까지 저장할 수 있어요.");return;}
                prefs(a).edit().putString(name,android.text.TextUtils.join("\n",out)).apply();
                d.dismiss();list(a,name,false);
            }));
        } else if(links.isEmpty()){
            label(a,box,"비어 있어요. ‘링크 추가’에서 공유받은 게시물을 넣어 주세요.");
        } else {
            ScrollView scroll=new ScrollView(a);LinearLayout posts=new LinearLayout(a);
            posts.setOrientation(LinearLayout.VERTICAL);scroll.addView(posts);
            box.addView(scroll,new LinearLayout.LayoutParams(-1,dp(a,230)));
            for(String url:links){
                if(!LINK.matcher(url).matches())continue;
                Button link=button(a,url.substring(14).replace("/status/","  ·  ")+"  ↗",v->{
                    try { a.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url))); }
                    catch(RuntimeException e){info(a,"게시물 주소를 열 수 없어요.");}
                });
                link.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);posts.addView(link);
            }
            box.addView(button(a,"이 목록 지우기",v->new AlertDialog.Builder(a)
                .setMessage("@"+name+"의 로컬 링크 목록을 삭제할까요?")
                .setNegativeButton("취소",null).setPositiveButton("삭제",(w,n)->{
                    prefs(a).edit().remove(name).apply();d.dismiss();choose(a);
                }).show()));
        }
        box.addView(button(a,"다른 아이디 선택",v->{d.dismiss();choose(a);}));
    }
}
