package com.fullasm.classfile;

import com.fullasm.asm.AbstractInsnNode;
import com.fullasm.asm.InsnList;
import com.fullasm.asm.Opcodes;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Parses a class file (any version from JDK 1.0 through JDK 27) into a mutable
 * {@link ClassNode}. Instructions of each method body are decoded into an
 * {@link InsnList}; non-Code attributes are kept as raw name/bytes so they can
 * be re-emitted verbatim. Code attributes that matter for analysis
 * (LineNumberTable, LocalVariableTable, StackMapTable, Exceptions) are
 * decoded; the rest stay raw.
 */
public final class ClassParser {

    private final byte[] b;
    private int p;
    private ConstantPool pool;

    private ClassParser(byte[] b) {
        this.b = b;
    }

    public static ClassNode parse(byte[] b) {
        return new ClassParser(b).parseClass();
    }

    // ---- primitives ----

    private int u1() {
        return b[p++] & 0xFF;
    }

    private int u2() {
        int v = ((b[p] & 0xFF) << 8) | (b[p + 1] & 0xFF);
        p += 2;
        return v;
    }

    private int u4() {
        int v = ((b[p] & 0xFF) << 24) | ((b[p + 1] & 0xFF) << 16)
                | ((b[p + 2] & 0xFF) << 8) | (b[p + 3] & 0xFF);
        p += 4;
        return v;
    }

    private long u8() {
        long hi = u4() & 0xFFFFFFFFL;
        long lo = u4() & 0xFFFFFFFFL;
        return (hi << 32) | lo;
    }

    private String utf8(int idx) {
        String s = pool.utf8(idx);
        if (s == null) {
            throw new IllegalArgumentException("not a Utf8 constant at " + idx);
        }
        return s;
    }

    private String className(int idx) {
        String s = pool.className(idx);
        if (s == null) {
            throw new IllegalArgumentException("not a Class constant at " + idx);
        }
        return s;
    }

    // ---- class file ----

    private ClassNode parseClass() {
        int magic = u4();
        if (magic != 0xCAFEBABE) {
            throw new IllegalArgumentException("not a class file (bad magic)");
        }
        ClassNode cn = new ClassNode();
        cn.minor = u2();
        cn.version = u2();
        cn.pool = parsePool();
        this.pool = cn.pool;
        cn.access = u2();
        cn.thisName = className(u2());
        int superIdx = u2();
        cn.superName = superIdx == 0 ? null : className(superIdx);
        int ifCount = u2();
        for (int i = 0; i < ifCount; i++) {
            cn.interfaces.add(className(u2()));
        }
        int fCount = u2();
        for (int i = 0; i < fCount; i++) {
            cn.fields.add(parseField(cn));
        }
        int mCount = u2();
        for (int i = 0; i < mCount; i++) {
            cn.methods.add(parseMethod(cn));
        }
        parseAttributes(cn.attrs, cn);
        return cn;
    }

    private ConstantPool parsePool() {
        int count = u2();
        Object[] entries = new Object[count];
        for (int i = 1; i < count; i++) {
            int tag = u1();
            switch (tag) {
                case ConstantPool.CONSTANT_Utf8:
                    int len = u2();
                    entries[i] = decodeUtf8(len);
                    break;
                case ConstantPool.CONSTANT_Integer:
                    entries[i] = Integer.valueOf(u4());
                    break;
                case ConstantPool.CONSTANT_Float:
                    entries[i] = Float.valueOf(Float.intBitsToFloat(u4()));
                    break;
                case ConstantPool.CONSTANT_Long:
                    entries[i] = Long.valueOf(u8());
                    i++;
                    break;
                case ConstantPool.CONSTANT_Double:
                    entries[i] = Double.valueOf(Double.longBitsToDouble(u8()));
                    i++;
                    break;
                case ConstantPool.CONSTANT_Class:
                    entries[i] = new ConstantPool.ClassRef(u2());
                    break;
                case ConstantPool.CONSTANT_String:
                    entries[i] = new ConstantPool.StringRef(u2());
                    break;
                case ConstantPool.CONSTANT_Fieldref:
                case ConstantPool.CONSTANT_Methodref:
                case ConstantPool.CONSTANT_InterfaceMethodref:
                    entries[i] = new ConstantPool.Ref(tag, u2(), u2());
                    break;
                case ConstantPool.CONSTANT_NameAndType:
                    entries[i] = new ConstantPool.NameAndTypeInfo(u2(), u2());
                    break;
                case ConstantPool.CONSTANT_MethodHandle:
                    entries[i] = new ConstantPool.Handle(u1(), u2());
                    break;
                case ConstantPool.CONSTANT_MethodType:
                    entries[i] = new ConstantPool.MethodTypeRef(u2());
                    break;
                case ConstantPool.CONSTANT_Dynamic:
                    entries[i] = new ConstantPool.DynamicInfo(tag, u2(), u2());
                    break;
                case ConstantPool.CONSTANT_InvokeDynamic:
                    entries[i] = new ConstantPool.DynamicInfo(tag, u2(), u2());
                    break;
                case ConstantPool.CONSTANT_Module:
                    entries[i] = new ConstantPool.ModuleRef(u2());
                    break;
                case ConstantPool.CONSTANT_Package:
                    entries[i] = new ConstantPool.PackageRef(u2());
                    break;
                default:
                    throw new IllegalArgumentException("unknown constant tag " + tag);
            }
        }
        return new ConstantPool(entries, count);
    }

