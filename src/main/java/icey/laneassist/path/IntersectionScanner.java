package icey.laneassist.path;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds real road junctions and decides whether one road is clearly the longest.
 * Pure logic so it can be tested on a synthetic grid.
 *
 * <p>A junction is found by cutting a small bubble out of the lane around a
 * point on the forward chain and grouping the lane outside it into connected
 * pieces ("arms"). A straight road, a wide road and a plain bend leave two arms
 * (incoming and one outgoing). A T, Y or crossroads leaves two or more outgoing
 * arms. Lateral and diagonal cells of the same wide road stay in the same arm,
 * so they are never mistaken for a choice.</p>
 *
 * <p>Each outgoing arm is then followed by a bounded depth-first search with
 * cycle detection. Its score is how many blocks the road keeps going, making
 * the same ramp/slab-marker and gap-bridging allowances as the lane follower.
 * An arm that runs into the scan limit, the search budget or an unloaded chunk
 * is marked {@code truncated}: we know a lower bound for its length, not its
 * end.</p>
 */
public final class IntersectionScanner {

    /** Limits for one scan. {@code mergeBlocks} <= 0 disables obstacle-split merging. */
    public record Options(int maxScanBlocks, int maxScanCells, double decisionMargin,
                          int gapBridgeBlocks, int rampBudget, double maxStepUp,
                          double maxStepDown, int minArmBlocks, int mergeBlocks) {}

    /** One way out of a junction. {@code route} starts at the arm's first block. */
    public record Arm(LanePath.GridPos start, float yaw, int length, boolean truncated,
                      List<LanePath.GridPos> route) {}

    public record Junction(int chainIndex, LanePath.GridPos at, List<Arm> arms) {}

    /**
     * Result of a scan. {@code chosen} is the road to take when the junction is
     * not ambiguous; when it is ambiguous {@code chosen} is null and
     * {@code reason} explains the doubt.
     */
    public record Scan(Junction junction, List<Arm> arms, Arm chosen, boolean ambiguous, String reason) {}

    private static final int[][] DIRS = {
            {1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}
    };
    private static final int[] DYS = {0, 1, -1};

    /** Smallest bubble first (1-wide lanes), larger ones only if arms would merge. */
    private static final double[] BUBBLE_RADII = {1.5D, 2.5D, 3.5D, 4.5D};
    private static final double BUBBLE_OUTER = 5.0D;
    /** Candidates within this straightness of the best step are explored as forks. */
    private static final double FORK_TOLERANCE = 0.35D;

    private IntersectionScanner() {}

    private record Component(int id, LanePath.GridPos start, List<LanePath.GridPos> seeds,
                             List<LanePath.GridPos> cells) {}

    private record Classification(LanePath.GridPos center, double radius, List<Component> comps,
                                  int incoming, Set<LanePath.GridPos> blocked) {}

    private record Bubble(List<Component> comps, Map<LanePath.GridPos, Integer> compOf,
                          Set<LanePath.GridPos> blocked) {}

    private record PathResult(int length, boolean truncated, List<LanePath.GridPos> route,
                              Map<LanePath.GridPos, Integer> reached) {}

    private record ReachedArm(Arm arm, Map<LanePath.GridPos, Integer> reached) {}

    /**
     * Look for the first real junction along {@code chain} (up to
     * {@code maxChainIndex}) and evaluate its outgoing arms.
     */
    public static Scan scan(LanePath.PathView view, List<LanePath.GridPos> chain, float yawDeg,
                            int maxChainIndex, Options options) {
        if (chain.isEmpty() || maxChainIndex < 0 || options.maxScanBlocks() <= 0) {
            return null;
        }
        int limit = Math.min(chain.size() - 1, maxChainIndex);
        List<Integer> foundIndices = new ArrayList<>();
        List<Classification> found = new ArrayList<>();
        int runStart = -1;
        int runEnd = -1;
        for (int i = 0; i <= limit; i++) {
            Classification classification = classify(view, chain, i, yawDeg, options);
            if (classification != null) {
                if (runStart < 0) {
                    runStart = i;
                }
                runEnd = i;
                foundIndices.add(i);
                found.add(classification);
            } else if (runStart >= 0 && i - runEnd > 1) {
                break;
            }
        }
        if (found.isEmpty()) {
            return null;
        }

        int middle = (runStart + runEnd) / 2;
        int chosenIndex = 0;
        int bestDistance = Integer.MAX_VALUE;
        for (int k = 0; k < foundIndices.size(); k++) {
            int distance = Math.abs(foundIndices.get(k) - middle);
            if (distance < bestDistance) {
                bestDistance = distance;
                chosenIndex = k;
            }
        }
        return plan(view, found.get(chosenIndex), foundIndices.get(chosenIndex), options);
    }

