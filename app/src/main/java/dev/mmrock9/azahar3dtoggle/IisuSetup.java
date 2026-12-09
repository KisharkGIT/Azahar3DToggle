package dev.mmrock9.azahar3dtoggle;

import android.content.ContentResolver;
import android.net.Uri;
import android.provider.DocumentsContract;

import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Registers this app as a 3DS "emulator" in iiSU, by adding an entry to iiSU's own emulator list
 * (Android/media/com.iisulauncher/iiSULauncher/Emuladores/emuladores.json) next to Azahar's,
 * the same way community add-ons such as Azahar Interceptor do. The files are edited as text, so
 * everything else in them stays exactly as it was, and each one is checked to still be valid JSON
 * before it's written back. The originals are kept as .bak files.
 */
final class IisuSetup {

    static final String ID = "AZAHAR3DTOGGLE";
    static final String NAME = "Azahar 3D Toggle";
    static final String EMULATORS = "emuladores.json";
    static final String SUPPORTED = "supported_emuladores.json";
    /** Where iiSU keeps them, as a documents-provider id for the folder picker's starting point. */
    static final String FOLDER_DOC_ID = "primary:Android/media/com.iisulauncher/iiSULauncher/Emuladores";

    private IisuSetup() {}

    static String command(String pkg, String activity) {
        return pkg + "/" + activity + " --activity-clear-task --activity-clear-top"
                + " -a android.intent.action.VIEW -d %ROM_URI%";
    }

    /** Our entry, indented to sit with the others. */
    static String emulatorEntry(String pkg, String indent) {
        String i1 = indent + "  ", i2 = i1 + "  ", i3 = i2 + "  ";
        return indent + "{\n"
                + i1 + "\"id\": \"" + ID + "\",\n"
                + i1 + "\"name\": \"" + NAME + "\",\n"
                + i1 + "\"routeType\": \"uri\",\n"
                + i1 + "\"commands\": [\n"
                + i2 + "{\n"
                + i3 + "\"description\": \"Auto: 3D in the glasses when they're plugged in, 2D on the Thor when not\",\n"
                + i3 + "\"command\": \"" + command(pkg, ".PlayAuto") + "\"\n"
                + i2 + "},\n"
                + i2 + "{\n"
                + i3 + "\"description\": \"Always in the glasses (3D)\",\n"
                + i3 + "\"command\": \"" + command(pkg, ".PlayInGlassesActivity") + "\"\n"
                + i2 + "}\n"
                + i1 + "],\n"
                + i1 + "\"packages\": [\n"
                + i2 + "\"" + pkg + "\"\n"
                + i1 + "]\n"
                + indent + "}";
    }

    static String supportedEntry(String pkg, String indent) {
        return indent + "{\n"
                + indent + "  \"name\": \"" + NAME + "\",\n"
                + indent + "  \"packages\": [\n"
                + indent + "    \"" + pkg + "\"\n"
                + indent + "  ]\n"
                + indent + "}";
    }

    // ---- editing the text --------------------------------------------------------------------

    /** Start and end (inclusive) of the innermost {...} around pos, or null. Skips strings. */
    static int[] enclosingObject(String s, int pos) {
        Deque<Integer> open = new ArrayDeque<>();
        boolean inString = false;
        for (int i = 0; i < pos && i < s.length(); i++) {
            char c = s.charAt(i);
            if (inString) {
                if (c == '\\') i++;
                else if (c == '"') inString = false;
            } else if (c == '"') {
                inString = true;
            } else if (c == '{') {
                open.push(i);
            } else if (c == '}') {
                if (!open.isEmpty()) open.pop();
            }
        }
        if (open.isEmpty()) return null;
        int start = open.peek();
        int end = matchingClose(s, start);
        return end < 0 ? null : new int[] {start, end};
    }

    static int matchingClose(String s, int start) {
        int depth = 0;
        boolean inString = false;
        for (int i = start; i < s.length(); i++) {
            char c = s.charAt(i);
            if (inString) {
                if (c == '\\') i++;
                else if (c == '"') inString = false;
            } else if (c == '"') {
                inString = true;
            } else if (c == '{' || c == '[') {
                depth++;
            } else if (c == '}' || c == ']') {
                depth--;
                if (depth == 0) return i;
            }
        }
        return -1;
    }

    static String indentAt(String s, int pos) {
        int lineStart = s.lastIndexOf('\n', pos - 1) + 1;
        int i = lineStart;
        while (i < pos && (s.charAt(i) == ' ' || s.charAt(i) == '\t')) i++;
        return s.substring(lineStart, i);
    }

