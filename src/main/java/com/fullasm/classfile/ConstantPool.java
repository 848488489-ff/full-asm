package com.fullasm.classfile;

/**
 * Constant pool of a class file. Entries are stored in a flat array indexed by
 * the constant pool index (1-based in the class file; index 0 is unused). Only
 * {@code Utf8} entries are fully decoded to {@link String}; everything else
 * keeps its raw indices so the pool can be re-written or inspected cheaply.
 *
 * <p>Supports every constant tag through Java 27 ({@code CONSTANT_Dynamic},
 * {@code CONSTANT_Module}, {@code CONSTANT_Package}, ...). The class file
 * format's instruction set has not grown a new opcode since Java 8, so a
 * parser that understands these tags covers Java 8 through Java 27 bytecode.
 */
public final class ConstantPool {

    // Constant tags (JVMS 4.4).
    public static final int CONSTANT_Utf8 = 1;
    public static final int CONSTANT_Integer = 3;
    public static final int CONSTANT_Float = 4;
    public static final int CONSTANT_Long = 5;
    public static final int CONSTANT_Double = 6;
    public static final int CONSTANT_Class = 7;
    public static final int CONSTANT_String = 8;
    public static final int CONSTANT_Fieldref = 9;
    public static final int CONSTANT_Methodref = 10;
    public static final int CONSTANT_InterfaceMethodref = 11;
    public static final int CONSTANT_NameAndType = 12;
    public static final int CONSTANT_MethodHandle = 15;
    public static final int CONSTANT_MethodType = 16;
    public static final int CONSTANT_Dynamic = 17;
    public static final int CONSTANT_InvokeDynamic = 18;
    public static final int CONSTANT_Module = 19;
    public static final int CONSTANT_Package = 20;

    /** Raw entries; index matches the constant pool index. Entry 0 is null. */
    private final Object[] entries;

    /** Number of entries (cp_count), including slot 0. */
    private final int count;

    public ConstantPool(Object[] entries, int count) {
        this.entries = entries;
        this.count = count;
    }

    public int count() {
        return count;
    }

    public Object get(int index) {
        return entries[index];
    }

    public int tag(int index) {
        Object e = entries[index];
        if (e == null) {
            return -1;
        }
        if (e instanceof String) {
            return CONSTANT_Utf8;
        }
        if (e instanceof Integer || e instanceof Float
                || e instanceof Long || e instanceof Double) {
            // Distinguish numeric constants by their class.
            if (e instanceof Integer) {
                return CONSTANT_Integer;
            }
            if (e instanceof Float) {
                return CONSTANT_Float;
            }
            if (e instanceof Long) {
                return CONSTANT_Long;
            }
            return CONSTANT_Double;
        }
        if (e instanceof Ref) {
            return ((Ref) e).tag;
        }
        if (e instanceof NameAndTypeInfo) {
            return CONSTANT_NameAndType;
        }
        if (e instanceof Handle) {
            return CONSTANT_MethodHandle;
        }
        if (e instanceof DynamicInfo) {
            return ((DynamicInfo) e).tag;
        }
        if (e instanceof ClassRef) {
            return CONSTANT_Class;
        }
        if (e instanceof StringRef) {
            return CONSTANT_String;
        }
        if (e instanceof MethodTypeRef) {
            return CONSTANT_MethodType;
        }
        if (e instanceof ModuleRef || e instanceof PackageRef) {
            return e instanceof ModuleRef ? CONSTANT_Module : CONSTANT_Package;
        }
        return -1;
    }

    /** UTF-8 string at the given index. */
    public String utf8(int index) {
        Object e = entries[index];
        if (e instanceof String) {
            return (String) e;
        }
        return null;
    }

    /** Class name (internal name, e.g. {@code java/lang/String}) at a CONSTANT_Class index. */
    public String className(int index) {
        Object e = entries[index];
        if (e instanceof ClassRef) {
            return utf8(((ClassRef) e).nameIndex);
        }
        return null;
    }

    /** String constant value at a CONSTANT_String index. */
    public String stringConst(int index) {
        Object e = entries[index];
        if (e instanceof StringRef) {
            return utf8(((StringRef) e).utf8Index);
        }
        return null;
    }

    /** int value at a CONSTANT_Integer index. */
    public int intConst(int index) {
        Object e = entries[index];
        return e instanceof Integer ? ((Integer) e).intValue() : 0;
    }