    /**
     * Override a scan for a junction remembered as "always go straight": pick
     * the arm whose heading is closest to the incoming travel direction,
     * regardless of length, ties or open ends. Returns the scan unchanged when
     * it has no arms.
     */
    public static Scan preferStraight(Scan scan, float travelYaw) {
        return preferHeading(scan, travelYaw, "remembered straight");
    }

    /**
     * Override a scan for a junction with a remembered preferred heading: pick
     * the arm whose heading is closest to {@code targetYaw}, regardless of
     * length, ties or open ends. Returns the scan unchanged when it has no arms.
     */
    public static Scan preferHeading(Scan scan, float targetYaw, String label) {
        if (scan == null || scan.arms().isEmpty()) {
            return scan;
        }
        Arm best = null;
        double bestDiff = Double.MAX_VALUE;
        for (Arm arm : scan.arms()) {
            double diff = Math.abs(wrapDegrees(arm.yaw() - targetYaw));
            if (best == null || diff < bestDiff - 1.0E-3D
                    || (Math.abs(diff - bestDiff) <= 1.0E-3D && arm.length() > best.length())) {
                best = arm;
                bestDiff = diff;
            }
        }
        String reason = String.format(java.util.Locale.ROOT,
                "%s: arm yaw=%.0f len=%d (target yaw=%.0f, off by %.0f deg)",
                label, best.yaw(), best.length(), targetYaw, bestDiff);
        return new Scan(scan.junction(), scan.arms(), best, false, reason);
    }

    private static float wrapDegrees(float degrees) {
        float wrapped = (degrees + 180.0F) % 360.0F;
        if (wrapped < 0.0F) {
            wrapped += 360.0F;
        }
        return wrapped - 180.0F;
    }

    private static Classification classify(LanePath.PathView view, List<LanePath.GridPos> chain,
                                           int index, float yawDeg, Options options) {
        LanePath.GridPos center = chain.get(index);
        double[] travel = travelDirection(chain, index, yawDeg);
        for (double radius : BUBBLE_RADII) {
            Bubble bubble = bubble(view, center, radius, options);
            if (bubble.comps().size() < 3) {
                continue;
            }
            int incoming = -1;
            for (int k = 1; k <= Math.min(index, 6) && incoming < 0; k++) {
                LanePath.GridPos back = chain.get(index - k);
                if (distance(center, back) > radius) {
                    Integer id = bubble.compOf().get(back);
                    if (id != null) {
                        incoming = id;
                    }
                }
            }
            if (incoming < 0) {
                double mostOpposite = -0.15D;
                for (Component component : bubble.comps()) {
                    double[] off = offset(center, component.start());
                    double dot = off[0] * travel[0] + off[1] * travel[1];
                    if (dot < mostOpposite) {
                        mostOpposite = dot;
                        incoming = component.id();
                    }
                }
            }
            int outgoing = bubble.comps().size() - (incoming >= 0 ? 1 : 0);
            if (outgoing >= 2) {
                return new Classification(center, radius, bubble.comps(), incoming, bubble.blocked());
            }
        }
        return null;
    }

