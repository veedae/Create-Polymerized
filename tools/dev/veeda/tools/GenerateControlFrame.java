package dev.veeda.tools;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Corner-only value-box outline model used by vanilla clients (models/block/polymer/control_frame.json). */
public final class GenerateControlFrame {
    public static void main(String[] args) throws Exception {
        ToolInputs in = ToolInputs.of(args);
        List<Object> elements = new ArrayList<>();
        for (boolean right : new boolean[] {false, true})
            for (boolean top : new boolean[] {false, true}) {
                long x = right ? 12 : 0, y = top ? 12 : 0;
                Object edgeX = right ? (Object) 15.4 : (Object) 0L, edgeY = top ? (Object) 15.4 : (Object) 0L;
                Object edgeYTop = top ? (Object) (15.4 + .6) : (Object) .6;
                Object edgeXRight = right ? (Object) (15.4 + .6) : (Object) .6;
                elements.add(element(List.of(x, edgeY, 7.4), List.of(x + 4, edgeYTop, 7.6)));
                elements.add(element(List.of(edgeX, y, 7.4), List.of(edgeXRight, y + 4, 7.6)));
            }
        Map<String, Object> model = new LinkedHashMap<>();
        model.put("textures", Map.of("frame", "minecraft:block/white_concrete"));
        model.put("elements", elements);
        ToolInputs.write(in.assets.resolve("models/block/polymer/control_frame.json"), PyJson.indented(model) + "\n");
    }

    private static Map<String, Object> element(List<Object> from, List<Object> to) {
        Map<String, Object> faces = new LinkedHashMap<>();
        for (String d : List.of("north", "south", "east", "west", "up", "down"))
            faces.put(d, Map.of("texture", "#frame"));
        Map<String, Object> element = new LinkedHashMap<>();
        element.put("from", from);
        element.put("to", to);
        element.put("faces", faces);
        return element;
    }
}
