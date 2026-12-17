package dev.veeda.build;

import java.util.ArrayList;
import java.util.List;

/**
 * Unified diff with 3 context lines in the format of Python's difflib.unified_diff (lineterm="", joined by newlines,
 * one trailing newline), from a Myers shortest edit script. The hunks may split differently from difflib's on
 * ambiguous edits; {@link CreatePatches#apply} accepts either.
 */
final class UnifiedDiff {
    private UnifiedDiff() {}

    private static final int CONTEXT = 3;

    /** One line of the edit script: ' ' kept, '-' removed from a, '+' added from b; indexes into a and b. */
    private record Op(char kind, int a, int b) {}

    static String diff(String fromName, String toName, String before, String after) {
        String[] a = before.split("\n", -1), b = after.split("\n", -1);
        List<Op> ops = script(a, b);
        StringBuilder out = new StringBuilder();
        int i = 0;
        boolean header = false;
        while (i < ops.size()) {
            if (ops.get(i).kind() == ' ') {
                i++;
                continue;
            }
            // A hunk: from CONTEXT lines before the first change to CONTEXT lines after the last change that is
            // followed by fewer than 2 * CONTEXT unchanged lines.
            int start = Math.max(0, i - CONTEXT), end = i;
            while (true) {
                while (end < ops.size() && ops.get(end).kind() != ' ') end++;
                int run = end;
                while (run < ops.size() && ops.get(run).kind() == ' ') run++;
                if (run < ops.size() && run - end <= 2 * CONTEXT) {
                    end = run;
                    continue;
                }
                end = Math.min(ops.size(), end + CONTEXT);
                break;
            }
            if (!header) {
                out.append("--- ").append(fromName).append('\n').append("+++ ").append(toName).append('\n');
                header = true;
            }
            int aStart = -1, aLen = 0, bStart = -1, bLen = 0;
            for (int k = start; k < end; k++) {
                Op op = ops.get(k);
                if (op.kind() != '+') {
                    if (aStart < 0) aStart = op.a();
                    aLen++;
                }
                if (op.kind() != '-') {
                    if (bStart < 0) bStart = op.b();
                    bLen++;
                }
            }
            if (aStart < 0) aStart = firstIndex(ops, start, true);
            if (bStart < 0) bStart = firstIndex(ops, start, false);
            out.append("@@ -")
                    .append(range(aStart, aLen))
                    .append(" +")
                    .append(range(bStart, bLen))
                    .append(" @@\n");
            for (int k = start; k < end; k++) {
                Op op = ops.get(k);
                out.append(op.kind()).append(op.kind() == '+' ? b[op.b()] : a[op.a()]).append('\n');
            }
            i = end;
        }
        // difflib output joined by "\n" plus a final "\n"; an empty diff is just "\n".
        return header ? out.toString() : "\n";
    }

    /** Position (0-based) where an empty side of a hunk sits: the index of the next line on that side. */
    private static int firstIndex(List<Op> ops, int from, boolean sideA) {
        for (int k = from; k < ops.size(); k++) {
            Op op = ops.get(k);
            if (sideA && op.kind() != '+') return op.a();
            if (!sideA && op.kind() != '-') return op.b();
        }
        int count = 0;
        for (Op op : ops) if (sideA ? op.kind() != '+' : op.kind() != '-') count++;
        return count;
    }

    /** difflib's _format_range_unified: "start,length" 1-based; "start" when length is 1; empty ranges name the line before. */
    private static String range(int start0, int length) {
        int beginning = start0 + 1;
        if (length == 1) return Integer.toString(beginning);
        if (length == 0) beginning -= 1;
        return beginning + "," + length;
    }

    /** Myers O(ND) shortest edit script. */
    private static List<Op> script(String[] a, String[] b) {
        int n = a.length, m = b.length, max = n + m, offset = max + 1;
        int[] v = new int[2 * max + 3];
        List<int[]> trace = new ArrayList<>();
        int found = -1;
        for (int d = 0; d <= max; d++) {
            trace.add(v.clone());
            for (int k = -d; k <= d; k += 2) {
                int x = k == -d || (k != d && v[offset + k - 1] < v[offset + k + 1])
                        ? v[offset + k + 1]
                        : v[offset + k - 1] + 1;
                int y = x - k;
                while (x < n && y < m && a[x].equals(b[y])) {
                    x++;
                    y++;
                }
                v[offset + k] = x;
                if (x >= n && y >= m) {
                    found = d;
                    break;
                }
            }
            if (found >= 0) break;
        }
        List<Op> reversed = new ArrayList<>();
        int x = n, y = m;
        for (int d = found; d > 0; d--) {
            int[] prev = trace.get(d);
            int k = x - y;
            int prevK = k == -d || (k != d && prev[offset + k - 1] < prev[offset + k + 1]) ? k + 1 : k - 1;
            int prevX = prev[offset + prevK], prevY = prevX - prevK;
            while (x > prevX && y > prevY) reversed.add(new Op(' ', --x, --y));
            if (x == prevX) reversed.add(new Op('+', x, --y));
            else reversed.add(new Op('-', --x, y));
        }
        while (x > 0 && y > 0) reversed.add(new Op(' ', --x, --y));
        List<Op> ops = new ArrayList<>(reversed.size());
        for (int i = reversed.size() - 1; i >= 0; i--) ops.add(reversed.get(i));
        return ops;
    }
}