    /** long value at a CONSTANT_Long index. */
    public long longConst(int index) {
        Object e = entries[index];
        return e instanceof Long ? ((Long) e).longValue() : 0L;
    }

    public float floatConst(int index) {
        Object e = entries[index];
        return e instanceof Float ? ((Float) e).floatValue() : 0f;
    }

    public double doubleConst(int index) {
        Object e = entries[index];
        return e instanceof Double ? ((Double) e).doubleValue() : 0d;
    }

    /** CONSTANT_NameAndType at the given index. */
    public NameAndTypeInfo nameAndType(int index) {
        Object e = entries[index];
        return e instanceof NameAndTypeInfo ? (NameAndTypeInfo) e : null;
    }

    /** Reference (field/method/interface method) at the given index. */
    public Ref ref(int index) {
        Object e = entries[index];
        return e instanceof Ref ? (Ref) e : null;
    }

    /** Field ref at the given index. */
    public Ref fieldRef(int index) {
        Object e = entries[index];
        return e instanceof Ref && ((Ref) e).tag == CONSTANT_Fieldref ? (Ref) e : null;
    }

    /** Method ref at the given index. */
    public Ref methodRef(int index) {
        Object e = entries[index];
        return e instanceof Ref && ((Ref) e).tag == CONSTANT_Methodref ? (Ref) e : null;
    }

    /** Interface method ref at the given index. */
    public Ref interfaceMethodRef(int index) {
        Object e = entries[index];
        return e instanceof Ref && ((Ref) e).tag == CONSTANT_InterfaceMethodref ? (Ref) e : null;
    }

    public Handle handle(int index) {
        Object e = entries[index];
        return e instanceof Handle ? (Handle) e : null;
    }

    public DynamicInfo dynamic(int index) {
        Object e = entries[index];
        return e instanceof DynamicInfo ? (DynamicInfo) e : null;
    }

    public MethodTypeRef methodType(int index) {
        Object e = entries[index];
        return e instanceof MethodTypeRef ? (MethodTypeRef) e : null;
    }

    /** A CONSTANT_Class entry: name index. */
    public static final class ClassRef {
        public final int nameIndex;
        public ClassRef(int nameIndex) {
            this.nameIndex = nameIndex;
        }
    }

    /** A CONSTANT_String entry: utf8 index of the string value. */
    public static final class StringRef {
        public final int utf8Index;
        public StringRef(int utf8Index) {
            this.utf8Index = utf8Index;
        }
    }

    /** A CONSTANT_MethodType entry: descriptor index. */
    public static final class MethodTypeRef {
        public final int descIndex;
        public MethodTypeRef(int descIndex) {
            this.descIndex = descIndex;
        }
    }

    /** A CONSTANT_Module / CONSTANT_Package entry. */
    public static final class ModuleRef {
        public final int nameIndex;
        public ModuleRef(int nameIndex) {
            this.nameIndex = nameIndex;
        }
    }

    public static final class PackageRef {
        public final int nameIndex;
        public PackageRef(int nameIndex) {
            this.nameIndex = nameIndex;
        }
    }

    /** A CONSTANT_NameAndType entry. */
    public static final class NameAndTypeInfo {
        public final int nameIndex;
        public final int descIndex;
        public NameAndTypeInfo(int nameIndex, int descIndex) {
            this.nameIndex = nameIndex;
            this.descIndex = descIndex;
        }
    }

    /** A CONSTANT_Fieldref / Methodref / InterfaceMethodref entry. */
    public static final class Ref {
        public final int tag;
        public final int classIndex;
        public final int nameAndTypeIndex;
        public Ref(int tag, int classIndex, int nameAndTypeIndex) {
            this.tag = tag;
            this.classIndex = classIndex;
            this.nameAndTypeIndex = nameAndTypeIndex;
        }
    }

    /** A CONSTANT_MethodHandle entry. */
    public static final class Handle {
        public final int kind;
        public final int refIndex;
        public Handle(int kind, int refIndex) {
            this.kind = kind;
            this.refIndex = refIndex;
        }
    }

    /** A CONSTANT_Dynamic / CONSTANT_InvokeDynamic entry. */
    public static final class DynamicInfo {
        public final int tag;
        public final int bootstrapIndex;
        public final int nameAndTypeIndex;
        public DynamicInfo(int tag, int bootstrapIndex, int nameAndTypeIndex) {
            this.tag = tag;
            this.bootstrapIndex = bootstrapIndex;
            this.nameAndTypeIndex = nameAndTypeIndex;
        }
    }
}
