package com.fullasm.classfile;

import com.fullasm.asm.AbstractInsnNode;
import com.fullasm.asm.InsnList;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Mutable model of a parsed class file. Instructions of each method body are
 * held as an {@link InsnList}; other attributes (annotations, signatures,
 * bootstrap methods, etc.) are kept as raw {@link Attr} name/bytes pairs so
 * they can be re-emitted verbatim.
 */
public final class ClassNode {

    /** major.minor class version. */
    public int version;
    public int minor;
    public int access;
    public String thisName;
    public String superName;
    public List<String> interfaces = new ArrayList<String>();
    public List<FieldNode> fields = new ArrayList<FieldNode>();
    public List<MethodNode> methods = new ArrayList<MethodNode>();
    /** Non-Code attributes, kept verbatim (name, raw bytes). */
    public List<Attr> attrs = new ArrayList<Attr>();
    public ConstantPool pool;
    /** Bootstrap methods (from the BootstrapMethods attribute), verbatim. */
    public List<Attr> bootstrapMethods;

    /** A raw attribute (name, payload bytes, and the index of the name in the
     * constant pool as read; re-emission interns the name by value). */
    public static final class Attr {
        public String name;
        public byte[] data;
        public Attr(String name, byte[] data) {
            this.name = name;
            this.data = data;
        }
    }

    public boolean isInterface() {
        return (access & 0x0200) != 0;
    }

    public MethodNode method(String name, String desc) {
        for (MethodNode m : methods) {
            if (m.name.equals(name) && m.desc.equals(desc)) {
                return m;
            }
        }
        return null;
    }

    public FieldNode field(String name, String desc) {
        for (FieldNode f : fields) {
            if (f.name.equals(name) && f.desc.equals(desc)) {
                return f;
            }
        }
        return null;
    }

    public static final class FieldNode {
        public int access;
        public String name;
        public String desc;
        public Object value; // constant or null
        public List<Attr> attrs = new ArrayList<Attr>();
        /** Annotations / visible / invisible, kept verbatim. */
        public List<Attr> visibleAnnotations;
        public List<Attr> invisibleAnnotations;
    }

    public static final class MethodNode {
        public int access;
        public String name;
        public String desc;
        public List<String> exceptions = new ArrayList<String>();
        /** Code bytes or null for abstract/native methods. */
        public InsnList insns;
        public int maxStack;
        public int maxLocals;
        /** Code attributes other than StackMapTable / LineNumberTable, verbatim. */
        public List<Attr> codeAttrs = new ArrayList<Attr>();
        /** Local variable table entries (name, desc, signature, startLabel, endLabel, index). */
        public List<Object[]> localVars = new ArrayList<Object[]>();
        /** Line number table (label, line). */
        public List<Object[]> lineTable = new ArrayList<Object[]>();
        /** Stack map table raw bytes, preserved if present and unmodified. */
        public byte[] stackMapRaw;
        /** Try-catch table: {AbstractInsnNode start, AbstractInsnNode end,
         *  AbstractInsnNode handler, String type or null}. */
        public List<Object[]> tryCatch = new ArrayList<Object[]>();
        public List<Attr> visibleAnnotations;
        public List<Attr> invisibleAnnotations;
        public List<Attr> visibleParamAnnotations;
        public List<Attr> invisibleParamAnnotations;
        public Attr annotationDefault;

        public boolean hasCode() {
            return insns != null;
        }

        public boolean isStatic() {
            return (access & 0x0008) != 0;
        }

        public boolean isNative() {
            return (access & 0x0100) != 0;
        }

        public boolean isAbstract() {
            return (access & 0x0400) != 0;
        }

        public List<AbstractInsnNode> insnList() {
            return insns == null ? new ArrayList<AbstractInsnNode>(0) : insns.instructions();
        }
    }
}
