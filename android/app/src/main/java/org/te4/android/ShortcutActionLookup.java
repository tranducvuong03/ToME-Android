package org.te4.android;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

final class ShortcutActionLookup {
    private final TE4Activity activity;
    private Map<String, ShortcutActionBinding> shortcutActionBindings;

    ShortcutActionLookup(TE4Activity activity) {
        this.activity = activity;
    }

    String findActions(int keycode) throws IOException {
        if (shortcutActionBindings == null) {
            shortcutActionBindings = loadShortcutActionBindings();
        }

        Map<String, List<String>> remappedBindings = loadRemappedKeyBindings();
        LinkedHashSet<String> actions = new LinkedHashSet<>();
        for (Map.Entry<String, ShortcutActionBinding> entry
                : shortcutActionBindings.entrySet()) {
            ShortcutActionBinding action = entry.getValue();
            List<String> bindings = remappedBindings.containsKey(entry.getKey())
                    ? remappedBindings.get(entry.getKey()) : action.defaultBindings;
            for (String binding : bindings) {
                if (isShortcutBinding(binding, keycode)) {
                    actions.add(action.name);
                    break;
                }
            }
        }

        StringBuilder description = new StringBuilder();
        for (String action : actions) {
            if (description.length() > 0) description.append(", ");
            description.append(action);
        }
        return description.toString();
    }

    private Map<String, ShortcutActionBinding> loadShortcutActionBindings()
            throws IOException {
        Map<String, ShortcutActionBinding> actions = new HashMap<>();
        readKeyBindingArchive(new File(activity.getFilesDir(), "game/engines/te4-1.7.6.teae"),
                actions);
        readKeyBindingArchive(new File(activity.getFilesDir(), "game/modules/tome-1.7.6.team"),
                actions);
        readKeyBindingArchive(new File(activity.getFilesDir(),
                "game/addons/tome-android-port.teaa"), actions);
        return actions;
    }

    private void readKeyBindingArchive(File archiveFile,
            Map<String, ShortcutActionBinding> actions) throws IOException {
        Pattern actionPattern = Pattern.compile("(?ms)^defineAction\\s*\\{(.*?)^\\}");
        Pattern typePattern = Pattern.compile("(?m)^\\s*type\\s*=\\s*\"([^\"]+)\"");
        Pattern namePattern = Pattern.compile("(?m)^\\s*name\\s*=\\s*(?:_t)?\"([^\"]+)\"");
        Pattern defaultsPattern = Pattern.compile("(?s)\\bdefault\\s*=\\s*\\{([^}]*)\\}");
        Pattern quotedValuePattern = Pattern.compile("\"((?:\\\\.|[^\"\\\\])*)\"");

        try (ZipFile archive = new ZipFile(archiveFile)) {
            Enumeration<? extends ZipEntry> entries = archive.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()
                        || !entry.getName().matches(
                                "(?:overload/)?data/keybinds/[^/]+\\.lua")) {
                    continue;
                }

                String source = readUtf8(archive.getInputStream(entry));
                Matcher actionMatcher = actionPattern.matcher(source);
                while (actionMatcher.find()) {
                    String definition = actionMatcher.group(1);
                    Matcher typeMatcher = typePattern.matcher(definition);
                    Matcher nameMatcher = namePattern.matcher(definition);
                    Matcher defaultsMatcher = defaultsPattern.matcher(definition);
                    if (!typeMatcher.find() || !nameMatcher.find()
                            || !defaultsMatcher.find()) {
                        continue;
                    }

                    List<String> defaults = new ArrayList<>();
                    Matcher valueMatcher = quotedValuePattern.matcher(defaultsMatcher.group(1));
                    while (valueMatcher.find()) defaults.add(valueMatcher.group(1));
                    actions.put(typeMatcher.group(1),
                            new ShortcutActionBinding(nameMatcher.group(1), defaults));
                }
            }
        }
    }

    private String readUtf8(InputStream input) throws IOException {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(input, java.nio.charset.StandardCharsets.UTF_8))) {
            StringBuilder contents = new StringBuilder();
            char[] buffer = new char[4096];
            int count;
            while ((count = reader.read(buffer)) != -1) {
                contents.append(buffer, 0, count);
            }
            return contents.toString();
        }
    }

    private Map<String, List<String>> loadRemappedKeyBindings() throws IOException {
        Map<String, List<String>> remappedBindings = new HashMap<>();
        File remapFile = new File(activity.getFilesDir(), ".t-engine/4.0/tome/keybinds2.cfg");
        if (!remapFile.isFile()) return remappedBindings;

        Pattern remapPattern = Pattern.compile("^\\s*([A-Za-z0-9_]+)\\s*=\\s*\\{([^}]*)\\}");
        Pattern quotedValuePattern = Pattern.compile("\"((?:\\\\.|[^\"\\\\])*)\"");
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(remapFile), java.nio.charset.StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                Matcher remapMatcher = remapPattern.matcher(line);
                if (!remapMatcher.find()) continue;

                List<String> bindings = new ArrayList<>();
                Matcher valueMatcher = quotedValuePattern.matcher(remapMatcher.group(2));
                while (valueMatcher.find()) bindings.add(valueMatcher.group(1));
                remappedBindings.put(remapMatcher.group(1), bindings);
            }
        }
        return remappedBindings;
    }

    private boolean isShortcutBinding(String binding, int keycode) {
        if (keycode == '<' && (binding.equals("sym:54:false:true:false:false")
                || binding.equals("sym:_COMMA:false:true:false:false")
                || binding.equals("sym:=44:false:true:false:false"))) return true;
        if (keycode == '>' && (binding.equals("sym:55:false:true:false:false")
                || binding.equals("sym:_PERIOD:false:true:false:false")
                || binding.equals("sym:=46:false:true:false:false"))) return true;

        String key = null;
        if (binding.startsWith("sym:=")) {
            if (!binding.endsWith(":false:false:false:false")) return false;
            key = binding.substring(5, binding.indexOf(':', 5));
        } else if (binding.startsWith("sym:")) {
            if (!binding.endsWith(":false:false:false:false")) return false;
            key = binding.substring(4, binding.indexOf(':', 4));
        } else if (binding.startsWith("uni:")) {
            key = binding.substring(4);
        }
        return key != null && key.codePointCount(0, key.length()) == 1
                && key.codePointAt(0) == keycode;
    }

    private static final class ShortcutActionBinding {
        final String name;
        final List<String> defaultBindings;

        ShortcutActionBinding(String name, List<String> defaultBindings) {
            this.name = name;
            this.defaultBindings = defaultBindings;
        }
    }
}
