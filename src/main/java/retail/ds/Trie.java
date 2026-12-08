package retail.ds;

import java.util.*;

/**
 * Prefix tree for product-name search. Insert/lookup cost O(L) in the key length L, independent of
 * the number of products; a prefix query costs O(L + size of the answer).
 */
public final class Trie {
    private static final class Node {
        final HashMap<Character, Node> next = new HashMap<>();
        final LinkedHashSet<String> values = new LinkedHashSet<>();
    }
    private final Node root = new Node();

    public void insert(String word, String value) {
        Node n = root;
        for (char c : word.toLowerCase().toCharArray()) n = n.next.computeIfAbsent(c, k -> new Node());
        n.values.add(value);
    }

    public void remove(String word, String value) {
        Node n = root;
        for (char c : word.toLowerCase().toCharArray()) {
            n = n.next.get(c);
            if (n == null) return;
        }
        n.values.remove(value);
    }

    /** All values whose key starts with prefix. */
    public List<String> withPrefix(String prefix) {
        Node n = root;
        for (char c : prefix.toLowerCase().toCharArray()) {
            n = n.next.get(c);
            if (n == null) return List.of();
        }
        List<String> out = new ArrayList<>();
        collect(n, out);
        return out;
    }
    private void collect(Node n, List<String> out) {
        out.addAll(n.values);
        for (Node c : n.next.values()) collect(c, out);
    }
}
