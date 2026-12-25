package com.reason.comp.bs;

import static jpsplugin.com.reason.StringUtil.toFirstUpper;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.intellij.openapi.vfs.VirtualFile;
import com.reason.comp.ORConstants;
import jpsplugin.com.reason.FileUtil;

import java.util.*;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class BsConfigReader {
    private BsConfigReader() {
    }

    @NotNull
    public static BsConfig read(@NotNull VirtualFile bsConfigFile) {
        return read(bsConfigFile, false);
    }

    @NotNull
    public static BsConfig read(@NotNull VirtualFile bsConfigFile, boolean useExternalAsSource) {
        BsConfig config = parse(FileUtil.readFileContent(bsConfigFile));
        config.setUseExternalAsSource(useExternalAsSource);
        registerImplicitRuntimeDependency(bsConfigFile, config);
        return config;
    }

    private static void registerImplicitRuntimeDependency(@NotNull VirtualFile configFile, @NotNull BsConfig config) {
        if (config.getDependencies().contains(ORConstants.RESCRIPT_RUNTIME_DEPENDENCY)) {
            return;
        }
        String relativeRuntimePath = ORConstants.NODE_MODULES + "/" + ORConstants.RESCRIPT_RUNTIME_DEPENDENCY;
        VirtualFile dir = configFile.getParent();
        Set<VirtualFile> visited = new HashSet<>();
        while (dir != null && visited.add(dir)) {
            VirtualFile runtimeDir = dir.findFileByRelativePath(relativeRuntimePath);
            if (runtimeDir != null && runtimeDir.isDirectory()) {
                config.addDependency(ORConstants.RESCRIPT_RUNTIME_DEPENDENCY);
                return;
            }
            dir = dir.getParent();
        }
    }

    @NotNull
    private static String normalizeTrailingCommas(@NotNull String content) {
        int len = content.length();
        StringBuilder sb = null;
        int lastCopied = 0;
        boolean inString = false;

        for (int i = 0; i < len; i++) {
            char c = content.charAt(i);
            if (inString) {
                if (c == '\\') {
                    i++;
                } else if (c == '"') {
                    inString = false;
                }
            } else if (c == '"') {
                inString = true;
            } else if (c == '/' && i + 1 < len) {
                char next = content.charAt(i + 1);
                if (next == '/') {
                    i += 2;
                    while (i < len && content.charAt(i) != '\n') {
                        i++;
                    }
                } else if (next == '*') {
                    i += 2;
                    while (i + 1 < len && !(content.charAt(i) == '*' && content.charAt(i + 1) == '/')) {
                        i++;
                    }
                    i++;
                }
            } else if (c == ',') {
                int k = i + 1;
                while (k < len && Character.isWhitespace(content.charAt(k))) {
                    k++;
                }
                if (k == len || content.charAt(k) == ']' || content.charAt(k) == '}') {
                    if (sb == null) {
                        sb = new StringBuilder(len);
                    }
                    sb.append(content, lastCopied, i);
                    lastCopied = i + 1;
                }
            }
        }

        if (sb == null) {
            return content;
        }
        sb.append(content, lastCopied, len);
        return sb.toString();
    }

    @NotNull
    static BsConfig parse(@NotNull String content) {
        String normalizedContent = normalizeTrailingCommas(content);

        JsonElement topElement = JsonParser.parseString(normalizedContent);

        if (topElement.isJsonObject()) {
            JsonObject top = topElement.getAsJsonObject();

            String name = getString(top, "name");
            if (name == null) {
                name = "";
            }

            String namespace = null;
            JsonElement namespaceElem = top.get("namespace");
            if (namespaceElem != null && namespaceElem.isJsonPrimitive()) {
                JsonPrimitive namespaceProp = namespaceElem.getAsJsonPrimitive();
                if (namespaceProp.isBoolean()) {
                    boolean hasNamespace = namespaceProp.getAsBoolean();
                    namespace = hasNamespace ? toNamespace(name) : null;
                } else if (namespaceProp.isString()) {
                    namespace = namespaceProp.getAsString();
                }
            }

            // JSX

            String jsxVersion = null;
            String jsxMode = null;
            String jsxModule = null;
            boolean jsxPreserve = false;

            // BS config: {reason: {react-jsx: 3}}
            JsonElement reason = top.get("reason");
            JsonObject reasonProp =
                    reason != null && reason.isJsonObject() ? reason.getAsJsonObject() : null;
            if (reasonProp != null) {
                jsxVersion = getIntAsString(reasonProp, "react-jsx");
            } else {
                JsonElement jsxElem = top.get("jsx");
                JsonObject jsxProp = jsxElem != null && jsxElem.isJsonObject() ? jsxElem.getAsJsonObject() : null;
                if (jsxProp != null) {
                    jsxVersion = getIntAsString(jsxProp, "version");
                    jsxMode = getString(jsxProp, "mode");
                    jsxModule = getString(jsxProp, "module");
                    Boolean preserve = getBoolean(jsxProp, "preserve");
                    if (preserve != null) {
                        jsxPreserve = preserve;
                    }
                }
            }

            // Uncurried

            boolean uncurried = true; // by default
            Boolean uncurriedProp = getBoolean(top, "uncurried");
            if (uncurriedProp != null) {
                uncurried = uncurriedProp;
            }

            // PPX

            List<String> ppx = new ArrayList<>();
            readStringArray(top, "ppx-flags", ppx, true);

            // bs-platform/bsconfig.json
            Set<String> externals = new HashSet<>();
            readStringArray(top, "bs-external-includes", externals, false);
            externals.add("lib/ocaml"); // Because of Belt !

            Set<String> sources = new HashSet<>();
            Set<String> devSources = new HashSet<>();

            JsonElement srcProp = top.get("sources");
            if (srcProp != null) {
                readSources(srcProp, "", sources);
                readSources(srcProp, "dev", devSources);
            }

            Set<String> deps = new HashSet<>();
            readStringArray(top, "bs-dependencies", deps, true);
            readStringArray(top, "dependencies", deps, true);

            Set<String> devDeps = new HashSet<>();
            readStringArray(top, "bs-dev-dependencies", devDeps, true);
            readStringArray(top, "dev-dependencies", devDeps, true);

            Set<String> pinnedDeps = new HashSet<>();
            readStringArray(top, "pinned-dependencies", pinnedDeps, true);

            Set<String> flags = new LinkedHashSet<>();
            readStringArray(top, "bsc-flags", flags, true);
            readStringArray(top, "compiler-flags", flags, true);

            Map<String, Boolean> experimentalFeatures = new HashMap<>();
            JsonElement expElem = top.get("experimental-features");
            if (expElem != null && expElem.isJsonObject()) {
                for (Map.Entry<String, JsonElement> entry : expElem.getAsJsonObject().entrySet()) {
                    JsonElement val = entry.getValue();
                    if (val != null && val.isJsonPrimitive() && val.getAsJsonPrimitive().isBoolean()) {
                        experimentalFeatures.put(entry.getKey(), val.getAsBoolean());
                    }
                }
            }

            String warningsNumber = null;
            String warningsError = null;
            JsonElement warningsElem = top.get("warnings");
            if (warningsElem != null && warningsElem.isJsonObject()) {
                JsonObject warningsObj = warningsElem.getAsJsonObject();
                warningsNumber = getString(warningsObj, "number");
                JsonElement errorElem = warningsObj.get("error");
                if (errorElem != null && errorElem.isJsonPrimitive()) {
                    JsonPrimitive errorPrim = errorElem.getAsJsonPrimitive();
                    if (errorPrim.isString()) {
                        warningsError = errorPrim.getAsString();
                    } else if (errorPrim.isBoolean()) {
                        warningsError = Boolean.toString(errorPrim.getAsBoolean());
                    }
                }
            }

            String suffix = getString(top, "suffix");
            String externalStdlib = getString(top, "external-stdlib");

            return new BsConfig(name, namespace, sources, devSources, externals, deps, devDeps, pinnedDeps,
                    flags, ppx, jsxVersion, jsxMode, jsxModule, jsxPreserve, uncurried,
                    experimentalFeatures, warningsNumber, warningsError, suffix, externalStdlib);
        }

        throw new RuntimeException("Not a Bucklescript config");
    }

    private static @Nullable String getString(@NotNull JsonObject obj, @NotNull String key) {
        JsonElement elem = obj.get(key);
        if (elem != null && elem.isJsonPrimitive() && elem.getAsJsonPrimitive().isString()) {
            return elem.getAsString();
        }
        return null;
    }

    private static @Nullable Boolean getBoolean(@NotNull JsonObject obj, @NotNull String key) {
        JsonElement elem = obj.get(key);
        if (elem != null && elem.isJsonPrimitive() && elem.getAsJsonPrimitive().isBoolean()) {
            return elem.getAsBoolean();
        }
        return null;
    }

    private static @Nullable String getIntAsString(@NotNull JsonObject obj, @NotNull String key) {
        JsonElement elem = obj.get(key);
        if (elem != null && elem.isJsonPrimitive() && elem.getAsJsonPrimitive().isNumber()) {
            return Integer.toString(elem.getAsInt());
        }
        return null;
    }

    private static void readStringArray(@NotNull JsonObject obj, @NotNull String key,
                                        @NotNull Collection<String> target, boolean skipEmpty) {
        JsonElement elem = obj.get(key);
        if (elem != null && elem.isJsonArray()) {
            for (JsonElement item : elem.getAsJsonArray()) {
                if (item != null && item.isJsonPrimitive() && item.getAsJsonPrimitive().isString()) {
                    String itemValue = item.getAsString();
                    if (!skipEmpty || !itemValue.isEmpty()) {
                        target.add(itemValue);
                    }
                }
            }
        }
    }

    @NotNull
    private static String toNamespace(@NotNull String name) {
        StringBuilder result = new StringBuilder(name.replaceAll("_", ""));

        String[] tokens = result.toString().split("[-@/]");
        result = new StringBuilder(toFirstUpper(tokens[0]));
        if (1 < tokens.length) {
            for (int i = 1; i < tokens.length; i++) {
                result.append(toFirstUpper(tokens[i]));
            }
        }

        return result.toString();
    }

    private static void readSources(
            @NotNull JsonElement value, @NotNull String type, @NotNull Set<String> sources) {
        if (value.isJsonPrimitive() && ((JsonPrimitive) value).isString()) {
            if (type.isEmpty()) {
                sources.add(value.getAsString());
            }
        } else if (value.isJsonObject()) {
            assert value instanceof JsonObject;
            String src = parseSourceItem((JsonObject) value, type);
            if (src != null) {
                sources.add(src);
            }
        } else if (value.isJsonArray()) {
            for (JsonElement item : value.getAsJsonArray()) {
                if (item.isJsonPrimitive()) {
                    if (((JsonPrimitive) item).isString() && type.isEmpty()) {
                        sources.add(item.getAsString());
                    }
                } else if (item.isJsonObject()) {
                    String src = parseSourceItem((JsonObject) item, type);
                    if (src != null) {
                        sources.add(src);
                    }
                }
            }
        }
    }

    @Nullable
    private static String parseSourceItem(@NotNull JsonObject obj, @NotNull String type) {
        JsonPrimitive srcProp = obj.getAsJsonPrimitive("dir");
        if (srcProp != null) {
            JsonPrimitive typeProp = obj.getAsJsonPrimitive("type");
            String typeValue = typeProp != null && typeProp.isString() ? typeProp.getAsString() : "";
            if (type.equals(typeValue)) {
                if (srcProp.isString()) {
                    return srcProp.getAsString();
                }
            }
        }
        return null;
    }
}
