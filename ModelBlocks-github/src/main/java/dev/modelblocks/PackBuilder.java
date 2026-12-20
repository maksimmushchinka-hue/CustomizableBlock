package dev.modelblocks;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Собирает ресурспак (zip) из папок models/ и textures/.
 * Класс не зависит от Bukkit — можно тестировать отдельно.
 *
 * Формат модели: Java Block/Item JSON (Blockbench: File → Export → Export Block/Item Model).
 * Имя файла (без .json, в нижнем регистре) = название модели.
 */
public final class PackBuilder {

    public static final String NS = "modelblocks";
    /** Формат ресурспака для Minecraft 1.21.11 (75.0). */
    private static final int PACK_FORMAT = 75;

    private static final Pattern VALID_NAME = Pattern.compile("[a-z0-9_.-]+");
    private static final Gson GSON = new Gson();

    public record Result(Set<String> models, byte[] zip, byte[] sha1) {}

    private PackBuilder() {}

    public static Result build(Path modelsDir, Path texturesDir, Logger log) throws IOException {
        Map<String, byte[]> files = new TreeMap<>();
        Set<String> models = new TreeSet<>();
        Set<String> textureNames = new HashSet<>();

        // ---- текстуры (плоско, из любой вложенности) ----
        if (Files.isDirectory(texturesDir)) {
            List<Path> list;
            try (Stream<Path> s = Files.walk(texturesDir)) {
                list = s.filter(Files::isRegularFile).sorted().toList();
            }
            for (Path p : list) {
                String lower = p.getFileName().toString().toLowerCase(Locale.ROOT);
                if (lower.endsWith(".png")) {
                    String base = lower.substring(0, lower.length() - 4);
                    if (!VALID_NAME.matcher(base).matches()) {
                        log.warning("Текстура пропущена (допустимы a-z 0-9 _ . -): " + p.getFileName());
                        continue;
                    }
                    files.put("assets/" + NS + "/textures/block/" + base + ".png", Files.readAllBytes(p));
                    textureNames.add(base);
                } else if (lower.endsWith(".png.mcmeta")) {
                    String base = lower.substring(0, lower.length() - ".png.mcmeta".length());
                    if (VALID_NAME.matcher(base).matches()) {
                        files.put("assets/" + NS + "/textures/block/" + base + ".png.mcmeta", Files.readAllBytes(p));
                    }
                }
            }
        }

        // ---- модели ----
        if (Files.isDirectory(modelsDir)) {
            List<Path> list;
            try (Stream<Path> s = Files.list(modelsDir)) {
                list = s.filter(Files::isRegularFile)
                        .filter(f -> f.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                        .sorted().toList();
            }
            for (Path p : list) {
                String fn = p.getFileName().toString();
                String name = fn.substring(0, fn.length() - ".json".length()).toLowerCase(Locale.ROOT);
                if (!VALID_NAME.matcher(name).matches()) {
                    log.warning("Модель пропущена '" + fn + "': в имени допустимы только a-z 0-9 _ . -");
                    continue;
                }
                if (models.contains(name)) {
                    log.warning("Модель пропущена '" + fn + "': имя '" + name + "' уже занято");
                    continue;
                }
                JsonObject obj;
                try (Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
                    JsonElement el = JsonParser.parseReader(r);
                    if (!el.isJsonObject()) throw new IllegalStateException("корень JSON не объект");
                    obj = el.getAsJsonObject();
                } catch (Exception ex) {
                    log.warning("Модель пропущена '" + fn + "': некорректный JSON (" + ex.getMessage() + ")");
                    continue;
                }
                rewriteModel(obj, textureNames, name, log);
                files.put("assets/" + NS + "/models/block/" + name + ".json", GSON.toJson(obj).getBytes(StandardCharsets.UTF_8));
                files.put("assets/" + NS + "/items/" + name + ".json", itemDefinition(name).getBytes(StandardCharsets.UTF_8));
                models.add(name);
            }
        }

        // ---- pack.mcmeta ----
        String mcmeta = "{\"pack\":{\"description\":\"ModelBlocks\","
                + "\"min_format\":[" + PACK_FORMAT + ",0],\"max_format\":[" + PACK_FORMAT + ",0]}}";
        files.put("pack.mcmeta", mcmeta.getBytes(StandardCharsets.UTF_8));

        // ---- zip (детерминированный, чтобы хеш не менялся без изменений) ----
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(bos)) {
            for (Map.Entry<String, byte[]> e : files.entrySet()) {
                java.util.zip.ZipEntry ze = new java.util.zip.ZipEntry(e.getKey());
                ze.setTimeLocal(LocalDateTime.of(2020, 1, 1, 0, 0));
                zos.putNextEntry(ze);
                zos.write(e.getValue());
                zos.closeEntry();
            }
        }
        byte[] zip = bos.toByteArray();
        return new Result(models, zip, sha1(zip));
    }

    /** Определение предмета для item_model (формат 1.21.4+). */
    private static String itemDefinition(String name) {
        return "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"" + NS + ":block/" + name + "\"}}";
    }

    /** Подгоняет модель: parent по умолчанию и пути к текстурам. */
    private static void rewriteModel(JsonObject model, Set<String> textureNames, String name, Logger log) {
        // Без parent у модели не будет display-трансформов (gui, hand, ground...) — берём ванильные от block/block
        if (!model.has("parent")) {
            model.addProperty("parent", "minecraft:block/block");
        }
        JsonElement te = model.get("textures");
        if (te == null || !te.isJsonObject()) return;
        JsonObject tex = te.getAsJsonObject();
        for (String key : new ArrayList<>(tex.keySet())) {
            JsonElement v = tex.get(key);
            if (!v.isJsonPrimitive()) continue;
            String val = v.getAsString();
            if (val.startsWith("#") || val.startsWith("minecraft:")) continue;
            int i = Math.max(val.lastIndexOf('/'), val.lastIndexOf(':'));
            String base = (i >= 0 ? val.substring(i + 1) : val).toLowerCase(Locale.ROOT);
            if (base.endsWith(".png")) base = base.substring(0, base.length() - 4);
            if (textureNames.contains(base)) {
                tex.addProperty(key, NS + ":block/" + base);
            }
            // иначе оставляем как есть (например, ванильная текстура "block/stone")
        }
    }

    private static byte[] sha1(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-1").digest(data);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }
}