    static boolean validJson(String s) {
        try {
            JSONTokener t = new JSONTokener(s);
            t.nextValue();
            return !t.more() || t.nextClean() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Adds (or refreshes) our emulator entry right after Azahar's. Returns the new text, the same
     * text if it was already up to date, or null if there was no Azahar entry to sit next to.
     */
    static String patchEmulators(String s, String pkg) {
        Matcher ours = Pattern.compile("\"id\"\\s*:\\s*\"" + ID + "\"").matcher(s);
        if (ours.find()) {
            int[] obj = enclosingObject(s, ours.start());
            if (obj == null) return null;
            String entry = emulatorEntry(pkg, indentAt(s, obj[0])).trim();
            String current = s.substring(obj[0], obj[1] + 1);
            if (current.equals(entry)) return s;
            return s.substring(0, obj[0]) + entry + s.substring(obj[1] + 1);
        }
        Matcher azahar = Pattern.compile("\"id\"\\s*:\\s*\"AZAHAR\"").matcher(s);
        int anchor = -1;
        if (azahar.find()) {
            anchor = azahar.start();
        } else {
            // Any emulator entry will do as a neighbour
            Matcher any = Pattern.compile("\"routeType\"\\s*:").matcher(s);
            if (any.find()) anchor = any.start();
        }
        if (anchor < 0) return null;
        int[] obj = enclosingObject(s, anchor);
        if (obj == null) return null;
        String indent = indentAt(s, obj[0]);
        return s.substring(0, obj[1] + 1) + ",\n" + emulatorEntry(pkg, indent) + s.substring(obj[1] + 1);
    }

    /** Lists us next to Azahar in the "installed emulators" detection list. */
    static String patchSupported(String s, String pkg) {
        if (s.contains("\"" + pkg + "\"")) return s;
        Matcher azahar = Pattern.compile("\"(org\\.azahar_emu\\.azahar|io\\.github\\.lime3ds\\.android)\"").matcher(s);
        if (!azahar.find()) {
            Matcher any = Pattern.compile("\"packages\"\\s*:").matcher(s);
            if (!any.find()) return null;
            int[] obj = enclosingObject(s, any.start());
            if (obj == null) return null;
            return s.substring(0, obj[1] + 1) + ",\n" + supportedEntry(pkg, indentAt(s, obj[0])) + s.substring(obj[1] + 1);
        }
        int[] obj = enclosingObject(s, azahar.start());
        if (obj == null) return null;
        return s.substring(0, obj[1] + 1) + ",\n" + supportedEntry(pkg, indentAt(s, obj[0])) + s.substring(obj[1] + 1);
    }

    // ---- files in the folder the user picked -----------------------------------------------

    static final class Result {
        boolean emulatorsDone, supportedDone, alreadyThere;
        String problem;
    }

    /** Finds a file by name in the picked folder or up to two levels below it. */
    static Uri find(ContentResolver cr, Uri tree, String name) {
        return find(cr, tree, DocumentsContract.getTreeDocumentId(tree), name, 0);
    }

    private static Uri find(ContentResolver cr, Uri tree, String docId, String name, int depth) {
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId);
        List<String> dirs = new ArrayList<>();
        try (android.database.Cursor c = cr.query(children, new String[] {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE}, null, null, null)) {
            while (c != null && c.moveToNext()) {
                String id = c.getString(0), n = c.getString(1), mime = c.getString(2);
                if (name.equalsIgnoreCase(n)) return DocumentsContract.buildDocumentUriUsingTree(tree, id);
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) dirs.add(id);
            }
        } catch (Exception e) {
            return null;
        }
        if (depth >= 2) return null;
        for (String d : dirs) {
            Uri u = find(cr, tree, d, name, depth + 1);
            if (u != null) return u;
        }
        return null;
    }

    static String read(ContentResolver cr, Uri u) throws Exception {
        try (InputStream in = cr.openInputStream(u)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    static void write(ContentResolver cr, Uri u, String text) throws Exception {
        try (OutputStream out = cr.openOutputStream(u, "wt")) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    /** Keeps the first original as "<name>.bak" next to it. */
    static void backup(ContentResolver cr, Uri tree, Uri file, String name, String text) {
        try {
            if (find(cr, tree, name + ".bak") != null) return;
            String parentId = DocumentsContract.getDocumentId(file);
            int slash = parentId.lastIndexOf('/');
            if (slash < 0) return;
            Uri parent = DocumentsContract.buildDocumentUriUsingTree(tree, parentId.substring(0, slash));
            Uri bak = DocumentsContract.createDocument(cr, parent, "application/octet-stream", name + ".bak");
            if (bak != null) write(cr, bak, text);
        } catch (Exception ignored) {
        }
    }

    /** True if iiSU's emulator list already has us. */
    static boolean isAdded(ContentResolver cr, Uri tree) {
        try {
            Uri f = find(cr, tree, EMULATORS);
            return f != null && read(cr, f).contains("\"" + ID + "\"");
        } catch (Exception e) {
            return false;
        }
    }

    static Result apply(ContentResolver cr, Uri tree, String pkg) {
        Result r = new Result();
        try {
            Uri emu = find(cr, tree, EMULATORS);
            if (emu == null) {
                r.problem = "Couldn't find " + EMULATORS + " in that folder. Pick iiSU's Emuladores folder "
                        + "(Android/media/com.iisulauncher/iiSULauncher/Emuladores).";
                return r;
            }
            String text = read(cr, emu);
            String patched = patchEmulators(text, pkg);
            if (patched == null) {
                r.problem = EMULATORS + " doesn't look like iiSU's emulator list (no Azahar entry found). Nothing was changed.";
                return r;
            }
            if (!validJson(patched)) {
                r.problem = "Adding the entry would have broken " + EMULATORS + ", so nothing was changed.";
                return r;
            }
            if (patched.equals(text)) {
                r.alreadyThere = true;
            } else {
                backup(cr, tree, emu, EMULATORS, text);
                write(cr, emu, patched);
            }
            r.emulatorsDone = true;

            Uri sup = find(cr, tree, SUPPORTED);
            if (sup != null) {
                String st = read(cr, sup);
                String sp = patchSupported(st, pkg);
                if (sp != null && validJson(sp)) {
                    if (!sp.equals(st)) {
                        backup(cr, tree, sup, SUPPORTED, st);
                        write(cr, sup, sp);
                    }
                    r.supportedDone = true;
                }
            }
        } catch (Exception e) {
            r.problem = "Couldn't edit iiSU's files: " + e.getMessage();
        }
        return r;
    }
}
