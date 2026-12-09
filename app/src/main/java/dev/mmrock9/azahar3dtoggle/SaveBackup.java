package dev.mmrock9.azahar3dtoggle;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.io.BufferedOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Zips your 3DS game saves into <Azahar folder>/backups/saves-<date>_<time>.zip.
 *
 * Saves live under sdmc/Nintendo 3DS: each game's "data" folder (inside "title") and the shared
 * "extdata". Installed game files ("content") are skipped, they're large and not saves.
 * Azahar's save states can be included too.
 */
final class SaveBackup {

    static final class Result {
        String name;   // file name of the backup, or null when there was nothing to back up
        int files;
        long bytes;
    }

    private static final class Item {
        final String path;
        final String id;

        Item(String path, String id) {
            this.path = path;
            this.id = id;
        }
    }

    private SaveBackup() {}

    /** True for files that are game saves (paths relative to "sdmc/Nintendo 3DS"). */
    static boolean isSave(String path) {
        String[] parts = path.toLowerCase(Locale.ROOT).split("/");
        boolean title = false;
        boolean dataAfterTitle = false;
        for (String p : parts) {
            if (p.equals("content")) return false;
            if (p.equals("extdata")) return true;
            if (p.equals("title")) title = true;
            else if (title && p.equals("data")) dataAfterTitle = true;
        }
        return dataAfterTitle;
    }

    static Result run(Context ctx, Uri tree, boolean includeStates) throws Exception {
        ContentResolver cr = ctx.getContentResolver();
        String rootId = DocumentsContract.getTreeDocumentId(tree);
        List<Item> items = new ArrayList<>();
        SafFiles.Doc sdmc = SafFiles.child(cr, tree, rootId, "sdmc");
        if (sdmc != null) {
            SafFiles.Doc n3ds = SafFiles.child(cr, tree, sdmc.id, "Nintendo 3DS");
            if (n3ds != null) collect(cr, tree, n3ds.id, "", items, true);
        }
        int saveCount = items.size();
        if (includeStates) {
            SafFiles.Doc states = SafFiles.child(cr, tree, rootId, "states");
            if (states != null) collect(cr, tree, states.id, "", items, false);
        }
        Result r = new Result();
        if (items.isEmpty()) return r;

        SafFiles.Doc backups = SafFiles.child(cr, tree, rootId, "backups");
        Uri backupsDir = backups != null
                ? DocumentsContract.buildDocumentUriUsingTree(tree, backups.id)
                : DocumentsContract.createDocument(cr, DocumentsContract.buildDocumentUriUsingTree(tree, rootId),
                        DocumentsContract.Document.MIME_TYPE_DIR, "backups");
        if (backupsDir == null) throw new Exception("couldn't create the backups folder");

        String name = "saves-" + new SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(new Date()) + ".zip";
        Uri zip = DocumentsContract.createDocument(cr, backupsDir, "application/zip", name);
        if (zip == null) throw new Exception("couldn't create " + name);

        byte[] buf = new byte[64 * 1024];
        try (OutputStream os = cr.openOutputStream(zip, "w");
             ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(os))) {
            for (int i = 0; i < items.size(); i++) {
                Item it = items.get(i);
                String entry = (i < saveCount ? "sdmc/Nintendo 3DS/" : "states/") + it.path;
                zos.putNextEntry(new ZipEntry(entry));
                try (InputStream in = cr.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, it.id))) {
                    int n;
                    while (in != null && (n = in.read(buf)) > 0) {
                        zos.write(buf, 0, n);
                        r.bytes += n;
                    }
                }
                zos.closeEntry();
                r.files++;
            }
        }
        r.name = name;
        return r;
    }

    private static void collect(ContentResolver cr, Uri tree, String dirId, String prefix,
                                List<Item> out, boolean savesOnly) {
        for (SafFiles.Doc d : SafFiles.children(cr, tree, dirId)) {
            if (d.name == null) continue;
            String path = prefix.isEmpty() ? d.name : prefix + "/" + d.name;
            if (d.isDir()) {
                if (savesOnly && d.name.equalsIgnoreCase("content")) continue;
                collect(cr, tree, d.id, path, out, savesOnly);
            } else if (!savesOnly || isSave(path)) {
                out.add(new Item(path, d.id));
            }
        }
    }
}
