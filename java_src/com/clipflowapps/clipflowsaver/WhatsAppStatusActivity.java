package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Color;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

public class WhatsAppStatusActivity extends Activity {
    private static final int REQ_WA_TREE = 4101;
    private static final String PREF = "mytube_wa_status";
    private static final String KEY_TREE = "wa_tree_uri";

    private LinearLayout listLayout;
    private TextView infoTxt;
    private final List<String[]> items = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#10141C"));
        root.setPadding(28, 42, 28, 28);

        TextView title = new TextView(this);
        title.setText("WhatsApp Status Saver");
        title.setTextColor(Color.WHITE);
        title.setTextSize(20);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        infoTxt = new TextView(this);
        infoTxt.setText("Pehle WhatsApp mein status dekh lein, phir yahan se save karein.");
        infoTxt.setTextColor(Color.parseColor("#B0BEC5"));
        infoTxt.setTextSize(13);
        infoTxt.setPadding(0, 14, 0, 18);
        infoTxt.setGravity(Gravity.CENTER);
        root.addView(infoTxt);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);

        Button pickBtn = makeBtn("Folder Chuno", "#1976D2");
        pickBtn.setOnClickListener(v -> requestWaFolder(false));
        btnRow.addView(pickBtn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button bizBtn = makeBtn("WA Business", "#00796B");
        bizBtn.setOnClickListener(v -> requestWaFolder(true));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        bp.setMargins(12, 0, 0, 0);
        btnRow.addView(bizBtn, bp);

        root.addView(btnRow);

        ScrollView sv = new ScrollView(this);
        listLayout = new LinearLayout(this);
        listLayout.setOrientation(LinearLayout.VERTICAL);
        listLayout.setPadding(0, 18, 0, 18);
        sv.addView(listLayout);
        root.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        Button closeBtn = makeBtn("Band Karo", "#37474F");
        closeBtn.setOnClickListener(v -> finish());
        root.addView(closeBtn);

        setContentView(root);
        loadSavedTree();
    }

    private Button makeBtn(String txt, String hex) {
        Button b = new Button(this);
        b.setText(txt);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(Color.parseColor(hex));
        b.setAllCaps(false);
        return b;
    }

    private void requestWaFolder(boolean business) {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            if (Build.VERSION.SDK_INT >= 26) {
                String rel = business
                    ? "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses"
                    : "Android/media/com.whatsapp/WhatsApp/Media/.Statuses";
                Uri initial = Uri.parse("content://com.android.externalstorage.documents/document/primary:" + Uri.encode(rel));
                intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, initial);
            }
            startActivityForResult(intent, REQ_WA_TREE);
        } catch (Exception e) {
            Toast.makeText(this, "Folder picker nahi khul paya", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_WA_TREE && res == RESULT_OK && data != null && data.getData() != null) {
            Uri treeUri = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {}
            getSharedPreferences(PREF, MODE_PRIVATE).edit().putString(KEY_TREE, treeUri.toString()).apply();
            loadStatusesFromTree(treeUri);
        }
    }

    private void loadSavedTree() {
        String saved = getSharedPreferences(PREF, MODE_PRIVATE).getString(KEY_TREE, null);
        if (saved != null) {
            loadStatusesFromTree(Uri.parse(saved));
        } else {
            infoTxt.setText("Neeche 'Folder Chuno' dabakar WhatsApp .Statuses folder allow karein.");
        }
    }

    private void loadStatusesFromTree(Uri treeUri) {
        listLayout.removeAllViews();
        items.clear();
        try {
            String docId = DocumentsContract.getTreeDocumentId(treeUri);
            Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId);
            String[] cols = new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            };
            ContentResolver cr = getContentResolver();
            try (Cursor c = cr.query(childrenUri, cols, null, null, null)) {
                if (c != null) {
                    while (c.moveToNext()) {
                        String id = c.getString(0);
                        String name = c.getString(1);
                        String mime = c.getString(2);
                        if (name == null || name.startsWith(".")) continue;
                        String low = name.toLowerCase();
                        if (low.endsWith(".jpg") || low.endsWith(".jpeg") || low.endsWith(".png") || low.endsWith(".mp4") || low.endsWith(".webp")) {
                            Uri fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id);
                            items.add(new String[]{name, fileUri.toString(), mime != null ? mime : ""});
                        }
                    }
                }
            }
        } catch (Exception e) {
            infoTxt.setText("Folder access dubara allow karein ('Folder Chuno' dabayein).");
            return;
        }

        if (items.isEmpty()) {
            infoTxt.setText("Koi status nahi mila. Pehle WhatsApp mein status dekhein, phir refresh karein.");
            return;
        }

        infoTxt.setText("Total " + items.size() + " WhatsApp Status mile:");
        for (String[] it : items) {
            String name = it[0];
            Uri fUri = Uri.parse(it[1]);
            boolean isVid = name.toLowerCase().endsWith(".mp4");

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setBackgroundColor(Color.parseColor("#1C2331"));
            row.setPadding(20, 18, 20, 18);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rp.setMargins(0, 0, 0, 12);

            TextView tv = new TextView(this);
            tv.setText((isVid ? "[Video] " : "[Photo] ") + name);
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(14);
            row.addView(tv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            Button saveBtn = makeBtn("Save", "#2E7D32");
            saveBtn.setOnClickListener(v -> saveStatusFile(fUri, name));
            row.addView(saveBtn);

            listLayout.addView(row, rp);
        }
    }

    private void saveStatusFile(Uri srcUri, String name) {
        try {
            File outDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "MyTube/WhatsAppStatus");
            if (!outDir.exists()) outDir.mkdirs();
            File outFile = new File(outDir, name);
            try (InputStream in = getContentResolver().openInputStream(srcUri);
                 FileOutputStream out = new FileOutputStream(outFile)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            MediaScannerConnection.scanFile(this, new String[]{outFile.getAbsolutePath()}, null, null);
            Toast.makeText(this, "Status saved! Gallery mein check karein.", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Save nahi ho paya: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }
}
