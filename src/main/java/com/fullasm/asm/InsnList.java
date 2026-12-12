package com.fullasm.asm;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A doubly-linked list of {@link AbstractInsnNode} with sentinel head/tail
 * labels. Supports structural editing: add, insert, remove, replace, and label
 * lookups. This is the mutable IR a transformer works on.
 */
public final class InsnList {

    private final AbstractInsnNode head = new AbstractInsnNode.Label();
    private final AbstractInsnNode tail = new AbstractInsnNode.Label();
    private int size;
    private Map<AbstractInsnNode, Integer> labelMap;

    public InsnList() {
        head.next = tail;
        tail.prev = head;
    }

    public AbstractInsnNode head() {
        return head;
    }

    public AbstractInsnNode tail() {
        return tail;
    }

    public int size() {
        return size;
    }

    public boolean isEmpty() {
        return size == 0;
    }

    public AbstractInsnNode first() {
        return size == 0 ? null : head.next;
    }

    public AbstractInsnNode last() {
        return size == 0 ? null : tail.prev;
    }

    /** Append at the end (before tail). */
    public void add(AbstractInsnNode n) {
        insertBefore(tail, n);
    }

    /** Insert before a reference node. */
    public void insertBefore(AbstractInsnNode ref, AbstractInsnNode n) {
        if (ref == tail) {
            AbstractInsnNode prev = tail.prev;
            n.prev = prev;
            n.next = tail;
            prev.next = n;
            tail.prev = n;
        } else {
            AbstractInsnNode prev = ref.prev;
            n.prev = prev;
            n.next = ref;
            prev.next = n;
            ref.prev = n;
        }
        size++;
    }

    /** Insert after a reference node. */
    public void insert(AbstractInsnNode ref, AbstractInsnNode n) {
        AbstractInsnNode next = ref.next;
        n.prev = ref;
        n.next = next;
        ref.next = n;
        next.prev = n;
        size++;
    }

    /** Remove a node (returns it). */
    public AbstractInsnNode remove(AbstractInsnNode n) {
        AbstractInsnNode prev = n.prev;
        AbstractInsnNode next = n.next;
        prev.next = next;
        next.prev = prev;
        n.prev = null;
        n.next = null;
        size--;
        return n;
    }

    /** Replace a node with another (returns the removed node). */
    public AbstractInsnNode set(AbstractInsnNode old, AbstractInsnNode nw) {
        AbstractInsnNode prev = old.prev;
        AbstractInsnNode next = old.next;
        nw.prev = prev;
        nw.next = next;
        prev.next = nw;
        next.prev = nw;
        old.prev = null;
        old.next = null;
        return old;
    }

    /** Replace a node with a list (inserts all before the old node, then removes it). */
    public void set(AbstractInsnNode old, List<AbstractInsnNode> nodes) {
        AbstractInsnNode prev = old.prev;
        AbstractInsnNode next = old.next;
        AbstractInsnNode last = prev;
        for (AbstractInsnNode n : nodes) {
            n.prev = last;
            last.next = n;
            last = n;
        }
        last.next = next;
        next.prev = last;
        old.prev = null;
        old.next = null;
    }

    /** Remove a node if still linked (checks its prev/next are non-null). */
    public boolean removeIfLinked(AbstractInsnNode n) {
        if (n.prev == null || n.next == null) {
            return false;
        }
        remove(n);
        return true;
    }

    /** Build a label->index map (index 0 = first real instruction). */
    public Map<AbstractInsnNode, Integer> labelIndexes() {
        if (labelMap == null) {
            labelMap = new HashMap<AbstractInsnNode, Integer>();
            int i = 0;
            for (AbstractInsnNode n = head.next; n != tail; n = n.next) {
                labelMap.put(n, i++);
            }
        }
        return labelMap;
    }

    /** All real instructions (excluding head/tail) as a list. */
    public List<AbstractInsnNode> instructions() {
        List<AbstractInsnNode> out = new ArrayList<AbstractInsnNode>(size);
        for (AbstractInsnNode n = head.next; n != tail; n = n.next) {
            out.add(n);
        }
        return out;
    }
}