    /** Decode a modified-UTF-8 string of {@code len} bytes at {@code p}. */
    private String decodeUtf8(int len) {
        int end = p + len;
        // Count chars first.
        int count = 0;
        for (int i = p; i < end; i++) {
            int c = b[i] & 0xFF;
            if (c < 0x80) {
                count++;
            } else if ((c & 0xE0) == 0xC0) {
                count++;
                i++;
            } else if ((c & 0xF0) == 0xE0) {
                count++;
                i += 2;
            } else {
                count++;
                i += 3;
            }
        }
        char[] chars = new char[count];
        int ci = 0;
        for (int i = p; i < end; ) {
            int c = b[i] & 0xFF;
            if (c < 0x80) {
                chars[ci++] = (char) c;
                i++;
            } else if ((c & 0xE0) == 0xC0) {
                chars[ci++] = (char) (((c & 0x1F) << 6) | (b[i + 1] & 0x3F));
                i += 2;
            } else if ((c & 0xF0) == 0xE0) {
                chars[ci++] = (char) (((c & 0x0F) << 12) | ((b[i + 1] & 0x3F) << 6) | (b[i + 2] & 0x3F));
                i += 3;
            } else {
                int cp = ((c & 0x07) << 18) | ((b[i + 1] & 0x3F) << 12)
                        | ((b[i + 2] & 0x3F) << 6) | (b[i + 3] & 0x3F);
                cp -= 0x10000;
                chars[ci++] = (char) (0xD800 + (cp >> 10));
                chars[ci++] = (char) (0xDC00 + (cp & 0x3FF));
                i += 4;
            }
        }
        p = end;
        return new String(chars);
    }

    // ---- fields ----

    private byte[] readBytes(int len) {
        byte[] out = new byte[len];
        System.arraycopy(b, p, out, 0, len);
        p += len;
        return out;
    }

    private void parseAttributes(List<ClassNode.Attr> out, ClassNode cn) {
        int count = u2();
        for (int i = 0; i < count; i++) {
            String name = utf8(u2());
            int len = u4();
            if ("SourceFile".equals(name)) {
                cn.sourceFile = utf8(u2());
            } else if ("Signature".equals(name)) {
                cn.signature = utf8(u2());
            } else if ("BootstrapMethods".equals(name)) {
                cn.bootstrapMethods = parseBootstrapMethods(len);
            } else if ("InnerClasses".equals(name)) {
                cn.innerClasses = parseInnerClasses(len);
            } else if ("NestHost".equals(name)) {
                cn.nestHost = className(u2());
            } else if ("NestMembers".equals(name)) {
                cn.nestMembers = parseClassNameList(len);
            } else if ("EnclosingMethod".equals(name)) {
                String owner = className(u2());
                int mi = u2();
                if (mi == 0) {
                    cn.enclosingMethod = new Object[]{owner, null, null};
                } else {
                    ConstantPool.NameAndTypeInfo nt = pool.nameAndType(mi);
                    cn.enclosingMethod = new Object[]{owner, utf8(nt.nameIndex), utf8(nt.descIndex)};
                }
            } else if ("PermittedSubclasses".equals(name)) {
                cn.permittedSubclasses = parseClassNameList(len);
            } else if ("ModulePackages".equals(name)) {
                cn.modulePackages = parseClassNameList(len);
            } else if ("ModuleMainClass".equals(name)) {
                cn.moduleMainClass = className(u2());
            } else if ("Record".equals(name)) {
                cn.recordComponents = parseRecord(len);
            } else if ("RuntimeVisibleAnnotations".equals(name)) {
                cn.visibleAnnotations = parseAnnotations(len);
            } else if ("RuntimeInvisibleAnnotations".equals(name)) {
                cn.invisibleAnnotations = parseAnnotations(len);
            } else {
                byte[] data = readBytes(len);
                out.add(new ClassNode.Attr(name, data));
            }
        }
    }

    private List<ClassNode.BootstrapMethod> parseBootstrapMethods(int len) {
        int end = p + len;
        int num = u2();
        List<ClassNode.BootstrapMethod> out = new ArrayList<ClassNode.BootstrapMethod>();
        for (int i = 0; i < num; i++) {
            ConstantPool.Handle h = pool.handle(u2());
            ConstantPool.Ref r = pool.ref(h.refIndex);
            ConstantPool.NameAndTypeInfo nt = pool.nameAndType(r.nameAndTypeIndex);
            ClassNode.BootstrapMethod bm = new ClassNode.BootstrapMethod();
            bm.handleKind = h.kind;
            bm.owner = className(r.classIndex);
            bm.name = utf8(nt.nameIndex);
            bm.desc = utf8(nt.descIndex);
            int argc = u2();
            for (int j = 0; j < argc; j++) {
                int idx = u2();
                bm.args.add(bootstrapArg(idx));
            }
            out.add(bm);
        }
        p = end;
        return out;
    }

    /** Resolve a bootstrap argument (any constant) to {tag, value}. */
    private Object[] bootstrapArg(int idx) {
        Object e = pool.get(idx);
        if (e instanceof Integer || e instanceof Float || e instanceof Long
                || e instanceof Double) {
            return new Object[]{Integer.valueOf(pool.tag(idx)), e};
        }
        if (e instanceof ConstantPool.ClassRef) {
            return new Object[]{Integer.valueOf(ConstantPool.CONSTANT_Class), pool.className(idx)};
        }
        if (e instanceof ConstantPool.StringRef) {
            return new Object[]{Integer.valueOf(ConstantPool.CONSTANT_String), pool.stringConst(idx)};
        }
        if (e instanceof ConstantPool.Handle) {
            ConstantPool.Handle h = (ConstantPool.Handle) e;
            ConstantPool.Ref r = pool.ref(h.refIndex);
            ConstantPool.NameAndTypeInfo nt = pool.nameAndType(r.nameAndTypeIndex);
            return new Object[]{Integer.valueOf(ConstantPool.CONSTANT_MethodHandle),
                    new HandleValue(h.kind, className(r.classIndex),
                            utf8(nt.nameIndex), utf8(nt.descIndex))};
        }
        if (e instanceof ConstantPool.MethodTypeRef) {
            return new Object[]{Integer.valueOf(ConstantPool.CONSTANT_MethodType),
                    pool.utf8(((ConstantPool.MethodTypeRef) e).descIndex)};
        }
        throw new IllegalArgumentException("unsupported bootstrap argument at " + idx);
    }

    private List<Object[]> parseInnerClasses(int len) {
        int end = p + len;
        int num = u2();
        List<Object[]> out = new ArrayList<Object[]>();
        for (int i = 0; i < num; i++) {
            String inner = className(u2());
            int oi = u2();
            String outer = oi == 0 ? null : className(oi);
            int ni = u2();
            String name = ni == 0 ? null : utf8(ni);
            int access = u2();
            out.add(new Object[]{inner, outer, name, Integer.valueOf(access)});
        }
        p = end;
        return out;
    }

