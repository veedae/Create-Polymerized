package dev.veeda.tools;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pixel origins of Create's AllIcons entries, from the newRow()/next() order in its source. */
final class AllIconsPositions {
    private AllIconsPositions() {}

    static Map<String, int[]> read(Path client, String namePattern) throws Exception {
        String source = Files.readString(
                client.resolve("java/com/zurrtum/create/client/foundation/gui/AllIcons.java"), StandardCharsets.UTF_8);
        Matcher m = Pattern.compile("(" + namePattern + ")\\s*=\\s*(newRow|next)\\(\\)")
                .matcher(source);
        Map<String, int[]> positions = new LinkedHashMap<>();
        int x = 0, y = -1;
        while (m.find()) {
            if (m.group(2).equals("newRow")) {
                x = 0;
                y++;
            } else x++;
            positions.put(m.group(1), new int[] {x * 16, y * 16});
        }
        return positions;
    }
}
