package com.markwarfare.charm;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Charms from the player's own Blockbench files: every .bbmodel in the game folder's charm_models/ is
 * turned into a charm (the item charm's chain on top, the model scaled to charm size below it) in the
 * gun pack tacz/taczcharm_custom, rebuilt on every start before TACZ loads packs. Server and clients
 * need the same files, like any TACZ pack.
 *
 * Conversion follows Blockbench's own Bedrock export: x mirrored, x and y rotation negated, up/down
 * face UVs flipped, face rotation as uv_rotation. Groups become bones (pivot and rotation kept), so
 * the model looks as it does in Blockbench. Mesh elements are not supported.
 */
public final class CustomCharms {
    public static final String NS = "taczcharm_custom";
    private static final String FOLDER = "charm_models";
    private static final String TEMPLATE = "taczcharm_pack/assets/taczcharm/";
    // Largest side of the model after fitting, in charm-model units (the built-in charms are about 0.3).
    private static final double TARGET = 0.34;
    // Top center of the model hangs here, just under the chain's bail (Blockbench coordinates).
    private static final double[] ANCHOR = {0.1, -0.96, 0};
    private static final String[] FACES = {"north", "east", "south", "west", "up", "down"};
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private CustomCharms() {
    }

    static void run() {
        Path game = FabricLoader.getInstance().getGameDir();
        Path in = game.resolve(FOLDER);
        Path out = game.resolve("tacz").resolve(NS);
        try {
            Files.createDirectories(in);
            Path readme = in.resolve("README.txt");
            if (!Files.exists(readme)) {
                Files.writeString(readme, """
                        Put Blockbench .bbmodel files here and restart the game. Each file becomes a gun charm.
                        - The model is scaled to charm size and hangs from the top center.
                        - It shows up in the charm creative tab under the file name.
                        - Multiplayer: the server and every player need the same files.
                        - Only cubes are used (meshes are skipped). Textures are read from the file or from the path it points to.

                        블록벤치 .bbmodel 파일을 넣고 게임을 다시 켜면 총에 다는 참이 됩니다.
                        - 크기는 다른 참과 비슷하게 맞추고, 모델 맨 위 가운데가 줄 끝에 달립니다.
                        - 크리에이티브 탭 "총기 참"에 파일 이름으로 나옵니다.
                        - 멀티: 서버와 접속하는 모든 사람이 같은 파일을 넣어야 합니다.
                        - 상자(큐브)만 됩니다. 메시는 빠집니다.
                        """, StandardCharsets.UTF_8);
            }
            deleteTree(out);
            List<Path> files;
            try (Stream<Path> s = Files.list(in)) {
                files = s.filter(p -> p.toString().toLowerCase(Locale.ROOT).endsWith(".bbmodel")).sorted().toList();
            }
            if (files.isEmpty()) {
                return;
            }
            ModContainer mod = FabricLoader.getInstance().getModContainer(TaczCharm.MOD_ID).orElseThrow();
            JsonObject chainGeo = JsonParser.parseString(Files.readString(mod.findPath(TEMPLATE + "geo_models/attachment/item_geo.json").orElseThrow(), StandardCharsets.UTF_8)).getAsJsonObject();
            BufferedImage chainTex = ImageIO.read(mod.findPath(TEMPLATE + "textures/attachment/uv/item.png").orElseThrow().toUri().toURL());
            write(out.resolve("gunpack.meta.json"), "{\"namespace\": \"" + NS + "\", \"dependencies\": {\"minecraft\": \"[1.21.1]\"}}");
            Map<String, String> names = new LinkedHashMap<>();
            int sort = 200, ok = 0;
            for (Path f : files) {
                String name = f.getFileName().toString().replaceAll("(?i)\\.bbmodel$", "");
                String id = idOf(name, names);
                try {
                    convert(f, id, chainGeo, chainTex, out);
                    writeIndex(out, id, sort++);
                    names.put(id, name);
                    ok++;
                } catch (Exception e) {
                    TaczCharm.LOG.error("Could not convert charm model {}", f.getFileName(), e);
                }
            }
            JsonObject ko = new JsonObject();
            names.forEach((id, n) -> ko.addProperty(NS + ".attachment." + id, n));
            write(out.resolve("assets/" + NS + "/lang/ko_kr.json"), GSON.toJson(ko));
            write(out.resolve("assets/" + NS + "/lang/en_us.json"), GSON.toJson(ko));
            TaczCharm.LOG.info("Custom charms: converted {} of {} models into {}", ok, files.size(), out);
        } catch (Exception e) {
            TaczCharm.LOG.error("Could not process custom charm folder {}", in, e);
        }
    }

    private static String idOf(String name, Map<String, String> used) {
        String id = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]+", "_").replaceAll("^_+|_+$", "");
        if (id.isEmpty() || id.length() < name.length() / 2) {
            id = "model_" + Integer.toHexString(name.hashCode() & 0x7fffffff);
        }
        String base = id;
        for (int i = 2; used.containsKey(id); i++) {
            id = base + "_" + i;
        }
        return id;
    }

    private static void writeIndex(Path out, String id, int sort) throws IOException {
        JsonObject index = new JsonObject();
        index.addProperty("name", NS + ".attachment." + id);
        index.addProperty("display", NS + ":" + id + "_display");
        index.addProperty("data", NS + ":" + id + "_data");
        index.addProperty("type", "charm");
        index.addProperty("sort", sort);
        write(out.resolve("data/" + NS + "/index/attachments/" + id + ".json"), GSON.toJson(index));
        write(out.resolve("data/" + NS + "/data/attachments/" + id + "_data.json"), "{\"weight\": 0}");
        JsonObject display = new JsonObject();
        display.addProperty("slot", NS + ":attachment/slot/" + id);
        display.addProperty("model", NS + ":attachment/" + id + "_geo");
        display.addProperty("texture", NS + ":attachment/uv/" + id);
        write(out.resolve("assets/" + NS + "/display/attachments/" + id + "_display.json"), GSON.toJson(display));
    }

    private record Tex(BufferedImage img, int ox, double sx, double sy, String uuid) {
    }

    private static void convert(Path file, String id, JsonObject chainGeo, BufferedImage chainTex, Path out) throws IOException {
        JsonObject bb = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
        JsonObject res = bb.has("resolution") ? bb.getAsJsonObject("resolution") : new JsonObject();
        double resW = res.has("width") ? res.get("width").getAsDouble() : 16, resH = res.has("height") ? res.get("height").getAsDouble() : 16;

        // Textures side by side after the chain texture.
        List<Tex> texs = new ArrayList<>();
        int x = chainTex.getWidth(), h = chainTex.getHeight();
        if (bb.has("textures")) {
            for (JsonElement te : bb.getAsJsonArray("textures")) {
                JsonObject t = te.getAsJsonObject();
                BufferedImage img = readTexture(t, file);
                if (img == null) {
                    texs.add(null);
                    continue;
                }
                double uw = t.has("uv_width") ? t.get("uv_width").getAsDouble() : resW;
                double uh = t.has("uv_height") ? t.get("uv_height").getAsDouble() : resH;
                texs.add(new Tex(img, x, img.getWidth() / uw, img.getHeight() / uh, t.has("uuid") ? t.get("uuid").getAsString() : ""));
                x += img.getWidth();
                h = Math.max(h, img.getHeight());
            }
        }
        BufferedImage atlas = new BufferedImage(x, h, BufferedImage.TYPE_INT_ARGB);
        atlas.getGraphics().drawImage(chainTex, 0, 0, null);
        for (Tex t : texs) {
            if (t != null) {
                atlas.getGraphics().drawImage(t.img, t.ox, 0, null);
            }
        }

        // Elements and groups.
        Map<String, JsonObject> elements = new HashMap<>();
        List<JsonObject> used = new ArrayList<>();
        for (JsonElement ee : bb.getAsJsonArray("elements")) {
            JsonObject e = ee.getAsJsonObject();
            String type = e.has("type") ? e.get("type").getAsString() : "cube";
            boolean export = !e.has("export") || e.get("export").getAsBoolean();
            boolean visible = !e.has("visibility") || e.get("visibility").getAsBoolean();
            if (type.equals("cube") && export && visible && e.has("from") && e.has("to")) {
                elements.put(e.get("uuid").getAsString(), e);
                used.add(e);
            }
        }
        if (used.isEmpty()) {
            throw new IOException("no cubes");
        }
        Map<String, JsonObject> groups = new HashMap<>();
        if (bb.has("groups") && bb.get("groups").isJsonArray()) {
            for (JsonElement g : bb.getAsJsonArray("groups")) {
                groups.put(g.getAsJsonObject().get("uuid").getAsString(), g.getAsJsonObject());
            }
        }
        double[] lo = {1e9, 1e9, 1e9}, hi = {-1e9, -1e9, -1e9};
        for (JsonObject e : used) {
            double[] a = vec(e, "from"), b = vec(e, "to");
            for (int i = 0; i < 3; i++) {
                lo[i] = Math.min(lo[i], Math.min(a[i], b[i]));
                hi[i] = Math.max(hi[i], Math.max(a[i], b[i]));
            }
        }
        double size = Math.max(hi[0] - lo[0], Math.max(hi[1] - lo[1], hi[2] - lo[2]));
        double k = TARGET / Math.max(size, 1e-6);
        double[] top = {(lo[0] + hi[0]) / 2, hi[1], (lo[2] + hi[2]) / 2};
        Fit fit = new Fit(k, top);

        // Chain bones from the item charm without its hold bone. The invisible collision box is resized
        // to the fitted model.
        JsonObject geo = chainGeo.deepCopy();
        JsonObject g0 = geo.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        JsonArray bones = new JsonArray();
        String last = "charm_link_1";
        for (JsonElement be : g0.getAsJsonArray("bones")) {
            JsonObject b = be.getAsJsonObject();
            String n = b.get("name").getAsString();
            if (n.equals(ItemCharm.HOLD_BONE)) {
                continue;
            }
            if (n.startsWith("charm_link_")) {
                last = n;
            }
            bones.add(b);
        }
        double[] flo = fit.map(lo), fhi = fit.map(hi);
        for (JsonElement be : bones) {
            JsonObject b = be.getAsJsonObject();
            if (!b.get("name").getAsString().equals(last) || !b.has("cubes")) {
                continue;
            }
            for (JsonElement ce : b.getAsJsonArray("cubes")) {
                JsonObject c = ce.getAsJsonObject();
                JsonArray s = c.getAsJsonArray("size");
                if (Math.abs(s.get(0).getAsDouble() - 0.08) < 1e-4 && Math.abs(s.get(1).getAsDouble() - 0.68) < 1e-4) {
                    c.add("origin", arr(-fhi[0], flo[1], flo[2]));
                    c.add("size", arr(fhi[0] - flo[0], fhi[1] - flo[1], fhi[2] - flo[2]));
                }
            }
        }
        // Model bones under the last chain link.
        int[] counter = {0};
        JsonObject rootBone = bone("cm_root", last, fit.map(top), null);
        JsonArray rootCubes = new JsonArray();
        rootBone.add("cubes", rootCubes);
        bones.add(rootBone);
        if (bb.has("outliner")) {
            for (JsonElement node : bb.getAsJsonArray("outliner")) {
                walk(node, "cm_root", rootCubes, bones, elements, groups, texs, fit, counter);
            }
        }
        g0.add("bones", bones);
        JsonObject desc = g0.getAsJsonObject("description");
        desc.addProperty("identifier", "geometry." + id);
        desc.addProperty("texture_width", atlas.getWidth());
        desc.addProperty("texture_height", atlas.getHeight());

        write(out.resolve("assets/" + NS + "/geo_models/attachment/" + id + "_geo.json"), GSON.toJson(geo));
        Path uv = out.resolve("assets/" + NS + "/textures/attachment/uv/" + id + ".png");
        Files.createDirectories(uv.getParent());
        ImageIO.write(atlas, "png", uv.toFile());
        Path slot = out.resolve("assets/" + NS + "/textures/attachment/slot/" + id + ".png");
        Files.createDirectories(slot.getParent());
        ImageIO.write(icon(used, texs), "png", slot.toFile());
    }

    private record Fit(double k, double[] top) {
        double[] map(double[] p) {
            return new double[]{(p[0] - top[0]) * k + ANCHOR[0], (p[1] - top[1]) * k + ANCHOR[1], (p[2] - top[2]) * k + ANCHOR[2]};
        }
    }

    private static void walk(JsonElement node, String parent, JsonArray parentCubes, JsonArray bones, Map<String, JsonObject> elements,
                             Map<String, JsonObject> groups, List<Tex> texs, Fit fit, int[] counter) {
        if (node.isJsonPrimitive()) {
            JsonObject e = elements.get(node.getAsString());
            if (e != null) {
                parentCubes.add(cube(e, texs, fit));
            }
            return;
        }
        JsonObject o = node.getAsJsonObject();
        JsonObject g = groups.getOrDefault(o.has("uuid") ? o.get("uuid").getAsString() : "", o);
        boolean export = !g.has("export") || g.get("export").getAsBoolean();
        boolean visible = !g.has("visibility") || g.get("visibility").getAsBoolean();
        if (!export || !visible) {
            return;
        }
        String name = "cm_" + (counter[0]++);
        double[] origin = g.has("origin") ? vec(g, "origin") : fit.top.clone();
        double[] rot = g.has("rotation") ? vec(g, "rotation") : new double[3];
        JsonObject b = bone(name, parent, fit.map(origin), rot);
        JsonArray cubes = new JsonArray();
        b.add("cubes", cubes);
        bones.add(b);
        if (o.has("children")) {
            for (JsonElement c : o.getAsJsonArray("children")) {
                walk(c, name, cubes, bones, elements, groups, texs, fit, counter);
            }
        }
    }

    private static JsonObject bone(String name, String parent, double[] pivot, double[] rot) {
        JsonObject b = new JsonObject();
        b.addProperty("name", name);
        b.addProperty("parent", parent);
        b.add("pivot", arr(-pivot[0], pivot[1], pivot[2]));
        if (rot != null && (rot[0] != 0 || rot[1] != 0 || rot[2] != 0)) {
            b.add("rotation", arr(-rot[0], -rot[1], rot[2]));
        }
        return b;
    }

    private static JsonObject cube(JsonObject e, List<Tex> texs, Fit fit) {
        double[] a = fit.map(vec(e, "from")), b = fit.map(vec(e, "to"));
        double[] f = {Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.min(a[2], b[2])};
        double[] t = {Math.max(a[0], b[0]), Math.max(a[1], b[1]), Math.max(a[2], b[2])};
        JsonObject c = new JsonObject();
        c.add("origin", arr(-t[0], f[1], f[2]));
        c.add("size", arr(t[0] - f[0], t[1] - f[1], t[2] - f[2]));
        if (e.has("inflate") && e.get("inflate").getAsDouble() != 0) {
            c.addProperty("inflate", e.get("inflate").getAsDouble() * fit.k);
        }
        double[] rot = e.has("rotation") ? vec(e, "rotation") : new double[3];
        if (rot[0] != 0 || rot[1] != 0 || rot[2] != 0) {
            double[] p = fit.map(e.has("origin") ? vec(e, "origin") : vec(e, "from"));
            c.add("pivot", arr(-p[0], p[1], p[2]));
            c.add("rotation", arr(-rot[0], -rot[1], rot[2]));
        }
        JsonObject uv = new JsonObject();
        JsonObject faces = e.has("faces") ? e.getAsJsonObject("faces") : new JsonObject();
        for (String dir : FACES) {
            if (!faces.has(dir)) {
                continue;
            }
            JsonObject fc = faces.getAsJsonObject(dir);
            Tex tex = texOf(fc, texs);
            if (tex == null || !fc.has("uv")) {
                continue;
            }
            JsonArray u = fc.getAsJsonArray("uv");
            double u1 = tex.ox + u.get(0).getAsDouble() * tex.sx, v1 = u.get(1).getAsDouble() * tex.sy;
            double u2 = tex.ox + u.get(2).getAsDouble() * tex.sx, v2 = u.get(3).getAsDouble() * tex.sy;
            JsonObject o = new JsonObject();
            if (dir.equals("up") || dir.equals("down")) {
                o.add("uv", arr(u2, v2));
                o.add("uv_size", arr(u1 - u2, v1 - v2));
            } else {
                o.add("uv", arr(u1, v1));
                o.add("uv_size", arr(u2 - u1, v2 - v1));
            }
            if (fc.has("rotation") && fc.get("rotation").getAsInt() != 0) {
                o.addProperty("uv_rotation", fc.get("rotation").getAsInt());
            }
            uv.add(dir, o);
        }
        c.add("uv", uv);
        return c;
    }

    private static Tex texOf(JsonObject face, List<Tex> texs) {
        if (!face.has("texture") || face.get("texture").isJsonNull()) {
            return null;
        }
        JsonElement t = face.get("texture");
        if (t.isJsonPrimitive() && t.getAsJsonPrimitive().isNumber()) {
            int i = t.getAsInt();
            return i >= 0 && i < texs.size() ? texs.get(i) : null;
        }
        if (t.isJsonPrimitive() && t.getAsJsonPrimitive().isBoolean()) {
            return null;
        }
        String s = t.getAsString();
        for (Tex x : texs) {
            if (x != null && x.uuid.equals(s)) {
                return x;
            }
        }
        return null;
    }

    private static BufferedImage readTexture(JsonObject t, Path file) {
        try {
            if (t.has("source") && t.get("source").getAsString().startsWith("data:")) {
                String s = t.get("source").getAsString();
                return ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(s.substring(s.indexOf(',') + 1))));
            }
            for (String key : new String[]{"path", "relative_path"}) {
                if (t.has(key)) {
                    Path p = Path.of(t.get(key).getAsString());
                    if (!p.isAbsolute()) {
                        p = file.getParent().resolve(p);
                    }
                    if (Files.isRegularFile(p)) {
                        return ImageIO.read(p.toFile());
                    }
                }
            }
            if (t.has("name")) {
                Path p = file.getParent().resolve(t.get("name").getAsString());
                if (Files.isRegularFile(p)) {
                    return ImageIO.read(p.toFile());
                }
            }
        } catch (Exception e) {
            TaczCharm.LOG.warn("Could not read a texture of {}: {}", file.getFileName(), e.toString());
        }
        return null;
    }

    // Slot icon: the model seen from the front (Blockbench west side, the side shown on the gun),
    // nearest box first, transparent texels fall through. Rotations are ignored for the icon.
    private static BufferedImage icon(List<JsonObject> used, List<Tex> texs) {
        int n = 64, pad = 3;
        double[] lo = {1e9, 1e9}, hi = {-1e9, -1e9};
        List<JsonObject> sorted = new ArrayList<>(used);
        sorted.sort(Comparator.comparingDouble(e -> Math.min(vec(e, "from")[0], vec(e, "to")[0])));
        for (JsonObject e : used) {
            double[] a = vec(e, "from"), b = vec(e, "to");
            lo[0] = Math.min(lo[0], Math.min(a[2], b[2]));
            hi[0] = Math.max(hi[0], Math.max(a[2], b[2]));
            lo[1] = Math.min(lo[1], Math.min(a[1], b[1]));
            hi[1] = Math.max(hi[1], Math.max(a[1], b[1]));
        }
        double span = Math.max(hi[0] - lo[0], hi[1] - lo[1]);
        double sc = (n - 2 * pad) / Math.max(span, 1e-6);
        double ox = (n - (hi[0] - lo[0]) * sc) / 2, oy = (n - (hi[1] - lo[1]) * sc) / 2;
        BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
        for (int py = 0; py < n; py++) {
            for (int px = 0; px < n; px++) {
                double z = lo[0] + (px + 0.5 - ox) / sc, y = hi[1] - (py + 0.5 - oy) / sc;
                for (JsonObject e : sorted) {
                    double[] a = vec(e, "from"), b = vec(e, "to");
                    double z0 = Math.min(a[2], b[2]), z1 = Math.max(a[2], b[2]), y0 = Math.min(a[1], b[1]), y1 = Math.max(a[1], b[1]);
                    if (z < z0 || z >= z1 || y < y0 || y >= y1 || !e.has("faces") || !e.getAsJsonObject("faces").has("west")) {
                        continue;
                    }
                    JsonObject fc = e.getAsJsonObject("faces").getAsJsonObject("west");
                    Tex tex = texOf(fc, texs);
                    if (tex == null || !fc.has("uv")) {
                        continue;
                    }
                    JsonArray u = fc.getAsJsonArray("uv");
                    double fu = (z - z0) / Math.max(z1 - z0, 1e-9), fv = (y1 - y) / Math.max(y1 - y0, 1e-9);
                    double uu = (u.get(0).getAsDouble() + (u.get(2).getAsDouble() - u.get(0).getAsDouble()) * fu) * tex.sx;
                    double vv = (u.get(1).getAsDouble() + (u.get(3).getAsDouble() - u.get(1).getAsDouble()) * fv) * tex.sy;
                    int tx = (int) Math.min(tex.img.getWidth() - 1, Math.max(0, Math.floor(uu)));
                    int ty = (int) Math.min(tex.img.getHeight() - 1, Math.max(0, Math.floor(vv)));
                    int argb = tex.img.getRGB(tx, ty);
                    if ((argb >>> 24) < 16) {
                        continue;
                    }
                    img.setRGB(px, py, argb | 0xff000000);
                    break;
                }
            }
        }
        return img;
    }

    private static double[] vec(JsonObject o, String key) {
        JsonArray a = o.getAsJsonArray(key);
        return new double[]{a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()};
    }

    private static JsonArray arr(double... v) {
        JsonArray a = new JsonArray();
        for (double d : v) {
            a.add(Math.round(d * 1e5) / 1e5);
        }
        return a;
    }

    private static void write(Path p, String s) throws IOException {
        Files.createDirectories(p.getParent());
        Files.writeString(p, s, StandardCharsets.UTF_8);
    }

    private static void deleteTree(Path p) throws IOException {
        if (!Files.exists(p)) {
            return;
        }
        try (Stream<Path> w = Files.walk(p)) {
            for (Path q : w.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(q);
            }
        }
    }
}