    private List<String> parseClassNameList(int len) {
        int end = p + len;
        int num = u2();
        List<String> out = new ArrayList<String>();
        for (int i = 0; i < num; i++) {
            out.add(className(u2()));
        }
        p = end;
        return out;
    }

    private List<Object[]> parseRecord(int len) {
        int end = p + len;
        int num = u2();
        List<Object[]> out = new ArrayList<Object[]>();
        for (int i = 0; i < num; i++) {
            String name = utf8(u2());
            String desc = utf8(u2());
            int aCount = u2();
            List<ClassNode.Attr> attrs = new ArrayList<ClassNode.Attr>();
            String sig = null;
            for (int j = 0; j < aCount; j++) {
                String an = utf8(u2());
                int alen = u4();
                if ("Signature".equals(an)) {
                    byte[] data = readBytes(alen);
                    int idx = ((data[0] & 0xFF) << 8) | (data[1] & 0xFF);
                    sig = pool.utf8(idx);
                } else {
                    attrs.add(new ClassNode.Attr(an, readBytes(alen)));
                }
            }
            out.add(new Object[]{name, desc, attrs, sig});
        }
        p = end;
        return out;
    }

    /** Parse a RuntimeVisible/InvisibleAnnotations attribute payload. */
    private List<ClassNode.AnnotationNode> parseAnnotations(int len) {
        int end = p + len;
        int num = u2();
        List<ClassNode.AnnotationNode> out = new ArrayList<ClassNode.AnnotationNode>();
        for (int i = 0; i < num; i++) {
            out.add(parseAnnotation());
        }
        p = end;
        return out;
    }

    private ClassNode.AnnotationNode parseAnnotation() {
        ClassNode.AnnotationNode an = new ClassNode.AnnotationNode();
        an.desc = utf8(u2());
        int np = u2();
        for (int i = 0; i < np; i++) {
            String name = utf8(u2());
            Object v = parseElementValue();
            an.values.add(new Object[]{name, v});
        }
        return an;
    }

    private Object parseElementValue() {
        int tag = u1();
        switch (tag) {
            case 'B': {
                Object e = pool.get(u2());
                return Byte.valueOf(((Integer) e).byteValue());
            }
            case 'C': {
                Object e = pool.get(u2());
                return Character.valueOf((char) ((Integer) e).intValue());
            }
            case 'D': return pool.get(u2());
            case 'F': return pool.get(u2());
            case 'I': return pool.get(u2());
            case 'J': return pool.get(u2());
            case 'S': {
                Object e = pool.get(u2());
                return Short.valueOf(((Integer) e).shortValue());
            }
            case 'Z': {
                Object e = pool.get(u2());
                return Boolean.valueOf(((Integer) e).intValue() != 0);
            }
            case 's': return utf8(u2());
            case 'e': {
                String type = utf8(u2());
                String name = utf8(u2());
                return new Object[]{'e', type, name};
            }
            case 'c': return new Object[]{'c', utf8(u2())};
            case '@': return parseAnnotation();
            case '[': {
                int n = u2();
                List<Object> arr = new ArrayList<Object>();
                for (int i = 0; i < n; i++) {
                    arr.add(parseElementValue());
                }
                return arr;
            }
            default:
                throw new IllegalArgumentException("bad annotation tag " + (char) tag);
        }
    }

    /** Parse a RuntimeVisible/InvisibleParameterAnnotations payload. */
    private List<List<ClassNode.AnnotationNode>> parseParamAnnotations(int len) {
        int end = p + len;
        int numParams = u1();
        List<List<ClassNode.AnnotationNode>> out =
                new ArrayList<List<ClassNode.AnnotationNode>>();
        for (int i = 0; i < numParams; i++) {
            int num = u2();
            List<ClassNode.AnnotationNode> list = new ArrayList<ClassNode.AnnotationNode>();
            for (int j = 0; j < num; j++) {
                list.add(parseAnnotation());
            }
            out.add(list);
        }
        p = end;
        return out;
    }

    private ClassNode.FieldNode parseField(ClassNode cn) {
        ClassNode.FieldNode f = new ClassNode.FieldNode();
        f.access = u2();
        f.name = utf8(u2());
        f.desc = utf8(u2());
        int aCount = u2();
        List<ClassNode.Attr> raw = new ArrayList<ClassNode.Attr>();
        for (int i = 0; i < aCount; i++) {
            String name = utf8(u2());
            int len = u4();
            if ("ConstantValue".equals(name)) {
                f.value = constantValue(u2());
            } else if ("Signature".equals(name)) {
                f.signature = utf8(u2());
            } else if ("RuntimeVisibleAnnotations".equals(name)) {
                f.visibleAnnotations = parseAnnotations(len);
            } else if ("RuntimeInvisibleAnnotations".equals(name)) {
                f.invisibleAnnotations = parseAnnotations(len);
            } else {
                byte[] data = readBytes(len);
                raw.add(new ClassNode.Attr(name, data));
            }
        }
        f.attrs = raw;
        return f;
    }

    private Object constantValue(int idx) {
        Object e = pool.get(idx);
        if (e instanceof Integer || e instanceof Float || e instanceof Long
                || e instanceof Double) {
            return e;
        }
        if (e instanceof ConstantPool.StringRef) {
            return pool.stringConst(idx);
        }
        return null;
    }

    // ---- methods ----