    private static Bubble bubble(LanePath.PathView view, LanePath.GridPos center, double radius,
                                 Options options) {
        Set<LanePath.GridPos> inside = new HashSet<>();
        Deque<LanePath.GridPos> queue = new ArrayDeque<>();
        inside.add(center);
        queue.add(center);
        while (!queue.isEmpty()) {
            LanePath.GridPos current = queue.poll();
            for (LanePath.GridPos next : rawNeighbors(view, current, options)) {
                if (distance(center, next) <= radius && inside.add(next)) {
                    queue.add(next);
                }
            }
        }

        Set<LanePath.GridPos> blocked = new HashSet<>(inside);
        int reach = (int) Math.ceil(radius);
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                if (dx * dx + dz * dz > radius * radius) {
                    continue;
                }
                for (int dy = -2; dy <= 2; dy++) {
                    LanePath.GridPos pos = center.offset(dx, dy, dz);
                    if (isLane(view, pos)) {
                        blocked.add(pos);
                    }
                }
            }
        }

        LinkedHashSet<LanePath.GridPos> seeds = new LinkedHashSet<>();
        for (LanePath.GridPos current : inside) {
            for (LanePath.GridPos next : rawNeighbors(view, current, options)) {
                if (!blocked.contains(next)) {
                    seeds.add(next);
                }
            }
        }

        Map<LanePath.GridPos, Integer> compOf = new HashMap<>();
        List<Component> comps = new ArrayList<>();
        double outer = radius + BUBBLE_OUTER;
        for (LanePath.GridPos seed : seeds) {
            if (blocked.contains(seed) || compOf.containsKey(seed)) {
                continue;
            }
            int id = comps.size();
            List<LanePath.GridPos> cells = new ArrayList<>();
            List<LanePath.GridPos> compSeeds = new ArrayList<>();
            Deque<LanePath.GridPos> flood = new ArrayDeque<>();
            compOf.put(seed, id);
            flood.add(seed);
            while (!flood.isEmpty()) {
                LanePath.GridPos current = flood.poll();
                cells.add(current);
                if (seeds.contains(current)) {
                    compSeeds.add(current);
                }
                for (LanePath.GridPos next : rawNeighbors(view, current, options)) {
                    if (blocked.contains(next) || distance(center, next) > outer) {
                        continue;
                    }
                    if (compOf.putIfAbsent(next, id) == null) {
                        flood.add(next);
                    }
                }
            }
            LanePath.GridPos start = compSeeds.getFirst();
            double nearest = distance(center, start);
            for (LanePath.GridPos candidate : compSeeds) {
                double d = distance(center, candidate);
                if (d < nearest) {
                    nearest = d;
                    start = candidate;
                }
            }
            comps.add(new Component(id, start, compSeeds, cells));
        }
        return new Bubble(comps, compOf, blocked);
    }

    private static Scan plan(LanePath.PathView view, Classification classification,
                             int chainIndex, Options options) {
        Set<LanePath.GridPos> blocked = new HashSet<>(classification.blocked());
        for (Component component : classification.comps()) {
            blocked.addAll(component.seeds());
        }

        List<ReachedArm> reachedArms = new ArrayList<>();
        for (Component component : classification.comps()) {
            if (component.id() == classification.incoming()) {
                continue;
            }
            double[] direction = offset(classification.center(), component.start());
            double length = Math.hypot(direction[0], direction[1]);
            if (length < 1.0E-6D) {
                continue;
            }
            PathResult result = new Search(view, options, blocked)
                    .run(component.start(), direction[0] / length, direction[1] / length);
            if (result.length() < options.minArmBlocks()) {
                continue;
            }
            float yaw = (float) Math.toDegrees(Math.atan2(-direction[0], direction[1]));
            Arm arm = new Arm(component.start(), yaw, result.length(), result.truncated(), result.route());
            reachedArms.add(new ReachedArm(arm, result.reached()));
        }
        // Arms that reconnect near the junction are one road split around an
        // obstacle (a stall, post or small island), not two separate choices.
        reachedArms = mergeReconnectingArms(reachedArms, classification.center(), options.mergeBlocks());
        List<Arm> arms = new ArrayList<>();
        for (ReachedArm reached : reachedArms) {
            arms.add(reached.arm());
        }
        if (arms.size() < 2) {
            return null;
        }

        arms.sort(Comparator.comparingInt(Arm::length).reversed().thenComparingDouble(Arm::yaw));
        Arm best = arms.get(0);
        Arm second = arms.get(1);
        int gap = best.length() - second.length();
        long truncated = arms.stream().filter(Arm::truncated).count();

        boolean ambiguous;
        Arm chosen = null;
        String reason;
        if (gap < options.decisionMargin()) {
            ambiguous = true;
            reason = "top two " + best.length() + " vs " + second.length()
                    + " within margin " + options.decisionMargin();
        } else if (truncated > 1) {
            ambiguous = true;
            reason = "several open-ended arms (" + truncated + " reached the scan limit or an unloaded chunk)";
        } else if (truncated == 1 && !best.truncated()) {
            ambiguous = true;
            reason = "runner-up " + second.length() + " is open-ended and could be longer";
        } else {
            ambiguous = false;
            chosen = best;
            reason = (best.truncated() ? "open-ended leader " : "longest road ") + best.length()
                    + " vs " + second.length() + " (margin " + options.decisionMargin() + ")";
        }
        Junction junction = new Junction(chainIndex, classification.center(), List.copyOf(arms));
        return new Scan(junction, List.copyOf(arms), chosen, ambiguous, reason);
    }

    /**
     * Merge groups of arms whose explored lane regions meet again within
     * {@code mergeBlocks} of the junction. A merged arm keeps the longest
     * route's length, route, heading and start, and is open-ended if any part
     * of the group was.
     */
    private static List<ReachedArm> mergeReconnectingArms(List<ReachedArm> arms,
                                                           LanePath.GridPos center,
                                                           int mergeBlocks) {
        if (mergeBlocks <= 0 || arms.size() < 2) {
            return arms;
        }
        boolean[] used = new boolean[arms.size()];
        List<ReachedArm> merged = new ArrayList<>();
        for (int i = 0; i < arms.size(); i++) {
            if (used[i]) {
                continue;
            }
            List<Integer> group = new ArrayList<>();
            Map<LanePath.GridPos, Integer> groupReached = new HashMap<>(arms.get(i).reached());
            group.add(i);
            used[i] = true;
            boolean grew = true;
            while (grew) {
                grew = false;
                for (int j = 0; j < arms.size(); j++) {
                    if (used[j]) {
                        continue;
                    }
                    if (reconnects(groupReached, arms.get(j).reached(), center, mergeBlocks)) {
                        used[j] = true;
                        group.add(j);
                        arms.get(j).reached().forEach((pos, dist) ->
                                groupReached.merge(pos, dist, Math::min));
                        grew = true;
                    }
                }
            }
            if (group.size() == 1) {
                merged.add(arms.get(i));
                continue;
            }
            ReachedArm best = arms.get(group.get(0));
            boolean truncated = false;
            for (int index : group) {
                ReachedArm candidate = arms.get(index);
                truncated |= candidate.arm().truncated();
                if (candidate.arm().length() > best.arm().length()
                        || (candidate.arm().length() == best.arm().length()
                        && candidate.arm().yaw() < best.arm().yaw())) {
                    best = candidate;
                }
            }
            Arm base = best.arm();
            Arm combined = new Arm(base.start(), base.yaw(), base.length(), truncated, base.route());
            merged.add(new ReachedArm(combined, Map.copyOf(groupReached)));
        }
        return merged;
    }

    /**
     * Two arms reconnect when both searches reach the same lane cell within
     * {@code mergeBlocks} of their own start, and that cell is near the
     * junction. Requiring both search distances keeps a long loop that rejoins
     * far away from merging just because each search eventually walks back up
     * the other arm.
     */
    private static boolean reconnects(Map<LanePath.GridPos, Integer> first,
                                      Map<LanePath.GridPos, Integer> second,
                                      LanePath.GridPos center, int mergeBlocks) {
        Map<LanePath.GridPos, Integer> smaller = first.size() <= second.size() ? first : second;
        Map<LanePath.GridPos, Integer> larger = smaller == first ? second : first;
        for (Map.Entry<LanePath.GridPos, Integer> entry : smaller.entrySet()) {
            Integer other = larger.get(entry.getKey());
            if (other == null) {
                continue;
            }
            LanePath.GridPos pos = entry.getKey();
            if (entry.getValue() <= mergeBlocks && other <= mergeBlocks
                    && distance(center, pos) <= mergeBlocks + 2.0D) {
                return true;
            }
        }
        return false;
    }

    private static List<LanePath.GridPos> rawNeighbors(LanePath.PathView view,
                                                       LanePath.GridPos current, Options options) {
        List<LanePath.GridPos> result = new ArrayList<>();
        double currentTop = view.surfaceTop(current);
        for (int[] dir : DIRS) {
            for (int dy : DYS) {
                LanePath.GridPos candidate = current.offset(dir[0], dy, dir[1]);
                if (!isLane(view, candidate)) {
                    continue;
                }
                double delta = view.surfaceTop(candidate) - currentTop;
                if (delta > options.maxStepUp() || delta < -options.maxStepDown()) {
                    continue;
                }
                result.add(candidate);
                break;
            }
        }
        return result;
    }

    private static boolean isLane(LanePath.PathView view, LanePath.GridPos pos) {
        return view.isKnown(pos) && (view.isPath(pos) || view.isRamp(pos));
    }

    private static double distance(LanePath.GridPos a, LanePath.GridPos b) {
        return Math.hypot(a.x() - b.x(), a.z() - b.z());
    }

    private static double[] offset(LanePath.GridPos from, LanePath.GridPos to) {
        return new double[]{to.x() - from.x(), to.z() - from.z()};
    }

    private static double[] dirFromYaw(float yawDeg) {
        double radians = Math.toRadians(yawDeg);
        return new double[]{-Math.sin(radians), Math.cos(radians)};
    }

    private static double[] travelDirection(List<LanePath.GridPos> chain, int index, float yawDeg) {
        if (index <= 0) {
            return dirFromYaw(yawDeg);
        }
        LanePath.GridPos from = chain.get(index - 1);
        LanePath.GridPos to = chain.get(index);
        double dx = to.x() - from.x();
        double dz = to.z() - from.z();
        double length = Math.hypot(dx, dz);
        return length < 1.0E-6D ? dirFromYaw(yawDeg) : new double[]{dx / length, dz / length};
    }


    private record StepState(LanePath.GridPos pos, LanePath.GridPos parent, int distance,
                             double lastPathTop, int rampSteps, int rampSign) {}

    /**
     * Longest-road search for one arm: a breadth-first walk over the lane from
     * the arm's first block. Breadth-first gives every reachable cell its road
     * distance from the junction, so parallel columns of a wide road or a loop
     * back to the junction cannot inflate the score, and cycles simply stop when
     * a cell has been seen. The arm's length is the greatest distance reached;
     * the route is the shortest lane path to that farthest cell.
     */
    private static final class Search {
        private final LanePath.PathView view;
        private final Options options;
        private final Set<LanePath.GridPos> blocked;
        private int nodesLeft;
        private double dirX;
        private double dirZ;
        /** Gap-jump candidates already probed and found not to be path (per search). */
        private final Set<LanePath.GridPos> gapMisses = new HashSet<>();

        private Search(LanePath.PathView view, Options options, Set<LanePath.GridPos> blocked) {
            this.view = view;
            this.options = options;
            this.blocked = blocked;
        }

        private PathResult run(LanePath.GridPos start, double dirX, double dirZ) {
            this.dirX = dirX;
            this.dirZ = dirZ;
            nodesLeft = Math.max(1, options.maxScanCells());
            int maxDistance = Math.max(1, options.maxScanBlocks());
            double startTop = view.surfaceTop(start);
            boolean startIsPath = view.isPath(start);
            StepState root = new StepState(start, null, 1, startTop,
                    startIsPath ? 0 : 1, 0);
            Map<LanePath.GridPos, StepState> states = new HashMap<>();
            states.put(start, root);
            ArrayDeque<StepState> queue = new ArrayDeque<>();
            queue.add(root);
            StepState farthest = root;
            boolean truncated = false;

            while (!queue.isEmpty()) {
                StepState current = queue.poll();
                if (current.distance() > farthest.distance()) {
                    farthest = current;
                }
                if (current.distance() >= maxDistance) {
                    // At the cap: the road counts as continuing only if there is
                    // actually another lane step (or unloaded chunk) beyond it.
                    if (stepCandidates(current, states).hasAny()) {
                        truncated = true;
                    }
                    continue;
                }
                if (nodesLeft <= 0) {
                    truncated = true;
                    break;
                }
                nodesLeft--;
                CandidateSet next = stepCandidates(current, states);
                if (next.unknown()) {
                    truncated = true;
                }
                for (StepState cell : next.cells()) {
                    states.put(cell.pos(), cell);
                    queue.add(cell);
                    if (cell.distance() > farthest.distance()) {
                        farthest = cell;
                    }
                }
            }

            List<LanePath.GridPos> route = new ArrayList<>();
            for (StepState cell = farthest; cell != null; cell = cell.parent == null
                    ? null : states.get(cell.parent())) {
                route.add(cell.pos());
            }
            java.util.Collections.reverse(route);
            Map<LanePath.GridPos, Integer> reached = new HashMap<>();
            for (StepState cell : states.values()) {
                reached.put(cell.pos(), cell.distance());
            }
            return new PathResult(farthest.distance(), truncated, List.copyOf(route),
                    Map.copyOf(reached));
        }

        private record CandidateSet(List<StepState> cells, boolean unknown) {
            boolean hasAny() {
                return !cells.isEmpty() || unknown;
            }
        }

        private CandidateSet stepCandidates(StepState state, Map<LanePath.GridPos, StepState> states) {
            LanePath.GridPos current = state.pos();
            double currentTop = view.surfaceTop(current);
            List<StepState> cells = new ArrayList<>();
            boolean unknown = false;
            for (int[] dir : DIRS) {
                for (int dy : DYS) {
                    LanePath.GridPos candidate = current.offset(dir[0], dy, dir[1]);
                    if (states.containsKey(candidate) || blocked.contains(candidate)) {
                        continue;
                    }
                    if (!view.isKnown(candidate)) {
                        double assumedTop = candidate.y() + 0.9375D;
                        double delta = assumedTop - currentTop;
                        if (delta <= options.maxStepUp() && delta >= -options.maxStepDown()) {
                            unknown = true;
                        }
                        continue;
                    }
                    StepState next = transition(state, candidate, currentTop, states);
                    if (next != null) {
                        cells.add(next);
                        break;
                    }
                }
            }
            if (cells.isEmpty() && options.gapBridgeBlocks() > 0) {
                for (int[] dir : DIRS) {
                    // Gap jumps go forward-ish only: backward jumps mostly re-probe
                    // the road the search came from and the blocked junction area,
                    // which is where most of the wasted probing happened.
                    if (dir[0] * dirX + dir[1] * dirZ < -1.0E-9D) {
                        continue;
                    }
                    for (int distance = 2; distance <= options.gapBridgeBlocks() + 1; distance++) {
                        boolean added = false;
                        for (int dy : DYS) {
                            LanePath.GridPos candidate = current.offset(dir[0] * distance, dy, dir[1] * distance);
                            if (states.containsKey(candidate) || blocked.contains(candidate)
                                    || !view.isKnown(candidate) || gapMisses.contains(candidate)) {
                                continue;
                            }
                            if (!view.isPath(candidate)) {
                                gapMisses.add(candidate);
                                continue;
                            }
                            double top = view.surfaceTop(candidate);
                            double delta = top - currentTop;
                            if (delta > options.maxStepUp() || delta < -options.maxStepDown()) {
                                continue;
                            }
                            cells.add(new StepState(candidate, current, state.distance() + 1, top, 0, 0));
                            added = true;
                            break;
                        }
                        if (added) {
                            break;
                        }
                    }
                }
            }
            return new CandidateSet(cells, unknown);
        }

        private @org.jetbrains.annotations.Nullable StepState transition(StepState state,
                                                                         LanePath.GridPos candidate,
                                                                         double currentTop,
                                                                         Map<LanePath.GridPos, StepState> states) {
            if (states.containsKey(candidate) || blocked.contains(candidate)) {
                return null;
            }
            boolean path = view.isPath(candidate);
            boolean ramp = view.isRamp(candidate);
            if (!path && !ramp) {
                return null;
            }
            double candidateTop = view.surfaceTop(candidate);
            double delta = candidateTop - currentTop;
            if (delta > options.maxStepUp() || delta < -options.maxStepDown()) {
                return null;
            }
            if (path) {
                if (state.rampSteps() > 0) {
                    int sign = (int) Math.signum(candidateTop - state.lastPathTop());
                    if (sign == 0) {
                        return null; // bump back to the same level: a marker, not a ramp
                    }
                    if (state.rampSign() != 0 && sign * state.rampSign() <= 0) {
                        return null;
                    }
                }
                return new StepState(candidate, state.pos(), state.distance() + 1, candidateTop, 0, 0);
            }
            if (state.rampSteps() >= options.rampBudget()) {
                return null;
            }
            int nextSign = state.rampSteps() == 0
                    ? (int) Math.signum(candidateTop - state.lastPathTop())
                    : state.rampSign();
            return new StepState(candidate, state.pos(), state.distance() + 1,
                    state.lastPathTop(), state.rampSteps() + 1, nextSign);
        }
    }
}
