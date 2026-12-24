package io.github.juanluci.starling;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A plain screen for Terracotta: host a room or join one by its code. */
public final class TerracottaActivity extends Activity {
    private static final Pattern CODE = Pattern.compile("\"(?:roomcode|room_code|roomCode)\"\\s*:\\s*\"([^\"]+)\"");

    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView status;
    private String lastState = "{}";

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            lastState = TerracottaManager.state();
            String code = code(lastState);
            StringBuilder text = new StringBuilder();
            text.append(code == null ? "" : "房间号：" + code + "\n\n");
            text.append(lastState);
            status.setText(text);
            handler.postDelayed(this, 1500L);
        }
    };

    private static String code(String json) {
        try {
            Matcher matcher = CODE.matcher(json);
            return matcher.find() ? matcher.group(1) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private TextView label(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(Color.WHITE);
        view.setTextSize(15f);
        view.setPadding(0, 18, 0, 6);
        return view;
    }

    private Button button(String text, View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setOnClickListener(listener);
        return button;
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(24, 26, 30));
        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("联机（陶瓦）");
        title.setTextColor(Color.WHITE);
        title.setTextSize(21f);
        title.setGravity(Gravity.START);
        root.addView(title);

        TextView hint = new TextView(this);
        hint.setText("房主：先在游戏里「对局域网开放」，再点创建房间，把房间号发给对方。\n加入：粘贴对方的房间号后点加入。");
        hint.setTextColor(Color.LTGRAY);
        hint.setTextSize(13f);
        hint.setPadding(0, 10, 0, 4);
        root.addView(hint);

        EditText room = new EditText(this);
        room.setHint("房间号");
        room.setHintTextColor(Color.GRAY);
        room.setTextColor(Color.WHITE);
        room.setInputType(InputType.TYPE_CLASS_TEXT);
        root.addView(room);

        EditText name = new EditText(this);
        name.setHint("你的名字（可留空）");
        name.setHintTextColor(Color.GRAY);
        name.setTextColor(Color.WHITE);
        name.setInputType(InputType.TYPE_CLASS_TEXT);
        root.addView(name);

        root.addView(button("创建房间（我是房主）", view -> {
            String error = TerracottaManager.startHosting(TerracottaActivity.this);
            if (error != null) {
                Toast.makeText(this, error, Toast.LENGTH_LONG).show();
            }
        }));
        root.addView(button("加入房间", view -> {
            String error = TerracottaManager.join(TerracottaActivity.this, room.getText().toString().trim(), name.getText().toString().trim());
            if (error != null) {
                Toast.makeText(this, error, Toast.LENGTH_LONG).show();
            }
        }));
        root.addView(button("复制房间号", view -> {
            String code = code(lastState);
            if (code == null) {
                Toast.makeText(this, "还没有房间号", Toast.LENGTH_SHORT).show();
                return;
            }
            ClipboardManager manager = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            manager.setPrimaryClip(ClipData.newPlainText("room", code));
            Toast.makeText(this, "已复制：" + code, Toast.LENGTH_SHORT).show();
        }));
        root.addView(button("停止联机", view -> TerracottaManager.stop()));
        root.addView(button("返回启动器", view -> finish()));

        status = new TextView(this);
        status.setTextColor(Color.rgb(140, 220, 160));
        status.setTextSize(12f);
        status.setPadding(0, 16, 0, 0);
        root.addView(status);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
        TerracottaManager.initialize(this);
        handler.post(refresh);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(refresh);
        super.onDestroy();
    }
}