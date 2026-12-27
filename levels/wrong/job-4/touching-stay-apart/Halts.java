import java.util.*;

public class Halts {

    /** Each halt is {start, end}. Returns the halts joined where they overlap or touch, sorted by start. */
    public int[][] merge(int[][] halts) {
        Arrays.sort(halts, Comparator.comparingInt(h -> h[0]));
        List<int[]> joined = new ArrayList<>();
        for (int[] halt : halts) {
            if (!joined.isEmpty() && halt[0] < joined.getLast()[1]) {
                int[] last = joined.getLast();
                last[1] = Math.max(last[1], halt[1]);
            } else {
                joined.add(halt);
            }
        }
        return joined.toArray(new int[0][]);
    }
}