    private ClassNode.MethodNode parseMethod(ClassNode cn) {
        ClassNode.MethodNode m = new ClassNode.MethodNode();
        m.access = u2();
        m.name = utf8(u2());
        m.desc = utf8(u2());
        int aCount = u2();
        for (int i = 0; i < aCount; i++) {
            String name = utf8(u2());
            int len = u4();
            if (System.getProperty("fjd.dbg") != null) {
                System.err.println("DBG method " + m.name + " attr=" + name + " len=" + len);
            }
            if ("Code".equals(name)) {
                parseCode(cn, m, len);
            } else if ("Exceptions".equals(name)) {
                int n = u2();
                for (int j = 0; j < n; j++) {
                    m.exceptions.add(className(u2()));
                }
            } else if ("Signature".equals(name)) {
                m.signature = utf8(u2());
            } else if ("RuntimeVisibleAnnotations".equals(name)) {
                m.visibleAnnotations = parseAnnotations(len);
            } else if ("RuntimeInvisibleAnnotations".equals(name)) {
                m.invisibleAnnotations = parseAnnotations(len);
            } else if ("RuntimeVisibleParameterAnnotations".equals(name)) {
                m.visibleParamAnnotations = parseParamAnnotations(len);
            } else if ("RuntimeInvisibleParameterAnnotations".equals(name)) {
                m.invisibleParamAnnotations = parseParamAnnotations(len);
            } else if ("AnnotationDefault".equals(name)) {
                m.annotationDefault = parseElementValue();
            } else {
                byte[] data = readBytes(len);
                m.codeAttrs.add(new ClassNode.Attr(name, data));
            }
        }
        return m;
    }

    private static List<ClassNode.Attr> addAttr(List<ClassNode.Attr> list, ClassNode.Attr a) {
        if (list == null) {
            list = new ArrayList<ClassNode.Attr>();
        }
        list.add(a);
        return list;
    }

    // ---- Code attribute ----

    private void parseCode(ClassNode cn, ClassNode.MethodNode m, int len) {
        int end = p + len;
        m.maxStack = u2();
        m.maxLocals = u2();
        int codeLen = u4();
        int codeStart = p;
        byte[] code = new byte[codeLen];
        System.arraycopy(b, codeStart, code, 0, codeLen);
        p = codeStart + codeLen;
        decodeCode(m, code, codeLen);
        // exception table
        int exCount = u2();
        for (int i = 0; i < exCount; i++) {
            int start = u2();
            int eend = u2();
            int handler = u2();
            int type = u2();
            m.tryCatch.add(new Object[]{
                    Integer.valueOf(start), Integer.valueOf(eend),
                    Integer.valueOf(handler), type == 0 ? null : className(type)});
        }
        // nested attributes
        int aCount = u2();
        for (int i = 0; i < aCount; i++) {
            String name = utf8(u2());
            int alen = u4();
            if ("LineNumberTable".equals(name)) {
                parseLineNumbers(m, alen);
            } else if ("LocalVariableTable".equals(name)) {
                parseLocalVars(m, alen);
            } else if ("LocalVariableTypeTable".equals(name)) {
                parseLocalVarTypes(m, alen);
            } else if ("StackMapTable".equals(name)) {
                parseStackMap(cn, m, alen);
            } else {
                m.codeAttrs.add(new ClassNode.Attr(name, readBytes(alen)));
            }
        }
        resolveLabels(m);
        p = end;
    }

    private void parseLineNumbers(ClassNode.MethodNode m, int len) {
        int end = p + len;
        int n = u2();
        for (int i = 0; i < n; i++) {
            int start = u2();
            int line = u2();
            m.lineTable.add(new Object[]{Integer.valueOf(start), Integer.valueOf(line)});
        }
        p = end;
    }

    private void parseLocalVars(ClassNode.MethodNode m, int len) {
        int end = p + len;
        int n = u2();
        for (int i = 0; i < n; i++) {
            int start = u2();
            int llen = u2();
            String name = utf8(u2());
            String desc = utf8(u2());
            int index = u2();
            m.localVars.add(new Object[]{Integer.valueOf(start), Integer.valueOf(llen),
                    name, desc, Integer.valueOf(index)});
        }
        p = end;
    }

    private void parseLocalVarTypes(ClassNode.MethodNode m, int len) {
        int end = p + len;
        int n = u2();
        for (int i = 0; i < n; i++) {
            int start = u2();
            int llen = u2();
            String name = utf8(u2());
            String sig = utf8(u2());
            int index = u2();
            m.localVarTypes.add(new Object[]{Integer.valueOf(start), Integer.valueOf(llen),
                    name, sig, Integer.valueOf(index)});
        }
        p = end;
    }

    /** Parse a StackMapTable into structured frames (full local/stack snapshots). */
    private void parseStackMap(ClassNode cn, ClassNode.MethodNode m, int len) {
        int end = p + len;
        int num = u2();
        List<Object[]> frames = new ArrayList<Object[]>();
        int prevOffset = -1;
        // The first frame's previous locals are the method's initial locals
        // (the JVM derives append/chop/same frames from them).
        List<String> locals = methodLocals(cn, m);
        for (int i = 0; i < num; i++) {
            int frameType = u1();
            int offsetDelta;
            List<String> stack = new ArrayList<String>();
            if (frameType <= 63) {
                offsetDelta = frameType;
            } else if (frameType <= 127) {
                offsetDelta = frameType - 64;
                stack.add(parseVerification());
            } else if (frameType == 247) {
                offsetDelta = u2();
                stack.add(parseVerification());
            } else if (frameType <= 250) {
                offsetDelta = u2();
                int k = 251 - frameType;
                for (int j = 0; j < k; j++) {
                    locals.remove(locals.size() - 1);
                }
            } else if (frameType == 251) {
                offsetDelta = u2();
            } else if (frameType <= 254) {
                offsetDelta = u2();
                int k = frameType - 251;
                for (int j = 0; j < k; j++) {
                    locals.add(parseVerification());
                }
            } else { // 255 full_frame
                offsetDelta = u2();
                int nl = u2();
                List<String> nl2 = new ArrayList<String>();
                for (int j = 0; j < nl; j++) {
                    nl2.add(parseVerification());
                }
                locals = nl2;
                int ns = u2();
                for (int j = 0; j < ns; j++) {
                    stack.add(parseVerification());
                }
            }
            int offset = prevOffset + offsetDelta + 1;
            prevOffset = offset;
            AbstractInsnNode.Label label = labelAt(offset, m._offsetNode, m, m._labels);
            frames.add(new Object[]{label, new ArrayList<String>(locals), stack});
        }
        p = end;
        m.frames = frames;
    }

