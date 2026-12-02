package com.vidora.player.browser;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.vidora.player.R;
import com.vidora.player.data.AppDatabase;
import com.vidora.player.data.Bookmark;
import com.vidora.player.data.BrowserHistory;
import com.vidora.player.util.FormatUtils;

import java.util.ArrayList;
import java.util.List;

public class BrowserPanelActivity extends AppCompatActivity {

    public static final String EXTRA_MODE = "mode";
    public static final int MODE_BOOKMARKS = 0;
    public static final int MODE_HISTORY = 1;

    private int mode;
    private PanelAdapter adapter;
    private RecyclerView recycler;
    private View emptyState;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_browser_panel);
        com.vidora.player.util.InsetsUtils.applySystemBars(findViewById(R.id.root));
        mode = getIntent().getIntExtra(EXTRA_MODE, MODE_BOOKMARKS);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setTitle(mode == MODE_BOOKMARKS ? "Bookmarks" : "History");
        toolbar.setNavigationOnClickListener(v -> finish());

        if (mode == MODE_HISTORY) {
            toolbar.inflateMenu(R.menu.panel_menu);
            toolbar.setOnMenuItemClickListener(item -> {
                if (item.getItemId() == R.id.action_clear) {
                    confirmClear();
                    return true;
                }
                return false;
            });
        }

        recycler = findViewById(R.id.recycler);
        emptyState = findViewById(R.id.empty_state);
        TextView emptyTitle = emptyState.findViewById(R.id.empty_title);
        TextView emptyMessage = emptyState.findViewById(R.id.empty_message);
        emptyTitle.setText(mode == MODE_BOOKMARKS ? "No bookmarks yet" : "No history yet");
        emptyMessage.setText(mode == MODE_BOOKMARKS
                ? "Tap “Add bookmark” in the browser menu to save pages here."
                : "Pages you visit in the browser will appear here.");

        adapter = new PanelAdapter();
        recycler.setLayoutManager(new LinearLayoutManager(this));
        recycler.setAdapter(adapter);

        observe();
    }

    private void observe() {
        if (mode == MODE_BOOKMARKS) {
            AppDatabase.get().bookmarks().observeAll().observe(this, bookmarks -> {
                List<Row> rows = new ArrayList<>();
                if (bookmarks != null) {
                    for (Bookmark bookmark : bookmarks) {
                        rows.add(new Row(bookmark.title, bookmark.url, bookmark.id, false));
                    }
                }
                show(rows);
            });
        } else {
            AppDatabase.get().browserHistory().observeAll().observe(this, history -> {
                List<Row> rows = new ArrayList<>();
                if (history != null) {
                    for (BrowserHistory item : history) {
                        rows.add(new Row(item.title, item.url, item.id, true));
                    }
                }
                show(rows);
            });
        }
    }

    private void show(List<Row> rows) {
        adapter.submit(rows);
        recycler.setVisibility(rows.isEmpty() ? View.GONE : View.VISIBLE);
        emptyState.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void confirmClear() {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Clear history?")
                .setMessage("All browsing history stored on this device will be removed.")
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_clear, (dialog, which) ->
                        AppDatabase.run(() -> AppDatabase.get().browserHistory().clear()))
                .show();
    }

    static class Row {
        final String title;
        final String url;
        final long id;
        final boolean history;

        Row(String title, String url, long id, boolean history) {
            this.title = title;
            this.url = url;
            this.id = id;
            this.history = history;
        }
    }

    class PanelAdapter extends RecyclerView.Adapter<PanelAdapter.Holder> {

        private final List<Row> items = new ArrayList<>();

        void submit(List<Row> rows) {
            items.clear();
            items.addAll(rows);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_panel_row, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            Row row = items.get(position);
            holder.title.setText(row.title == null || row.title.isEmpty() ? row.url : row.title);
            holder.url.setText(row.url);
            holder.icon.setImageResource(row.history ? R.drawable.ic_history : R.drawable.ic_bookmark);
            holder.itemView.setOnClickListener(v -> {
                Intent intent = new Intent(BrowserPanelActivity.this,
                        com.vidora.player.main.MainActivity.class);
                intent.setAction(Intent.ACTION_VIEW);
                intent.setData(Uri.parse(row.url));
                intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(intent);
                finish();
            });
            holder.delete.setOnClickListener(v -> AppDatabase.run(() -> {
                if (row.history) {
                    AppDatabase.get().browserHistory().delete(row.id);
                } else {
                    AppDatabase.get().bookmarks().delete(row.id);
                }
            }));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class Holder extends RecyclerView.ViewHolder {
            final TextView title;
            final TextView url;
            final ImageView icon;
            final View delete;

            Holder(@NonNull View itemView) {
                super(itemView);
                title = itemView.findViewById(R.id.txt_title);
                url = itemView.findViewById(R.id.txt_url);
                icon = itemView.findViewById(R.id.img_icon);
                delete = itemView.findViewById(R.id.btn_delete);
            }
        }
    }
}
