package dev.mmrock9.azahar3dtoggle;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Small helpers for reading and writing files inside the folder the user granted access to. */
final class SafFiles {

    private SafFiles() {}

    static final class Doc {
        final String id;
        final String name;
        final String mime;

        Doc(String id, String name, String mime) {
            this.id = id;
            this.name = name;
            this.mime = mime;
        }

        boolean isDir() {
            return DocumentsContract.Document.MIME_TYPE_DIR.equals(mime);
        }
    }

    static List<Doc> children(ContentResolver cr, Uri tree, String parentId) {
        List<Doc> out = new ArrayList<>();
        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId);
        String[] cols = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
        };
        try (Cursor c = cr.query(childrenUri, cols, null, null, null)) {
            if (c == null) return out;
            while (c.moveToNext()) {
                out.add(new Doc(c.getString(0), c.getString(1), c.getString(2)));
            }
        } catch (Exception ignored) {
            // Permission revoked or folder gone: caller treats as "not found".
        }
        return out;
    }

    static Doc child(ContentResolver cr, Uri tree, String parentId, String name) {
        for (Doc d : children(cr, tree, parentId)) {
            if (d.name != null && d.name.equalsIgnoreCase(name)) return d;
        }
        return null;
    }

    /** The Azahar "config" folder: either <picked>/config, or the picked folder itself. */
    static String findConfigDirId(ContentResolver cr, Uri tree) {
        String rootId = DocumentsContract.getTreeDocumentId(tree);
        Doc configDir = child(cr, tree, rootId, "config");
        if (configDir != null && configDir.isDir() && child(cr, tree, configDir.id, "config.ini") != null) {
            return configDir.id;
        }
        if (child(cr, tree, rootId, "config.ini") != null) return rootId;
        return null;
    }

    static Uri findConfigIni(ContentResolver cr, Uri tree) {
        String dirId = findConfigDirId(cr, tree);
        if (dirId == null) return null;
        Doc ini = child(cr, tree, dirId, "config.ini");
        return ini == null ? null : DocumentsContract.buildDocumentUriUsingTree(tree, ini.id);
    }

    /** Per-game settings files (config/custom/*.ini). */
    static List<Uri> findPerGameInis(ContentResolver cr, Uri tree) {
        List<Uri> out = new ArrayList<>();
        String dirId = findConfigDirId(cr, tree);
        if (dirId == null) return out;
        Doc custom = child(cr, tree, dirId, "custom");
        if (custom == null || !custom.isDir()) return out;
        for (Doc d : children(cr, tree, custom.id)) {
            if (d.name != null && d.name.toLowerCase().endsWith(".ini")) {
                out.add(DocumentsContract.buildDocumentUriUsingTree(tree, d.id));
            }
        }
        return out;
    }

    static String read(ContentResolver cr, Uri doc) throws IOException {
        try (InputStream in = cr.openInputStream(doc)) {
            if (in == null) throw new FileNotFoundException(doc.toString());
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int n;
            while ((n = in.read(chunk)) > 0) buf.write(chunk, 0, n);
            return new String(buf.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    /** Overwrites the whole file ("wt" = write + truncate, the same mode Azahar itself uses). */
    static void write(ContentResolver cr, Uri doc, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        OutputStream out;
        try {
            out = cr.openOutputStream(doc, "wt");
        } catch (IllegalArgumentException | FileNotFoundException e) {
            out = cr.openOutputStream(doc, "rwt");
        }
        if (out == null) throw new FileNotFoundException(doc.toString());
        try {
            out.write(bytes);
            out.flush();
        } finally {
            out.close();
        }
    }
}
