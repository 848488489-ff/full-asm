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
    /** SourceFile attribute (file name), or null. */
    public String sourceFile;
    /** Class-level Signature attribute, or null. */
    public String signature;
    public ConstantPool pool;
    /** Parsed BootstrapMethods, or null if absent. */
    public List<BootstrapMethod> bootstrapMethods;
    /** InnerClasses entries: {String inner, String outer, String name, int access}. */
    public List<Object[]> innerClasses;
    /** NestHost attribute (enclosing nest class), or null. */
    public String nestHost;
    /** NestMembers attribute (member classes), or null if absent. */
    public List<String> nestMembers;
    /** EnclosingMethod: {String owner, String name (or null), String desc (or null)}. */
    public Object[] enclosingMethod;
    /** PermittedSubclasses (sealed), or null. */
    public List<String> permittedSubclasses;
    /** ModulePackages, or null. */
    public List<String> modulePackages;
    /** ModuleMainClass, or null. */
    public String moduleMainClass;
    /** Record components: {String name, String desc, List<Attr> attrs}. */
    public List<Object[]> recordComponents;
    /** Class-level visible annotations. */
    public List<AnnotationNode> visibleAnnotations;
    /** Class-level invisible annotations. */
    public List<AnnotationNode> invisibleAnnotations;

    /**
     * A parsed annotation. {@code values} entries are {@code {String name,
     * Object value}} where value is a primitive/string wrapper, an
     * {@code Object[]{'e', typeDesc, constName}} for enums, an
     * {@code Object[]{'c', desc}} for class literals, a nested
     * {@link AnnotationNode}, or a {@code List<Object>} for arrays.
     */
    public static final class AnnotationNode {
        public String desc;
        public List<Object[]> values = new ArrayList<Object[]>();
    }

    /** One bootstrap method entry. {@code args} entries are
     * {@code Object[]{Integer tag, Object value}} where tag is the constant
     * pool tag and value is Integer/Float/Long/Double/String (for Class and
     * String constants), HandleValue, or String (method type descriptor). */
    public static final class BootstrapMethod {
        public int handleKind;
        public String owner;
        public String name;
        public String desc;
        public List<Object[]> args = new ArrayList<Object[]>();
    }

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
        /** Signature attribute, or null. */
        public String signature;
        public List<Attr> attrs = new ArrayList<Attr>();
        /** Annotations / visible / invisible. */
        public List<AnnotationNode> visibleAnnotations;
        public List<AnnotationNode> invisibleAnnotations;
    }

    public static final class MethodNode {
        public int access;
        public String name;
        public String desc;
        public List<String> exceptions = new ArrayList<String>();
        /** Signature attribute, or null. */
        public String signature;
        /** Code bytes or null for abstract/native methods. */
        public InsnList insns;
        public int maxStack;
        public int maxLocals;
        /** Code attributes other than StackMapTable / LineNumberTable, verbatim. */
        public List<Attr> codeAttrs = new ArrayList<Attr>();
        /** Local variable table entries (name, desc, signature, startLabel, endLabel, index). */
        public List<Object[]> localVars = new ArrayList<Object[]>();
        /** Local variable type table entries (startLabel, endLabel, name, signature, index). */
        public List<Object[]> localVarTypes = new ArrayList<Object[]>();
        /** Line number table (label, line). */
        public List<Object[]> lineTable = new ArrayList<Object[]>();
        /** Stack map table raw bytes, preserved if present and unmodified. */
        public byte[] stackMapRaw;
        /**
         * Parsed StackMapTable frames, or null if absent. Each entry is
         * {@code {Label label, List<String> locals, List<String> stack}} where
         * verification types are encoded as strings: "T"op, "I"nteger, "F"loat,
         * "D"ouble, "J"ong, "N"ull, "U"ninitializedThis, "L"+internal name for
         * Object, "U@"+offset for Uninitialized.
         */
        public List<Object[]> frames;
        /** Try-catch table: {AbstractInsnNode start, AbstractInsnNode end,
         *  AbstractInsnNode handler, String type or null}. */
        public List<Object[]> tryCatch = new ArrayList<Object[]>();
        public List<AnnotationNode> visibleAnnotations;
        public List<AnnotationNode> invisibleAnnotations;
        /** Per-parameter annotations (visible): one list of annotations per parameter. */
        public List<List<AnnotationNode>> visibleParamAnnotations;
        /** Per-parameter annotations (invisible). */
        public List<List<AnnotationNode>> invisibleParamAnnotations;
        /** AnnotationDefault: a single element value. */
        public Object annotationDefault;
        /** Temporary parse state: offset -> label / instruction, cleared after resolveLabels. */
        public transient java.util.Map<Integer, AbstractInsnNode.Label> _labels;
        public transient java.util.Map<Integer, AbstractInsnNode> _offsetNode;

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