    /** Read one verification_type_info, encoded as a compact string. */
    /**
     * The method's initial locals, in the same representation used by
     * {@link #parseVerification()} (one entry per verification type; a
     * long/double occupies one entry, the JVM widens it to two slots).
     * <ul>
     *   <li>static: only the parameters</li>
     *   <li>instance: {@code L<this>;} then the parameters</li>
     *   <li>constructor: {@code U} (uninitializedThis) then the parameters</li>
     * </ul>
     */
    public static List<String> methodLocals(ClassNode cn, ClassNode.MethodNode m) {
        List<String> l = new ArrayList<String>();
        if (!m.isStatic()) {
            l.add(m.name.equals("<init>") ? "U" : "L" + cn.thisName);
        }
        String desc = m.desc;
        int i = desc.indexOf('(');
        int end = desc.indexOf(')', i);
        i++;
        while (i < end) {
            char c = desc.charAt(i);
            if (c == 'L') {
                int j = desc.indexOf(';', i);
                l.add("L" + desc.substring(i + 1, j)); // frame form: 'L' + internal name
                i = j + 1;
            } else if (c == '[') {
                int j = i;
                while (desc.charAt(j) == '[') {
                    j++;
                }
                if (desc.charAt(j) == 'L') {
                    j = desc.indexOf(';', j) + 1;
                } else {
                    j++;
                }
                l.add("L" + desc.substring(i, j)); // frame form: 'L' + array descriptor
                i = j;
            } else {
                l.add(String.valueOf(c));
                i++;
            }
        }
        return l;
    }

    private String parseVerification() {
        int tag = u1();
        switch (tag) {
            case 0: return "T"; // Top
            case 1: return "I"; // Integer
            case 2: return "F"; // Float
            case 3: return "D"; // Double
            case 4: return "J"; // Long
            case 5: return "N"; // Null
            case 6: return "U"; // UninitializedThis
            case 7: return "L" + className(u2()); // Object
            case 8: return "U@" + u2(); // Uninitialized(offset)
            default:
                throw new IllegalArgumentException("bad verification type " + tag);
        }
    }

    // ---- instruction decoding ----

