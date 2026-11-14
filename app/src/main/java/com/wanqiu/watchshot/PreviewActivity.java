package com.wanqiu.watchshot;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;
import android.widget.Toast;

import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class PreviewActivity extends Activity {

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_preview);

        Uri uri = getIntent().getData();
        if (uri == null) {
            finish();
            return;
        }

        ImageView imageView = findViewById(R.id.preview);
        findViewById(R.id.preview_root).setOnClickListener(v -> finish());

        executor.execute(() -> {
            Bitmap bitmap = null;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                bitmap = BitmapFactory.decodeStream(in);
            } catch (Exception ignored) {
            }
            Bitmap result = bitmap;
            mainHandler.post(() -> {
                if (result == null) {
                    Toast.makeText(this, R.string.gallery_preview_failed, Toast.LENGTH_SHORT).show();
                    finish();
                    return;
                }
                imageView.setImageBitmap(result);
            });
        });
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }
}
