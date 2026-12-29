package com.radioteka.app;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class MainActivity extends Activity {

    private static final int ACCENT = 0xFFE94560;
    private static final int BG1 = 0xFF1A1A2E;
    private static final int BG2 = 0xFF16213E;
    private static final int CARD = 0xFF252545;
    private static final int BAR = 0xFF22223B;
    private static final int TXT = 0xFFFFFFFF;
    private static final int SUB = 0xFF9A9AB0;
    private static final int CARD_HI = 0xFF2E2E5C;

    private List<Station> all = new ArrayList<Station>();
    private List<Station> filtered = new ArrayList<Station>();
    private StationsAdapter adapter;
    private String chip = "all";
    private String query = "";
    private Set<String> favs;
    private SharedPreferences prefs;

    private String currentUrl;
    private String currentTrack;
    private int currentState = PlayerService.ST_IDLE;

    private TextView nowName;
    private TextView nowStatus;
    private ImageView nowLogo;
    private ImageView nowBtn;
    private ProgressBar nowSpinner;
    private View bottomBar;

    private Typeface fontReg;
    private Typeface fontBold;

    private View topInset;
    private View bottomInset;

    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
            int st = i.getIntExtra("state", PlayerService.ST_IDLE);
            String url = i.getStringExtra("url");
            if (st == PlayerService.ST_ERROR) {
                String err = i.getStringExtra("error");
                Toast.makeText(MainActivity.this, err != null ? err : "حصل خطأ", Toast.LENGTH_LONG).show();
                currentState = PlayerService.ST_IDLE;
                currentUrl = null;
            } else {
                currentUrl = url;
                currentState = st;
                currentTrack = i.getStringExtra("title");
            }
            refreshPlayerUi();
            adapter.notifyDataSetChanged();
        }
    };

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            fontReg = Typeface.createFromAsset(getAssets(), "fonts/tajawal_regular.ttf");
            fontBold = Typeface.createFromAsset(getAssets(), "fonts/tajawal_bold.ttf");
        } catch (Exception e) {
            fontReg = Typeface.DEFAULT;
            fontBold = Typeface.DEFAULT_BOLD;
        }

        prefs = getSharedPreferences("radioteka", MODE_PRIVATE);
        favs = new HashSet<String>(prefs.getStringSet("favs", new HashSet<String>()));
        all = Stations.load(this);
        filtered.addAll(all);

        Window w = getWindow();
        w.setStatusBarColor(BG1);
        w.setNavigationBarColor(BG2);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{BG1, BG2});
        root.setBackground(bg);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        topInset = new View(this);
        bottomInset = new View(this);
        root.addView(topInset, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0));

        root.addView(header());
        root.addView(chipsBar());
        root.addView(searchBox());

        ListView list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setClipToPadding(false);
        list.setPadding(dp(12), dp(4), dp(12), dp(8));
        adapter = new StationsAdapter();
        list.setAdapter(adapter);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        root.addView(list, lp);

        bottomBar = bottomBar();
        root.addView(bottomBar);
        root.addView(bottomInset, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0));

        setContentView(root);

        // Android 15+ draws the app edge-to-edge, so the system bars sit on top of
        // the content. Reserve their height with spacers instead of padding, so the
        // gradient still runs behind the bars but nothing is hidden under them.
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int top;
                int bottom;
                if (Build.VERSION.SDK_INT >= 30) {
                    android.graphics.Insets in = insets.getInsets(WindowInsets.Type.systemBars()
                            | WindowInsets.Type.displayCutout()
                            | WindowInsets.Type.ime());
                    top = in.top;
                    bottom = in.bottom;
                } else {
                    top = insets.getSystemWindowInsetTop();
                    bottom = insets.getSystemWindowInsetBottom();
                }
                // the header already carries 18dp of its own top padding, so only
                // add what the status bar needs beyond that
                top = Math.max(0, top - dp(18));
                ViewGroup.LayoutParams tl = topInset.getLayoutParams();
                if (tl.height != top) {
                    tl.height = top;
                    topInset.setLayoutParams(tl);
                }
                ViewGroup.LayoutParams bl = bottomInset.getLayoutParams();
                if (bl.height != bottom) {
                    bl.height = bottom;
                    bottomInset.setLayoutParams(bl);
                }
                return insets;
            }
        });
        root.requestApplyInsets();

        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                c.setSystemBarsAppearance(0, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
            }
        }

        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 7);
            }
        }
    }

    private View header() {
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.VERTICAL);
        h.setPadding(dp(20), dp(18), dp(20), dp(8));
        TextView t = new TextView(this);
        t.setText("راديوتيكا");
        t.setTextColor(TXT);
        t.setTextSize(26);
        t.setTypeface(fontBold);
        h.addView(t);
        TextView s = new TextView(this);
        s.setText("محطات مصرية، بث مباشر");
        s.setTextColor(SUB);
        s.setTextSize(13);
        s.setTypeface(fontReg);
        h.addView(s);
        return h;
    }

    private View chipsBar() {
        final String[][] chips = {
                {"الكل", "all"}, {"المفضلة", "fav"}, {"موسيقى", "music"}, {"شعبي", "sha3by"},
                {"كلاسيكيات", "classics"}, {"مسيحي", "christian"},
                {"رياضة", "sports"}, {"أخبار عربية", "news"}
        };
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(12), dp(4), dp(12), dp(8));
        for (int i = 0; i < chips.length; i++) {
            final String key = chips[i][1];
            final TextView c = new TextView(this);
            c.setText(chips[i][0]);
            c.setTextSize(13);
            c.setTypeface(fontBold);
            c.setGravity(Gravity.CENTER);
            c.setPadding(dp(16), dp(8), dp(16), dp(8));
            c.setTag(key);
            styleChip(c, key.equals(chip));
            c.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    chip = key;
                    ViewGroup parent = (ViewGroup) v.getParent();
                    for (int j = 0; j < parent.getChildCount(); j++) {
                        View ch = parent.getChildAt(j);
                        styleChip((TextView) ch, ch.getTag().equals(chip));
                    }
                    applyFilter();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(dp(4), 0, dp(4), 0);
            row.addView(c, lp);
        }
        hsv.addView(row);
        return hsv;
    }

    private void styleChip(TextView c, boolean sel) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(20));
        d.setColor(sel ? ACCENT : CARD);
        c.setBackground(d);
        c.setTextColor(sel ? TXT : SUB);
    }

    private View searchBox() {
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(dp(16), dp(2), dp(16), dp(8));
        EditText e = new EditText(this);
        e.setHint("ابحث عن محطة…");
        e.setHintTextColor(SUB);
        e.setTextColor(TXT);
        e.setTextSize(14);
        e.setTypeface(fontReg);
        e.setSingleLine(true);
        e.setPadding(dp(16), 0, dp(16), 0);
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(14));
        d.setColor(CARD);
        e.setBackground(d);
        e.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                query = s.toString().trim();
                applyFilter();
            }
            public void afterTextChanged(Editable s) {}
        });
        wrap.addView(e, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        return wrap;
    }

    private View bottomBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(14), dp(10), dp(14), dp(10));
        bar.setBackgroundColor(BAR);
        bar.setVisibility(View.GONE);

        nowLogo = new ImageView(this);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(dp(44), dp(44));
        bar.addView(nowLogo, llp);

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setPadding(dp(12), 0, dp(12), 0);
        nowName = new TextView(this);
        nowName.setTextColor(TXT);
        nowName.setTextSize(14);
        nowName.setTypeface(fontBold);
        nowName.setSingleLine(true);
        nowName.setGravity(Gravity.END);
        nowStatus = new TextView(this);
        nowStatus.setTextColor(SUB);
        nowStatus.setTextSize(12);
        nowStatus.setTypeface(fontReg);
        nowStatus.setGravity(Gravity.END);
        mid.addView(nowName, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        mid.addView(nowStatus, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        bar.addView(mid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView prev = new ImageView(this);
        prev.setImageResource(R.drawable.ic_prev);
        prev.setColorFilter(TXT);
        prev.setPadding(dp(10), dp(10), dp(10), dp(10));
        prev.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                sendService(PlayerService.ACTION_PREV, null);
            }
        });
        bar.addView(prev, new LinearLayout.LayoutParams(dp(40), dp(40)));

        FrameLayout playWrap = new FrameLayout(this);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(ACCENT);
        nowBtn = new ImageView(this);
        nowBtn.setBackground(circle);
        nowBtn.setPadding(dp(10), dp(10), dp(10), dp(10));
        nowSpinner = new ProgressBar(this);
        nowSpinner.setIndeterminate(true);
        if (Build.VERSION.SDK_INT >= 21) {
            nowSpinner.setIndeterminateTintList(ColorStateList.valueOf(TXT));
        }
        nowSpinner.setPadding(dp(8), dp(8), dp(8), dp(8));
        GradientDrawable spinBg = new GradientDrawable();
        spinBg.setShape(GradientDrawable.OVAL);
        spinBg.setColor(ACCENT);
        nowSpinner.setBackground(spinBg);
        playWrap.addView(nowBtn, new FrameLayout.LayoutParams(dp(44), dp(44)));
        playWrap.addView(nowSpinner, new FrameLayout.LayoutParams(dp(44), dp(44)));
        playWrap.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                onPlayToggle();
            }
        });
        bar.addView(playWrap);

        ImageView next = new ImageView(this);
        next.setImageResource(R.drawable.ic_next);
        next.setColorFilter(TXT);
        next.setPadding(dp(10), dp(10), dp(10), dp(10));
        next.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                sendService(PlayerService.ACTION_NEXT, null);
            }
        });
        bar.addView(next, new LinearLayout.LayoutParams(dp(40), dp(40)));

        ImageView close = new ImageView(this);
        close.setImageResource(R.drawable.ic_close);
        close.setColorFilter(SUB);
        close.setPadding(dp(10), dp(10), dp(10), dp(10));
        close.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                sendService(PlayerService.ACTION_CLOSE, null);
            }
        });
        bar.addView(close, new LinearLayout.LayoutParams(dp(40), dp(40)));
        return bar;
    }

    private void sendService(String action, Station s) {
        Intent i = new Intent(this, PlayerService.class);
        i.setAction(action);
        if (s != null) {
            i.putExtra("url", s.url);
            i.putExtra("name", s.name);
            i.putExtra("logo", s.logo);
            i.putExtra("cat", s.category);
            i.putExtra("resolve", s.resolve);
        }
        if (Build.VERSION.SDK_INT >= 26 && PlayerService.ACTION_PLAY.equals(action)) {
            startForegroundService(i);
        } else {
            startService(i);
        }
    }

    private void onStationTap(Station s) {
        if (s.url.equals(currentUrl)) {
            if (currentState == PlayerService.ST_PLAYING || currentState == PlayerService.ST_PAUSED) {
                sendService(PlayerService.ACTION_TOGGLE, null);
            } else if (currentState == PlayerService.ST_LOADING) {
                sendService(PlayerService.ACTION_CLOSE, null);
            }
        } else {
            currentUrl = s.url;
            currentTrack = null;
            currentState = PlayerService.ST_LOADING;
            refreshPlayerUi();
            adapter.notifyDataSetChanged();
            sendService(PlayerService.ACTION_PLAY, s);
        }
    }

    private void onPlayToggle() {
        if (currentUrl == null) return;
        if (currentState == PlayerService.ST_LOADING) {
            sendService(PlayerService.ACTION_CLOSE, null);
        } else {
            sendService(PlayerService.ACTION_TOGGLE, null);
        }
    }

    private void refreshPlayerUi() {
        if (currentUrl == null || currentState == PlayerService.ST_IDLE) {
            bottomBar.setVisibility(View.GONE);
            return;
        }
        bottomBar.setVisibility(View.VISIBLE);
        Station s = findByUrl(currentUrl);
        nowName.setText(s != null ? s.name : "");
        if (s != null) nowLogo.setImageBitmap(LogoLoader.get(this, s, fontBold));
        if (currentState == PlayerService.ST_LOADING) {
            nowStatus.setText("جارٍ التحميل…");
            nowSpinner.setVisibility(View.VISIBLE);
            nowBtn.setVisibility(View.GONE);
        } else {
            nowSpinner.setVisibility(View.GONE);
            nowBtn.setVisibility(View.VISIBLE);
            if (currentState == PlayerService.ST_PLAYING) {
                nowStatus.setText(currentTrack != null && currentTrack.length() > 0
                        ? currentTrack : "بث مباشر");
                nowBtn.setImageResource(R.drawable.ic_pause);
            } else {
                nowStatus.setText("متوقف مؤقتًا");
                nowBtn.setImageResource(R.drawable.ic_play);
            }
        }
    }

    private Station findByUrl(String url) {
        for (Station s : all) if (s.url.equals(url)) return s;
        return null;
    }

    private void applyFilter() {
        filtered.clear();
        for (Station s : all) {
            if ("fav".equals(chip) && !favs.contains(s.id)) continue;
            if (!"all".equals(chip) && !"fav".equals(chip) && !chip.equals(s.category)) continue;
            if (query.length() > 0 && !s.name.toLowerCase().contains(query.toLowerCase())) continue;
            filtered.add(s);
        }
        adapter.notifyDataSetChanged();
    }

    private void toggleFav(Station s) {
        if (favs.contains(s.id)) favs.remove(s.id); else favs.add(s.id);
        prefs.edit().putStringSet("favs", new HashSet<String>(favs)).apply();
        if ("fav".equals(chip)) applyFilter();
    }

    @Override
    protected void onStart() {
        super.onStart();
        // Reopened from the lock screen / notification while a station is already
        // running: adopt the service snapshot so the UI matches the real state.
        if (PlayerService.snapUrl != null && PlayerService.snapState != PlayerService.ST_IDLE) {
            currentUrl = PlayerService.snapUrl;
            currentState = PlayerService.snapState;
            refreshPlayerUi();
            if (adapter != null) adapter.notifyDataSetChanged();
        }
        IntentFilter f = new IntentFilter(PlayerService.BROADCAST_STATE);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(stateReceiver, f, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(stateReceiver, f);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        try { unregisterReceiver(stateReceiver); } catch (Exception ignored) {}
    }

    private class StationsAdapter extends BaseAdapter {
        public int getCount() { return filtered.size(); }
        public Object getItem(int p) { return filtered.get(p); }
        public long getItemId(int p) { return p; }

        public View getView(int p, View convert, ViewGroup parent) {
            final Station s = filtered.get(p);
            LinearLayout row = new LinearLayout(MainActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            boolean current = s.url.equals(currentUrl);
            GradientDrawable card = new GradientDrawable();
            card.setCornerRadius(dp(16));
            card.setColor(current ? CARD_HI : CARD);
            if (current) card.setStroke(dp(2), ACCENT);
            row.setBackground(card);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.setMargins(0, dp(4), 0, dp(4));
            row.setLayoutParams(rowLp);

            ImageView logo = new ImageView(MainActivity.this);
            GradientDrawable clip = new GradientDrawable();
            clip.setCornerRadius(dp(12));
            clip.setColor(0xFF1C1C33);
            logo.setBackground(clip);
            if (Build.VERSION.SDK_INT >= 21) logo.setClipToOutline(true);
            Bitmap bmp = LogoLoader.get(MainActivity.this, s, fontBold);
            logo.setImageBitmap(bmp);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(dp(48), dp(48));
            row.addView(logo, llp);

            LinearLayout mid = new LinearLayout(MainActivity.this);
            mid.setOrientation(LinearLayout.VERTICAL);
            mid.setPadding(dp(12), 0, dp(12), 0);
            TextView name = new TextView(MainActivity.this);
            name.setText(s.name);
            name.setTextColor(TXT);
            name.setTextSize(15);
            name.setTypeface(fontBold);
            name.setSingleLine(true);
            name.setGravity(Gravity.END);
            TextView cat = new TextView(MainActivity.this);
            cat.setText(Stations.categoryLabel(s.category));
            cat.setTextColor(Stations.categoryColor(s.category));
            cat.setTextSize(12);
            cat.setTypeface(fontReg);
            cat.setGravity(Gravity.END);
            mid.addView(name, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            mid.addView(cat, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.addView(mid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            ImageView fav = new ImageView(MainActivity.this);
            fav.setImageResource(favs.contains(s.id) ? R.drawable.ic_star : R.drawable.ic_star_border);
            fav.setPadding(dp(8), dp(8), dp(8), dp(8));
            fav.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    toggleFav(s);
                    adapter.notifyDataSetChanged();
                }
            });
            row.addView(fav, new LinearLayout.LayoutParams(dp(38), dp(38)));

            FrameLayout playWrap = new FrameLayout(MainActivity.this);
            ImageView btn = new ImageView(MainActivity.this);
            ProgressBar spin = new ProgressBar(MainActivity.this);
            spin.setIndeterminate(true);
            if (Build.VERSION.SDK_INT >= 21) {
                spin.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));
            }
            GradientDrawable btnBg = new GradientDrawable();
            btnBg.setShape(GradientDrawable.OVAL);
            btnBg.setColor(0x33E94560);
            btn.setBackground(btnBg);
            btn.setPadding(dp(9), dp(9), dp(9), dp(9));

            if (current && currentState == PlayerService.ST_LOADING) {
                btn.setVisibility(View.GONE);
                spin.setVisibility(View.VISIBLE);
            } else {
                spin.setVisibility(View.GONE);
                btn.setVisibility(View.VISIBLE);
                btn.setImageResource(current && currentState == PlayerService.ST_PLAYING
                        ? R.drawable.ic_pause : R.drawable.ic_play);
            }
            playWrap.addView(btn, new FrameLayout.LayoutParams(dp(38), dp(38)));
            playWrap.addView(spin, new FrameLayout.LayoutParams(dp(38), dp(38)));
            row.addView(playWrap);

            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    onStationTap(s);
                }
            });
            return row;
        }
    }
}
