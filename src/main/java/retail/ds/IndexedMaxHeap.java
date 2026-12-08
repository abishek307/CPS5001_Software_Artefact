package retail.ds;

import java.util.*;
import java.util.function.ToDoubleFunction;

/**
 * Indexed binary max-heap (priority queue with a position map).
 * <p>The extra HashMap key -> heap index lets us update the priority of, or remove, an arbitrary
 * element in O(log n); java.util.PriorityQueue needs O(n) for this. This is what makes dynamic
 * re-prioritisation and request cancellation cheap.
 * <ul>
 *   <li>insert / update / remove / poll: O(log n)</li>
 *   <li>peek / contains / priorityOf: O(1)</li>
 *   <li>rebuild (recompute every priority and heapify): O(n) (Floyd's bottom-up build)</li>
 * </ul>
 * Ties are broken by insertion order (older first) so behaviour is deterministic.
 */
public final class IndexedMaxHeap<K> {
    private static final class Node<K> {
        final K key; double pri; final long seq;
        Node(K key, double pri, long seq) { this.key = key; this.pri = pri; this.seq = seq; }
    }
    private final ArrayList<Node<K>> heap = new ArrayList<>();
    private final HashMap<K, Integer> pos = new HashMap<>();
    private long counter = 0;

    public int size() { return heap.size(); }
    public boolean isEmpty() { return heap.isEmpty(); }
    public boolean contains(K key) { return pos.containsKey(key); }
    public K peek() { return heap.isEmpty() ? null : heap.get(0).key; }
    public double priorityOf(K key) { return heap.get(pos.get(key)).pri; }

    public void insert(K key, double priority) {
        if (pos.containsKey(key)) { update(key, priority); return; }
        Node<K> n = new Node<>(key, priority, counter++);
        heap.add(n);
        pos.put(key, heap.size() - 1);
        siftUp(heap.size() - 1);
    }

    public void update(K key, double priority) {
        Integer i = pos.get(key);
        if (i == null) { insert(key, priority); return; }
        Node<K> n = heap.get(i);
        double old = n.pri;
        n.pri = priority;
        if (priority > old) siftUp(i); else siftDown(i);
    }

    public K poll() {
        if (heap.isEmpty()) return null;
        K top = heap.get(0).key;
        removeAt(0);
        return top;
    }

    public boolean remove(K key) {
        Integer i = pos.get(key);
        if (i == null) return false;
        removeAt(i);
        return true;
    }

    /** Recomputes every priority with f and restores the heap property in O(n). */
    public void rebuild(ToDoubleFunction<K> f) {
        for (Node<K> n : heap) n.pri = f.applyAsDouble(n.key);
        for (int i = heap.size() / 2 - 1; i >= 0; i--) siftDown(i);
    }

    /** Snapshot of keys in arbitrary (heap) order. */
    public List<K> keys() {
        List<K> out = new ArrayList<>(heap.size());
        for (Node<K> n : heap) out.add(n.key);
        return out;
    }

    private void removeAt(int i) {
        int last = heap.size() - 1;
        Node<K> removed = heap.get(i);
        pos.remove(removed.key);
        if (i == last) { heap.remove(last); return; }
        Node<K> moved = heap.remove(last);
        heap.set(i, moved);
        pos.put(moved.key, i);
        siftUp(i);
        siftDown(pos.get(moved.key));
    }

    private boolean higher(Node<K> a, Node<K> b) {
        return a.pri > b.pri || (a.pri == b.pri && a.seq < b.seq);
    }
    private void siftUp(int i) {
        Node<K> n = heap.get(i);
        while (i > 0) {
            int p = (i - 1) >>> 1;
            Node<K> pn = heap.get(p);
            if (!higher(n, pn)) break;
            heap.set(i, pn); pos.put(pn.key, i);
            i = p;
        }
        heap.set(i, n); pos.put(n.key, i);
    }
    private void siftDown(int i) {
        int size = heap.size();
        Node<K> n = heap.get(i);
        while (true) {
            int l = 2 * i + 1;
            if (l >= size) break;
            int r = l + 1;
            int c = (r < size && higher(heap.get(r), heap.get(l))) ? r : l;
            Node<K> cn = heap.get(c);
            if (!higher(cn, n)) break;
            heap.set(i, cn); pos.put(cn.key, i);
            i = c;
        }
        heap.set(i, n); pos.put(n.key, i);
    }
}
