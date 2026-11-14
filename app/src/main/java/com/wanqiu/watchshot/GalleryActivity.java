package com.wanqiu.watchshot;

import android.Manifest;
import android.app.Activity;
import android.app.PendingIntent;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class GalleryActivity extends Activity {

    private static final String TAG = "WatchShotGallery";
    private static final String SCREENSHOT_PATH = "Pictures/Screenshots";
    private static final int REQUEST_STORAGE = 1;
    private static final int REQUEST_DELETE = 2;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newFixedThreadPool(3);
    private final List<Shot> shots = new ArrayList<>();

    private GridView gridView;
    private TextView emptyView;
    private ShotAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_gallery);

        gridView = findViewById(R.id.grid);
        emptyView = findViewById(R.id.empty);
        adapter = new ShotAdapter();
        gridView.setAdapter(adapter);

        gridView.setOnItemClickListener((parent, view, position, id) -> {
            Shot shot = shots.get(position);
            Intent intent = new Intent(this, PreviewActivity.class);
            intent.setData(shot.uri);
            startActivity(intent);
        });
        gridView.setOnItemLongClickListener((parent, view, position, id) -> {
            deleteShot(shots.get(position));
            return true;
        });

        if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
            }, REQUEST_STORAGE);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_STORAGE) {
            loadShots();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_DELETE) {
            if (resultCode == RESULT_OK) {
                Toast.makeText(this, R.string.gallery_deleted, Toast.LENGTH_SHORT).show();
            }
            loadShots();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadShots();
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    private void loadShots() {
        executor.execute(() -> {
            List<Shot> loaded = queryShots();
            mainHandler.post(() -> {
                shots.clear();
                shots.addAll(loaded);
                adapter.notifyDataSetChanged();
                boolean empty = shots.isEmpty();
                emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
                gridView.setVisibility(empty ? View.GONE : View.VISIBLE);
            });
        });
    }

    private List<Shot> queryShots() {
        List<Shot> result = new ArrayList<>();
        String[] projection = {
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME
        };
        String selection = MediaStore.Images.Media.RELATIVE_PATH + " LIKE ?";
        String[] args = {SCREENSHOT_PATH + "%"};
        try (Cursor cursor = getContentResolver().query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection, selection, args,
                MediaStore.Images.Media.DATE_ADDED + " DESC")) {
            if (cursor != null) {
                int idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID);
                int nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME);
                while (cursor.moveToNext()) {
                    long id = cursor.getLong(idColumn);
                    Uri uri = ContentUris.withAppendedId(
                            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
                    result.add(new Shot(id, uri, cursor.getString(nameColumn)));
                }
            }
        } catch (Exception ignored) {
        }
        return result;
    }

    private void deleteShot(Shot shot) {
        try {
            int deleted = getContentResolver().delete(shot.uri, null, null);
            if (deleted > 0) {
                Toast.makeText(this, R.string.gallery_deleted, Toast.LENGTH_SHORT).show();
                loadShots();
            } else {
                requestDelete(shot);
            }
        } catch (SecurityException e) {
            requestDelete(shot);
        }
    }

    private void requestDelete(Shot shot) {
        try {
            PendingIntent pendingIntent = MediaStore.createDeleteRequest(
                    getContentResolver(), Collections.singletonList(shot.uri));
            startIntentSenderForResult(pendingIntent.getIntentSender(), REQUEST_DELETE,
                    null, 0, 0, 0);
        } catch (Exception e) {
            Toast.makeText(this, R.string.gallery_delete_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private Bitmap loadThumbnail(Uri uri, int targetSize) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, bounds);
            }
            int sample = 1;
            while (Math.min(bounds.outWidth, bounds.outHeight) / sample > targetSize * 2) {
                sample *= 2;
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                return BitmapFactory.decodeStream(in, null, options);
            }
        } catch (Exception e) {
            Log.w(TAG, "thumbnail failed: " + uri, e);
            return null;
        }
    }

    private static final class Shot {
        final long id;
        final Uri uri;
        final String name;

        Shot(long id, Uri uri, String name) {
            this.id = id;
            this.uri = uri;
            this.name = name;
        }
    }

    private final class ShotAdapter extends BaseAdapter {

        @Override
        public int getCount() {
            return shots.size();
        }

        @Override
        public Shot getItem(int position) {
            return shots.get(position);
        }

        @Override
        public long getItemId(int position) {
            return shots.get(position).id;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            ImageView imageView;
            if (convertView == null) {
                imageView = new SquareImageView(GalleryActivity.this);
                imageView.setScaleType(ImageView.ScaleType.CENTER_CROP);
                GradientDrawable background = new GradientDrawable();
                background.setColor(0xFF202020);
                background.setCornerRadius(dp(10));
                imageView.setBackground(background);
                imageView.setClipToOutline(true);
            } else {
                imageView = (ImageView) convertView;
            }

            Shot shot = getItem(position);
            imageView.setTag(shot.uri);
            imageView.setImageDrawable(null);
            imageView.setContentDescription(shot.name);

            executor.execute(() -> {
                Bitmap bitmap = loadThumbnail(shot.uri, dp(96));
                Bitmap result = bitmap;
                if (result == null) {
                    Log.w(TAG, "thumbnail null: " + shot.uri);
                }
                if (result != null) {
                    mainHandler.post(() -> {
                        if (shot.uri.equals(imageView.getTag())) {
                            imageView.setImageBitmap(result);
                        }
                    });
                }
            });
            return imageView;
        }
    }
}
