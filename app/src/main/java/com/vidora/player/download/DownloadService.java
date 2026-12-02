package com.vidora.player.download;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.vidora.player.R;
import com.vidora.player.data.AppDatabase;
import com.vidora.player.data.DownloadTask;
import com.vidora.player.data.Prefs;
import com.vidora.player.main.MainActivity;
import com.vidora.player.util.FormatUtils;
import com.vidora.player.util.NetworkUtils;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class DownloadService extends Service {

    private static final String TAG = "DownloadService";
    public static final String ACTION_ENQUEUE = "com.vidora.player.ENQUEUE";
    public static final String ACTION_START_QUEUE = "com.vidora.player.START_QUEUE";
    public static final String ACTION_PAUSE = "com.vidora.player.PAUSE";
    public static final String ACTION_RESUME = "com.vidora.player.RESUME";
    public static final String ACTION_CANCEL = "com.vidora.player.CANCEL";
    public static final String ACTION_RETRY = "com.vidora.player.RETRY";

    public static final String EXTRA_TASK = "task";
    public static final String EXTRA_ID = "id";

    private static final String CHANNEL_ID = "vidora_downloads";
    private static final int NOTIFICATION_ID = 4201;

    private final ExecutorService pool = Executors.newCachedThreadPool();
    private final Map<Long, TaskControl> active = new ConcurrentHashMap<>();
    private final AtomicInteger counter = new AtomicInteger();

    private static class TaskControl {
        final DownloadTask task;
        volatile boolean paused;
        volatile boolean cancelled;

        TaskControl(DownloadTask task) {
            this.task = task;
        }
    }

    // ------------------------------------------------------------------
    // Public helpers
    // ------------------------------------------------------------------

    public static void enqueue(Context context, DownloadTask task) {
        Intent intent = new Intent(context, DownloadService.class);
        intent.setAction(ACTION_ENQUEUE);
        intent.putExtra(EXTRA_TASK, task);
        ContextCompat.startForegroundService(context, intent);
    }

    public static void startQueue(Context context) {
        Intent intent = new Intent(context, DownloadService.class);
        intent.setAction(ACTION_START_QUEUE);
        ContextCompat.startForegroundService(context, intent);
    }

    public static void pause(Context context, long id) {
        send(context, ACTION_PAUSE, id);
    }

    public static void resume(Context context, long id) {
        send(context, ACTION_RESUME, id);
    }

    public static void cancel(Context context, long id) {
        send(context, ACTION_CANCEL, id);
    }

    public static void retry(Context context, long id) {
        send(context, ACTION_RETRY, id);
    }

    private static void send(Context context, String action, long id) {
        Intent intent = new Intent(context, DownloadService.class);
        intent.setAction(action);
        intent.putExtra(EXTRA_ID, id);
        ContextCompat.startForegroundService(context, intent);
    }

    // ------------------------------------------------------------------
    // Service lifecycle
    // ------------------------------------------------------------------

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
        startForeground(NOTIFICATION_ID, buildNotification("Preparing downloads…", -1, true));
        recoverInterrupted();
    }

    /**
     * A process kill leaves rows marked DOWNLOADING with no worker behind them.
     * Put them back in the queue so they resume from the last saved segment.
     */
    private void recoverInterrupted() {
        AppDatabase.run(() -> {
            List<DownloadTask> stale = AppDatabase.get().downloads()
                    .byStatus(DownloadTask.STATUS_DOWNLOADING);
            if (stale.isEmpty()) return;
            long now = System.currentTimeMillis();
            for (DownloadTask task : stale) {
                AppDatabase.get().downloads().updateStatus(task.id,
                        DownloadTask.STATUS_QUEUED, "", now);
            }
            scheduleQueue();
        });
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || intent.getAction() == null) {
            scheduleQueue();
            return START_STICKY;
        }
        String action = intent.getAction();
        switch (action) {
            case ACTION_ENQUEUE: {
                DownloadTask task = (DownloadTask) intent.getSerializableExtra(EXTRA_TASK);
                if (task != null) addTask(task);
                break;
            }
            case ACTION_START_QUEUE:
            case ACTION_RETRY: {
                long id = intent.getLongExtra(EXTRA_ID, -1);
                if (id > 0) {
                    AppDatabase.run(() -> {
                        DownloadTask task = AppDatabase.get().downloads().find(id);
                        if (task != null) {
                            task.status = DownloadTask.STATUS_QUEUED;
                            task.error = "";
                            task.segmentIndex = 0;
                            task.downloadedBytes = 0;
                            AppDatabase.get().downloads().update(task);
                            scheduleQueue();
                        }
                    });
                } else {
                    scheduleQueue();
                }
                break;
            }
            case ACTION_PAUSE: {
                long id = intent.getLongExtra(EXTRA_ID, -1);
                TaskControl control = active.get(id);
                if (control != null) {
                    control.paused = true;
                } else {
                    AppDatabase.run(() -> AppDatabase.get().downloads()
                            .updateStatus(id, DownloadTask.STATUS_PAUSED, "", System.currentTimeMillis()));
                }
                break;
            }
            case ACTION_RESUME: {
                long id = intent.getLongExtra(EXTRA_ID, -1);
                AppDatabase.run(() -> {
                    DownloadTask task = AppDatabase.get().downloads().find(id);
                    if (task != null) {
                        task.status = DownloadTask.STATUS_QUEUED;
                        task.error = "";
                        AppDatabase.get().downloads().update(task);
                        scheduleQueue();
                    }
                });
                break;
            }
            case ACTION_CANCEL: {
                long id = intent.getLongExtra(EXTRA_ID, -1);
                TaskControl control = active.get(id);
                if (control != null) control.cancelled = true;
                AppDatabase.run(() -> AppDatabase.get().downloads().delete(id));
                File temp = new File(getCacheDir(), "dl_" + id + ".part");
                if (temp.exists()) temp.delete();
                // Nothing may be left to do; make sure the foreground service stops.
                checkQueueEmpty();
                break;
            }
            default:
                break;
        }
        updateNotification();
        return START_STICKY;
    }

    private void addTask(DownloadTask task) {
        AppDatabase.run(() -> {
            DownloadTask existing = AppDatabase.get().downloads().findByUrl(task.url);
            if (existing != null && existing.status != DownloadTask.STATUS_FAILED) {
                notifyMessage("Already in downloads", existing.title);
                scheduleQueue();
                return;
            }
            long id = AppDatabase.get().downloads().insert(task);
            task.id = id;
            scheduleQueue();
        });
    }

    // ------------------------------------------------------------------
    // Queue management
    // ------------------------------------------------------------------

    private synchronized void scheduleQueue() {
        int limit = Math.max(1, Prefs.getMaxConcurrentDownloads());
        if (active.size() >= limit) return;

        AppDatabase.run(() -> {
            List<DownloadTask> queued = AppDatabase.get().downloads()
                    .byStatus(DownloadTask.STATUS_QUEUED);
            for (DownloadTask task : queued) {
                synchronized (DownloadService.this) {
                    if (active.size() >= limit) break;
                    if (active.containsKey(task.id)) continue;
                }
                if (Prefs.isWifiOnly() && !NetworkUtils.isWifi(this)) {
                    AppDatabase.get().downloads().updateStatus(task.id,
                            DownloadTask.STATUS_QUEUED, "Waiting for Wi-Fi", System.currentTimeMillis());
                    continue;
                }
                startTask(task);
            }
            if (active.isEmpty()) {
                checkQueueEmpty();
            }
        });
    }

    private void startTask(DownloadTask task) {
        TaskControl control = new TaskControl(task);
        active.put(task.id, control);
        counter.incrementAndGet();
        pool.execute(() -> runTask(control));
        updateNotification();
    }

    private void runTask(TaskControl control) {
        DownloadTask task = control.task;
        task.status = DownloadTask.STATUS_DOWNLOADING;
        task.error = "";
        AppDatabase.get().downloads().update(task);

        File temp = new File(getCacheDir(), "dl_" + task.id + ".part");
        long[] last = {System.currentTimeMillis(), 0};
        int[] lastSegment = {task.segmentIndex};

        try {
            Downloader.download(task, temp, new Downloader.Listener() {
                @Override
                public void onProgress(long downloaded, long total, int segmentIndex) {
                    task.downloadedBytes = downloaded;
                    if (total > 0) task.totalBytes = total;
                    task.segmentIndex = segmentIndex;
                    long now = System.currentTimeMillis();
                    // Persist every new segment right away so a hard kill cannot
                    // make an HLS/DASH download resume and duplicate segments.
                    if (segmentIndex != lastSegment[0]) {
                        lastSegment[0] = segmentIndex;
                        AppDatabase.get().downloads().updateSegment(task.id, segmentIndex,
                                downloaded, now);
                    }
                    if (now - last[0] > 800) {
                        long delta = downloaded - last[1];
                        task.speedBps = delta > 0 ? (delta * 1000L) / Math.max(1, now - last[0]) : 0;
                        last[0] = now;
                        last[1] = downloaded;
                        AppDatabase.get().downloads().updateProgress(task.id, downloaded,
                                task.totalBytes, task.speedBps, now);
                    }
                }

                @Override
                public boolean isCancelled() {
                    return control.cancelled || control.paused;
                }
            });

            if (control.cancelled) {
                temp.delete();
                return;
            }

            String baseName = FormatUtils.sanitizeFileName(task.fileName);
            String extension = Downloader.suggestExtension(task);
            if (DownloadTask.TYPE_HLS.equals(task.type) && isFragmentedMp4(temp)) {
                // HLS with EXT-X-MAP produces an fMP4 file, not an MPEG-TS one.
                extension = ".mp4";
            }
            String fileName = baseName.toLowerCase().endsWith(extension) ? baseName
                    : baseName + extension;
            String mime = DownloadStorage.mimeFor(fileName);
            String path = DownloadStorage.save(this, temp, fileName, mime);

            task.status = DownloadTask.STATUS_COMPLETED;
            task.filePath = path;
            task.totalBytes = temp.length();
            task.downloadedBytes = task.totalBytes;
            task.speedBps = 0;
            task.error = "";
            AppDatabase.get().downloads().update(task);
            temp.delete();
            notifyMessage("Download complete", task.title);
        } catch (Downloader.CancelledException cancelled) {
            if (control.cancelled) {
                temp.delete();
            } else {
                task.status = DownloadTask.STATUS_PAUSED;
                task.downloadedBytes = temp.length();
                task.speedBps = 0;
                AppDatabase.get().downloads().update(task);
            }
        } catch (Exception e) {
            Log.w(TAG, "Download failed", e);
            task.status = DownloadTask.STATUS_FAILED;
            task.error = e.getMessage() == null ? "Download failed" : e.getMessage();
            task.speedBps = 0;
            AppDatabase.get().downloads().update(task);
            notifyMessage("Download failed", task.title);
            if (temp.exists()) temp.delete();
        } finally {
            active.remove(task.id);
            counter.decrementAndGet();
            scheduleQueue();
            updateNotification();
            maybeStop();
        }
    }

    private void checkQueueEmpty() {
        AppDatabase.run(() -> {
            List<DownloadTask> queued = AppDatabase.get().downloads()
                    .byStatus(DownloadTask.STATUS_QUEUED);
            if (queued.isEmpty() && active.isEmpty()) {
                maybeStop();
            }
        });
    }

    private void maybeStop() {
        synchronized (this) {
            if (!active.isEmpty()) return;
            List<DownloadTask> queued = AppDatabase.get().downloads()
                    .byStatus(DownloadTask.STATUS_QUEUED);
            if (queued.isEmpty()) {
                stopForeground(true);
                stopSelf();
            }
        }
    }

    // ------------------------------------------------------------------
    // Notifications
    // ------------------------------------------------------------------

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                    "Downloads", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Video download progress");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }
    }

    private Notification buildNotification(String text, int progress, boolean indeterminate) {
        Intent open = new Intent(this, MainActivity.class);
        open.putExtra("tab", "downloads");
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pending = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Vidora downloads")
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(pending)
                .setPriority(NotificationCompat.PRIORITY_LOW);

        if (indeterminate) {
            builder.setProgress(0, 0, true);
        } else if (progress >= 0) {
            builder.setProgress(100, progress, false);
        }
        return builder.build();
    }

    private void updateNotification() {
        if (!Prefs.isDownloadNotifications() && active.isEmpty()) return;
        if (active.isEmpty()) {
            NotificationManager manager = (NotificationManager)
                    getSystemService(NOTIFICATION_SERVICE);
            if (manager != null) manager.cancel(NOTIFICATION_ID);
            return;
        }
        long downloaded = 0;
        long total = 0;
        for (TaskControl control : active.values()) {
            downloaded += control.task.downloadedBytes;
            if (control.task.totalBytes > 0) total += control.task.totalBytes;
        }
        int progress = total > 0 ? (int) (downloaded * 100 / total) : -1;
        String text = active.size() + " active · " + FormatUtils.bytes(downloaded)
                + (total > 0 ? " of " + FormatUtils.bytes(total) : "");
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager != null) {
            manager.notify(NOTIFICATION_ID,
                    buildNotification(text, progress, progress < 0));
        }
    }

    private static boolean isFragmentedMp4(File file) {
        if (file == null || !file.exists() || file.length() < 12) return false;
        try (java.io.FileInputStream in = new java.io.FileInputStream(file)) {
            byte[] header = new byte[12];
            int read = in.read(header);
            return read >= 8 && header[4] == 'f' && header[5] == 't'
                    && header[6] == 'y' && header[7] == 'p';
        } catch (Exception e) {
            return false;
        }
    }

    private void notifyMessage(String title, String text) {
        if (!Prefs.isDownloadNotifications()) return;
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT);
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager != null) manager.notify((int) (System.currentTimeMillis() % 100000), builder.build());
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        pool.shutdownNow();
        super.onDestroy();
    }
}