    /**
     * Decode the raw bytecode into an InsnList. Two-pass: first read every
     * instruction and record offsets; then bind jump targets and insert label /
     * frame / line / try-catch anchor nodes.
     */
    private void decodeCode(ClassNode.MethodNode m, byte[] code, int codeLen) {
        InsnList il = new InsnList();
        m.insns = il;
        Map<Integer, AbstractInsnNode> offsetNode = new HashMap<Integer, AbstractInsnNode>();
        Map<Integer, AbstractInsnNode.Label> labels =
                new HashMap<Integer, AbstractInsnNode.Label>();
        List<Object[]> pendingJumps = new ArrayList<Object[]>(); // {insn, targetOffset}
        List<Object[]> pendingTargets = new ArrayList<Object[]>(); // {insn, List<targetOffset>} for switch

        int p = 0;
        while (p < codeLen) {
            int start = p;
            int opcode = code[p] & 0xFF;
            p++;
            AbstractInsnNode n;
            switch (opcode) {
                case Opcodes.NOP: case Opcodes.ACONST_NULL:
                case Opcodes.ICONST_M1: case Opcodes.ICONST_0: case Opcodes.ICONST_1:
                case Opcodes.ICONST_2: case Opcodes.ICONST_3: case Opcodes.ICONST_4:
                case Opcodes.ICONST_5:
                case Opcodes.LCONST_0: case Opcodes.LCONST_1:
                case Opcodes.FCONST_0: case Opcodes.FCONST_1: case Opcodes.FCONST_2:
                case Opcodes.DCONST_0: case Opcodes.DCONST_1:
                case Opcodes.IALOAD: case Opcodes.LALOAD: case Opcodes.FALOAD:
                case Opcodes.DALOAD: case Opcodes.AALOAD: case Opcodes.BALOAD:
                case Opcodes.CALOAD: case Opcodes.SALOAD:
                case Opcodes.IASTORE: case Opcodes.LASTORE: case Opcodes.FASTORE:
                case Opcodes.DASTORE: case Opcodes.AASTORE: case Opcodes.BASTORE:
                case Opcodes.CASTORE: case Opcodes.SASTORE:
                case Opcodes.POP: case Opcodes.POP2: case Opcodes.DUP: case Opcodes.DUP_X1:
                case Opcodes.DUP_X2: case Opcodes.DUP2: case Opcodes.DUP2_X1:
                case Opcodes.DUP2_X2: case Opcodes.SWAP:
                case Opcodes.IADD: case Opcodes.LADD: case Opcodes.FADD: case Opcodes.DADD:
                case Opcodes.ISUB: case Opcodes.LSUB: case Opcodes.FSUB: case Opcodes.DSUB:
                case Opcodes.IMUL: case Opcodes.LMUL: case Opcodes.FMUL: case Opcodes.DMUL:
                case Opcodes.IDIV: case Opcodes.LDIV: case Opcodes.FDIV: case Opcodes.DDIV:
                case Opcodes.IREM: case Opcodes.LREM: case Opcodes.FREM: case Opcodes.DREM:
                case Opcodes.INEG: case Opcodes.LNEG: case Opcodes.FNEG: case Opcodes.DNEG:
                case Opcodes.ISHL: case Opcodes.LSHL: case Opcodes.ISHR: case Opcodes.LSHR:
                case Opcodes.IUSHR: case Opcodes.LUSHR:
                case Opcodes.IAND: case Opcodes.LAND: case Opcodes.IOR: case Opcodes.LOR:
                case Opcodes.IXOR: case Opcodes.LXOR:
                case Opcodes.I2L: case Opcodes.I2F: case Opcodes.I2D:
                case Opcodes.L2I: case Opcodes.L2F: case Opcodes.L2D:
                case Opcodes.F2I: case Opcodes.F2L: case Opcodes.F2D:
                case Opcodes.D2I: case Opcodes.D2L: case Opcodes.D2F:
                case Opcodes.I2B: case Opcodes.I2C: case Opcodes.I2S:
                case Opcodes.LCMP: case Opcodes.FCMPL: case Opcodes.FCMPG:
                case Opcodes.DCMPL: case Opcodes.DCMPG:
                case Opcodes.ARRAYLENGTH: case Opcodes.ATHROW:
                case Opcodes.MONITORENTER: case Opcodes.MONITOREXIT:
                case Opcodes.IRETURN: case Opcodes.LRETURN: case Opcodes.FRETURN:
                case Opcodes.DRETURN: case Opcodes.ARETURN: case Opcodes.RETURN:
                    n = new AbstractInsnNode.Insn(opcode);
                    break;

                case Opcodes.BIPUSH: case Opcodes.NEWARRAY:
                    n = new AbstractInsnNode.IntInsn(opcode, (byte) code[p]);
                    p++;
                    break;
                case Opcodes.SIPUSH:
                    n = new AbstractInsnNode.IntInsn(opcode, (short) c2(code, p));
                    p += 2;
                    break;

                case Opcodes.ILOAD: case Opcodes.LLOAD: case Opcodes.FLOAD:
                case Opcodes.DLOAD: case Opcodes.ALOAD:
                case Opcodes.ISTORE: case Opcodes.LSTORE: case Opcodes.FSTORE:
                case Opcodes.DSTORE: case Opcodes.ASTORE:
                case Opcodes.RET:
                    n = new AbstractInsnNode.VarInsn(opcode, code[p]);
                    p++;
                    break;

                case Opcodes.ILOAD_0: case Opcodes.ILOAD_1: case Opcodes.ILOAD_2:
                case Opcodes.ILOAD_3:
                    n = new AbstractInsnNode.VarInsn(opcode, opcode - Opcodes.ILOAD_0);
                    break;
                case Opcodes.LLOAD_0: case Opcodes.LLOAD_1: case Opcodes.LLOAD_2:
                case Opcodes.LLOAD_3:
                    n = new AbstractInsnNode.VarInsn(opcode, opcode - Opcodes.LLOAD_0);
                    break;
                case Opcodes.FLOAD_0: case Opcodes.FLOAD_1: case Opcodes.FLOAD_2:
                case Opcodes.FLOAD_3:
                    n = new AbstractInsnNode.VarInsn(opcode, opcode - Opcodes.FLOAD_0);
                    break;
                case Opcodes.DLOAD_0: case Opcodes.DLOAD_1: case Opcodes.DLOAD_2:
                case Opcodes.DLOAD_3:
                    n = new AbstractInsnNode.VarInsn(opcode, opcode - Opcodes.DLOAD_0);
                    break;
                case Opcodes.ALOAD_0: case Opcodes.ALOAD_1: case Opcodes.ALOAD_2:
                case Opcodes.ALOAD_3:
                    n = new AbstractInsnNode.VarInsn(opcode, opcode - Opcodes.ALOAD_0);
                    break;
                case Opcodes.ISTORE_0: case Opcodes.ISTORE_1: case Opcodes.ISTORE_2:
                case Opcodes.ISTORE_3:
                    n = new AbstractInsnNode.VarInsn(opcode, opcode - Opcodes.ISTORE_0);
                    break;
                case Opcodes.LSTORE_0: case Opcodes.LSTORE_1: case Opcodes.LSTORE_2:
                case Opcodes.LSTORE_3:
                    n = new AbstractInsnNode.VarInsn(opcode, opcode - Opcodes.LSTORE_0);
                    break;
                case Opcodes.FSTORE_0: case Opcodes.FSTORE_1: case Opcodes.FSTORE_2:
                case Opcodes.FSTORE_3:
                    n = new AbstractInsnNode.VarInsn(opcode, opcode - Opcodes.FSTORE_0);
                    break;
                case Opcodes.DSTORE_0: case Opcodes.DSTORE_1: case Opcodes.DSTORE_2:
                case Opcodes.DSTORE_3:
                    n = new AbstractInsnNode.VarInsn(opcode, opcode - Opcodes.DSTORE_0);
                    break;
                case Opcodes.ASTORE_0: case Opcodes.ASTORE_1: case Opcodes.ASTORE_2:
                case Opcodes.ASTORE_3:
                    n = new AbstractInsnNode.VarInsn(opcode, opcode - Opcodes.ASTORE_0);
                    break;

                case Opcodes.LDC:
                    n = new AbstractInsnNode.LdcInsn(opcode, ldcValue(code[p] & 0xFF));
                    p++;
                    break;
                case Opcodes.LDC_W:
                    n = new AbstractInsnNode.LdcInsn(opcode, ldcValue(c2(code, p)));
                    p += 2;
                    break;
                case Opcodes.LDC2_W:
                    n = new AbstractInsnNode.LdcInsn(opcode, ldcValue(c2(code, p)));
                    p += 2;
                    break;

                case Opcodes.IINC:
                    n = new AbstractInsnNode.IincInsn(code[p], (byte) code[p + 1]);
                    p += 2;
                    break;

                case Opcodes.GETSTATIC: case Opcodes.PUTSTATIC:
                case Opcodes.GETFIELD: case Opcodes.PUTFIELD: {
                    ConstantPool.Ref r = pool.fieldRef(c2(code, p));
                    p += 2;
                    n = new AbstractInsnNode.FieldInsn(opcode,
                            className(r.classIndex),
                            utf8(pool.nameAndType(r.nameAndTypeIndex).nameIndex),
                            utf8(pool.nameAndType(r.nameAndTypeIndex).descIndex));
                    break;
                }

                case Opcodes.INVOKEVIRTUAL: case Opcodes.INVOKESPECIAL:
                case Opcodes.INVOKESTATIC: case Opcodes.INVOKEINTERFACE: {
                    int idx = c2(code, p);
                    p += 2;
                    ConstantPool.Ref r = pool.methodRef(idx);
                    if (r == null) {
                        r = pool.interfaceMethodRef(idx);
                    }
                    boolean itf = r.tag == ConstantPool.CONSTANT_InterfaceMethodref;
                    ConstantPool.NameAndTypeInfo nt = pool.nameAndType(r.nameAndTypeIndex);
                    n = new AbstractInsnNode.MethodInsn(opcode,
                            className(r.classIndex),
                            utf8(nt.nameIndex),
                            utf8(nt.descIndex),
                            itf);
                    if (opcode == Opcodes.INVOKEINTERFACE) {
                        p++; // count byte
                        p++; // trailing zero byte
                    }
                    break;
                }

                case Opcodes.INVOKEDYNAMIC: {
                    ConstantPool.DynamicInfo d = pool.dynamic(c2(code, p));
                    p += 2;
                    p += 2; // trailing zero, zero
                    ConstantPool.NameAndTypeInfo nt = pool.nameAndType(d.nameAndTypeIndex);
                    n = new AbstractInsnNode.InvokeDynamicInsn(
                            utf8(nt.nameIndex), utf8(nt.descIndex), d.bootstrapIndex, new Object[0]);
                    break;
                }

                case Opcodes.NEW: case Opcodes.ANEWARRAY:
                case Opcodes.CHECKCAST: case Opcodes.INSTANCEOF:
                    n = new AbstractInsnNode.TypeInsn(opcode, className(c2(code, p)));
                    p += 2;
                    break;

                case Opcodes.MULTIANEWARRAY: {
                    String d = className(c2(code, p));
                    p += 2;
                    int dims = code[p] & 0xFF;
                    p++;
                    n = new AbstractInsnNode.MultiANewArrayInsn(d, dims);
                    break;
                }

                case Opcodes.GOTO: case Opcodes.JSR: case Opcodes.IFEQ:
                case Opcodes.IFNE: case Opcodes.IFLT: case Opcodes.IFGE:
                case Opcodes.IFGT: case Opcodes.IFLE:
                case Opcodes.IF_ICMPEQ: case Opcodes.IF_ICMPNE:
                case Opcodes.IF_ICMPLT: case Opcodes.IF_ICMPGE:
                case Opcodes.IF_ICMPGT: case Opcodes.IF_ICMPLE:
                case Opcodes.IF_ACMPEQ: case Opcodes.IF_ACMPNE:
                case Opcodes.IFNULL: case Opcodes.IFNONNULL: {
                    int opAbs = p - 1;
                    int target = opAbs + (short) c2(code, p);
                    n = new AbstractInsnNode.JumpInsn(opcode, null);
                    pendingJumps.add(new Object[]{n, Integer.valueOf(target)});
                    p += 2;
                    break;
                }
                case Opcodes.GOTO_W: case Opcodes.JSR_W: {
                    int opAbs = p - 1;
                    int target = opAbs + c4(code, p);
                    n = new AbstractInsnNode.JumpInsn(opcode, null);
                    pendingJumps.add(new Object[]{n, Integer.valueOf(target)});
                    p += 4;
                    break;
                }

                case Opcodes.TABLESWITCH: {
                    int opAbs = p - 1;
                    while ((p & 3) != 0) {
                        p++;
                    }
                    int dflt = opAbs + c4(code, p);
                    p += 4;
                    int min = c4(code, p);
                    p += 4;
                    int max = c4(code, p);
                    p += 4;
                    List<AbstractInsnNode> caseLabels = new ArrayList<AbstractInsnNode>();
                    List<Integer> targets = new ArrayList<Integer>();
                    for (int j = min; j <= max; j++) {
                        int t = opAbs + c4(code, p);
                        p += 4;
                        caseLabels.add(null);
                        targets.add(Integer.valueOf(t));
                    }
                    n = new AbstractInsnNode.TableSwitchInsn(min, max, null, caseLabels);
                    pendingTargets.add(new Object[]{n, dflt, targets});
                    break;
                }
                case Opcodes.LOOKUPSWITCH: {
                    int opAbs = p - 1;
                    while ((p & 3) != 0) {
                        p++;
                    }
                    int dflt = opAbs + c4(code, p);
                    p += 4;
                    int nk = c4(code, p);
                    p += 4;
                    List<Integer> keys = new ArrayList<Integer>();
                    List<AbstractInsnNode> caseLabels = new ArrayList<AbstractInsnNode>();
                    List<Integer> targets = new ArrayList<Integer>();
                    for (int j = 0; j < nk; j++) {
                        keys.add(Integer.valueOf(c4(code, p)));
                        p += 4;
                        int t = opAbs + c4(code, p);
                        p += 4;
                        caseLabels.add(null);
                        targets.add(Integer.valueOf(t));
                    }
                    n = new AbstractInsnNode.LookupSwitchInsn(keys, caseLabels, null);
                    pendingTargets.add(new Object[]{n, dflt, targets});
                    break;
                }

                case Opcodes.WIDE: {
                    int sub = code[p] & 0xFF;
                    p++;
                    if (sub == Opcodes.IINC) {
                        int var = c2(code, p);
                        p += 2;
                        int incr = (short) c2(code, p);
                        p += 2;
                        n = new AbstractInsnNode.IincInsn(var, incr);
                    } else {
                        int var = c2(code, p);
                        p += 2;
                        n = new AbstractInsnNode.VarInsn(sub, var);
                    }
                    break;
                }

                default:
                    throw new IllegalArgumentException("unknown opcode " + opcode
                            + " at offset " + start);
            }
            offsetNode.put(Integer.valueOf(start), n);
            il.add(n);
        }

        // Bind jump targets.
        for (Object[] pj : pendingJumps) {
            AbstractInsnNode jn = (AbstractInsnNode) pj[0];
            int target = ((Integer) pj[1]).intValue();
            ((AbstractInsnNode.JumpInsn) jn).target = labelFor(target, offsetNode, il, labels);
        }
        for (Object[] ps : pendingTargets) {
            AbstractInsnNode sn = (AbstractInsnNode) ps[0];
            int dflt = ((Integer) ps[1]).intValue();
            @SuppressWarnings("unchecked")
            List<Integer> targets = (List<Integer>) ps[2];
            if (sn instanceof AbstractInsnNode.TableSwitchInsn) {
                AbstractInsnNode.TableSwitchInsn t = (AbstractInsnNode.TableSwitchInsn) sn;
                t.dflt = labelFor(dflt, offsetNode, il, labels);
                for (int i = 0; i < t.labels.size(); i++) {
                    t.labels.set(i, labelFor(targets.get(i).intValue(), offsetNode, il, labels));
                }
            } else {
                AbstractInsnNode.LookupSwitchInsn t = (AbstractInsnNode.LookupSwitchInsn) sn;
                t.dflt = labelFor(dflt, offsetNode, il, labels);
                for (int i = 0; i < t.labels.size(); i++) {
                    t.labels.set(i, labelFor(targets.get(i).intValue(), offsetNode, il, labels));
                }
            }
        }
        m._labels = labels;
        m._offsetNode = offsetNode;
    }

    private int u2At(int pos) {
        return ((b[pos] & 0xFF) << 8) | (b[pos + 1] & 0xFF);
    }

    private int c2(byte[] c, int pos) {
        return ((c[pos] & 0xFF) << 8) | (c[pos + 1] & 0xFF);
    }

    private int c4(byte[] c, int pos) {
        return ((c[pos] & 0xFF) << 24) | ((c[pos + 1] & 0xFF) << 16)
                | ((c[pos + 2] & 0xFF) << 8) | (c[pos + 3] & 0xFF);
    }

    private AbstractInsnNode.Label labelFor(int offset,
            Map<Integer, AbstractInsnNode> offsetNode, InsnList il,
            Map<Integer, AbstractInsnNode.Label> labelCache) {
        AbstractInsnNode target = offsetNode.get(Integer.valueOf(offset));
        if (target == null) {
            throw new IllegalArgumentException("jump target offset " + offset + " not an instruction");
        }
        AbstractInsnNode.Label label = labelCache.get(Integer.valueOf(offset));
        if (label == null) {
            label = new AbstractInsnNode.Label();
            labelCache.put(Integer.valueOf(offset), label);
            il.insertBefore(target, label);
        }
        return label;
    }

    private Object ldcValue(int idx) {
        Object e = pool.get(idx);
        if (e instanceof Integer || e instanceof Float || e instanceof Long
                || e instanceof Double || e instanceof ConstantPool.StringRef) {
            if (e instanceof ConstantPool.StringRef) {
                return pool.stringConst(idx);
            }
            return e;
        }
        if (e instanceof ConstantPool.ClassRef) {
            return new ClassValue(pool.className(idx));
        }
        if (e instanceof ConstantPool.Handle) {
            ConstantPool.Handle h = (ConstantPool.Handle) e;
            ConstantPool.Ref r = pool.ref(h.refIndex);
            return new HandleValue(h.kind, className(r.classIndex),
                    utf8(pool.nameAndType(r.nameAndTypeIndex).nameIndex),
                    utf8(pool.nameAndType(r.nameAndTypeIndex).descIndex));
        }
        if (e instanceof ConstantPool.MethodTypeRef) {
            return new MethodTypeValue(pool.utf8(((ConstantPool.MethodTypeRef) e).descIndex));
        }
        if (e instanceof ConstantPool.DynamicInfo) {
            ConstantPool.DynamicInfo d = (ConstantPool.DynamicInfo) e;
            ConstantPool.NameAndTypeInfo nt = pool.nameAndType(d.nameAndTypeIndex);
            return new DynamicValue(d.bootstrapIndex, utf8(nt.nameIndex), utf8(nt.descIndex));
        }
        return null;
    }

    /** Semantic method-handle value carried by an LDC. */
    public static final class HandleValue {
        public final int kind;
        public final String owner;
        public final String name;
        public final String desc;
        public HandleValue(int kind, String owner, String name, String desc) {
            this.kind = kind;
            this.owner = owner;
            this.name = name;
            this.desc = desc;
        }
    }

    /** Semantic class-literal value carried by an LDC (preserves Class vs String). */
    public static final class ClassValue {
        public final String name;
        public ClassValue(String name) {
            this.name = name;
        }
    }

    /** Semantic method-type value carried by an LDC (a method descriptor). */
    public static final class MethodTypeValue {
        public final String desc;
        public MethodTypeValue(String desc) {
            this.desc = desc;
        }
    }

    /** Semantic dynamic-constant value carried by an LDC. */
    public static final class DynamicValue {
        public final int bootstrapIndex;
        public final String name;
        public final String desc;
        public DynamicValue(int bootstrapIndex, String name, String desc) {
            this.bootstrapIndex = bootstrapIndex;
            this.name = name;
            this.desc = desc;
        }
    }

    /** Convert line/local-var/try-catch offset anchors to label nodes. */
    private void resolveLabels(ClassNode.MethodNode m) {
        java.util.Map<Integer, AbstractInsnNode.Label> labels = m._labels;
        java.util.Map<Integer, AbstractInsnNode> offsetNode = m._offsetNode;
        if (labels == null || offsetNode == null) {
            return;
        }
        for (Object[] lt : m.lineTable) {
            lt[0] = labelAt(((Integer) lt[0]).intValue(), offsetNode, m, labels);
        }
        for (Object[] lv : m.localVars) {
            int s = ((Integer) lv[0]).intValue();
            int e = s + ((Integer) lv[1]).intValue();
            lv[0] = labelAt(s, offsetNode, m, labels);
            lv[1] = labelAt(e, offsetNode, m, labels);
        }
        for (Object[] lv : m.localVarTypes) {
            int s = ((Integer) lv[0]).intValue();
            int e = s + ((Integer) lv[1]).intValue();
            lv[0] = labelAt(s, offsetNode, m, labels);
            lv[1] = labelAt(e, offsetNode, m, labels);
        }
        for (Object[] tc : m.tryCatch) {
            int s = ((Integer) tc[0]).intValue();
            int e = ((Integer) tc[1]).intValue();
            int h = ((Integer) tc[2]).intValue();
            tc[0] = labelAt(s, offsetNode, m, labels);
            tc[1] = labelAt(e, offsetNode, m, labels);
            tc[2] = labelAt(h, offsetNode, m, labels);
        }
        m._labels = null;
        m._offsetNode = null;
    }

    private AbstractInsnNode.Label labelAt(int offset,
            java.util.Map<Integer, AbstractInsnNode> offsetNode,
            ClassNode.MethodNode m,
            java.util.Map<Integer, AbstractInsnNode.Label> labels) {
        AbstractInsnNode.Label label = labels.get(Integer.valueOf(offset));
        if (label != null) {
            return label;
        }
        AbstractInsnNode target = offsetNode.get(Integer.valueOf(offset));
        if (target == null) {
            return (AbstractInsnNode.Label) m.insns.tail(); // end-of-code anchor
        }
        label = new AbstractInsnNode.Label();
        labels.put(Integer.valueOf(offset), label);
        m.insns.insertBefore(target, label);
        return label;
    }
}
